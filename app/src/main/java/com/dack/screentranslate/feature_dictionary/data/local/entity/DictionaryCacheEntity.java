package com.dack.screentranslate.feature_dictionary.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.Locale;

/**
 * Thực thể Room lưu cache kết quả tra từ điển online (Device-Local Only).
 * Hỗ trợ TTL theo cached_at và danh sách "Từ tra gần đây" theo last_accessed_at.
 */
@Entity(
        tableName = "dictionary_cache",
        indices = {
                @Index(value = {"cached_at"}),
                @Index(value = {"last_accessed_at"})
        }
)
public class DictionaryCacheEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "cache_key")
    private String cacheKey = "";

    @NonNull
    @ColumnInfo(name = "normalized_word")
    private String normalizedWord = "";

    @NonNull
    @ColumnInfo(name = "lang_code")
    private String langCode = "";

    @NonNull
    @ColumnInfo(name = "word")
    private String word = "";

    @Nullable
    @ColumnInfo(name = "phonetic")
    private String phonetic;

    @Nullable
    @ColumnInfo(name = "part_of_speech")
    private String partOfSpeech;

    @NonNull
    @ColumnInfo(name = "definitions_json")
    private String definitionsJson = "";

    @Nullable
    @ColumnInfo(name = "audio_url")
    private String audioUrl;

    @ColumnInfo(name = "cached_at")
    private long cachedAt;

    @ColumnInfo(name = "last_accessed_at")
    private long lastAccessedAt;

    public DictionaryCacheEntity() {
    }

    @Ignore
    public DictionaryCacheEntity(@NonNull String cacheKey,
                                 @NonNull String normalizedWord,
                                 @NonNull String langCode,
                                 @NonNull String word,
                                 @Nullable String phonetic,
                                 @Nullable String partOfSpeech,
                                 @NonNull String definitionsJson,
                                 @Nullable String audioUrl,
                                 long cachedAt,
                                 long lastAccessedAt) {
        this.cacheKey = cacheKey;
        this.normalizedWord = normalizedWord;
        this.langCode = langCode;
        this.word = word;
        this.phonetic = phonetic;
        this.partOfSpeech = partOfSpeech;
        this.definitionsJson = definitionsJson;
        this.audioUrl = audioUrl;
        this.cachedAt = cachedAt;
        this.lastAccessedAt = lastAccessedAt;
    }

    /**
     * Tạo khóa cache chuẩn theo định dạng "langCode:normalizedWord".
     */
    @NonNull
    public static String buildCacheKey(@NonNull String langCode, @NonNull String normalizedWord) {
        return langCode.trim().toLowerCase(Locale.ROOT) + ":" + normalizedWord;
    }

    @NonNull
    public String getCacheKey() {
        return cacheKey;
    }

    public void setCacheKey(@NonNull String cacheKey) {
        this.cacheKey = cacheKey;
    }

    @NonNull
    public String getNormalizedWord() {
        return normalizedWord;
    }

    public void setNormalizedWord(@NonNull String normalizedWord) {
        this.normalizedWord = normalizedWord;
    }

    @NonNull
    public String getLangCode() {
        return langCode;
    }

    public void setLangCode(@NonNull String langCode) {
        this.langCode = langCode;
    }

    @NonNull
    public String getWord() {
        return word;
    }

    public void setWord(@NonNull String word) {
        this.word = word;
    }

    @Nullable
    public String getPhonetic() {
        return phonetic;
    }

    public void setPhonetic(@Nullable String phonetic) {
        this.phonetic = phonetic;
    }

    @Nullable
    public String getPartOfSpeech() {
        return partOfSpeech;
    }

    public void setPartOfSpeech(@Nullable String partOfSpeech) {
        this.partOfSpeech = partOfSpeech;
    }

    @NonNull
    public String getDefinitionsJson() {
        return definitionsJson;
    }

    public void setDefinitionsJson(@NonNull String definitionsJson) {
        this.definitionsJson = definitionsJson;
    }

    @Nullable
    public String getAudioUrl() {
        return audioUrl;
    }

    public void setAudioUrl(@Nullable String audioUrl) {
        this.audioUrl = audioUrl;
    }

    public long getCachedAt() {
        return cachedAt;
    }

    public void setCachedAt(long cachedAt) {
        this.cachedAt = cachedAt;
    }

    public long getLastAccessedAt() {
        return lastAccessedAt;
    }

    public void setLastAccessedAt(long lastAccessedAt) {
        this.lastAccessedAt = lastAccessedAt;
    }
}
