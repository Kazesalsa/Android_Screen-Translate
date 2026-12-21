package com.dack.screentranslate.feature_dictionary.data.local.dao;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Upsert;

import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;

import java.util.List;

/**
 * DAO truy cập bảng "cards" trong Room DB cục bộ.
 * Mọi lệnh cập nhật từ phân hệ Từ điển (đổi Deck, gắn Flag, tạm ẩn) chỉ sửa đúng cột mục tiêu
 * và bảo toàn tuyệt đối các cột SRS (status, difficulty, interval, last_reviewed_at, due_date).
 */
@Dao
public interface CardDao {

    @Upsert
    void upsert(@NonNull CardEntity card);

    @Upsert
    void upsertAll(@NonNull List<CardEntity> cards);

    @Nullable
    @Query("SELECT * FROM cards WHERE id = :cardId LIMIT 1")
    CardEntity getByIdSync(@NonNull String cardId);

    @Query("SELECT * FROM cards WHERE note_id = :noteId AND sync_status != 2 ORDER BY card_type ASC")
    List<CardEntity> getCardsByNoteIdSync(@NonNull String noteId);

    @Query("SELECT * FROM cards WHERE note_id = :noteId ORDER BY card_type ASC")
    List<CardEntity> getAllCardsByNoteIdSync(@NonNull String noteId);

    @Query("SELECT * FROM cards WHERE note_id IN (:noteIds) AND sync_status != 2 ORDER BY note_id ASC, card_type ASC")
    List<CardEntity> getCardsByNoteIdsSync(@NonNull List<String> noteIds);

    @Nullable
    @Query("SELECT * FROM cards WHERE note_id = :noteId AND card_type = :cardType AND sync_status != 2 LIMIT 1")
    CardEntity findByNoteIdAndCardTypeSync(@NonNull String noteId, @NonNull String cardType);

    @Query("UPDATE cards SET deck_id = :newDeckId, "
            + "sync_status = CASE WHEN sync_status = 3 THEN 3 ELSE :syncStatus END "
            + "WHERE note_id = :noteId AND sync_status != 2")
    void updateDeckIdByNoteId(@NonNull String noteId, @NonNull String newDeckId, int syncStatus);

    @Query("UPDATE cards SET deck_id = :newDeckId, "
            + "sync_status = CASE WHEN sync_status = 3 THEN 3 ELSE :syncStatus END "
            + "WHERE note_id IN (:noteIds) AND sync_status != 2")
    void updateDeckIdByNoteIds(@NonNull List<String> noteIds, @NonNull String newDeckId, int syncStatus);

    @Query("UPDATE cards SET flag_id = :flagId, "
            + "sync_status = CASE WHEN sync_status = 3 THEN 3 ELSE :syncStatus END "
            + "WHERE note_id = :noteId AND sync_status != 2")
    void updateFlagByNoteId(@NonNull String noteId, @Nullable String flagId, int syncStatus);

    @Query("UPDATE cards SET is_suspended = :isSuspended, "
            + "sync_status = CASE WHEN sync_status = 3 THEN 3 ELSE :syncStatus END "
            + "WHERE note_id = :noteId AND sync_status != 2")
    void updateSuspendedByNoteId(@NonNull String noteId, boolean isSuspended, int syncStatus);

    @Query("UPDATE cards SET sync_status = 2 WHERE id = :cardId")
    void markPendingDeleteById(@NonNull String cardId);

    @Query("UPDATE cards SET sync_status = 2 WHERE note_id = :noteId")
    void markPendingDeleteByNoteId(@NonNull String noteId);

    @Query("UPDATE cards SET sync_status = 2 WHERE note_id IN (:noteIds)")
    void markPendingDeleteByNoteIds(@NonNull List<String> noteIds);

    @Query("DELETE FROM cards WHERE id = :cardId")
    void deleteById(@NonNull String cardId);

    @Query("DELETE FROM cards WHERE id IN (:cardIds)")
    void deleteByIds(@NonNull List<String> cardIds);

    @Query("DELETE FROM cards WHERE note_id = :noteId")
    void deleteByNoteId(@NonNull String noteId);

    @Query("SELECT c.* FROM cards c "
            + "INNER JOIN decks d ON d.id = c.deck_id "
            + "WHERE d.user_id = :userId AND c.sync_status != 0")
    List<CardEntity> getPendingSyncCards(@NonNull String userId);

    @Query("SELECT c.id FROM cards c "
            + "INNER JOIN decks d ON d.id = c.deck_id "
            + "WHERE d.user_id = :userId AND c.sync_status != 0")
    List<String> getPendingSyncCardIds(@NonNull String userId);

    @Query("UPDATE cards SET sync_status = 0 WHERE id = :cardId")
    void markSynced(@NonNull String cardId);

    @Query("UPDATE cards SET sync_status = 0 WHERE id IN (:cardIds)")
    void markSyncedBatch(@NonNull List<String> cardIds);

    @Query("DELETE FROM cards WHERE deck_id IN (:deckIds) AND sync_status = 0 AND id NOT IN (:remoteCardIds)")
    void deleteSyncedCardsNotInForDecks(@NonNull List<String> deckIds, @NonNull List<String> remoteCardIds);

    @Query("DELETE FROM cards WHERE deck_id IN (:deckIds) AND sync_status = 0")
    void deleteAllSyncedCardsForDecks(@NonNull List<String> deckIds);
}
