package com.dack.screentranslate.common.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Danh mục ngôn ngữ dùng chung giữa Trang chủ (Dịch màn hình &amp; Dịch nhanh) và Từ điển.
 */
public final class LanguageCatalog {

    public static final String[] CODES = {"en", "vi", "ja", "ko", "zh", "fr", "de", "es"};
    public static final String[] LABELS = {
            "Tiếng Anh", "Tiếng Việt", "Tiếng Nhật", "Tiếng Hàn",
            "Tiếng Trung", "Tiếng Pháp", "Tiếng Đức", "Tây Ban Nha"
    };

    private LanguageCatalog() {
    }

    public static int indexOf(@Nullable String code) {
        if (code == null) {
            return 0;
        }
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i].equalsIgnoreCase(code.trim())) {
                return i;
            }
        }
        return 0;
    }

    @NonNull
    public static String labelOf(@Nullable String code) {
        return LABELS[indexOf(code)];
    }

    @NonNull
    public static String shortCode(@Nullable String code) {
        if (code == null || code.trim().isEmpty()) {
            return "EN";
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    @NonNull
    public static String formatPair(@Nullable String sourceLang, @Nullable String targetLang) {
        return shortCode(sourceLang) + " → " + shortCode(targetLang);
    }

    @NonNull
    public static String bcp47TagOf(@Nullable String code) {
        String normalized = code != null ? code.trim().toLowerCase(Locale.ROOT) : "en";
        if (normalized.startsWith("vi")) {
            return "vi-VN";
        }
        if (normalized.startsWith("ja")) {
            return "ja-JP";
        }
        if (normalized.startsWith("ko")) {
            return "ko-KR";
        }
        if (normalized.startsWith("zh")) {
            return "zh-CN";
        }
        if (normalized.startsWith("fr")) {
            return "fr-FR";
        }
        if (normalized.startsWith("de")) {
            return "de-DE";
        }
        if (normalized.startsWith("es")) {
            return "es-ES";
        }
        return "en-US";
    }
}
