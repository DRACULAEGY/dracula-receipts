package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

import java.util.HashSet;
import java.util.Set;

/**
 * Which wallets this phone watches.
 *
 * Every wallet starts on, so nothing changes until he turns one off, and turning one
 * off keeps its messages out of the list, the totals and the report without deleting
 * anything: turn it back on and the messages are there again.
 */
public final class WalletChoice {

    private static final String PREFS = "wallet_choice";
    private static final String KEY_OFF = "off";

    private WalletChoice() {
    }

    public static boolean isOn(Context context, String wallet) {
        if (wallet == null || wallet.isEmpty()) {
            return true;
        }
        return !off(context).contains(wallet);
    }

    public static void setOn(Context context, String wallet, boolean on) {
        if (wallet == null || wallet.isEmpty()) {
            return;
        }
        Set<String> values = off(context);
        if (on) {
            values.remove(wallet);
        } else {
            values.add(wallet);
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_OFF, values).apply();
    }

    private static Set<String> off(Context context) {
        return new HashSet<>(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_OFF, new HashSet<String>()));
    }
}
