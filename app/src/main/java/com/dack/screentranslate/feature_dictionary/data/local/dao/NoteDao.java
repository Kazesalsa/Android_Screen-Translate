package com.dack.screentranslate.feature_dictionary.data.local.dao;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Upsert;

import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.local.model.NoteWithCards;

import java.util.List;

/**
 * DAO truy cập bảng "notes" trong Room DB cục bộ.
 * Hỗ trợ Smart Search Ranking 0ms offline, lọc đa điều kiện, sắp xếp linh hoạt và đồng bộ 2 chiều.
 */
@Dao
public interface NoteDao {

    /**
     * Quan sát danh sách từ điển cá nhân với Smart Search Ranking + lọc đa tiêu chí + 5 chế độ sắp xếp:
     * NEWEST, OLDEST, ALPHA_ASC, ALPHA_DESC, RECENTLY_UPDATED.
     * Khi exactQuery khác rỗng: xếp hạng khớp chính xác -> tiền tố -> chuỗi con trong normalized_word
     * -> khớp trong meaning -> khớp trong example_sentence / example_meaning.
     */
    @Query("SELECT "
            + "n.id AS id, "
            + "n.deck_id AS deck_id, "
            + "n.word AS word, "
            + "n.normalized_word AS normalized_word, "
            + "n.phonetic AS phonetic, "
            + "n.part_of_speech AS part_of_speech, "
            + "n.meaning AS meaning, "
            + "n.example_sentence AS example_sentence, "
            + "n.example_meaning AS example_meaning, "
            + "n.audio_url AS audio_url, "
            + "n.image_url AS image_url, "
            + "n.created_at AS created_at, "
            + "n.updated_at AS updated_at, "
            + "n.sync_status AS sync_status, "
            + "d.name AS deck_name, "
            + "COUNT(c.id) AS card_count, "
            + "COALESCE(MAX(CASE WHEN c.card_type = 'FRONT_TO_BACK' THEN c.status END), MIN(c.status)) AS primary_status, "
            + "COALESCE(MAX(CASE WHEN c.card_type = 'FRONT_TO_BACK' THEN c.flag_id END), MAX(c.flag_id)) AS primary_flag_id, "
            + "CASE WHEN COUNT(c.id) > 0 AND MIN(c.is_suspended) = 1 THEN 1 ELSE 0 END AS all_suspended "
            + "FROM notes n "
            + "INNER JOIN decks d ON d.id = n.deck_id AND d.sync_status != 2 "
            + "LEFT JOIN cards c ON c.note_id = n.id AND c.sync_status != 2 "
            + "WHERE d.user_id = :userId "
            + "AND n.sync_status != 2 "
            + "AND (:deckId IS NULL OR :deckId = '' OR n.deck_id = :deckId) "
            + "AND (:partOfSpeech IS NULL OR :partOfSpeech = '' OR LOWER(COALESCE(n.part_of_speech, '')) = LOWER(:partOfSpeech)) "
            + "AND (:cardStatus IS NULL OR :cardStatus = '' OR EXISTS ("
            + "    SELECT 1 FROM cards cf WHERE cf.note_id = n.id AND cf.sync_status != 2 AND cf.status = :cardStatus"
            + ")) "
            + "AND (:flagId IS NULL OR :flagId = '' OR EXISTS ("
            + "    SELECT 1 FROM cards cf2 WHERE cf2.note_id = n.id AND cf2.sync_status != 2 AND cf2.flag_id = :flagId"
            + ")) "
            + "AND ("
            + "    :exactQuery IS NULL OR :exactQuery = '' "
            + "    OR n.normalized_word = :exactQuery "
            + "    OR n.normalized_word LIKE :containsQuery ESCAPE '\\' "
            + "    OR n.meaning LIKE :containsQuery ESCAPE '\\' "
            + "    OR COALESCE(n.example_sentence, '') LIKE :containsQuery ESCAPE '\\' "
            + "    OR COALESCE(n.example_meaning, '') LIKE :containsQuery ESCAPE '\\' "
            + ") "
            + "GROUP BY n.id, d.name "
            + "ORDER BY "
            + "CASE "
            + "    WHEN :exactQuery IS NULL OR :exactQuery = '' THEN 0 "
            + "    WHEN n.normalized_word = :exactQuery THEN 0 "
            + "    WHEN n.normalized_word LIKE :prefixQuery ESCAPE '\\' THEN 1 "
            + "    WHEN n.normalized_word LIKE :containsQuery ESCAPE '\\' THEN 2 "
            + "    WHEN n.meaning LIKE :containsQuery ESCAPE '\\' THEN 3 "
            + "    ELSE 4 "
            + "END ASC, "
            + "CASE WHEN :sortMode = 'NEWEST' THEN n.created_at END DESC, "
            + "CASE WHEN :sortMode = 'OLDEST' THEN n.created_at END ASC, "
            + "CASE WHEN :sortMode = 'ALPHA_ASC' THEN n.normalized_word END ASC, "
            + "CASE WHEN :sortMode = 'ALPHA_DESC' THEN n.normalized_word END DESC, "
            + "CASE WHEN :sortMode = 'RECENTLY_UPDATED' THEN n.updated_at END DESC, "
            + "n.created_at DESC")
    LiveData<List<DictionaryItemSummary>> observeDictionaryItems(
            @NonNull String userId,
            @Nullable String deckId,
            @Nullable String partOfSpeech,
            @Nullable String cardStatus,
            @Nullable String flagId,
            @Nullable String exactQuery,
            @Nullable String prefixQuery,
            @Nullable String containsQuery,
            @NonNull String sortMode
    );

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :noteId AND sync_status != 2 LIMIT 1")
    LiveData<NoteWithCards> observeNoteWithCards(@NonNull String noteId);

