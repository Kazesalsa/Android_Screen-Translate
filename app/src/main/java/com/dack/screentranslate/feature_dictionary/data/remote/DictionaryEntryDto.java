package com.dack.screentranslate.feature_dictionary.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * DTO bất biến biểu diễn kết quả tra cứu từ điển từ Free Dictionary API (hoặc từ {@code dictionary_cache}).
 * <p>
 * Thuần Java (không dùng class {@code android.*}) để dùng chung trên Android và JVM Unit Test.
 */
public final class DictionaryEntryDto {

    @NonNull
    private final String word;

    @Nullable
    private final String phonetic;

    @Nullable
    private final String audioUrl;

    @NonNull
    private final List<MeaningDto> meanings;

    public DictionaryEntryDto(@NonNull String word,
                              @Nullable String phonetic,
                              @Nullable String audioUrl,
                              @Nullable List<MeaningDto> meanings) {
        this.word = Objects.requireNonNull(word, "word must not be null");
        this.phonetic = normalizeNullable(phonetic);
        this.audioUrl = normalizeNullable(audioUrl);
        if (meanings == null || meanings.isEmpty()) {
            this.meanings = Collections.emptyList();
        } else {
            List<MeaningDto> copy = new ArrayList<>(meanings.size());
            for (MeaningDto meaning : meanings) {
                if (meaning != null) {
                    copy.add(meaning);
                }
            }
            this.meanings = Collections.unmodifiableList(copy);
        }
    }

    @NonNull
    public String getWord() {
        return word;
    }

    @Nullable
    public String getPhonetic() {
        return phonetic;
    }

    @Nullable
    public String getAudioUrl() {
        return audioUrl;
    }

    @NonNull
    public List<MeaningDto> getMeanings() {
        return meanings;
    }

    /**
     * Lấy từ loại chính (từ loại khác rỗng đầu tiên trong danh sách nghĩa).
     */
    @Nullable
    public String getPrimaryPartOfSpeech() {
        for (MeaningDto meaning : meanings) {
            if (meaning.getPartOfSpeech() != null) {
                return meaning.getPartOfSpeech();
            }
        }
        return null;
    }

    /**
     * Lấy định nghĩa chính (định nghĩa khác rỗng đầu tiên trong danh sách nghĩa).
     */
    @Nullable
    public String getPrimaryDefinition() {
        for (MeaningDto meaning : meanings) {
            if (!meaning.getDefinition().isEmpty()) {
                return meaning.getDefinition();
            }
        }
        return null;
    }

    /**
     * Lấy câu ví dụ chính (câu ví dụ khác rỗng đầu tiên trong danh sách nghĩa).
     */
    @Nullable
    public String getPrimaryExample() {
        for (MeaningDto meaning : meanings) {
            if (meaning.getExample() != null) {
                return meaning.getExample();
            }
        }
        return null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DictionaryEntryDto)) {
            return false;
        }
        DictionaryEntryDto that = (DictionaryEntryDto) o;
        return word.equals(that.word)
                && Objects.equals(phonetic, that.phonetic)
                && Objects.equals(audioUrl, that.audioUrl)
                && meanings.equals(that.meanings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(word, phonetic, audioUrl, meanings);
    }

    @NonNull
    @Override
    public String toString() {
        return "DictionaryEntryDto{"
                + "word='" + word + '\''
                + ", phonetic='" + phonetic + '\''
                + ", audioUrl='" + audioUrl + '\''
                + ", meaningsCount=" + meanings.size()
                + '}';
    }

    @Nullable
    private static String normalizeNullable(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Một mục định nghĩa cụ thể gắn kèm từ loại, câu ví dụ, đồng nghĩa và trái nghĩa (immutable).
     */
    public static final class MeaningDto {

        @Nullable
        private final String partOfSpeech;

        @NonNull
        private final String definition;

        @Nullable
        private final String example;

        @NonNull
        private final List<String> synonyms;

        @NonNull
        private final List<String> antonyms;

        public MeaningDto(@Nullable String partOfSpeech,
                          @NonNull String definition,
                          @Nullable String example,
                          @Nullable List<String> synonyms,
                          @Nullable List<String> antonyms) {
            this.partOfSpeech = normalizeNullable(partOfSpeech);
            this.definition = Objects.requireNonNull(definition, "definition must not be null").trim();
            this.example = normalizeNullable(example);
            this.synonyms = copyCleanList(synonyms);
            this.antonyms = copyCleanList(antonyms);
        }

        @Nullable
        public String getPartOfSpeech() {
            return partOfSpeech;
        }

        @NonNull
        public String getDefinition() {
            return definition;
        }

        @Nullable
        public String getExample() {
            return example;
        }

        @NonNull
        public List<String> getSynonyms() {
            return synonyms;
        }

        @NonNull
        public List<String> getAntonyms() {
            return antonyms;
        }

        @NonNull
        private static List<String> copyCleanList(@Nullable List<String> source) {
            if (source == null || source.isEmpty()) {
                return Collections.emptyList();
            }
            List<String> copy = new ArrayList<>(source.size());
            for (String item : source) {
                if (item != null) {
                    String trimmed = item.trim();
                    if (!trimmed.isEmpty()) {
                        copy.add(trimmed);
                    }
                }
            }
            return copy.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(copy);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof MeaningDto)) {
                return false;
            }
            MeaningDto that = (MeaningDto) o;
            return Objects.equals(partOfSpeech, that.partOfSpeech)
                    && definition.equals(that.definition)
                    && Objects.equals(example, that.example)
                    && synonyms.equals(that.synonyms)
                    && antonyms.equals(that.antonyms);
        }

        @Override
        public int hashCode() {
            return Objects.hash(partOfSpeech, definition, example, synonyms, antonyms);
        }

        @NonNull
        @Override
        public String toString() {
            return "MeaningDto{"
                    + "partOfSpeech='" + partOfSpeech + '\''
                    + ", definition='" + definition + '\''
                    + ", example='" + example + '\''
                    + '}';
        }
    }
}
