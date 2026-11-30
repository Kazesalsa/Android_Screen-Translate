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
 * Model người dùng ánh xạ với Collection "users" trên Cloud Firestore.
 */
public class User {

    public static final int DEFAULT_DAILY_NEW_LIMIT = 20;
    public static final int DEFAULT_DAILY_REVIEW_LIMIT = 200;

    public static final String FIELD_USERNAME = "username";
    public static final String FIELD_FULL_NAME = "full_name";
    public static final String FIELD_EMAIL = "email";
    public static final String FIELD_AVATAR_URL = "avatar_url";
    public static final String FIELD_DAILY_NEW_LIMIT = "daily_new_limit";
    public static final String FIELD_DAILY_REVIEW_LIMIT = "daily_review_limit";
    public static final String FIELD_CREATED_AT = "created_at";
    public static final String FIELD_UPDATED_AT = "updated_at";

    @DocumentId
    private String id;

    private String username;
    private String fullName;
    private String email;

    @Nullable
    private String avatarUrl;

    private int dailyNewLimit = DEFAULT_DAILY_NEW_LIMIT;
    private int dailyReviewLimit = DEFAULT_DAILY_REVIEW_LIMIT;

    @Nullable
    private Timestamp createdAt;

    @Nullable
    private Timestamp updatedAt;

    /**
     * Constructor rỗng mặc định bắt buộc cho Cloud Firestore deserialization.
     */
    public User() {
    }

    public User(@Nullable String id,
                @NonNull String username,
                @NonNull String fullName,
                @NonNull String email,
                @Nullable String avatarUrl,
                int dailyNewLimit,
                int dailyReviewLimit,
                @Nullable Timestamp createdAt,
                @Nullable Timestamp updatedAt) {
        this.id = id;
        this.username = username;
        this.fullName = fullName;
        this.email = email;
        this.avatarUrl = avatarUrl;
        this.dailyNewLimit = dailyNewLimit;
        this.dailyReviewLimit = dailyReviewLimit;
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

    @PropertyName(FIELD_USERNAME)
    public String getUsername() {
        return username;
    }

    @PropertyName(FIELD_USERNAME)
    public void setUsername(String username) {
        this.username = username;
    }

    @PropertyName(FIELD_FULL_NAME)
    public String getFullName() {
        return fullName;
    }

    @PropertyName(FIELD_FULL_NAME)
    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    @PropertyName(FIELD_EMAIL)
    public String getEmail() {
        return email;
    }

    @PropertyName(FIELD_EMAIL)
    public void setEmail(String email) {
        this.email = email;
    }

    @PropertyName(FIELD_AVATAR_URL)
    @Nullable
    public String getAvatarUrl() {
        return avatarUrl;
    }

    @PropertyName(FIELD_AVATAR_URL)
    public void setAvatarUrl(@Nullable String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    @PropertyName(FIELD_DAILY_NEW_LIMIT)
    public int getDailyNewLimit() {
        return dailyNewLimit;
    }

    @PropertyName(FIELD_DAILY_NEW_LIMIT)
    public void setDailyNewLimit(int dailyNewLimit) {
        this.dailyNewLimit = dailyNewLimit;
    }

    @PropertyName(FIELD_DAILY_REVIEW_LIMIT)
    public int getDailyReviewLimit() {
        return dailyReviewLimit;
    }

    @PropertyName(FIELD_DAILY_REVIEW_LIMIT)
    public void setDailyReviewLimit(int dailyReviewLimit) {
        this.dailyReviewLimit = dailyReviewLimit;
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
        map.put(FIELD_USERNAME, username != null ? username : "");
        map.put(FIELD_FULL_NAME, fullName != null ? fullName : "");
        map.put(FIELD_EMAIL, email != null ? email : "");
        map.put(FIELD_AVATAR_URL, avatarUrl);
        map.put(FIELD_DAILY_NEW_LIMIT, dailyNewLimit);
        map.put(FIELD_DAILY_REVIEW_LIMIT, dailyReviewLimit);
        map.put(FIELD_CREATED_AT, createdAt != null ? createdAt : now);
        map.put(FIELD_UPDATED_AT, updatedAt != null ? updatedAt : now);
        return map;
    }

    /**
     * Ánh xạ an toàn từ DocumentSnapshot sang User.
     */
    @Nullable
    public static User fromDocument(@Nullable DocumentSnapshot document) {
        if (document == null || !document.exists()) {
            return null;
        }
        return fromMap(document.getId(), document.getData());
    }

    /**
     * Ánh xạ an toàn từ Map dữ liệu Firestore sang User.
     */
    @NonNull
    public static User fromMap(@Nullable String id, @Nullable Map<String, Object> map) {
        User user = new User();
        user.setId(id);
        if (map == null) {
            return user;
        }
        user.setUsername(FirestoreMapper.getStringOrDefault(map, FIELD_USERNAME, ""));
        user.setFullName(FirestoreMapper.getStringOrDefault(map, FIELD_FULL_NAME, ""));
        user.setEmail(FirestoreMapper.getStringOrDefault(map, FIELD_EMAIL, ""));
        user.setAvatarUrl(FirestoreMapper.getString(map, FIELD_AVATAR_URL));
        user.setDailyNewLimit(FirestoreMapper.getInt(map, FIELD_DAILY_NEW_LIMIT, DEFAULT_DAILY_NEW_LIMIT));
        user.setDailyReviewLimit(FirestoreMapper.getInt(map, FIELD_DAILY_REVIEW_LIMIT, DEFAULT_DAILY_REVIEW_LIMIT));
        user.setCreatedAt(FirestoreMapper.getTimestamp(map, FIELD_CREATED_AT));
        user.setUpdatedAt(FirestoreMapper.getTimestamp(map, FIELD_UPDATED_AT));
        return user;
    }
}
