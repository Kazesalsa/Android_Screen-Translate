package com.dack.screentranslate.feature_dictionary.data.local.dao;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;

import java.util.List;

/**
 * DAO truy cập bảng "translation_history" (Device-Local Only).
 * Hỗ trợ tìm kiếm, lọc mục đã ghim, lấy bản ghi gần nhất chống lưu trùng và tự dọn bản ghi cũ chưa ghim.
 */
@Dao
public interface TranslationHistoryDao {

    @Query("SELECT * FROM translation_history "
            + "WHERE user_id = :userId "
            + "AND (:pinnedOnly = 0 OR is_pinned = 1) "
            + "AND ("
            + "    :query IS NULL OR :query = '' "
            + "    OR source_text LIKE '%' || :query || '%' ESCAPE '\\' "
            + "    OR translated_text LIKE '%' || :query || '%' ESCAPE '\\'"
            + ") "
            + "ORDER BY is_pinned DESC, created_at DESC")
    LiveData<List<TranslationHistoryEntity>> observeHistory(
            @NonNull String userId,
            @Nullable String query,
            boolean pinnedOnly
    );

    @Query("SELECT * FROM translation_history "
            + "WHERE user_id = :userId "
            + "ORDER BY created_at DESC, id DESC "
            + "LIMIT :limit")
    LiveData<List<TranslationHistoryEntity>> observeRecentHistory(
            @NonNull String userId,
            int limit
    );

    @Nullable
    @Query("SELECT * FROM translation_history "
            + "WHERE user_id = :userId "
            + "ORDER BY created_at DESC, id DESC "
            + "LIMIT 1")
    TranslationHistoryEntity getLatestEntrySync(@NonNull String userId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(@NonNull TranslationHistoryEntity entry);

    @Query("UPDATE translation_history SET is_pinned = :pinned WHERE id = :id")
    void setPinned(long id, boolean pinned);

    @Query("DELETE FROM translation_history WHERE id = :id")
    void deleteById(long id);

    @Query("DELETE FROM translation_history WHERE user_id = :userId AND is_pinned = 0")
    void deleteUnpinned(@NonNull String userId);

    @Query("DELETE FROM translation_history WHERE user_id = :userId")
    void deleteAll(@NonNull String userId);

    @Query("DELETE FROM translation_history "
            + "WHERE user_id = :userId "
            + "AND is_pinned = 0 "
            + "AND id NOT IN ("
            + "    SELECT id FROM translation_history "
            + "    WHERE user_id = :userId AND is_pinned = 0 "
            + "    ORDER BY created_at DESC, id DESC "
            + "    LIMIT :keepLimit"
            + ")")
    void trimOldUnpinned(@NonNull String userId, int keepLimit);
}
