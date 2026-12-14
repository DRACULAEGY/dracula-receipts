package tech.bogomolov.incomingsmsgateway;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

// Schedules the "is SMS still arriving" check. Six-hourly is plenty for a
// 12-hour silence threshold and costs almost nothing.
public class SmsWatchdog {

    private static final String WORK_NAME = "sms-watchdog";

    public static void schedule(Context context) {
        if (context == null) {
            return;
        }
        try {
            PeriodicWorkRequest request =
                    new PeriodicWorkRequest.Builder(SmsWatchdogWorker.class, 6, TimeUnit.HOURS)
                            .setConstraints(new Constraints.Builder()
                                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                                    .build())
                            .build();
            WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
        } catch (Exception ignored) {
            // Scheduling is best-effort; the home screen indicator still works.
        }
    }
}
