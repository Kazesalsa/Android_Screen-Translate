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
 * Model bộ thẻ / thư mục ánh xạ với Collection "decks" trên Cloud Firestore.
 * Hỗ trợ cấu trúc cây thông qua parentDeckId (null nếu là bộ thẻ gốc).
 */
public class Deck {

    public static final String FIELD_USER_ID = "user_id";
    public static final String FIELD_PARENT_DECK_ID = "parent_deck_id";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_DESCRIPTION = "description";
    public static final String FIELD_CREATED_AT = "created_at";

    @DocumentId
    private String id;

    private String userId;

    @Nullable
    private String parentDeckId;

    private String name;

    @Nullable
    private String description;

    @Nullable
    private Timestamp createdAt;

    /**
     * Constructor rỗng mặc định bắt buộc cho Cloud Firestore deserialization.
     */
    public Deck() {
    }

    public Deck(@Nullable String id,
                @NonNull String userId,
                @Nullable String parentDeckId,
                @NonNull String name,
                @Nullable String description,
                @Nullable Timestamp createdAt) {
        this.id = id;
        this.userId = userId;
        this.parentDeckId = parentDeckId;
        this.name = name;
        this.description = description;
        this.createdAt = createdAt;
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

    @PropertyName(FIELD_USER_ID)
    public String getUserId() {
        return userId;
    }

    @PropertyName(FIELD_USER_ID)
    public void setUserId(String userId) {
        this.userId = userId;
    }

    @PropertyName(FIELD_PARENT_DECK_ID)
    @Nullable
    public String getParentDeckId() {
        return parentDeckId;
    }

    @PropertyName(FIELD_PARENT_DECK_ID)
    public void setParentDeckId(@Nullable String parentDeckId) {
        this.parentDeckId = parentDeckId;
    }

    @PropertyName(FIELD_NAME)
    public String getName() {
        return name;
    }

    @PropertyName(FIELD_NAME)
    public void setName(String name) {
        this.name = name;
    }

    @PropertyName(FIELD_DESCRIPTION)
    @Nullable
    public String getDescription() {
        return description;
    }

    @PropertyName(FIELD_DESCRIPTION)
    public void setDescription(@Nullable String description) {
        this.description = description;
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

    /**
     * Chuyển đổi Object sang Map để ghi lên Firestore (không bao gồm Document ID).
     */
    @NonNull
    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put(FIELD_USER_ID, userId != null ? userId : "");
        map.put(FIELD_PARENT_DECK_ID, parentDeckId);
        map.put(FIELD_NAME, name != null ? name : "");
        map.put(FIELD_DESCRIPTION, description);
        map.put(FIELD_CREATED_AT, createdAt != null ? createdAt : Timestamp.now());
        return map;
    }

    /**
     * Ánh xạ an toàn từ DocumentSnapshot sang Deck.
     */
    @Nullable
    public static Deck fromDocument(@Nullable DocumentSnapshot document) {
        if (document == null || !document.exists()) {
            return null;
        }
        return fromMap(document.getId(), document.getData());
    }

    /**
     * Ánh xạ an toàn từ Map dữ liệu Firestore sang Deck.
     */
    @NonNull
    public static Deck fromMap(@Nullable String id, @Nullable Map<String, Object> map) {
        Deck deck = new Deck();
        deck.setId(id);
        if (map == null) {
            return deck;
        }
        deck.setUserId(FirestoreMapper.getStringOrDefault(map, FIELD_USER_ID, ""));
        deck.setParentDeckId(FirestoreMapper.getString(map, FIELD_PARENT_DECK_ID));
        deck.setName(FirestoreMapper.getStringOrDefault(map, FIELD_NAME, ""));
        deck.setDescription(FirestoreMapper.getString(map, FIELD_DESCRIPTION));
        deck.setCreatedAt(FirestoreMapper.getTimestamp(map, FIELD_CREATED_AT));
        return deck;
    }
}