    @Transaction
    @Nullable
    @Query("SELECT * FROM notes WHERE id = :noteId AND sync_status != 2 LIMIT 1")
    NoteWithCards getNoteWithCardsSync(@NonNull String noteId);

    @Nullable
    @Query("SELECT * FROM notes "
            + "WHERE deck_id = :deckId "
            + "AND normalized_word = :normalizedWord "
            + "AND sync_status != 2 "
            + "ORDER BY created_at ASC "
            + "LIMIT 1")
    NoteEntity findByNormalizedWordAndDeckSync(@NonNull String normalizedWord, @NonNull String deckId);

    @Nullable
    @Query("SELECT n.* FROM notes n "
            + "INNER JOIN decks d ON d.id = n.deck_id "
            + "WHERE d.user_id = :userId "
            + "AND d.sync_status != 2 "
            + "AND n.normalized_word = :normalizedWord "
            + "AND n.sync_status != 2 "
            + "ORDER BY n.created_at ASC "
            + "LIMIT 1")
    NoteEntity findAnyByNormalizedWordForUserSync(@NonNull String userId, @NonNull String normalizedWord);

    @Upsert
    void upsert(@NonNull NoteEntity note);

    @Upsert
    void upsertAll(@NonNull List<NoteEntity> notes);

    @Nullable
    @Query("SELECT * FROM notes WHERE id = :noteId LIMIT 1")
    NoteEntity getByIdSync(@NonNull String noteId);

    @Query("SELECT * FROM notes WHERE id IN (:noteIds)")
    List<NoteEntity> getByIdsSync(@NonNull List<String> noteIds);

    @Query("UPDATE notes SET deck_id = :newDeckId, updated_at = :updatedAt, sync_status = :syncStatus WHERE id = :noteId")
    void updateDeckForNote(@NonNull String noteId, @NonNull String newDeckId, long updatedAt, int syncStatus);

    @Query("UPDATE notes SET deck_id = :newDeckId, updated_at = :updatedAt, sync_status = :syncStatus WHERE id IN (:noteIds)")
    void updateDeckForNotes(@NonNull List<String> noteIds, @NonNull String newDeckId, long updatedAt, int syncStatus);

    @Query("UPDATE notes SET sync_status = 2, updated_at = :updatedAt WHERE id = :noteId")
    void markPendingDelete(@NonNull String noteId, long updatedAt);

    @Query("UPDATE notes SET sync_status = 2, updated_at = :updatedAt WHERE id IN (:noteIds)")
    void markPendingDeleteBatch(@NonNull List<String> noteIds, long updatedAt);

    @Query("DELETE FROM notes WHERE id = :noteId")
    void deleteHardById(@NonNull String noteId);

    @Query("DELETE FROM notes WHERE id IN (:noteIds)")
    void deleteHardByIds(@NonNull List<String> noteIds);

    @Query("SELECT n.* FROM notes n "
            + "INNER JOIN decks d ON d.id = n.deck_id "
            + "WHERE d.user_id = :userId AND n.sync_status != 0 "
            + "ORDER BY n.updated_at ASC")
    List<NoteEntity> getPendingSyncNotes(@NonNull String userId);

    @Query("SELECT n.id FROM notes n "
            + "INNER JOIN decks d ON d.id = n.deck_id "
            + "WHERE d.user_id = :userId AND n.sync_status != 0")
    List<String> getPendingSyncNoteIds(@NonNull String userId);

    @Query("UPDATE notes SET sync_status = 0 WHERE id = :noteId")
    void markSynced(@NonNull String noteId);

    @Query("UPDATE notes SET sync_status = 0 WHERE id IN (:noteIds)")
    void markSyncedBatch(@NonNull List<String> noteIds);

    @Query("DELETE FROM notes WHERE deck_id IN (:deckIds) AND sync_status = 0 AND id NOT IN (:remoteNoteIds)")
    void deleteSyncedNotesNotInForDecks(@NonNull List<String> deckIds, @NonNull List<String> remoteNoteIds);

    @Query("DELETE FROM notes WHERE deck_id IN (:deckIds) AND sync_status = 0")
    void deleteAllSyncedNotesForDecks(@NonNull List<String> deckIds);
}
