package com.dack.screentranslate.feature_dictionary.data.local.dao;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Upsert;

import com.dack.screentranslate.feature_dictionary.data.local.entity.DictionaryCacheEntity;

import java.util.List;

/**
 * DAO truy cập bảng "dictionary_cache" (Device-Local Only).
 * Lưu cache tra từ online theo TTL và cung cấp danh sách từ tra cứu gần đây (Recent Lookups).
 */
@Dao
public interface DictionaryCacheDao {

    @Nullable
    @Query("SELECT * FROM dictionary_cache WHERE cache_key = :cacheKey LIMIT 1")
    DictionaryCacheEntity getByKeySync(@NonNull String cacheKey);

    @Upsert
    void upsert(@NonNull DictionaryCacheEntity entry);

    @Query("UPDATE dictionary_cache SET last_accessed_at = :accessedAt WHERE cache_key = :cacheKey")
    void touchLastAccessed(@NonNull String cacheKey, long accessedAt);

    @Query("SELECT * FROM dictionary_cache ORDER BY last_accessed_at DESC LIMIT :limit")
    LiveData<List<DictionaryCacheEntity>> observeRecentLookups(int limit);

    @Query("DELETE FROM dictionary_cache WHERE cache_key = :cacheKey")
    void deleteByKey(@NonNull String cacheKey);

    @Query("DELETE FROM dictionary_cache")
    void deleteAll();

    @Query("DELETE FROM dictionary_cache WHERE cached_at < :cutoffMillis")
    void deleteExpired(long cutoffMillis);
}
