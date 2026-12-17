package com.dack.screentranslate.feature_anki.worker;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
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
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

public class StudyReminderWorker extends Worker {

    public static final String KEY_USER_ID = "key_user_id";
    public static final String KEY_DUE_COUNT = "key_due_count";

    private static final String CHANNEL_ID = "anki_study_reminder_channel";
    private static final String CHANNEL_NAME = "Study Reminders";
    private static final int NOTIFICATION_ID = 4001;
    private static final int WHERE_IN_LIMIT = 10;

    public StudyReminderWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            String userId = resolveUserId();
            if (userId == null || userId.trim().isEmpty()) {
                return Result.success(buildOutputData(0));
            }
            int dueCount = countDueCardsForUser(userId.trim());
            if (dueCount > 0) {
                showReminderNotification(dueCount);
            }
            return Result.success(buildOutputData(dueCount));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.retry();
        } catch (ExecutionException e) {
            return Result.retry();
        } catch (IllegalStateException e) {
            // Firebase chưa được cấu hình (chưa có google-services.json) -> kết thúc êm ở chế độ Offline
            return Result.success(buildOutputData(0));
        } catch (Exception e) {
            return Result.failure();
        }
    }

    private String resolveUserId() {
        String inputUserId = getInputData().getString(KEY_USER_ID);
        if (inputUserId != null && !inputUserId.trim().isEmpty()) {
            return inputUserId.trim();
        }
        FirebaseUser currentUser = FirebaseConfig.getInstance().getAuth().getCurrentUser();
        return currentUser != null ? currentUser.getUid() : null;
    }

    private int countDueCardsForUser(String userId) throws ExecutionException, InterruptedException {
        FirebaseFirestore firestore = FirebaseConfig.getInstance().getFirestore();
        QuerySnapshot deckSnapshot = Tasks.await(
                firestore.collection(FirestoreCollections.DECKS)
                        .whereEqualTo(Deck.FIELD_USER_ID, userId)
                        .get()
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
                            .get()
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

        String contentText = "Bạn có " + dueCount + " thẻ từ vựng cần ôn hôm nay.";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.dack.screentranslate.R.drawable.ic_translate)
                .setContentTitle("Nhắc ôn tập Anki")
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
