package com.dack.screentranslate.common.contract;

import androidx.annotation.NonNull;

/**
 * Hợp đồng dịch từ đơn và câu ngữ cảnh giữa phân hệ ML Kit ({@code feature_pro_ml} - TV2)
 * và phân hệ Từ điển ({@code feature_dictionary} - TV3).
 * <p>
 * Mã ngôn ngữ sử dụng chuẩn ISO-639-1 (ví dụ: {@code "en"}, {@code "vi"}, {@code "ja"}).
 */
public interface WordTranslateContract {

    /**
     * Callback nhận kết quả dịch bất đồng bộ.
     */
    interface TranslateCallback {
        void onSuccess(@NonNull String translatedText);

        void onError(@NonNull Exception e);
    }

    /**
     * Dịch một từ đơn hoặc cụm từ ngắn từ ngôn ngữ nguồn sang ngôn ngữ đích.
     *
     * @param word       Từ/cụm từ cần dịch.
     * @param sourceLang Mã ngôn ngữ nguồn (ISO-639-1, ví dụ {@code "en"}).
     * @param targetLang Mã ngôn ngữ đích (ISO-639-1, ví dụ {@code "vi"}).
     * @param callback   Callback trả kết quả hoặc lỗi.
     */
    void translateWord(@NonNull String word,
                       @NonNull String sourceLang,
                       @NonNull String targetLang,
                       @NonNull TranslateCallback callback);

    /**
     * Dịch một câu ví dụ hoặc đoạn văn bản ngữ cảnh từ ngôn ngữ nguồn sang ngôn ngữ đích.
     *
     * @param sentence   Câu cần dịch.
     * @param sourceLang Mã ngôn ngữ nguồn (ISO-639-1).
     * @param targetLang Mã ngôn ngữ đích (ISO-639-1).
     * @param callback   Callback trả kết quả hoặc lỗi.
     */
    void translateSentence(@NonNull String sentence,
                           @NonNull String sourceLang,
                           @NonNull String targetLang,
                           @NonNull TranslateCallback callback);
}
