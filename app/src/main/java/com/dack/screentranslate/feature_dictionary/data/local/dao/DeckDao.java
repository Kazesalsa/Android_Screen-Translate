package com.dack.screentranslate.feature_dictionary.data.local.dao;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Upsert;

import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;

import java.util.List;

/**
 * DAO truy cập bảng "decks" trong Room DB cục bộ.
 * Sử dụng @Upsert thay vì @Insert(REPLACE) để tránh kích hoạt ON DELETE CASCADE làm mất bảng notes/cards con.
 */
@Dao
public interface DeckDao {

    @Query("SELECT d.*, COUNT(n.id) AS note_count "
            + "FROM decks d "
            + "LEFT JOIN notes n ON n.deck_id = d.id AND n.sync_status != 2 "
            + "WHERE d.user_id = :userId AND d.sync_status != 2 "
            + "GROUP BY d.id "
            + "ORDER BY d.created_at ASC")
    LiveData<List<DeckWithNoteCount>> observeDecksWithNoteCount(@NonNull String userId);

    @Query("SELECT * FROM decks WHERE user_id = :userId AND sync_status != 2 ORDER BY created_at ASC")
    List<DeckEntity> getDecksByUserSync(@NonNull String userId);

    @Nullable
    @Query("SELECT * FROM decks WHERE id = :deckId LIMIT 1")
    DeckEntity getByIdSync(@NonNull String deckId);

    @Nullable
    @Query("SELECT * FROM decks "
            + "WHERE user_id = :userId "
            + "AND LOWER(TRIM(name)) = LOWER(TRIM(:name)) "
            + "AND sync_status != 2 "
            + "ORDER BY created_at ASC "
            + "LIMIT 1")
    DeckEntity findByNameSync(@NonNull String userId, @NonNull String name);

    @Upsert
    void upsert(@NonNull DeckEntity deck);

    @Upsert
    void upsertAll(@NonNull List<DeckEntity> decks);

    @Query("SELECT * FROM decks WHERE user_id = :userId AND sync_status != 0 ORDER BY updated_at ASC")
    List<DeckEntity> getPendingSyncDecks(@NonNull String userId);

    @Query("SELECT id FROM decks WHERE user_id = :userId AND sync_status != 0")
    List<String> getPendingSyncDeckIds(@NonNull String userId);

    @Query("UPDATE decks SET sync_status = 0 WHERE id = :deckId")
    void markSynced(@NonNull String deckId);

    @Query("UPDATE decks SET sync_status = 0 WHERE id IN (:deckIds)")
    void markSyncedBatch(@NonNull List<String> deckIds);

    @Query("UPDATE decks SET sync_status = 2, updated_at = :updatedAt WHERE id = :deckId")
    void markPendingDelete(@NonNull String deckId, long updatedAt);

    @Query("DELETE FROM decks WHERE user_id = :userId AND sync_status = 0 AND id NOT IN (:remoteIds)")
    void deleteSyncedDecksNotIn(@NonNull String userId, @NonNull List<String> remoteIds);

    @Query("DELETE FROM decks WHERE user_id = :userId AND sync_status = 0")
    void deleteAllSyncedDecksForUser(@NonNull String userId);

    @Query("DELETE FROM decks WHERE id = :deckId")
    void deleteHardById(@NonNull String deckId);
}
