package com.dack.screentranslate.common.config;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.Timestamp;

import java.util.Date;
import java.util.Map;

/**
 * Helper hỗ trợ đọc/ánh xạ dữ liệu an toàn từ Map (Firestore Document)
 * tránh lỗi NullPointerException hoặc ClassCastException khi field bị thiếu hoặc null.
 */
public final class FirestoreMapper {

    private FirestoreMapper() {
        // Ngăn khởi tạo instance
    }

    @Nullable
    public static String getString(@Nullable Map<String, Object> map, @NonNull String key) {
        if (map == null) {
            return null;
        }
        Object value = map.get(key);
        return value != null ? value.toString() : null;
    }

    @NonNull
    public static String getStringOrDefault(@Nullable Map<String, Object> map,
                                            @NonNull String key,
                                            @NonNull String defaultValue) {
        String value = getString(map, key);
        return value != null ? value : defaultValue;
    }

    public static int getInt(@Nullable Map<String, Object> map,
                             @NonNull String key,
                             int defaultValue) {
        if (map == null) {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public static double getDouble(@Nullable Map<String, Object> map,
                                   @NonNull String key,
                                   double defaultValue) {
        if (map == null) {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof String) {
            try {
                return Double.parseDouble(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public static boolean getBoolean(@Nullable Map<String, Object> map,
                                     @NonNull String key,
                                     boolean defaultValue) {
        if (map == null) {
            return defaultValue;
        }
        Object value = map.get(key);
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof String) {
            return Boolean.parseBoolean(((String) value).trim());
        }
        return defaultValue;
    }

    /**
     * Đọc Timestamp an toàn từ Map (hỗ trợ cả Timestamp, Date và epoch millis Long).
     * Trả về null nếu trường không tồn tại hoặc null.
     */
    @Nullable
    public static Timestamp getTimestamp(@Nullable Map<String, Object> map, @NonNull String key) {
        if (map == null) {
            return null;
        }
        Object value = map.get(key);
        if (value instanceof Timestamp) {
            return (Timestamp) value;
        }
        if (value instanceof Date) {
            return new Timestamp((Date) value);
        }
        if (value instanceof Long) {
            return new Timestamp(new Date((Long) value));
        }
        return null;
    }

    /**
     * Đọc Timestamp an toàn, trả về defaultValue nếu field bị thiếu hoặc null.
     */
    @NonNull
    public static Timestamp getTimestampOrDefault(@Nullable Map<String, Object> map,
                                                  @NonNull String key,
                                                  @NonNull Timestamp defaultValue) {
        Timestamp timestamp = getTimestamp(map, key);
        return timestamp != null ? timestamp : defaultValue;
    }

    /**
     * Chuyển đổi Enum sang String an toàn để lưu lên Firestore (trả về null nếu enum null).
     */
    @Nullable
    public static String enumToString(@Nullable Enum<?> enumValue) {
        return enumValue != null ? enumValue.name() : null;
    }
}
