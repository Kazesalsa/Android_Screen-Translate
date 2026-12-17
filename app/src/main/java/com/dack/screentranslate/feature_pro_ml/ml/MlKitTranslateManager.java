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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Quản lý dịch văn bản trực tiếp trên thiết bị (on-device) bằng Google ML Kit Translate.
 * <p>
 * Cài đặt {@link WordTranslateContract} để kết nối trực tiếp với phân hệ Từ điển (TV3),
 * đồng thời cung cấp {@link #translateBatch} cho phân hệ Overlay (TV1) dịch cùng lúc nhiều khối chữ.
 */
public class MlKitTranslateManager implements WordTranslateContract {

    /**
     * Cache các đối tượng Translator theo cặp ngôn ngữ (ví dụ: {@code "en->vi"})
     * để tái sử dụng và giải phóng gọn gàng khi đóng app/service.
     */
    private final Map<String, Translator> translatorCache = new HashMap<>();

    /**
     * Callback trả kết quả khi dịch hàng loạt nhiều khối văn bản (giữ đúng thứ tự đầu vào).
     */
    public interface BatchTranslateCallback {
        void onSuccess(@NonNull List<String> translatedTexts);

        void onError(@NonNull Exception e);
    }

    /**
     * Callback thông báo trạng thái tải gói ngôn ngữ về máy.
     */
    public interface ModelDownloadCallback {
        void onReady();

        void onError(@NonNull Exception e);
    }

    /**
     * Callback kiểm tra gói ngôn ngữ offline đã được tải sẵn trên thiết bị hay chưa.
     */
    public interface ModelStatusCallback {
        void onResult(boolean downloaded);
    }

    /**
     * Chuẩn hóa mã ngôn ngữ (vd: {@code "en"}, {@code "vi-VN"}, {@code "zh_CN"})
     * sang hằng số ngôn ngữ hợp lệ của ML Kit Translate.
     *
     * @return Mã ngôn ngữ ML Kit, hoặc {@code null} nếu ngôn ngữ không được hỗ trợ.
     */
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

        // Thử rút gọn về mã 2 ký tự (ví dụ "vi-vn" -> "vi")
        int dashIndex = normalized.indexOf('-');
        if (dashIndex > 0) {
            return TranslateLanguage.fromLanguageTag(normalized.substring(0, dashIndex));
        }
        return null;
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
        if (mlSource.equals(mlTarget)) {
            callback.onResult(true);
            return;
        }
        RemoteModelManager manager = RemoteModelManager.getInstance();
        TranslateRemoteModel srcModel = new TranslateRemoteModel.Builder(mlSource).build();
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
     * Tải trước gói ngôn ngữ về máy (gọi khi người dùng chọn cặp ngôn ngữ trên màn hình chính).
     * Sau khi tải xong 1 lần, các lần dịch sau sẽ chạy hoàn toàn offline.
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

        DownloadConditions.Builder conditionsBuilder = new DownloadConditions.Builder();
        if (requireWifi) {
            conditionsBuilder.requireWifi();
        }

        Translator translator = getOrCreateTranslator(mlSource, mlTarget);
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
        DownloadConditions conditions = new DownloadConditions.Builder().build();

        // Bước 1: Đảm bảo model đã có trên máy
        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused ->
                        // Bước 2: Dịch chuỗi văn bản trên thiết bị
                        translator.translate(text)
                                .addOnSuccessListener(callback::onSuccess)
                                .addOnFailureListener(callback::onError))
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

    /**
     * Dịch danh sách nhiều đoạn văn bản cùng lúc (dùng cho TV1 sau khi OCR ra danh sách OcrBlock).
     * Thứ tự phần tử trả về khớp đúng với thứ tự danh sách đầu vào.
     */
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
        DownloadConditions conditions = new DownloadConditions.Builder().build();

        // Kiểm tra/tải model 1 lần rồi mới dịch từng khối chữ
        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(unused -> runBatchTranslation(translator, texts, callback))
                .addOnFailureListener(callback::onError);
    }

    /**
     * Dịch song song các đoạn văn bản và gom kết quả đúng theo chỉ số ban đầu.
     */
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

    /**
     * Lấy Translator từ cache hoặc khởi tạo mới theo cặp ngôn ngữ nguồn -> đích.
     */
    @NonNull
    private synchronized Translator getOrCreateTranslator(@NonNull String mlSource,
                                                          @NonNull String mlTarget) {
        String cacheKey = mlSource + "->" + mlTarget;
        Translator cached = translatorCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(mlSource)
                .setTargetLanguage(mlTarget)
                .build();
        Translator created = Translation.getClient(options);
        translatorCache.put(cacheKey, created);
        return created;
    }

    /**
     * Giải phóng toàn bộ Translator khi tắt Service/Activity để tránh rò rỉ bộ nhớ.
     */
    public synchronized void close() {
        for (Translator translator : translatorCache.values()) {
            translator.close();
        }
        translatorCache.clear();
    }
}
