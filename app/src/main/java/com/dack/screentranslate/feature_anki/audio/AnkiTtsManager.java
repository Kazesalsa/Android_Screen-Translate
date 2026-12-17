package com.dack.screentranslate.feature_anki.audio;

import android.content.Context;
import android.speech.tts.TextToSpeech;

import java.util.Locale;

public class AnkiTtsManager {

    private TextToSpeech textToSpeech;
    private boolean ready = false;
    private String pendingText;
    private Locale activeLocale = Locale.US;

    public AnkiTtsManager(Context context) {
        this(context, Locale.US);
    }

    public AnkiTtsManager(Context context, Locale locale) {
        if (locale != null) {
            this.activeLocale = locale;
        }
        Context appContext = context.getApplicationContext();
        this.textToSpeech = new TextToSpeech(appContext, status -> {
            if (status == TextToSpeech.SUCCESS && textToSpeech != null) {
                int langResult = textToSpeech.setLanguage(activeLocale);
                ready = langResult != TextToSpeech.LANG_MISSING_DATA
                        && langResult != TextToSpeech.LANG_NOT_SUPPORTED;
                if (ready && pendingText != null) {
                    String toSpeak = pendingText;
                    pendingText = null;
                    speak(toSpeak);
                }
            }
        });
    }

    public void setLanguage(Locale locale) {
        if (locale == null) {
            return;
        }
        activeLocale = locale;
        if (ready && textToSpeech != null) {
            textToSpeech.setLanguage(activeLocale);
        }
    }

    public void speak(String text) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        String trimmed = text.trim();
        if (!ready || textToSpeech == null) {
            pendingText = trimmed;
            return;
        }
        textToSpeech.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, "anki_tts_" + System.currentTimeMillis());
    }

    public void stop() {
        pendingText = null;
        if (textToSpeech != null) {
            textToSpeech.stop();
        }
    }

    public void shutdown() {
        pendingText = null;
        ready = false;
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
    }
}
