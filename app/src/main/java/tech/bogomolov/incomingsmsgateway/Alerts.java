package tech.bogomolov.incomingsmsgateway;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.HashSet;
import java.util.Set;

/**
 * The two money alerts: a message at or above the amount he set, and a message that
 * reads as failed or cancelled.
 *
 * They share one channel of their own, kept apart from the silence alert, because the
 * silence alert is about the app being broken and these are about money. A channel of
 * their own lets him silence one without losing the other.
 *
 * Each message alerts at most once: the key is the message itself, kept on the phone.
 */
public final class Alerts {

    private static final String PREFS = "alerts";
    private static final String KEY_THRESHOLD = "threshold";
    private static final String KEY_SEEN = "seen";
    private static final String CHANNEL = "DraculaMoneyAlerts";
    private static final int ID_THRESHOLD = 4801;
    private static final int ID_FAILED = 4802;
    private static final int SEEN_LIMIT = 400;

    private Alerts() {
    }

    public static double threshold(Context context) {
        String raw = prefs(context).getString(KEY_THRESHOLD, "");
        if (raw == null || raw.isEmpty()) {
            return 0d;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return 0d;
        }
    }

    public static void setThreshold(Context context, double value) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (value <= 0d) {
            edit.remove(KEY_THRESHOLD);
        } else {
            edit.putString(KEY_THRESHOLD, String.valueOf(value));
        }
        edit.apply();
    }

    /** Called once for every message the phone stores. Never for the app's own test. */
    public static void onMessage(Context context, String sender, String body, long at) {
        try {
            if (!AppSwitches.notificationsOn(context)) {
                return;
            }
            if (body == null || body.isEmpty()) {
                return;
            }
            WalletSmsParser.Result parsed = WalletSmsParser.parse(sender, body);
            boolean failed = Ledger.saysFailed(body);
            double amount = amountOf(parsed.amount);
            double threshold = threshold(context);
            boolean over = threshold > 0d && amount > 0d && amount >= threshold;
            if (!failed && !over) {
                return;
            }
            String key = sender + "|" + body + "|" + at;
            if (seen(context, key)) {
                return;
            }
            remember(context, key);
            String wallet = WalletCatalog.walletFor(sender, body);
            if (wallet == null || wallet.isEmpty()) {
                wallet = context.getString(R.string.receipt_wallet_unknown);
            }
            String money = amount > 0d
                    ? WalletBook.Entry.format(amount) + " " + context.getString(R.string.currency_egp)
                    : context.getString(R.string.inbox_none);
            if (failed) {
                notify(context, ID_FAILED, context.getString(R.string.alert_failed_title),
                        context.getString(R.string.alert_failed_text, money, wallet));
            } else {
                notify(context, ID_THRESHOLD, context.getString(R.string.alert_threshold_title),
                        context.getString(R.string.alert_threshold_text, money, wallet));
            }
        } catch (Exception ignored) {
            // An alert must never break the path that records the message.
        }
    }

    private static double amountOf(String raw) {
        if (raw == null || raw.isEmpty()) {
            return -1d;
        }
        try {
            return Double.parseDouble(raw.replace(",", "").trim());
        } catch (NumberFormatException e) {
            return -1d;
        }
    }

    private static boolean seen(Context context, String key) {
        return prefs(context).getStringSet(KEY_SEEN, new HashSet<String>()).contains(key);
    }

    private static void remember(Context context, String key) {
        Set<String> all = new HashSet<>(prefs(context).getStringSet(KEY_SEEN, new HashSet<String>()));
        if (all.size() >= SEEN_LIMIT) {
            all.clear();
        }
        all.add(key);
        prefs(context).edit().putStringSet(KEY_SEEN, all).apply();
    }

    private static void notify(Context context, int id, String title, String text) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    context.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH));
        }
        Intent open = new Intent(context, HomeActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pending = PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        Notification notification = builder
                .setSmallIcon(R.drawable.ic_f)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build();
        manager.notify(id, notification);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
