package com.dack.screentranslate.common.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.speech.RecognizerIntent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

/**
 * Tiện ích dùng chung cho nhập liệu nhanh bằng giọng nói ({@link RecognizerIntent})
 * và chụp ảnh tạm để quét OCR qua {@link FileProvider}.
 */
public final class OcrCaptureHelper {

    private static final String CAPTURE_DIR_NAME = "ocr_captures";
    private static final long STALE_CAPTURE_AGE_MS = 60L * 60L * 1000L;

    private OcrCaptureHelper() {
    }

    /**
     * Tạo Intent nhận diện giọng nói hệ thống theo ngôn ngữ nguồn.
     * Trả về {@code null} nếu thiết bị không có trình nhận diện giọng nói nào.
     */
    @Nullable
    public static Intent createSpeechIntent(@NonNull Context context,
                                            @Nullable String sourceLangCode,
                                            @NonNull String prompt) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, LanguageCatalog.bcp47TagOf(sourceLangCode));
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, prompt);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        if (intent.resolveActivity(context.getPackageManager()) == null) {
            return null;
        }
        return intent;
    }

    @Nullable
    public static String extractFirstSpeechResult(@Nullable Intent data) {
        if (data == null) {
            return null;
        }
        ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (results == null || results.isEmpty()) {
            return null;
        }
        String text = results.get(0);
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        return text.trim();
    }

    /**
     * Tạo tệp ảnh tạm trong {@code cacheDir/ocr_captures/} và trả về {@link Uri} qua {@link FileProvider}.
     */
    @NonNull
    public static CaptureTarget createTempCaptureTarget(@NonNull Context context) throws IOException {
        purgeStaleCaptures(context);
        File dir = new File(context.getCacheDir(), CAPTURE_DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Không thể tạo thư mục ảnh tạm.");
        }
        File file = File.createTempFile("ocr_", ".jpg", dir);
        String authority = context.getPackageName() + ".fileprovider";
        Uri uri = FileProvider.getUriForFile(context, authority, file);
        return new CaptureTarget(file, uri);
    }

    public static void purgeStaleCaptures(@NonNull Context context) {
        File dir = new File(context.getCacheDir(), CAPTURE_DIR_NAME);
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - STALE_CAPTURE_AGE_MS;
        for (File file : files) {
            if (file != null && file.isFile() && file.lastModified() < cutoff) {
                deleteQuietly(file);
            }
        }
    }

    public static void deleteQuietly(@Nullable File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    public static final class CaptureTarget {
        @NonNull
        public final File file;
        @NonNull
        public final Uri uri;

        public CaptureTarget(@NonNull File file, @NonNull Uri uri) {
            this.file = file;
            this.uri = uri;
        }
    }
}
