package com.dack.screentranslate.feature_pro_ml.ml;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Quản lý dịch văn bản trực tiếp trên thiết bị (on-device) bằng Google ML Kit Translate.
 * <p>
 * Hỗ trợ LRU cache giới hạn số lượng native {@link Translator} mở đồng thời và bảo vệ an toàn đa luồng
 * chống truy cập sau khi {@link #close()}.
 */
public class MlKitTranslateManager implements WordTranslateContract {

    private static final int MAX_CACHED_TRANSLATORS = 4;

    private final Map<String, Translator> translatorCache = new LinkedHashMap<>(8, 0.75f, true);
    private boolean closed = false;

    public interface BatchTranslateCallback {
        void onSuccess(@NonNull List<String> translatedTexts);

        void onError(@NonNull Exception e);
    }

    public interface ModelDownloadCallback {
        void onReady();

        void onError(@NonNull Exception e);
    }

    public interface ModelStatusCallback {
        void onResult(boolean downloaded);
    }

    @Nullable
    public static String resolveLanguageCode(@Nullable String langCode) {
        if (langCode == null || langCode.trim().isEmpty()) {
            return null;
        }

        String normalized = langCode.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        String matched = TranslateLanguage.fromLanguageTag(normalized);
        if (matched != null) {
            return matched;
        }

        int dashIndex = normalized.indexOf('-');
        if (dashIndex > 0) {
            return TranslateLanguage.fromLanguageTag(normalized.substring(0, dashIndex));
        }
        return null;
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    /**
     * Kiểm tra cả hai gói ngôn ngữ nguồn &amp; đích đã có sẵn trên máy để dịch 100% offline hay chưa.
     */
    public void areModelsDownloaded(@NonNull String sourceLang,
                                    @NonNull String targetLang,
                                    @NonNull ModelStatusCallback callback) {
        String mlSource = resolveLanguageCode(sourceLang);
        String mlTarget = resolveLanguageCode(targetLang);
        if (mlSource == null || mlTarget == null) {
            callback.onResult(false);
            return;
        }
        RemoteModelManager manager = RemoteModelManager.getInstance();
        TranslateRemoteModel srcModel = new TranslateRemoteModel.Builder(mlSource).build();
        if (mlSource.equals(mlTarget)) {
            manager.isModelDownloaded(srcModel)
                    .addOnSuccessListener(srcReady -> callback.onResult(Boolean.TRUE.equals(srcReady)))
                    .addOnFailureListener(e -> callback.onResult(false));
            return;
        }
        TranslateRemoteModel dstModel = new TranslateRemoteModel.Builder(mlTarget).build();

        manager.isModelDownloaded(srcModel)
                .addOnSuccessListener(srcReady -> {
                    if (!Boolean.TRUE.equals(srcReady)) {
                        callback.onResult(false);
                        return;
                    }
                    manager.isModelDownloaded(dstModel)
                            .addOnSuccessListener(dstReady -> callback.onResult(Boolean.TRUE.equals(dstReady)))
                            .addOnFailureListener(e -> callback.onResult(false));
                })
                .addOnFailureListener(e -> callback.onResult(false));
    }

    /**
     * Tải trước gói ngôn ngữ về máy.
     */
    public void prepareModel(@NonNull String sourceLang,
                             @NonNull String targetLang,
                             boolean requireWifi,
                             @NonNull ModelDownloadCallback callback) {
        String mlSource = resolveLanguageCode(sourceLang);
        String mlTarget = resolveLanguageCode(targetLang);
        if (mlSource == null || mlTarget == null) {
            callback.onError(new IllegalArgumentException(
                    "Ngôn ngữ không được ML Kit hỗ trợ: " + sourceLang + " -> " + targetLang));
            return;
        }
        if (mlSource.equals(mlTarget)) {
            callback.onReady();
            return;
        }

        Translator translator = getOrCreateTranslator(mlSource, mlTarget);
        if (translator == null) {
            callback.onError(new IllegalStateException("Trình dịch đã đóng."));
            return;
        }

        DownloadConditions.Builder conditionsBuilder = new DownloadConditions.Builder();
        if (requireWifi) {
            conditionsBuilder.requireWifi();
        }

        translator.downloadModelIfNeeded(conditionsBuilder.build())
                .addOnSuccessListener(unused -> callback.onReady())
                .addOnFailureListener(callback::onError);
    }

    /**
     * Dịch một chuỗi văn bản bất kỳ (tự động tải model nếu máy chưa có).
     */
    public void translateText(@NonNull String text,
                              @NonNull String sourceLang,
                              @NonNull String targetLang,
                              @NonNull TranslateCallback callback) {
        if (text.trim().isEmpty()) {
            callback.onSuccess("");
            return;
        }

        String mlSource = resolveLanguageCode(sourceLang);
        String mlTarget = resolveLanguageCode(targetLang);
        if (mlSource == null || mlTarget == null) {
            callback.onError(new IllegalArgumentException(
                    "Ngôn ngữ không được ML Kit hỗ trợ: " + sourceLang + " -> " + targetLang));
            return;
        }

        if (mlSource.equals(mlTarget)) {
            callback.onSuccess(text);
            return;
        }

        Translator translator = getOrCreateTranslator(mlSource, mlTarget);
        if (translator == null) {
            callback.onError(new IllegalStateException("Trình dịch đã đóng."));
            return;
        }
        DownloadConditions conditions = new DownloadConditions.Builder().build();

        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused -> {
                    if (!isTranslatorActive(translator)) {
                        callback.onError(new IllegalStateException("Trình dịch đã giải phóng."));
                        return;
                    }
                    translator.translate(text)
                            .addOnSuccessListener(callback::onSuccess)
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    @Override
    public void translateWord(@NonNull String word,
                              @NonNull String sourceLang,
                              @NonNull String targetLang,
                              @NonNull TranslateCallback callback) {
        translateText(word, sourceLang, targetLang, callback);
    }

    @Override
    public void translateSentence(@NonNull String sentence,
                                  @NonNull String sourceLang,
                                  @NonNull String targetLang,
                                  @NonNull TranslateCallback callback) {
        translateText(sentence, sourceLang, targetLang, callback);
    }

    public void translateBatch(@NonNull List<String> texts,
                               @NonNull String sourceLang,
                               @NonNull String targetLang,
                               @NonNull BatchTranslateCallback callback) {
        if (texts.isEmpty()) {
            callback.onSuccess(Collections.emptyList());
            return;
        }

        String mlSource = resolveLanguageCode(sourceLang);
        String mlTarget = resolveLanguageCode(targetLang);
        if (mlSource == null || mlTarget == null) {
            callback.onError(new IllegalArgumentException(
                    "Ngôn ngữ không được ML Kit hỗ trợ: " + sourceLang + " -> " + targetLang));
            return;
        }

        if (mlSource.equals(mlTarget)) {
            callback.onSuccess(new ArrayList<>(texts));
            return;
        }

        Translator translator = getOrCreateTranslator(mlSource, mlTarget);
        if (translator == null) {
            callback.onError(new IllegalStateException("Trình dịch đã đóng."));
            return;
        }
        DownloadConditions conditions = new DownloadConditions.Builder().build();

        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused -> {
                    if (!isTranslatorActive(translator)) {
                        callback.onError(new IllegalStateException("Trình dịch đã giải phóng."));
                        return;
                    }
                    runBatchTranslation(translator, texts, callback);
                })
                .addOnFailureListener(callback::onError);
    }

    private void runBatchTranslation(@NonNull Translator translator,
                                     @NonNull List<String> texts,
                                     @NonNull BatchTranslateCallback callback) {
        int total = texts.size();
        String[] results = new String[total];
        AtomicInteger remaining = new AtomicInteger(total);
        AtomicBoolean hasFailed = new AtomicBoolean(false);

        for (int i = 0; i < total; i++) {
            final int index = i;
            String item = texts.get(i);

            if (item == null || item.trim().isEmpty()) {
                results[index] = "";
                if (remaining.decrementAndGet() == 0 && !hasFailed.get()) {
                    callback.onSuccess(Arrays.asList(results));
                }
                continue;
            }

            translator.translate(item)
                    .addOnSuccessListener(translated -> {
                        results[index] = translated;
                        if (remaining.decrementAndGet() == 0 && !hasFailed.get()) {
                            callback.onSuccess(Arrays.asList(results));
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (hasFailed.compareAndSet(false, true)) {
                            callback.onError(e);
                        }
                    });
        }
    }

    private synchronized boolean isTranslatorActive(@NonNull Translator translator) {
        return !closed && translatorCache.containsValue(translator);
    }

    @Nullable
    private synchronized Translator getOrCreateTranslator(@NonNull String mlSource,
                                                          @NonNull String mlTarget) {
        if (closed) {
            return null;
        }
        String cacheKey = mlSource + "->" + mlTarget;
        Translator cached = translatorCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        if (translatorCache.size() >= MAX_CACHED_TRANSLATORS) {
            Iterator<Map.Entry<String, Translator>> it = translatorCache.entrySet().iterator();
            if (it.hasNext()) {
                Translator evicted = it.next().getValue();
                it.remove();
                try {
                    evicted.close();
                } catch (Exception ignored) {
                }
            }
        }

        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(mlSource)
                .setTargetLanguage(mlTarget)
                .build();
        Translator created = Translation.getClient(options);
        translatorCache.put(cacheKey, created);
        return created;
    }

    public synchronized void close() {
        closed = true;
        for (Translator translator : translatorCache.values()) {
            try {
                translator.close();
            } catch (Exception ignored) {
            }
        }
        translatorCache.clear();
    }
}
