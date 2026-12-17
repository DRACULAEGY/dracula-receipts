package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

/**
 * The customer view: the receipts, and nothing that belongs to anybody else.
 *
 * While it is on, a card shows only الحالة، المحفظة، المبلغ، رقم العملية، التاريخ. No
 * message body, no sender number, no note, no customer mark, no search, no wallet
 * balances, no report, no activity log, and no alerts that would put an amount on the
 * lock screen. Nothing is changed or hidden on disk: the mode only decides what is drawn.
 */
public final class CustomerMode {

    private static final String PREFS = "customer_mode";
    private static final String KEY_ON = "on";

    private CustomerMode() {
    }

    public static boolean isOn(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ON, false);
    }

    public static void setOn(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ON, on).apply();
    }
}
