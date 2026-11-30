package com.dack.screentranslate.common.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.config.FirestoreMapper;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.PropertyName;

import java.util.HashMap;
import java.util.Map;

/**
 * Model dữ liệu từ vựng gốc ánh xạ với Collection "notes" trên Cloud Firestore.
 */
public class Note {

    public static final String FIELD_DECK_ID = "deck_id";
    public static final String FIELD_WORD = "word";
    public static final String FIELD_PHONETIC = "phonetic";
    public static final String FIELD_PART_OF_SPEECH = "part_of_speech";
    public static final String FIELD_MEANING = "meaning";
    public static final String FIELD_EXAMPLE_SENTENCE = "example_sentence";
    public static final String FIELD_EXAMPLE_MEANING = "example_meaning";
    public static final String FIELD_AUDIO_URL = "audio_url";
    public static final String FIELD_IMAGE_URL = "image_url";
    public static final String FIELD_CREATED_AT = "created_at";
    public static final String FIELD_UPDATED_AT = "updated_at";

    @DocumentId
    private String id;

    private String deckId;
    private String word;

    @Nullable
    private String phonetic;

    @Nullable
    private String partOfSpeech;

    private String meaning;

    @Nullable
    private String exampleSentence;

    @Nullable
    private String exampleMeaning;

    @Nullable
    private String audioUrl;

    @Nullable
    private String imageUrl;

    @Nullable
    private Timestamp createdAt;

    @Nullable
    private Timestamp updatedAt;

    /**
     * Constructor rỗng mặc định bắt buộc cho Cloud Firestore deserialization.
     */
    public Note() {
    }

