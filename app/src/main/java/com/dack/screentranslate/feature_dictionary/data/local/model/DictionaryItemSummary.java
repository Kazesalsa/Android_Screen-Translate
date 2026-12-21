package com.dack.screentranslate.feature_dictionary.data.local.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Ignore;

import com.dack.screentranslate.common.model.enums.CardStatus;

/**
 * Projection phẳng nhẹ dùng cho danh sách từ điển cá nhân (Tab Từ điển).
 * Gộp thông tin Note với tên Deck và trạng thái tổng hợp của các Card con.
 */
public class DictionaryItemSummary {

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
    private int syncStatus;

    @NonNull
    @ColumnInfo(name = "deck_name")
    private String deckName = "";

    @ColumnInfo(name = "card_count")
    private int cardCount;

    @Nullable
    @ColumnInfo(name = "primary_status")
    private String primaryStatus;

    @Nullable
    @ColumnInfo(name = "primary_flag_id")
    private String primaryFlagId;

    @ColumnInfo(name = "all_suspended")
    private boolean allSuspended;

    public DictionaryItemSummary() {
    }

    @Ignore
    public DictionaryItemSummary(@NonNull String id,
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
                                 int syncStatus,
                                 @NonNull String deckName,
                                 int cardCount,
                                 @Nullable String primaryStatus,
                                 @Nullable String primaryFlagId,
                                 boolean allSuspended) {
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
        this.deckName = deckName;
        this.cardCount = cardCount;
        this.primaryStatus = primaryStatus;
        this.primaryFlagId = primaryFlagId;
        this.allSuspended = allSuspended;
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

    @NonNull
    public String getDeckName() {
        return deckName;
    }

    public void setDeckName(@NonNull String deckName) {
        this.deckName = deckName;
    }

    public int getCardCount() {
        return cardCount;
    }

    public void setCardCount(int cardCount) {
        this.cardCount = cardCount;
    }

    @Nullable
    public String getPrimaryStatus() {
        return primaryStatus;
    }

    public void setPrimaryStatus(@Nullable String primaryStatus) {
        this.primaryStatus = primaryStatus;
    }

    @Nullable
    public String getPrimaryFlagId() {
        return primaryFlagId;
    }

    public void setPrimaryFlagId(@Nullable String primaryFlagId) {
        this.primaryFlagId = primaryFlagId;
    }

    public boolean isAllSuspended() {
        return allSuspended;
    }

    public void setAllSuspended(boolean allSuspended) {
        this.allSuspended = allSuspended;
    }

    /**
     * Chuyển đổi an toàn primaryStatus sang enum CardStatus (trả về null nếu chưa có thẻ hoặc giá trị không hợp lệ).
     */
    @Nullable
    public CardStatus resolvePrimaryStatus() {
        return CardStatus.fromValue(primaryStatus);
    }
}
