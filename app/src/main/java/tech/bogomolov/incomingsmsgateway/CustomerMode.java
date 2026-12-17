package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

/**
 * The customer view: the receipts, and nothing that belongs to anybody else.
 *
 * While it is on, a card shows only الحالة، المحفظة، المبلغ، رقم العملية، التاريخ. No
 * message body, no sender number, no note, no customer mark, no search, no wallet
 * balances, no report, no activity log, and no alerts that would put an amount on the
 * lock screen. Nothing is changed or hidden on disk: the mode only decides what is drawn.
 *
 * It comes in two shapes: the whole list, or one receipt he picked and pinned, so the
 * next customer does not see the amounts of the one before him.
 */
public final class CustomerMode {

    private static final String PREFS = "customer_mode";
    private static final String KEY_MODE = "mode";
    private static final String KEY_PIN = "pin";
    private static final String KEY_LEGACY_ON = "on";

    public static final String OFF = "off";
    public static final String ALL = "all";
    public static final String ONE = "one";

    private CustomerMode() {
    }

    public static String mode(Context context) {
        String stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_MODE, null);
        if (stored == null || stored.isEmpty()) {
            // A build before this one only knew on and off; keep it on as the whole list.
            boolean wasOn = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_LEGACY_ON, false);
            return wasOn ? ALL : OFF;
        }
        return stored;
    }

    public static boolean isOn(Context context) {
        return !OFF.equals(mode(context));
    }

    /** One pinned receipt rather than the whole list. */
    public static boolean isOne(Context context) {
        return ONE.equals(mode(context));
    }

    /** The ledger key of the pinned receipt, or an empty string. */
    public static String pinnedKey(Context context) {
        String key = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_PIN, "");
        return key == null ? "" : key;
    }

    public static void setOn(Context context, boolean on) {
        setMode(context, on ? ALL : OFF, "");
    }

    public static void setOne(Context context, String key) {
        setMode(context, ONE, key == null ? "" : key);
    }

    public static void setOff(Context context) {
        setMode(context, OFF, "");
    }

    private static void setMode(Context context, String mode, String key) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_MODE, mode)
                .putString(KEY_PIN, key)
                .remove(KEY_LEGACY_ON)
                .apply();
    }
}