    public Note(@Nullable String id,
                @NonNull String deckId,
                @NonNull String word,
                @Nullable String phonetic,
                @Nullable String partOfSpeech,
                @NonNull String meaning,
                @Nullable String exampleSentence,
                @Nullable String exampleMeaning,
                @Nullable String audioUrl,
                @Nullable String imageUrl,
                @Nullable Timestamp createdAt,
                @Nullable Timestamp updatedAt) {
        this.id = id;
        this.deckId = deckId;
        this.word = word;
        this.phonetic = phonetic;
        this.partOfSpeech = partOfSpeech;
        this.meaning = meaning;
        this.exampleSentence = exampleSentence;
        this.exampleMeaning = exampleMeaning;
        this.audioUrl = audioUrl;
        this.imageUrl = imageUrl;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @DocumentId
    @Nullable
    public String getId() {
        return id;
    }

    @DocumentId
    public void setId(@Nullable String id) {
        this.id = id;
    }

    @PropertyName(FIELD_DECK_ID)
    public String getDeckId() {
        return deckId;
    }

    @PropertyName(FIELD_DECK_ID)
    public void setDeckId(String deckId) {
        this.deckId = deckId;
    }

    @PropertyName(FIELD_WORD)
    public String getWord() {
        return word;
    }

    @PropertyName(FIELD_WORD)
    public void setWord(String word) {
        this.word = word;
    }

    @PropertyName(FIELD_PHONETIC)
    @Nullable
    public String getPhonetic() {
        return phonetic;
    }

    @PropertyName(FIELD_PHONETIC)
    public void setPhonetic(@Nullable String phonetic) {
        this.phonetic = phonetic;
    }

    @PropertyName(FIELD_PART_OF_SPEECH)
    @Nullable
    public String getPartOfSpeech() {
        return partOfSpeech;
    }

    @PropertyName(FIELD_PART_OF_SPEECH)
    public void setPartOfSpeech(@Nullable String partOfSpeech) {
        this.partOfSpeech = partOfSpeech;
    }

    @PropertyName(FIELD_MEANING)
    public String getMeaning() {
        return meaning;
    }

    @PropertyName(FIELD_MEANING)
    public void setMeaning(String meaning) {
        this.meaning = meaning;
    }

    @PropertyName(FIELD_EXAMPLE_SENTENCE)
    @Nullable
    public String getExampleSentence() {
        return exampleSentence;
    }

    @PropertyName(FIELD_EXAMPLE_SENTENCE)
    public void setExampleSentence(@Nullable String exampleSentence) {
        this.exampleSentence = exampleSentence;
    }

    @PropertyName(FIELD_EXAMPLE_MEANING)
    @Nullable
    public String getExampleMeaning() {
        return exampleMeaning;
    }

    @PropertyName(FIELD_EXAMPLE_MEANING)
    public void setExampleMeaning(@Nullable String exampleMeaning) {
        this.exampleMeaning = exampleMeaning;
    }

    @PropertyName(FIELD_AUDIO_URL)
    @Nullable
    public String getAudioUrl() {
        return audioUrl;
    }

    @PropertyName(FIELD_AUDIO_URL)
    public void setAudioUrl(@Nullable String audioUrl) {
        this.audioUrl = audioUrl;
    }

    @PropertyName(FIELD_IMAGE_URL)
    @Nullable
    public String getImageUrl() {
        return imageUrl;
    }

    @PropertyName(FIELD_IMAGE_URL)
    public void setImageUrl(@Nullable String imageUrl) {
        this.imageUrl = imageUrl;
    }

    @PropertyName(FIELD_CREATED_AT)
    @Nullable
    public Timestamp getCreatedAt() {
        return createdAt;
    }

    @PropertyName(FIELD_CREATED_AT)
    public void setCreatedAt(@Nullable Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    @PropertyName(FIELD_UPDATED_AT)
    @Nullable
    public Timestamp getUpdatedAt() {
        return updatedAt;
    }

    @PropertyName(FIELD_UPDATED_AT)
    public void setUpdatedAt(@Nullable Timestamp updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * Chuyển đổi Object sang Map để ghi lên Firestore (không bao gồm Document ID).
     */
    @NonNull
    public Map<String, Object> toMap() {
        Timestamp now = Timestamp.now();
        Map<String, Object> map = new HashMap<>();
        map.put(FIELD_DECK_ID, deckId != null ? deckId : "");
        map.put(FIELD_WORD, word != null ? word : "");
        map.put(FIELD_PHONETIC, phonetic);
        map.put(FIELD_PART_OF_SPEECH, partOfSpeech);
        map.put(FIELD_MEANING, meaning != null ? meaning : "");
        map.put(FIELD_EXAMPLE_SENTENCE, exampleSentence);
        map.put(FIELD_EXAMPLE_MEANING, exampleMeaning);
        map.put(FIELD_AUDIO_URL, audioUrl);
        map.put(FIELD_IMAGE_URL, imageUrl);
        map.put(FIELD_CREATED_AT, createdAt != null ? createdAt : now);
        map.put(FIELD_UPDATED_AT, updatedAt != null ? updatedAt : now);
        return map;
    }

    /**
     * Ánh xạ an toàn từ DocumentSnapshot sang Note.
     */
    @Nullable
    public static Note fromDocument(@Nullable DocumentSnapshot document) {
        if (document == null || !document.exists()) {
            return null;
        }
        return fromMap(document.getId(), document.getData());
    }

    /**
     * Ánh xạ an toàn từ Map dữ liệu Firestore sang Note.
     */
    @NonNull
    public static Note fromMap(@Nullable String id, @Nullable Map<String, Object> map) {
        Note note = new Note();
        note.setId(id);
        if (map == null) {
            return note;
        }
        note.setDeckId(FirestoreMapper.getStringOrDefault(map, FIELD_DECK_ID, ""));
        note.setWord(FirestoreMapper.getStringOrDefault(map, FIELD_WORD, ""));
        note.setPhonetic(FirestoreMapper.getString(map, FIELD_PHONETIC));
        note.setPartOfSpeech(FirestoreMapper.getString(map, FIELD_PART_OF_SPEECH));
        note.setMeaning(FirestoreMapper.getStringOrDefault(map, FIELD_MEANING, ""));
        note.setExampleSentence(FirestoreMapper.getString(map, FIELD_EXAMPLE_SENTENCE));
        note.setExampleMeaning(FirestoreMapper.getString(map, FIELD_EXAMPLE_MEANING));
        note.setAudioUrl(FirestoreMapper.getString(map, FIELD_AUDIO_URL));
        note.setImageUrl(FirestoreMapper.getString(map, FIELD_IMAGE_URL));
        note.setCreatedAt(FirestoreMapper.getTimestamp(map, FIELD_CREATED_AT));
        note.setUpdatedAt(FirestoreMapper.getTimestamp(map, FIELD_UPDATED_AT));
        return note;
    }
}
