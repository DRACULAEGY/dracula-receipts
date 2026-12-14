package tech.bogomolov.incomingsmsgateway;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

// Silent failure is the worst failure here: a transfer that never arrives costs
// money. This checks the last-received timestamp and raises a notification when
// nothing has come in for 12 hours, so the owner learns before a customer does.
public class SmsWatchdogWorker extends Worker {

    private static final String CHANNEL_ID = "SmsWatchdog";
    private static final int NOTIFICATION_ID = 4711;
    static final long STALE_AFTER_MS = 12L * 60L * 60L * 1000L;

    public SmsWatchdogWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        if (!AppSwitches.smsReadingOn(context) || !AppSwitches.notificationsOn(context)) {
            return Result.success();
        }
        if (!SmsHealth.isStale(context, STALE_AFTER_MS)) {
            return Result.success();
        }
        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return Result.success();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(new NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.watchdog_channel),
                        NotificationManager.IMPORTANCE_HIGH));
            }
            Intent open = new Intent(context, MainActivity.class);
            PendingIntent pending = PendingIntent.getActivity(
                    context, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(context, CHANNEL_ID)
                    : new Notification.Builder(context);
            Notification notification = builder
                    .setSmallIcon(R.drawable.ic_f)
                    .setContentTitle(context.getString(R.string.watchdog_title))
                    .setContentText(context.getString(R.string.watchdog_text))
                    .setStyle(new Notification.BigTextStyle()
                            .bigText(context.getString(R.string.watchdog_text)))
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .build();
            manager.notify(NOTIFICATION_ID, notification);
        } catch (Exception ignored) {
            // A notification failure must never crash the worker.
        }
        return Result.success();
    }
}
