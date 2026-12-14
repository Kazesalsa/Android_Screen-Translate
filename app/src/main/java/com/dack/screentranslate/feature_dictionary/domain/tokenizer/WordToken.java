package com.dack.screentranslate.feature_dictionary.domain.tokenizer;

import androidx.annotation.NonNull;

import java.util.Objects;

/**
 * Đại diện cho một từ hợp lệ đã được tách ra từ câu văn bản (ví dụ kết quả OCR).
 * <p>
 * Thuần Java (không phụ thuộc Android SDK) để chạy trực tiếp trên JVM Unit Test.
 * Bất biến (immutable) và luôn đảm bảo {@code sentence.substring(startIndex, endIndex).equals(displayText)}.
 */
public final class WordToken {

    @NonNull
    private final String displayText;

    @NonNull
    private final String normalizedWord;

    private final int startIndex;
    private final int endIndex;

    public WordToken(@NonNull String displayText,
                     @NonNull String normalizedWord,
                     int startIndex,
                     int endIndex) {
        this.displayText = Objects.requireNonNull(displayText, "displayText must not be null");
        this.normalizedWord = Objects.requireNonNull(normalizedWord, "normalizedWord must not be null");
        if (startIndex < 0) {
            throw new IllegalArgumentException("startIndex must be >= 0: " + startIndex);
        }
        if (endIndex < startIndex) {
            throw new IllegalArgumentException("endIndex (" + endIndex + ") must be >= startIndex (" + startIndex + ")");
        }
        this.startIndex = startIndex;
        this.endIndex = endIndex;
    }

    /**
     * Dạng hiển thị gốc (giữ nguyên chữ hoa/thường trong câu, đã loại bỏ dấu câu bao quanh).
     */
    @NonNull
    public String getDisplayText() {
        return displayText;
    }

    /**
     * Dạng chuẩn hóa dùng cho tra từ điển và kiểm tra trùng lặp trong Room DB.
     */
    @NonNull
    public String getNormalizedWord() {
        return normalizedWord;
    }

    /**
     * Vị trí bắt đầu (inclusive) của {@link #getDisplayText()} trong chuỗi nguồn.
     */
    public int getStartIndex() {
        return startIndex;
    }

    /**
     * Vị trí kết thúc (exclusive) của {@link #getDisplayText()} trong chuỗi nguồn.
     */
    public int getEndIndex() {
        return endIndex;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WordToken)) {
            return false;
        }
        WordToken wordToken = (WordToken) o;
        return startIndex == wordToken.startIndex
                && endIndex == wordToken.endIndex
                && displayText.equals(wordToken.displayText)
                && normalizedWord.equals(wordToken.normalizedWord);
    }

    @Override
    public int hashCode() {
        return Objects.hash(displayText, normalizedWord, startIndex, endIndex);
    }

    @NonNull
    @Override
    public String toString() {
        return "WordToken{"
                + "displayText='" + displayText + '\''
                + ", normalizedWord='" + normalizedWord + '\''
                + ", startIndex=" + startIndex
                + ", endIndex=" + endIndex
                + '}';
    }
}
