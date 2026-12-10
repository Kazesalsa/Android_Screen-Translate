package com.dack.screentranslate.feature_anki.worker;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class StudyReminderScheduler {

    public static final String UNIQUE_PERIODIC_WORK_NAME = "anki_periodic_study_reminder";
    public static final String UNIQUE_IMMEDIATE_WORK_NAME = "anki_immediate_study_reminder";
    public static final long DEFAULT_REPEAT_INTERVAL_HOURS = 12L;

    public StudyReminderScheduler() {
    }

    public UUID schedulePeriodicReminder(Context context, String userId) {
        return schedulePeriodicReminder(context, userId, DEFAULT_REPEAT_INTERVAL_HOURS);
    }

    public UUID schedulePeriodicReminder(Context context, String userId, long repeatIntervalHours) {
        long safeIntervalHours = Math.max(1L, repeatIntervalHours);

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                StudyReminderWorker.class,
                safeIntervalHours,
                TimeUnit.HOURS
        )
                .setConstraints(constraints)
                .setInputData(buildInputData(userId))
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(
                        UNIQUE_PERIODIC_WORK_NAME,
                        ExistingPeriodicWorkPolicy.UPDATE,
                        request
                );
        return request.getId();
    }

    public void cancelPeriodicReminder(Context context) {
        WorkManager.getInstance(context.getApplicationContext())
                .cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME);
    }

    public UUID triggerImmediateReminder(Context context, String userId) {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(StudyReminderWorker.class)
                .setInputData(buildInputData(userId))
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(
                        UNIQUE_IMMEDIATE_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        request
                );
        return request.getId();
    }

    private Data buildInputData(String userId) {
        Data.Builder builder = new Data.Builder();
        if (userId != null && !userId.trim().isEmpty()) {
            builder.putString(StudyReminderWorker.KEY_USER_ID, userId.trim());
        }
        return builder.build();
    }
}
