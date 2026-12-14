package com.dack.screentranslate.feature_dictionary.domain.lookup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Kết quả tra cứu từ điển tổng hợp từ nhiều nguồn (Cache, Free Dictionary API, ML Kit Translate
 * và trạng thái đã lưu trong từ điển cá nhân). Bất biến (immutable), khởi tạo qua {@link Builder}.
 */
public final class LookupResponse {

    @NonNull
    private final String queriedWord;

    @NonNull
    private final String matchedWord;

    @NonNull
    private final String sourceLang;

    @NonNull
    private final String targetLang;

    @Nullable
    private final String phonetic;

    @Nullable
    private final String partOfSpeech;

    @Nullable
    private final String vietnameseMeaning;

    @Nullable
    private final String englishDefinition;

    @Nullable
    private final String exampleSentence;

    @Nullable
    private final String exampleMeaning;

    @Nullable
    private final String audioUrl;

    @NonNull
    private final List<DictionaryEntryDto.MeaningDto> meanings;

    private final boolean fromCache;
    private final boolean alreadySaved;

    @Nullable
    private final String existingNoteId;

    @Nullable
    private final String existingDeckId;

    private final boolean metadataFound;
    private final boolean translationFound;

    private LookupResponse(@NonNull Builder builder) {
        this.queriedWord = builder.queriedWord;
        this.matchedWord = builder.matchedWord != null && !builder.matchedWord.trim().isEmpty()
                ? builder.matchedWord.trim()
                : builder.queriedWord;
        this.sourceLang = builder.sourceLang;
        this.targetLang = builder.targetLang;
        this.phonetic = normalizeNullable(builder.phonetic);
        this.partOfSpeech = normalizeNullable(builder.partOfSpeech);
        this.vietnameseMeaning = normalizeNullable(builder.vietnameseMeaning);
        this.englishDefinition = normalizeNullable(builder.englishDefinition);
        this.exampleSentence = normalizeNullable(builder.exampleSentence);
        this.exampleMeaning = normalizeNullable(builder.exampleMeaning);
        this.audioUrl = normalizeNullable(builder.audioUrl);
        if (builder.meanings == null || builder.meanings.isEmpty()) {
            this.meanings = Collections.emptyList();
        } else {
            List<DictionaryEntryDto.MeaningDto> copy = new ArrayList<>(builder.meanings.size());
            for (DictionaryEntryDto.MeaningDto item : builder.meanings) {
                if (item != null) {
                    copy.add(item);
                }
            }
            this.meanings = Collections.unmodifiableList(copy);
        }
        this.fromCache = builder.fromCache;
        this.alreadySaved = builder.alreadySaved;
        this.existingNoteId = normalizeNullable(builder.existingNoteId);
        this.existingDeckId = normalizeNullable(builder.existingDeckId);
        this.metadataFound = builder.metadataFound;
        this.translationFound = builder.translationFound;
    }

    @NonNull
    public String getQueriedWord() {
        return queriedWord;
    }

    @NonNull
    public String getMatchedWord() {
        return matchedWord;
    }

    @NonNull
    public String getSourceLang() {
        return sourceLang;
    }

    @NonNull
    public String getTargetLang() {
        return targetLang;
    }

    @Nullable
    public String getPhonetic() {
        return phonetic;
    }

    @Nullable
    public String getPartOfSpeech() {
        return partOfSpeech;
    }

    @Nullable
    public String getVietnameseMeaning() {
        return vietnameseMeaning;
    }

    @Nullable
    public String getEnglishDefinition() {
        return englishDefinition;
    }

    @Nullable
    public String getExampleSentence() {
        return exampleSentence;
    }

    @Nullable
    public String getExampleMeaning() {
        return exampleMeaning;
    }

    @Nullable
    public String getAudioUrl() {
        return audioUrl;
    }

    @NonNull
    public List<DictionaryEntryDto.MeaningDto> getMeanings() {
        return meanings;
    }

    public boolean isFromCache() {
        return fromCache;
    }

    public boolean isAlreadySaved() {
        return alreadySaved;
    }

    @Nullable
    public String getExistingNoteId() {
        return existingNoteId;
    }

    @Nullable
    public String getExistingDeckId() {
        return existingDeckId;
    }

    public boolean isMetadataFound() {
        return metadataFound;
    }

    public boolean isTranslationFound() {
        return translationFound;
    }

    /**
     * Lấy nghĩa tốt nhất để điền sẵn vào form lưu nhanh (ưu tiên nghĩa tiếng Việt, fallback định nghĩa tiếng Anh).
     */
    @Nullable
    public String getBestDisplayMeaning() {
        return vietnameseMeaning != null ? vietnameseMeaning : englishDefinition;
    }

