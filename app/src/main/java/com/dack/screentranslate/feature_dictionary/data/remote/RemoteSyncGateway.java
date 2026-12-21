package com.dack.screentranslate.feature_dictionary.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;

import java.util.List;

/**
 * Giao diện cổng đồng bộ dữ liệu từ vựng với tầng lưu trữ đám mây (Cloud Firestore).
 * Tách riêng khỏi {@link FirestoreSyncManager} để {@code VocabRepository} có thể kiểm thử độc lập
 * trên JVM bằng fake/mock implementation mà không phụ thuộc Firebase SDK runtime.
 */
public interface RemoteSyncGateway {

    /**
     * Callback báo kết quả cho các tác vụ đồng bộ / ghi dữ liệu đám mây.
     */
    interface SyncCallback {
        void onSuccess();

        void onError(@NonNull Exception e);
    }

    /**
     * Đồng bộ 2 chiều đầy đủ cho người dùng: đẩy các thay đổi cục bộ đang chờ (flush) rồi kéo
     * dữ liệu mới nhất từ Firestore về đối soát (reconcile) vào Room DB.
     */
    void syncUserData(@NonNull String userId, @Nullable SyncCallback callback);

    /**
     * Đẩy toàn bộ các bản ghi đang ở trạng thái {@code PENDING_UPSERT} / {@code PENDING_DELETE}
     * của người dùng lên Firestore.
     */
    void flushPendingOperations(@NonNull String userId, @Nullable SyncCallback callback);

    /**
     * Bắt đầu lắng nghe thay đổi realtime từ Firestore cho người dùng hiện tại.
     */
    void startRealtimeSync(@NonNull String userId);

    /**
     * Dừng toàn bộ listener realtime đang hoạt động để tránh rò rỉ bộ nhớ / kết nối.
     */
    void stopRealtimeSync();

    /**
     * Đẩy thao tác tạo bộ thẻ mới lên Collection {@code decks}.
     */
    void pushCreateDeck(@NonNull Deck deck, @Nullable SyncCallback callback);

    /**
     * Đẩy đồng thời 1 {@link Note} và danh sách {@link Card} con trong {@code WriteBatch} nguyên tử.
     */
    void pushCreateNoteWithCards(@NonNull Note note,
                                 @NonNull List<Card> cards,
                                 @Nullable SyncCallback callback);

    /**
     * Chỉ cập nhật metadata của {@link Note} trên Firestore, tuyệt đối không chạm vào Collection {@code cards}.
     */
    void pushUpdateNoteMetadata(@NonNull Note note, @Nullable SyncCallback callback);

    /**
     * Chuyển 1 {@link Note} và các {@link Card} con sang bộ thẻ mới bằng partial {@code update(deck_id)},
     * bảo toàn nguyên vẹn mọi trường tiến độ SRS trên {@code cards}.
     */
    void pushMoveNoteToDeck(@NonNull String noteId,
                            @NonNull String newDeckId,
                            @NonNull List<String> cardIds,
                            long updatedAtMillis,
                            @Nullable SyncCallback callback);

    /**
     * Chuyển hàng loạt {@link Note} và các {@link Card} con sang bộ thẻ mới bằng partial {@code update(deck_id)},
     * bảo toàn nguyên vẹn mọi trường tiến độ SRS trên {@code cards}.
     */
    void pushMoveNotesBatchToDeck(@NonNull List<String> noteIds,
                                  @NonNull String newDeckId,
                                  @NonNull List<String> cardIds,
                                  long updatedAtMillis,
                                  @Nullable SyncCallback callback);

    /**
     * Đẩy thao tác tạo thêm 1 thẻ học ({@link Card}) mới cho một {@link Note} hiện có.
     */
    void pushCreateCard(@NonNull Card card, @Nullable SyncCallback callback);

    /**
     * Xóa 1 thẻ học ({@link Card}) trên Firestore theo {@code cardId}.
     */
    void pushDeleteCard(@NonNull String cardId, @Nullable SyncCallback callback);

    /**
     * Cập nhật chỉ trường {@code flag_id} trên các {@link Card} bằng partial {@code update},
     * không ghi đè tiến độ SRS.
     */
    void pushUpdateCardsFlag(@NonNull List<String> cardIds,
                             @Nullable String flagId,
                             @Nullable SyncCallback callback);

    /**
     * Cập nhật chỉ trường {@code is_suspended} trên các {@link Card} bằng partial {@code update},
     * không ghi đè tiến độ SRS.
     */
    void pushUpdateCardsSuspended(@NonNull List<String> cardIds,
                                  boolean suspended,
                                  @Nullable SyncCallback callback);

    /**
     * Xóa cascade 1 {@link Note} cùng toàn bộ {@link Card} con trên Firestore trong {@code WriteBatch}.
     */
    void pushDeleteNoteCascade(@NonNull String noteId, @Nullable SyncCallback callback);

    /**
     * Xóa cascade hàng loạt {@link Note} cùng toàn bộ {@link Card} con trên Firestore trong {@code WriteBatch}.
     */
    void pushDeleteNotesCascade(@NonNull List<String> noteIds, @Nullable SyncCallback callback);
}
