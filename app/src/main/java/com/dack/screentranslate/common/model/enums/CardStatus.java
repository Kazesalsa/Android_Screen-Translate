package com.dack.screentranslate.common.model.enums;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Trạng thái ôn tập của thẻ Flashcard (SRS).
 * Chỉ gồm 3 trạng thái: NEW, RELEARNING, REVIEW.
 * Lưu trữ dưới dạng String trên Cloud Firestore (field: status).
 */
public enum CardStatus {
    NEW,
    RELEARNING,
    REVIEW;

    /**
     * Chuyển đổi an toàn từ String (Firestore) sang CardStatus.
     * Trả về null nếu giá trị null, rỗng hoặc không hợp lệ.
     */
    @Nullable
    public static CardStatus fromValue(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return CardStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Chuyển đổi an toàn từ String sang CardStatus, trả về defaultValue nếu không hợp lệ.
     */
    @NonNull
    public static CardStatus fromValueOrDefault(@Nullable String value, @NonNull CardStatus defaultValue) {
        CardStatus parsed = fromValue(value);
        return parsed != null ? parsed : defaultValue;
    }
}
