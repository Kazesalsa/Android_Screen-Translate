package com.dack.screentranslate.common.config;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

/**
 * Helper ghi dữ liệu mẫu lên 5 Collection của Cloud Firestore để kiểm tra kết nối.
 * Sử dụng ID cố định và WriteBatch nên chạy lại nhiều lần không bị tạo trùng dữ liệu.
 */
public final class FirestoreSeeder {

    private static final String TAG = "FirestoreSeeder";

    public interface SeedCallback {
        void onSuccess();
        void onError(@NonNull Exception e);
    }

    private FirestoreSeeder() {
    }

    public static void seedSampleData(@Nullable SeedCallback callback) {
        final FirebaseConfig config;
        final FirebaseFirestore db;
        final WriteBatch batch;
        try {
            config = FirebaseConfig.getInstance();
            db = config.getFirestore();
            batch = db.batch();
        } catch (Exception e) {
            Log.w(TAG, "Firebase is not configured; skipping sample seed.", e);
            if (callback != null) {
                callback.onError(e);
            }
            return;
        }
        Timestamp now = Timestamp.now();

        String userId = "demo_user_001";
        String flagBlueId = "demo_flag_blue";
        String flagGreenId = "demo_flag_green";
        String flagRedId = "demo_flag_red";
        String deckId = "demo_deck_001";
        String noteId = "demo_note_001";
        String cardId = "demo_card_001";

        User user = new User(
                userId,
                "demo_user",
                "Demo User",
                "demo@screentranslate.app",
                null,
                User.DEFAULT_DAILY_NEW_LIMIT,
                User.DEFAULT_DAILY_REVIEW_LIMIT,
                now,
                now
        );

        Flag flagBlue = new Flag(flagBlueId, userId, "Xanh dương", "#3B82F6", "Từ cần chú ý", true, now);
        Flag flagGreen = new Flag(flagGreenId, userId, "Xanh lá", "#22C55E", "Đã nắm vững", true, now);
        Flag flagRed = new Flag(flagRedId, userId, "Đỏ", "#EF4444", "Hay quên / Rất khó", true, now);

        Deck deck = new Deck(
                deckId,
                userId,
                null,
                "IELTS Vocabulary",
                "Bộ từ vựng mẫu kiểm tra kết nối Firestore",
                now
        );

        Note note = new Note(
                noteId,
                deckId,
                "serendipity",
                "/ˌser.ənˈdɪp.ə.ti/",
                "noun",
                "Sự tình cờ may mắn",
                "Finding this app was pure serendipity.",
                "Tìm thấy ứng dụng này là một sự tình cờ may mắn.",
                null,
                null,
                now,
                now
        );

        Card card = new Card(
                cardId,
                noteId,
                deckId,
                flagBlueId,
                CardType.FRONT_TO_BACK,
                CardStatus.NEW,
                null,
                false,
                0,
                null,
                now
        );

        batch.set(config.getUsersCollection().document(userId), user.toMap());
        batch.set(config.getFlagsCollection().document(flagBlueId), flagBlue.toMap());
        batch.set(config.getFlagsCollection().document(flagGreenId), flagGreen.toMap());
        batch.set(config.getFlagsCollection().document(flagRedId), flagRed.toMap());
        batch.set(config.getDecksCollection().document(deckId), deck.toMap());
        batch.set(config.getNotesCollection().document(noteId), note.toMap());
        batch.set(config.getCardsCollection().document(cardId), card.toMap());

        batch.commit()
                .addOnSuccessListener(unused -> {
                    Log.d(TAG, "Seed dữ liệu mẫu lên 5 collection Firestore thành công!");
                    if (callback != null) {
                        callback.onSuccess();
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Lỗi khi seed dữ liệu Firestore", e);
                    if (callback != null) {
                        callback.onError(e);
                    }
                });
    }
}
