package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

/**
 * Hides the money everywhere at once when he asks for it: the cards, the today card,
 * the wallets, the report, the shared receipt and the alert text.
 *
 * The digits are still there and still add up; only what is printed changes.
 */
public final class Amounts {

    private static final String PREFS = "privacy";
    private static final String KEY_HIDE = "hide_amounts";
    private static final String MASK = "\u2022\u2022\u2022\u2022";

    private Amounts() {
    }

    public static boolean hidden(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_HIDE, false);
    }

    public static void setHidden(Context context, boolean hidden) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_HIDE, hidden).apply();
    }

    public static String mask(Context context, String label) {
        if (label == null || label.isEmpty() || !hidden(context)) {
            return label;
        }
        return MASK;
    }
}
