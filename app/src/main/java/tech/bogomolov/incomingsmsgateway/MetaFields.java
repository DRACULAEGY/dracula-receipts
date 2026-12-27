package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

import org.json.JSONObject;

/**
 * The two extra fields the relay's receipt record has a place for and never receives:
 * the sender the SMS came from, and the moment it arrived.
 *
 * Off by default, and switched only from code. The endpoint has not been seen accepting
 * unknown fields yet, and this is the money path: a build that ships must not change
 * what the relay receives until that is settled.
 */
public final class MetaFields {

    private static final String PREFS = "meta_fields";
    private static final String KEY_ON = "on";

    private MetaFields() {
    }

    public static boolean isOn(Context context) {
        return context != null && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ON, false);
    }

    public static void setOn(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ON, on).apply();
    }

    /** Adds "sender" and "at" to a JSON body and leaves every other field untouched. */
    static String addTo(String body, String sender, long at) {
        if (body == null || body.trim().isEmpty()) {
            return body;
        }
        try {
            JSONObject json = new JSONObject(body);
            if (!json.has("sender") && sender != null && !sender.isEmpty()) {
                json.put("sender", sender);
            }
            if (!json.has("at") && at > 0L) {
                json.put("at", at);
            }
            return json.toString();
        } catch (Exception e) {
            // Not a JSON object: send exactly what the rule built.
            return body;
        }
    }
}
