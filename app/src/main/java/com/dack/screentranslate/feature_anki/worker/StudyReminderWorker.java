package com.dack.screentranslate.feature_anki.worker;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Worker nhắc học Anki Offline-First:
 * Đếm thẻ đến hạn trực tiếp từ Room DB của phiên người dùng hiện tại trước (chạy 100% offline),
 * chỉ fallback sang Firestore có giới hạn timeout khi Room trống và Firebase khả dụng.
 */
public class StudyReminderWorker extends Worker {

    public static final String KEY_USER_ID = "key_user_id";
    public static final String KEY_DUE_COUNT = "key_due_count";

    private static final String CHANNEL_ID = "anki_study_reminder_channel";
    private static final String CHANNEL_NAME = "Study Reminders";
    private static final int NOTIFICATION_ID = 4001;
    private static final int WHERE_IN_LIMIT = 10;
    private static final long FIRESTORE_TIMEOUT_SECONDS = 15L;

    public StudyReminderWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context appContext = getApplicationContext();
        if (!PrefsManager.getInstance(appContext).isDailyReminderEnabled()) {
            return Result.success(buildOutputData(0));
        }

        try {
            String userId = resolveActiveUserId(appContext);
            if (userId.isEmpty()) {
                return Result.success(buildOutputData(0));
            }

            int dueCount = countDueCardsFromLocalRoom(appContext, userId);
            if (dueCount == 0 && !hasAnyLocalDecks(appContext, userId) && FirebaseConfig.isAvailable(appContext)) {
                dueCount = countDueCardsFromFirestore(userId);
            }

            if (dueCount > 0) {
                showReminderNotification(dueCount);
            }
            return Result.success(buildOutputData(dueCount));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.retry();
        } catch (ExecutionException | TimeoutException e) {
            return Result.retry();
        } catch (Exception e) {
            return Result.success(buildOutputData(0));
        }
    }

    @NonNull
    private String resolveActiveUserId(@NonNull Context appContext) {
        String dynamicId = DictionaryModule.getInstance(appContext)
                .getUserSessionProvider()
                .getCurrentUserId();
        if (!dynamicId.trim().isEmpty()) {
            return dynamicId.trim();
        }
        String inputUserId = getInputData().getString(KEY_USER_ID);
        return inputUserId != null ? inputUserId.trim() : "";
    }

    private static boolean hasAnyLocalDecks(@NonNull Context appContext, @NonNull String userId) {
        try {
            AppDatabase db = AppDatabase.getInstance(appContext);
            try (Cursor c = db.query(
                    "SELECT 1 FROM decks WHERE user_id = ? AND sync_status != 2 LIMIT 1",
                    new Object[]{userId}
            )) {
                return c.moveToFirst();
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static int countDueCardsFromLocalRoom(@NonNull Context appContext, @NonNull String userId) {
        long nowMillis = System.currentTimeMillis();
        try {
            AppDatabase db = AppDatabase.getInstance(appContext);
            try (Cursor c = db.query(
                    "SELECT COUNT(c.id) FROM cards c "
                            + "INNER JOIN notes n ON n.id = c.note_id "
                            + "INNER JOIN decks d ON d.id = n.deck_id "
                            + "WHERE d.user_id = ? AND d.sync_status != 2 "
                            + "AND n.sync_status != 2 AND c.sync_status != 2 "
                            + "AND c.is_suspended = 0 "
                            + "AND (c.status = 'NEW' OR c.due_date <= ?)",
                    new Object[]{userId, nowMillis}
            )) {
                if (c.moveToFirst()) {
                    return Math.max(0, c.getInt(0));
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private int countDueCardsFromFirestore(@NonNull String userId)
            throws ExecutionException, InterruptedException, TimeoutException {
        FirebaseConfig config = FirebaseConfig.getInstanceOrNull(getApplicationContext());
        if (config == null) {
            return 0;
        }
        FirebaseFirestore firestore = config.getFirestore();
        QuerySnapshot deckSnapshot = Tasks.await(
                firestore.collection(FirestoreCollections.DECKS)
                        .whereEqualTo(Deck.FIELD_USER_ID, userId)
                        .get(),
                FIRESTORE_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        List<String> deckIds = new ArrayList<>();
        for (DocumentSnapshot doc : deckSnapshot.getDocuments()) {
            deckIds.add(doc.getId());
        }
        if (deckIds.isEmpty()) {
            return 0;
        }

        Timestamp now = Timestamp.now();
        int dueCount = 0;

        for (int start = 0; start < deckIds.size(); start += WHERE_IN_LIMIT) {
            int end = Math.min(start + WHERE_IN_LIMIT, deckIds.size());
            List<String> chunk = deckIds.subList(start, end);

            QuerySnapshot cardSnapshot = Tasks.await(
                    firestore.collection(FirestoreCollections.CARDS)
                            .whereIn(Card.FIELD_DECK_ID, chunk)
                            .whereEqualTo(Card.FIELD_IS_SUSPENDED, false)
                            .get(),
                    FIRESTORE_TIMEOUT_SECONDS,
                    TimeUnit.SECONDS
            );

            for (DocumentSnapshot doc : cardSnapshot.getDocuments()) {
                Card card = Card.fromDocument(doc);
                if (card == null || card.isSuspended()) {
                    continue;
                }
                if (isDueNow(card, now)) {
                    dueCount++;
                }
            }
        }

        return dueCount;
    }

    private boolean isDueNow(Card card, Timestamp now) {
        if (card.getStatus() == CardStatus.NEW) {
            return true;
        }
        Timestamp dueDate = card.getDueDate();
        return dueDate == null || dueDate.compareTo(now) <= 0;
    }

    private void showReminderNotification(int dueCount) {
        Context context = getApplicationContext();
        ensureNotificationChannel(context);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            int permissionState = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
            );
            if (permissionState != PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(MainActivity.EXTRA_OPEN_TAB_ID, com.dack.screentranslate.R.id.nav_study);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String contentText = "Bạn có " + dueCount + " thẻ từ vựng cần ôn để tưới cây hôm nay.";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.dack.screentranslate.R.drawable.ic_translate)
                .setContentTitle("Nhắc ôn tập & Tưới cây")
                .setContentText(contentText)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build());
    }

    private void ensureNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription("Daily spaced repetition review reminders");
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Data buildOutputData(int dueCount) {
        return new Data.Builder()
                .putInt(KEY_DUE_COUNT, dueCount)
                .build();
    }
}
