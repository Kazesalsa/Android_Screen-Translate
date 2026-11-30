package com.dack.screentranslate.common.model.enums;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Chiều học của thẻ Flashcard.
 * Lưu trữ dưới dạng String trên Cloud Firestore (field: card_type).
 */
public enum CardType {
    FRONT_TO_BACK,
    BACK_TO_FRONT,
    LISTENING;

    /**
     * Chuyển đổi an toàn từ String (Firestore) sang CardType.
     * Trả về null nếu giá trị null, rỗng hoặc không hợp lệ.
     */
    @Nullable
    public static CardType fromValue(@Nullable String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return CardType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Chuyển đổi an toàn từ String sang CardType, trả về defaultValue nếu không hợp lệ.
     */
    @NonNull
    public static CardType fromValueOrDefault(@Nullable String value, @NonNull CardType defaultValue) {
        CardType parsed = fromValue(value);
        return parsed != null ? parsed : defaultValue;
    }
}
