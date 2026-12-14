package com.dack.screentranslate.feature_dictionary.domain.lookup;

import androidx.annotation.NonNull;

import com.dack.screentranslate.common.contract.WordTranslateContract;

/**
 * Triển khai dự phòng an toàn cho {@link WordTranslateContract} khi phân hệ ML Kit ({@code feature_pro_ml} - TV2)
 * chưa đăng ký bộ dịch thực tế.
 * <p>
 * Luôn trả lỗi {@link UnsupportedOperationException} qua callback mà không gây {@link NullPointerException},
 * giúp luồng tra từ điển hoạt động trơn tru theo cơ chế graceful degradation.
 */
public final class FallbackWordTranslator implements WordTranslateContract {

    private static final String ERROR_MESSAGE =
            "WordTranslateContract implementation has not been registered yet.";

    @Override
    public void translateWord(@NonNull String word,
                              @NonNull String sourceLang,
                              @NonNull String targetLang,
                              @NonNull TranslateCallback callback) {
        if (callback != null) {
            callback.onError(new UnsupportedOperationException(ERROR_MESSAGE));
        }
    }

    @Override
    public void translateSentence(@NonNull String sentence,
                                  @NonNull String sourceLang,
                                  @NonNull String targetLang,
                                  @NonNull TranslateCallback callback) {
        if (callback != null) {
            callback.onError(new UnsupportedOperationException(ERROR_MESSAGE));
        }
    }
}
