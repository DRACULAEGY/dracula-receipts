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
import java.util.ArrayList;
import java.util.List;

/**
 * The last SMS the phone actually received, kept on the device only.
 *
 * This is a reading aid, not a ledger: nothing here is ever sent anywhere, and it
 * holds nothing but what the phone already has in its own inbox.
 */
public final class SeenSms {

    private static final String TAG = "SeenSms";
    private static final String FILE = "seen_sms.json";
    private static final int MAX = 200;

    public static final class Entry {
        public final String sender;
        public final String body;
        public final long at;
        /** Local review state, used only until a cloud receipt is linked. */
        public final String state;

        Entry(String sender, String body, long at) {
            this(sender, body, at, null);
        }

        Entry(String sender, String body, long at, String state) {
            this.sender = sender == null ? "" : sender;
            this.body = body == null ? "" : body;
            this.at = at;
            this.state = state;
        }
    }

    private SeenSms() {
    }

    public static synchronized void record(Context context, String sender, String body, long at) {
        if (body == null || body.isEmpty()) {
            return;
        }
        Alerts.onMessage(context, sender, body, at > 0 ? at : System.currentTimeMillis());
        Housekeeping.trim(context);
        try {
            List<Entry> all = readAll(context);
            all.add(0, new Entry(sender, body, at > 0 ? at : System.currentTimeMillis()));
            JSONArray array = new JSONArray();
            int limit = Math.min(all.size(), MAX);
            for (int i = 0; i < limit; i++) {
                Entry entry = all.get(i);
                JSONObject item = new JSONObject();
                item.put("sender", entry.sender);
                item.put("body", entry.body);
                item.put("at", entry.at);
                array.put(item);
            }
            FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE);
            try {
                out.write(array.toString().getBytes(Charset.forName("UTF-8")));
            } finally {
                out.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not keep the received message: " + e.getMessage());
        }
    }

    public static synchronized List<Entry> readAll(Context context) {
        List<Entry> entries = new ArrayList<>();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) {
            return entries;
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
                JSONObject item = array.getJSONObject(i);
                entries.add(new Entry(item.optString("sender"), item.optString("body"),
                        item.optLong("at", 0L), item.optString("state", null)));
            }
        } catch (Exception e) {
            Log.e(TAG, "could not read the received messages: " + e.getMessage());
        }
        return entries;
    }
}
