package com.dack.screentranslate.feature_dictionary.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Thực thể Room lưu trữ lịch sử dịch màn hình cục bộ (Device-Local Only).
 * Không đồng bộ lên Firestore để tránh vượt quota khi quét Auto-Translate liên tục.
 */
@Entity(
        tableName = "translation_history",
        indices = {
                @Index(value = {"user_id"}),
                @Index(value = {"created_at"}),
                @Index(value = {"is_pinned"})
        }
)
public class TranslationHistoryEntity {

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    private long id;

    @NonNull
    @ColumnInfo(name = "user_id")
    private String userId = "";

    @NonNull
    @ColumnInfo(name = "source_text")
    private String sourceText = "";

    @NonNull
    @ColumnInfo(name = "translated_text")
    private String translatedText = "";

    @NonNull
    @ColumnInfo(name = "source_lang")
    private String sourceLang = "";

    @NonNull
    @ColumnInfo(name = "target_lang")
    private String targetLang = "";

    @ColumnInfo(name = "is_pinned")
    private boolean isPinned = false;

    @ColumnInfo(name = "created_at")
    private long createdAt;

    public TranslationHistoryEntity() {
    }

    @Ignore
    public TranslationHistoryEntity(@NonNull String userId,
                                    @NonNull String sourceText,
                                    @NonNull String translatedText,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang,
                                    boolean isPinned,
                                    long createdAt) {
        this.userId = userId;
        this.sourceText = sourceText;
        this.translatedText = translatedText;
        this.sourceLang = sourceLang;
        this.targetLang = targetLang;
        this.isPinned = isPinned;
        this.createdAt = createdAt;
    }

    @Ignore
    public TranslationHistoryEntity(long id,
                                    @NonNull String userId,
                                    @NonNull String sourceText,
                                    @NonNull String translatedText,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang,
                                    boolean isPinned,
                                    long createdAt) {
        this.id = id;
        this.userId = userId;
        this.sourceText = sourceText;
        this.translatedText = translatedText;
        this.sourceLang = sourceLang;
        this.targetLang = targetLang;
        this.isPinned = isPinned;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    @NonNull
    public String getUserId() {
        return userId;
    }

    public void setUserId(@NonNull String userId) {
        this.userId = userId;
    }

    @NonNull
    public String getSourceText() {
        return sourceText;
    }

    public void setSourceText(@NonNull String sourceText) {
        this.sourceText = sourceText;
    }

    @NonNull
    public String getTranslatedText() {
        return translatedText;
    }

    public void setTranslatedText(@NonNull String translatedText) {
        this.translatedText = translatedText;
    }

    @NonNull
    public String getSourceLang() {
        return sourceLang;
    }

    public void setSourceLang(@NonNull String sourceLang) {
        this.sourceLang = sourceLang;
    }

    @NonNull
    public String getTargetLang() {
        return targetLang;
    }

    public void setTargetLang(@NonNull String targetLang) {
        this.targetLang = targetLang;
    }

    public boolean isPinned() {
        return isPinned;
    }

    public void setPinned(boolean pinned) {
        isPinned = pinned;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
