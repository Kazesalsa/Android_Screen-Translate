package com.dack.screentranslate.feature_dictionary.data.local.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Thực thể Room lưu trữ dữ liệu từ vựng gốc (ánh xạ bảng "notes").
 * Ràng buộc khóa ngoại tới bảng "decks" (CASCADE khi xóa bộ thẻ) và đánh chỉ mục
 * trên normalized_word để hỗ trợ chống trùng & Smart Search Ranking 0ms offline.
 */
@Entity(
        tableName = "notes",
        foreignKeys = {
                @ForeignKey(
                        entity = DeckEntity.class,
                        parentColumns = "id",
                        childColumns = "deck_id",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {
                @Index(value = {"deck_id"}),
                @Index(value = {"normalized_word"}),
                @Index(value = {"deck_id", "normalized_word"})
        }
)
public class NoteEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    private String id = "";

    @NonNull
    @ColumnInfo(name = "deck_id")
    private String deckId = "";

    @NonNull
    @ColumnInfo(name = "word")
    private String word = "";

    @NonNull
    @ColumnInfo(name = "normalized_word")
    private String normalizedWord = "";

    @Nullable
    @ColumnInfo(name = "phonetic")
    private String phonetic;

    @Nullable
    @ColumnInfo(name = "part_of_speech")
    private String partOfSpeech;

    @NonNull
    @ColumnInfo(name = "meaning")
    private String meaning = "";

    @Nullable
    @ColumnInfo(name = "example_sentence")
    private String exampleSentence;

    @Nullable
    @ColumnInfo(name = "example_meaning")
    private String exampleMeaning;

    @Nullable
    @ColumnInfo(name = "audio_url")
    private String audioUrl;

    @Nullable
    @ColumnInfo(name = "image_url")
    private String imageUrl;

    @ColumnInfo(name = "created_at")
    private long createdAt;

    @ColumnInfo(name = "updated_at")
    private long updatedAt;

    @ColumnInfo(name = "sync_status")
    private int syncStatus = SyncStatus.SYNCED;

    public NoteEntity() {
    }

    @Ignore
    public NoteEntity(@NonNull String id,
                      @NonNull String deckId,
                      @NonNull String word,
                      @NonNull String normalizedWord,
                      @Nullable String phonetic,
                      @Nullable String partOfSpeech,
                      @NonNull String meaning,
                      @Nullable String exampleSentence,
                      @Nullable String exampleMeaning,
                      @Nullable String audioUrl,
                      @Nullable String imageUrl,
                      long createdAt,
                      long updatedAt,
                      int syncStatus) {
        this.id = id;
        this.deckId = deckId;
        this.word = word;
        this.normalizedWord = normalizedWord;
        this.phonetic = phonetic;
        this.partOfSpeech = partOfSpeech;
        this.meaning = meaning;
        this.exampleSentence = exampleSentence;
        this.exampleMeaning = exampleMeaning;
        this.audioUrl = audioUrl;
        this.imageUrl = imageUrl;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.syncStatus = syncStatus;
    }

    @NonNull
    public String getId() {
        return id;
    }

    public void setId(@NonNull String id) {
        this.id = id;
    }

    @NonNull
    public String getDeckId() {
        return deckId;
    }

    public void setDeckId(@NonNull String deckId) {
        this.deckId = deckId;
    }

    @NonNull
    public String getWord() {
        return word;
    }

    public void setWord(@NonNull String word) {
        this.word = word;
    }

    @NonNull
    public String getNormalizedWord() {
        return normalizedWord;
    }

    public void setNormalizedWord(@NonNull String normalizedWord) {
        this.normalizedWord = normalizedWord;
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
    public String getMeaning() {
        return meaning;
    }

    public void setMeaning(@NonNull String meaning) {
        this.meaning = meaning;
    }

    @Nullable
    public String getExampleSentence() {
        return exampleSentence;
    }

    public void setExampleSentence(@Nullable String exampleSentence) {
        this.exampleSentence = exampleSentence;
    }

    @Nullable
    public String getExampleMeaning() {
        return exampleMeaning;
    }

    public void setExampleMeaning(@Nullable String exampleMeaning) {
        this.exampleMeaning = exampleMeaning;
    }

    @Nullable
    public String getAudioUrl() {
        return audioUrl;
    }

    public void setAudioUrl(@Nullable String audioUrl) {
        this.audioUrl = audioUrl;
    }

    @Nullable
    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(@Nullable String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public int getSyncStatus() {
        return syncStatus;
    }

    public void setSyncStatus(int syncStatus) {
        this.syncStatus = syncStatus;
    }
}
