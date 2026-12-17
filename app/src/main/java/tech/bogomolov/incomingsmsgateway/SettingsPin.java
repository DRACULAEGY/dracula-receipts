package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;

/**
 * A passcode for the Settings screen alone, separate from the app lock.
 *
 * It is stored as a hash, never as the digits. Forgetting it cannot cost him his
 * data: the way back in is the phone's own unlock, and clearing the passcode never
 * touches a stored message.
 */
public final class SettingsPin {

    private static final String PREFS = "settings_pin";
    private static final String KEY_HASH = "hash";

    private SettingsPin() {
    }

    public static boolean isSet(Context context) {
        String stored = prefs(context).getString(KEY_HASH, "");
        return stored != null && !stored.isEmpty();
    }

    public static void set(Context context, String digits) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (digits == null || digits.trim().isEmpty()) {
            edit.remove(KEY_HASH);
        } else {
            edit.putString(KEY_HASH, hash(digits.trim()));
        }
        edit.apply();
    }

    public static void clear(Context context) {
        prefs(context).edit().remove(KEY_HASH).apply();
    }

    public static boolean matches(Context context, String digits) {
        String stored = prefs(context).getString(KEY_HASH, "");
        if (stored == null || stored.isEmpty() || digits == null) {
            return false;
        }
        return stored.equals(hash(digits.trim()));
    }

    private static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(("dracula-settings:" + value).getBytes("UTF-8"));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
