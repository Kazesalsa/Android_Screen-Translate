package com.dack.screentranslate.common.utils;

import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.speech.tts.TextToSpeech;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Phát âm ưu tiên audio bản ngữ từ URL (nếu có) và tự động fallback sang {@link TextToSpeech}
 * khi thiết bị offline hoặc URL không khả dụng.
 */
public final class AudioPlaybackHelper {

    @Nullable
    private MediaPlayer mediaPlayer;
    private final AtomicLong playbackSeq = new AtomicLong(0L);

    public void playWord(@Nullable String audioUrl,
                         @Nullable TextToSpeech textToSpeech,
                         boolean ttsReady,
                         @NonNull String word,
                         @NonNull String languageCode,
                         @NonNull String utteranceId,
                         @Nullable Runnable onAllUnavailable) {
        playUrlWithFallback(audioUrl, () ->
                speakFallback(textToSpeech, ttsReady, word, languageCode, utteranceId, onAllUnavailable));
    }

    public void playUrlWithFallback(@Nullable String audioUrl, @NonNull Runnable fallback) {
        long seq = playbackSeq.incrementAndGet();
        stopCurrentPlayer();

        String cleanUrl = audioUrl != null ? audioUrl.trim() : "";
        if (cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            try {
                MediaPlayer player = new MediaPlayer();
                mediaPlayer = player;
                player.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                player.setDataSource(cleanUrl);
                player.setOnPreparedListener(mp -> {
                    if (playbackSeq.get() != seq || mediaPlayer != mp) {
                        releaseQuietly(mp);
                        return;
                    }
                    try {
                        mp.start();
                    } catch (IllegalStateException e) {
                        releaseCurrentPlayerIfMatch(mp);
                        fallback.run();
                    }
                });
                player.setOnCompletionListener(this::releaseCurrentPlayerIfMatch);
                player.setOnErrorListener((mp, what, extra) -> {
                    releaseCurrentPlayerIfMatch(mp);
                    if (playbackSeq.get() == seq) {
                        fallback.run();
                    }
                    return true;
                });
                player.prepareAsync();
                return;
            } catch (IOException | IllegalArgumentException | IllegalStateException ignored) {
                stopCurrentPlayer();
            }
        }
        fallback.run();
    }

    private void speakFallback(@Nullable TextToSpeech textToSpeech,
                               boolean ttsReady,
                               @NonNull String word,
                               @NonNull String languageCode,
                               @NonNull String utteranceId,
                               @Nullable Runnable onAllUnavailable) {
        boolean spoken = TtsLocaleHelper.speak(textToSpeech, ttsReady, word, languageCode, utteranceId);
        if (!spoken && onAllUnavailable != null) {
            onAllUnavailable.run();
        }
    }

    private void releaseCurrentPlayerIfMatch(@Nullable MediaPlayer mp) {
        if (mediaPlayer == mp) {
            mediaPlayer = null;
        }
        releaseQuietly(mp);
    }

    private void stopCurrentPlayer() {
        MediaPlayer existing = mediaPlayer;
        mediaPlayer = null;
        releaseQuietly(existing);
    }

    public void release() {
        playbackSeq.incrementAndGet();
        stopCurrentPlayer();
    }

    private static void releaseQuietly(@Nullable MediaPlayer player) {
        if (player == null) {
            return;
        }
        try {
            if (player.isPlaying()) {
                player.stop();
            }
        } catch (IllegalStateException ignored) {
        }
        try {
            player.release();
        } catch (RuntimeException ignored) {
        }
    }
}
