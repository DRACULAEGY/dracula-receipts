package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * What changed and when: a note kept, a rule added, a threshold set. Newest first,
 * written only by the app, and never editable from anywhere in the app.
 */
public final class ActivityLog {

    private static final String TAG = "ActivityLog";
    private static final String FILE = "activity.json";
    private static final int MAX = 300;

    private ActivityLog() {
    }

    public static final class Entry {
        public final long at;
        public final String text;

        Entry(long at, String text) {
            this.at = at;
            this.text = text == null ? "" : text;
        }

        public String when() {
            return new SimpleDateFormat("d MMM yyyy - h:mm a", new Locale("ar")).format(new Date(at));
        }
    }

    public static synchronized void add(Context context, String text) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        try {
            List<Entry> all = read(context);
            JSONArray array = new JSONArray();
            JSONObject fresh = new JSONObject();
            fresh.put("at", System.currentTimeMillis());
            fresh.put("text", text.trim());
            array.put(fresh);
            int limit = Math.min(all.size(), MAX - 1);
            for (int i = 0; i < limit; i++) {
                Entry entry = all.get(i);
                JSONObject item = new JSONObject();
                item.put("at", entry.at);
                item.put("text", entry.text);
                array.put(item);
            }
            FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE);
            try {
                out.write(array.toString().getBytes(Charset.forName("UTF-8")));
            } finally {
                out.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not keep the activity line: " + e.getMessage());
        }
    }

    public static synchronized List<Entry> read(Context context) {
        List<Entry> out = new ArrayList<>();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) {
            return out;
        }
        try {
            InputStream in = new FileInputStream(file);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            in.close();
            JSONArray array = new JSONArray(new String(buffer.toByteArray(), Charset.forName("UTF-8")));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                out.add(new Entry(item.optLong("at", 0L), item.optString("text", "")));
            }
        } catch (Exception e) {
            Log.e(TAG, "could not read the activity lines: " + e.getMessage());
        }
        java.util.Collections.sort(out, new java.util.Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                if (a.at == b.at) {
                    return 0;
                }
                return a.at > b.at ? -1 : 1;
            }
        });
        return out;
    }
}
