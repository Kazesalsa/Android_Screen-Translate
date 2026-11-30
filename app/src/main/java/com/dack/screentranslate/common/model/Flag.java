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
 * Model cờ đánh dấu tùy biến ánh xạ với Collection "flags" trên Cloud Firestore.
 */
public class Flag {

    public static final String FIELD_USER_ID = "user_id";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_COLOR_CODE = "color_code";
    public static final String FIELD_DESCRIPTION = "description";
    public static final String FIELD_IS_SYSTEM_DEFAULT = "is_system_default";
    public static final String FIELD_CREATED_AT = "created_at";

    @DocumentId
    private String id;

    private String userId;
    private String name;
    private String colorCode;

    @Nullable
    private String description;

    private boolean isSystemDefault = false;

    @Nullable
    private Timestamp createdAt;

    /**
     * Constructor rỗng mặc định bắt buộc cho Cloud Firestore deserialization.
     */
    public Flag() {
    }

    public Flag(@Nullable String id,
                @NonNull String userId,
                @NonNull String name,
                @NonNull String colorCode,
                @Nullable String description,
                boolean isSystemDefault,
                @Nullable Timestamp createdAt) {
        this.id = id;
        this.userId = userId;
        this.name = name;
        this.colorCode = colorCode;
        this.description = description;
        this.isSystemDefault = isSystemDefault;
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

    @PropertyName(FIELD_NAME)
    public String getName() {
        return name;
    }

    @PropertyName(FIELD_NAME)
    public void setName(String name) {
        this.name = name;
    }

    @PropertyName(FIELD_COLOR_CODE)
    public String getColorCode() {
        return colorCode;
    }

    @PropertyName(FIELD_COLOR_CODE)
    public void setColorCode(String colorCode) {
        this.colorCode = colorCode;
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

    @PropertyName(FIELD_IS_SYSTEM_DEFAULT)
    public boolean isSystemDefault() {
        return isSystemDefault;
    }

    @PropertyName(FIELD_IS_SYSTEM_DEFAULT)
    public void setSystemDefault(boolean systemDefault) {
        isSystemDefault = systemDefault;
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
        map.put(FIELD_NAME, name != null ? name : "");
        map.put(FIELD_COLOR_CODE, colorCode != null ? colorCode : "");
        map.put(FIELD_DESCRIPTION, description);
        map.put(FIELD_IS_SYSTEM_DEFAULT, isSystemDefault);
        map.put(FIELD_CREATED_AT, createdAt != null ? createdAt : Timestamp.now());
        return map;
    }

    /**
     * Ánh xạ an toàn từ DocumentSnapshot sang Flag.
     */
    @Nullable
    public static Flag fromDocument(@Nullable DocumentSnapshot document) {
        if (document == null || !document.exists()) {
            return null;
        }
        return fromMap(document.getId(), document.getData());
    }

    /**
     * Ánh xạ an toàn từ Map dữ liệu Firestore sang Flag.
     */
    @NonNull
    public static Flag fromMap(@Nullable String id, @Nullable Map<String, Object> map) {
        Flag flag = new Flag();
        flag.setId(id);
        if (map == null) {
            return flag;
        }
        flag.setUserId(FirestoreMapper.getStringOrDefault(map, FIELD_USER_ID, ""));
        flag.setName(FirestoreMapper.getStringOrDefault(map, FIELD_NAME, ""));
        flag.setColorCode(FirestoreMapper.getStringOrDefault(map, FIELD_COLOR_CODE, ""));
        flag.setDescription(FirestoreMapper.getString(map, FIELD_DESCRIPTION));
        flag.setSystemDefault(FirestoreMapper.getBoolean(map, FIELD_IS_SYSTEM_DEFAULT, false));
        flag.setCreatedAt(FirestoreMapper.getTimestamp(map, FIELD_CREATED_AT));
        return flag;
    }
}
