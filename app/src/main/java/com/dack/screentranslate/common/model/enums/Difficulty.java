package com.dack.screentranslate.common.model.enums;

import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Độ khó người dùng chọn khi ôn tập thẻ.
 * Giá trị có thể null khi thẻ ở trạng thái NEW.
 * Lưu trữ dưới dạng String trên Cloud Firestore (field: difficulty).
 */
public enum Difficulty {
    AGAIN,
    HARD,
    MEDIUM,
    EASY;

    /**
     * Chuyển đổi an toàn từ String (Firestore) sang Difficulty.
     * Trả về null nếu giá trị null, rỗng hoặc không hợp lệ.
     */
    @Nullable
    public static Difficulty fromValue(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return Difficulty.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
