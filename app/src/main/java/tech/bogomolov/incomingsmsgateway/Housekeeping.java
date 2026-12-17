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
 * Retention: how long a received message is kept on the phone.
 *
 * Zero means keep everything. A number means anything older than that many days is
 * dropped the next time a message arrives, which is the only moment this runs.
 */
public final class Housekeeping {

    private static final String TAG = "Housekeeping";
    private static final String PREFS = "retention";
    private static final String KEY_DAYS = "days";
    private static final String FILE = "seen_sms.json";

    private Housekeeping() {
    }

    public static int days(Context context) {
        String raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_DAYS, "");
        if (raw == null || raw.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static void setDays(Context context, int days) {
        android.content.SharedPreferences.Editor edit =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (days <= 0) {
            edit.remove(KEY_DAYS);
        } else {
            edit.putString(KEY_DAYS, String.valueOf(days));
        }
        edit.apply();
    }

    /** Drops the messages older than the window he set. Safe to call every time. */
    public static synchronized void trim(Context context) {
        int days = days(context);
        if (days <= 0) {
            return;
        }
        long cutoff = System.currentTimeMillis() - days * 24L * 60L * 60L * 1000L;
        try {
            File file = new File(context.getFilesDir(), FILE);
            if (!file.exists()) {
                return;
            }
            InputStream in = new FileInputStream(file);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            in.close();
            JSONArray array = new JSONArray(new String(buffer.toByteArray(), Charset.forName("UTF-8")));
            List<JSONObject> kept = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                if (item.optLong("at", 0L) >= cutoff) {
                    kept.add(item);
                }
            }
            if (kept.size() == array.length()) {
                return;
            }
            JSONArray out = new JSONArray();
            for (JSONObject item : kept) {
                out.put(item);
            }
            FileOutputStream stream = context.openFileOutput(FILE, Context.MODE_PRIVATE);
            try {
                stream.write(out.toString().getBytes(Charset.forName("UTF-8")));
            } finally {
                stream.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not trim the kept messages: " + e.getMessage());
        }
    }
}
