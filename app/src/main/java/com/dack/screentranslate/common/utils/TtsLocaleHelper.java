package com.dack.screentranslate.common.utils;

import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Tự động nhận diện hệ chữ (Nhật / Hàn / Trung / Việt / Âu) và mã ngôn ngữ ưu tiên
 * để phát âm Text-To-Speech đúng giọng bản xứ ở cả Từ điển, Lưu nhanh và Học Anki.
 */
public final class TtsLocaleHelper {

    private static final Locale LOCALE_VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final Locale LOCALE_SPANISH = Locale.forLanguageTag("es-ES");
    private static final String VI_DIACRITICS =
            "ăâđêôơưĂÂĐÊÔƠƯáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ";

    private TtsLocaleHelper() {
    }

    public static boolean speak(@Nullable TextToSpeech tts,
                                boolean ttsReady,
                                @Nullable String text,
                                @Nullable String fallbackLangCode,
                                @NonNull String utteranceId) {
        if (!ttsReady || tts == null || text == null || text.trim().isEmpty()) {
            return false;
        }
        String trimmed = text.trim();
        Locale targetLocale = resolveBestLocale(trimmed, fallbackLangCode);
        try {
            int avail = tts.isLanguageAvailable(targetLocale);
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                tts.setLanguage(targetLocale);
            } else {
                tts.setLanguage(Locale.US);
            }
        } catch (Exception ignored) {
            // Giữ ngôn ngữ hiện có của engine nếu thiết bị thiếu gói giọng nói phụ
        }
        tts.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, utteranceId);
        return true;
    }

    @NonNull
    public static Locale resolveBestLocale(@Nullable String text, @Nullable String fallbackLangCode) {
        if (text != null && !text.isEmpty()) {
            boolean hasKana = false;
            boolean hasHangul = false;
            boolean hasHan = false;
            boolean hasViDiacritic = false;

            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if ((c >= '\u3040' && c <= '\u30FF') || (c >= '\u31F0' && c <= '\u31FF')) {
                    hasKana = true;
                    break;
                }
                if ((c >= '\uAC00' && c <= '\uD7AF') || (c >= '\u1100' && c <= '\u11FF')) {
                    hasHangul = true;
                    break;
                }
                if (c >= '\u4E00' && c <= '\u9FFF') {
                    hasHan = true;
                } else if (VI_DIACRITICS.indexOf(c) >= 0) {
                    hasViDiacritic = true;
                }
            }

            if (hasKana) {
                return Locale.JAPANESE;
            }
            if (hasHangul) {
                return Locale.KOREAN;
            }
            if (hasHan) {
                if (fallbackLangCode != null && fallbackLangCode.toLowerCase(Locale.ROOT).startsWith("ja")) {
                    return Locale.JAPANESE;
                }
                return Locale.CHINESE;
            }
            if (hasViDiacritic) {
                return LOCALE_VIETNAMESE;
            }
        }
        return localeFromCode(fallbackLangCode);
    }

    @NonNull
    public static Locale localeFromCode(@Nullable String langCode) {
        if (langCode == null || langCode.trim().isEmpty()) {
            return Locale.US;
        }
        String code = langCode.trim().toLowerCase(Locale.ROOT);
        if (code.startsWith("vi")) {
            return LOCALE_VIETNAMESE;
        }
        if (code.startsWith("ja")) {
            return Locale.JAPANESE;
        }
        if (code.startsWith("ko")) {
            return Locale.KOREAN;
        }
        if (code.startsWith("zh")) {
            return Locale.CHINESE;
        }
        if (code.startsWith("fr")) {
            return Locale.FRENCH;
        }
        if (code.startsWith("de")) {
            return Locale.GERMAN;
        }
        if (code.startsWith("es")) {
            return LOCALE_SPANISH;
        }
        return Locale.US;
    }
}
