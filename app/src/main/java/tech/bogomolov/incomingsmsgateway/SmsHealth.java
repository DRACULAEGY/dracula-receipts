package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.SharedPreferences;

// Records when an SMS was last received so the app can say, without guessing,
// whether forwarding is still alive. Written on the SMS path itself, read by the
// home screen and by the watchdog.
public class SmsHealth {

    private static final String PREFS = "sms_health";
    private static final String KEY_LAST_AT = "last_at";
    private static final String KEY_LAST_SENDER = "last_sender";

    public static void record(Context context, String sender, long at) {
        if (context == null) {
            return;
        }
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            prefs.edit()
                    .putLong(KEY_LAST_AT, at)
                    .putString(KEY_LAST_SENDER, sender == null ? "" : sender)
                    .apply();
        } catch (Exception ignored) {
            // Never let bookkeeping break the forwarding path.
        }
    }

    public static long lastAt(Context context) {
        if (context == null) {
            return 0L;
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_AT, 0L);
    }

    public static boolean isStale(Context context, long thresholdMs) {
        long last = lastAt(context);
        if (last <= 0L) {
            return false;
        }
        return System.currentTimeMillis() - last > thresholdMs;
    }
}
