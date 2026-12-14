package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The two switches that decide whether the app does its job at all.
 *
 * SMS reading off means the app stops reading messages: nothing is recorded,
 * nothing is forwarded, and every screen says so instead of looking empty.
 * Notifications off silences the app's own alerts (the SMS-stopped alert today,
 * the receipt alerts when they exist).
 */
public final class AppSwitches {

    private static final String PREFS = "app_switches";
    private static final String KEY_SMS = "sms_reading";
    private static final String KEY_NOTIFICATIONS = "notifications";

    private AppSwitches() {
    }

    public static boolean smsReadingOn(Context context) {
        return prefs(context).getBoolean(KEY_SMS, true);
    }

    public static void setSmsReadingOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_SMS, on).apply();
    }

    public static boolean notificationsOn(Context context) {
        return prefs(context).getBoolean(KEY_NOTIFICATIONS, true);
    }

    public static void setNotificationsOn(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_NOTIFICATIONS, on).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
