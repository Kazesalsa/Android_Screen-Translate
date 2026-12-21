package com.dack.screentranslate.feature_anki.audio;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Bộ quản lý Text-To-Speech an toàn đa luồng cho phiên học Anki:
 * Tách riêng trạng thái khởi tạo Engine với tình trạng gói ngôn ngữ để một thẻ thiếu voice pack
 * không bao giờ làm câm các thẻ tiếng Anh kế tiếp, và giải phóng sạch khi {@link #shutdown()} gọi sớm.
 */
public class AnkiTtsManager {

    @Nullable
    private TextToSpeech textToSpeech;
    private boolean engineInitialized = false;
    private boolean shutdownRequested = false;
    @Nullable
    private String pendingText;
    @NonNull
    private Locale activeLocale = Locale.US;

    public AnkiTtsManager(@NonNull Context context) {
        this(context, Locale.US);
    }

    public AnkiTtsManager(@NonNull Context context, @Nullable Locale locale) {
        if (locale != null) {
            this.activeLocale = locale;
        }
        Context appContext = context.getApplicationContext();
        this.textToSpeech = new TextToSpeech(appContext, status -> {
            String toSpeakNow = null;
            synchronized (AnkiTtsManager.this) {
                if (shutdownRequested) {
                    if (textToSpeech != null) {
                        textToSpeech.stop();
                        textToSpeech.shutdown();
                        textToSpeech = null;
                    }
                    return;
                }
                if (status == TextToSpeech.SUCCESS && textToSpeech != null) {
                    engineInitialized = true;
                    applyLanguageSafelyLocked(activeLocale);
                    if (pendingText != null) {
                        toSpeakNow = pendingText;
                        pendingText = null;
                    }
                }
            }
            if (toSpeakNow != null) {
                speak(toSpeakNow);
            }
        });
    }

    private void applyLanguageSafelyLocked(@NonNull Locale target) {
        if (textToSpeech == null || !engineInitialized) {
            return;
        }
        try {
            int avail = textToSpeech.isLanguageAvailable(target);
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                textToSpeech.setLanguage(target);
            } else {
                textToSpeech.setLanguage(Locale.US);
            }
        } catch (Exception ignored) {
        }
    }

    public synchronized void setLanguage(@Nullable Locale locale) {
        if (locale == null) {
            return;
        }
        activeLocale = locale;
        applyLanguageSafelyLocked(activeLocale);
    }

    public synchronized void speak(@Nullable String text) {
        if (shutdownRequested || text == null || text.trim().isEmpty()) {
            return;
        }
        String trimmed = text.trim();
        if (!engineInitialized || textToSpeech == null) {
            pendingText = trimmed;
            return;
        }
        applyLanguageSafelyLocked(activeLocale);
        textToSpeech.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, "anki_tts_" + System.currentTimeMillis());
    }

    public synchronized void stop() {
        pendingText = null;
        if (textToSpeech != null && engineInitialized) {
            textToSpeech.stop();
        }
    }

    public synchronized void shutdown() {
        shutdownRequested = true;
        pendingText = null;
        engineInitialized = false;
        if (textToSpeech != null) {
            try {
                textToSpeech.stop();
                textToSpeech.shutdown();
            } catch (Exception ignored) {
            }
            textToSpeech = null;
        }
    }
}