    @NonNull
    public Builder toBuilder() {
        return new Builder(queriedWord, sourceLang, targetLang)
                .matchedWord(matchedWord)
                .phonetic(phonetic)
                .partOfSpeech(partOfSpeech)
                .vietnameseMeaning(vietnameseMeaning)
                .englishDefinition(englishDefinition)
                .exampleSentence(exampleSentence)
                .exampleMeaning(exampleMeaning)
                .audioUrl(audioUrl)
                .meanings(meanings)
                .fromCache(fromCache)
                .alreadySaved(alreadySaved)
                .existingNoteId(existingNoteId)
                .existingDeckId(existingDeckId)
                .metadataFound(metadataFound)
                .translationFound(translationFound);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof LookupResponse)) {
            return false;
        }
        LookupResponse that = (LookupResponse) o;
        return fromCache == that.fromCache
                && alreadySaved == that.alreadySaved
                && metadataFound == that.metadataFound
                && translationFound == that.translationFound
                && queriedWord.equals(that.queriedWord)
                && matchedWord.equals(that.matchedWord)
                && sourceLang.equals(that.sourceLang)
                && targetLang.equals(that.targetLang)
                && Objects.equals(phonetic, that.phonetic)
                && Objects.equals(partOfSpeech, that.partOfSpeech)
                && Objects.equals(vietnameseMeaning, that.vietnameseMeaning)
                && Objects.equals(englishDefinition, that.englishDefinition)
                && Objects.equals(exampleSentence, that.exampleSentence)
                && Objects.equals(exampleMeaning, that.exampleMeaning)
                && Objects.equals(audioUrl, that.audioUrl)
                && meanings.equals(that.meanings)
                && Objects.equals(existingNoteId, that.existingNoteId)
                && Objects.equals(existingDeckId, that.existingDeckId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(queriedWord, matchedWord, sourceLang, targetLang, phonetic,
                partOfSpeech, vietnameseMeaning, englishDefinition, exampleSentence,
                exampleMeaning, audioUrl, meanings, fromCache, alreadySaved,
                existingNoteId, existingDeckId, metadataFound, translationFound);
    }

    @NonNull
    @Override
    public String toString() {
        return "LookupResponse{"
                + "queriedWord='" + queriedWord + '\''
                + ", matchedWord='" + matchedWord + '\''
                + ", fromCache=" + fromCache
                + ", alreadySaved=" + alreadySaved
                + ", metadataFound=" + metadataFound
                + ", translationFound=" + translationFound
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

    public static final class Builder {
        @NonNull
        private final String queriedWord;

        @Nullable
        private String matchedWord;

        @NonNull
        private final String sourceLang;

        @NonNull
        private final String targetLang;

        @Nullable
        private String phonetic;

        @Nullable
        private String partOfSpeech;

        @Nullable
        private String vietnameseMeaning;

        @Nullable
        private String englishDefinition;

        @Nullable
        private String exampleSentence;

        @Nullable
        private String exampleMeaning;

        @Nullable
        private String audioUrl;

        @Nullable
        private List<DictionaryEntryDto.MeaningDto> meanings;

        private boolean fromCache;
        private boolean alreadySaved;

        @Nullable
        private String existingNoteId;

        @Nullable
        private String existingDeckId;

        private boolean metadataFound;
        private boolean translationFound;

        public Builder(@NonNull String queriedWord,
                       @NonNull String sourceLang,
                       @NonNull String targetLang) {
            this.queriedWord = Objects.requireNonNull(queriedWord, "queriedWord must not be null");
            this.sourceLang = Objects.requireNonNull(sourceLang, "sourceLang must not be null");
            this.targetLang = Objects.requireNonNull(targetLang, "targetLang must not be null");
        }

        @NonNull
        public Builder matchedWord(@Nullable String matchedWord) {
            this.matchedWord = matchedWord;
            return this;
        }

        @NonNull
        public Builder phonetic(@Nullable String phonetic) {
            this.phonetic = phonetic;
            return this;
        }

        @NonNull
        public Builder partOfSpeech(@Nullable String partOfSpeech) {
            this.partOfSpeech = partOfSpeech;
            return this;
        }

        @NonNull
        public Builder vietnameseMeaning(@Nullable String vietnameseMeaning) {
            this.vietnameseMeaning = vietnameseMeaning;
            return this;
        }

        @NonNull
        public Builder englishDefinition(@Nullable String englishDefinition) {
            this.englishDefinition = englishDefinition;
            return this;
        }

        @NonNull
        public Builder exampleSentence(@Nullable String exampleSentence) {
            this.exampleSentence = exampleSentence;
            return this;
        }

        @NonNull
        public Builder exampleMeaning(@Nullable String exampleMeaning) {
            this.exampleMeaning = exampleMeaning;
            return this;
        }

        @NonNull
        public Builder audioUrl(@Nullable String audioUrl) {
            this.audioUrl = audioUrl;
            return this;
        }

        @NonNull
        public Builder meanings(@Nullable List<DictionaryEntryDto.MeaningDto> meanings) {
            this.meanings = meanings;
            return this;
        }

        @NonNull
        public Builder fromCache(boolean fromCache) {
            this.fromCache = fromCache;
            return this;
        }

        @NonNull
        public Builder alreadySaved(boolean alreadySaved) {
            this.alreadySaved = alreadySaved;
            return this;
        }

        @NonNull
        public Builder existingNoteId(@Nullable String existingNoteId) {
            this.existingNoteId = existingNoteId;
            return this;
        }

        @NonNull
        public Builder existingDeckId(@Nullable String existingDeckId) {
            this.existingDeckId = existingDeckId;
            return this;
        }

        @NonNull
        public Builder metadataFound(boolean metadataFound) {
            this.metadataFound = metadataFound;
            return this;
        }

        @NonNull
        public Builder translationFound(boolean translationFound) {
            this.translationFound = translationFound;
            return this;
        }

        @NonNull
        public LookupResponse build() {
            return new LookupResponse(this);
        }
    }
}
