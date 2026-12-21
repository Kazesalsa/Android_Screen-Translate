package com.dack.screentranslate.common;

import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.LanguageCatalog;
import com.dack.screentranslate.common.utils.SrsUiFormatter;
import com.dack.screentranslate.common.utils.TtsLocaleHelper;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.assertEquals;

public class UiHelpersTest {

    @Test
    public void ttsLocaleHelper_detectsJapaneseKoreanChineseVietnameseAndFallback() {
        assertEquals(Locale.JAPANESE, TtsLocaleHelper.resolveBestLocale("おはようございます", "en"));
        assertEquals(Locale.KOREAN, TtsLocaleHelper.resolveBestLocale("안녕하세요", "en"));
        assertEquals(Locale.CHINESE, TtsLocaleHelper.resolveBestLocale("你好世界", "zh"));
        assertEquals(Locale.JAPANESE, TtsLocaleHelper.resolveBestLocale("勉強", "ja"));
        assertEquals("vi", TtsLocaleHelper.resolveBestLocale("Xin chào tiếng Việt", "en").getLanguage());
        assertEquals("vi", TtsLocaleHelper.resolveBestLocale("Học từ vựng mỗi ngày", "fr").getLanguage());
        assertEquals(Locale.FRENCH, TtsLocaleHelper.resolveBestLocale("Bonjour", "fr"));
        assertEquals(Locale.FRENCH, TtsLocaleHelper.resolveBestLocale("Bonjour à tous, café résumé", "fr"));
        assertEquals("es", TtsLocaleHelper.resolveBestLocale("Hola, ¿cómo estás?", "es").getLanguage());
        assertEquals(Locale.GERMAN, TtsLocaleHelper.resolveBestLocale("Schöne Grüße für dich", "de"));
        assertEquals(Locale.US, TtsLocaleHelper.resolveBestLocale("Resilience", "en"));
    }

    @Test
    public void srsUiFormatter_formatsStatusesAndCardTypesInVietnamese() {
        assertEquals("Thẻ mới", SrsUiFormatter.formatCardStatus(CardStatus.NEW, false));
        assertEquals("Học lại", SrsUiFormatter.formatCardStatus(CardStatus.RELEARNING, false));
        assertEquals("Ôn tập", SrsUiFormatter.formatCardStatus(CardStatus.REVIEW, false));
        assertEquals("Tạm ẩn", SrsUiFormatter.formatCardStatus(CardStatus.REVIEW, true));

        assertEquals("Từ vựng → Nghĩa", SrsUiFormatter.formatCardType(CardType.FRONT_TO_BACK));
        assertEquals("Nghĩa → Nhớ từ", SrsUiFormatter.formatCardType(CardType.BACK_TO_FRONT));
        assertEquals("Nghe → Đoán từ", SrsUiFormatter.formatCardType(CardType.LISTENING));
    }

    @Test
    public void languageCatalog_resolvesLabelsCodesAndPairsSafely() {
        assertEquals(0, LanguageCatalog.indexOf(null));
        assertEquals(0, LanguageCatalog.indexOf("unknown"));
        assertEquals(1, LanguageCatalog.indexOf(" VI "));
        assertEquals("Tiếng Nhật", LanguageCatalog.labelOf("ja"));
        assertEquals("EN", LanguageCatalog.shortCode(null));
        assertEquals("KO", LanguageCatalog.shortCode("ko"));
        assertEquals("EN → VI", LanguageCatalog.formatPair("en", "vi"));
        assertEquals("JA → VI", LanguageCatalog.formatPair("ja", "vi"));
        assertEquals("en-US", LanguageCatalog.bcp47TagOf(null));
        assertEquals("vi-VN", LanguageCatalog.bcp47TagOf("VI"));
        assertEquals("ja-JP", LanguageCatalog.bcp47TagOf("ja"));
        assertEquals("ko-KR", LanguageCatalog.bcp47TagOf("ko"));
        assertEquals("zh-CN", LanguageCatalog.bcp47TagOf("zh"));
        assertEquals("fr-FR", LanguageCatalog.bcp47TagOf("fr"));
        assertEquals("de-DE", LanguageCatalog.bcp47TagOf("de"));
        assertEquals("es-ES", LanguageCatalog.bcp47TagOf("es"));
    }
}
