package tech.bogomolov.incomingsmsgateway;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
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
    private static final String KEY_QUIET_FROM = "quiet_from";
    private static final String KEY_QUIET_TO = "quiet_to";
    private static final String KEY_CAP = "daily_cap";
    private static final String KEY_CAP_DAY = "cap_day";
    private static final String CHANNEL = "DraculaMoneyAlerts";
    private static final int ID_THRESHOLD = 4801;
    private static final int ID_FAILED = 4802;
    private static final int ID_CAP = 4803;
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

    /** Quiet hours: from this hour to that one, no money alerts. -1 means off. */
    public static int quietFrom(Context context) {
        return hourOf(prefs(context).getString(KEY_QUIET_FROM, ""));
    }

    public static int quietTo(Context context) {
        return hourOf(prefs(context).getString(KEY_QUIET_TO, ""));
    }

    public static void setQuietHours(Context context, int from, int to) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (from < 0 || from > 23) {
            edit.remove(KEY_QUIET_FROM);
        } else {
            edit.putString(KEY_QUIET_FROM, String.valueOf(from));
        }
        if (to < 0 || to > 23) {
            edit.remove(KEY_QUIET_TO);
        } else {
            edit.putString(KEY_QUIET_TO, String.valueOf(to));
        }
        edit.apply();
    }

    /** True while the clock is inside the quiet window. The silence alert ignores this. */
    public static boolean quietNow(Context context, long at) {
        int from = quietFrom(context);
        int to = quietTo(context);
        if (from < 0 || to < 0 || from == to) {
            return false;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(at);
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        if (from < to) {
            return hour >= from && hour < to;
        }
        return hour >= from || hour < to;
    }

    public static double dailyCap(Context context) {
        String raw = prefs(context).getString(KEY_CAP, "");
        if (raw == null || raw.isEmpty()) {
            return 0d;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return 0d;
        }
    }

    public static void setDailyCap(Context context, double value) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (value <= 0d) {
            edit.remove(KEY_CAP);
        } else {
            edit.putString(KEY_CAP, String.valueOf(value));
        }
        edit.apply();
    }

    private static int hourOf(String raw) {
        if (raw == null || raw.isEmpty()) {
            return -1;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * One alert a day when today's confirmed total reaches the cap he set. The day is
     * remembered, so the second message over the cap stays quiet.
     */
    private static void checkDailyCap(Context context) {
        double cap = dailyCap(context);
        if (cap <= 0d) {
            return;
        }
        Ledger.Today today = Ledger.today(Ledger.rows(context));
        if (today.total < cap) {
            return;
        }
        if (quietNow(context, System.currentTimeMillis())) {
            return;
        }
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        if (day.equals(prefs(context).getString(KEY_CAP_DAY, ""))) {
            return;
        }
        prefs(context).edit().putString(KEY_CAP_DAY, day).apply();
        notify(context, ID_CAP, context.getString(R.string.alert_cap_title),
                context.getString(R.string.alert_cap_text,
                        WalletBook.Entry.format(today.total) + " "
                                + context.getString(R.string.currency_egp),
                        WalletBook.Entry.format(cap) + " "
                                + context.getString(R.string.currency_egp)));
    }

    /** Called once for every message the phone stores. Never for the app's own test. */
    public static void onMessage(Context context, String sender, String body, long at) {
        try {
            if (!AppSwitches.notificationsOn(context)) {
                return;
            }
            if (CustomerMode.isOn(context)) {
                // A notification would put a customer's amount and wallet on the lock
                // screen while the phone is in someone else's hands. Held, not queued:
                // the transaction itself is in the list when he comes back.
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
            checkDailyCap(context);
            if (!failed && !over) {
                return;
            }
            if (quietNow(context, System.currentTimeMillis())) {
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
                    ? Amounts.mask(context, WalletBook.Entry.format(amount) + " "
                            + context.getString(R.string.currency_egp))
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
