package com.dack.screentranslate.common.contract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.model.enums.CardType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Hợp đồng lưu từ vựng nhanh và ghi lịch sử dịch giữa phân hệ Overlay ({@code feature_overlay} - TV1)
 * và phân hệ Từ điển ({@code feature_dictionary} - TV3).
 */
public interface VocabSaveContract {

    /**
     * Chính sách xử lý khi từ đã tồn tại trong bộ thẻ mục tiêu (so khớp theo {@code normalized_word}).
     */
    enum DuplicatePolicy {
        /** Từ chối tạo mới và trả về thông tin Note đã tồn tại ({@link SaveResult.Status#DUPLICATE_FOUND}). */
        REJECT_WITH_EXISTING,
        /** Cập nhật metadata của Note hiện có nhưng giữ nguyên toàn bộ thẻ học và tiến độ SRS ({@link SaveResult.Status#UPDATED}). */
        UPDATE_EXISTING,
        /** Cho phép tạo thêm một Note mới trùng từ ({@link SaveResult.Status#SAVED}). */
        ALLOW_DUPLICATE
    }

    /**
     * Yêu cầu lưu nhanh một từ vựng mới (immutable), khởi tạo qua {@link Builder}.
     */
    final class QuickSaveRequest {

        @NonNull
        private final String word;

        @NonNull
        private final String meaning;

        @Nullable
        private final String deckId;

        @Nullable
        private final String phonetic;

        @Nullable
        private final String partOfSpeech;

        @Nullable
        private final String exampleSentence;

        @Nullable
        private final String exampleMeaning;

        @Nullable
        private final String audioUrl;

        @Nullable
        private final String imageUrl;

        @Nullable
        private final String flagId;

        @NonNull
        private final DuplicatePolicy duplicatePolicy;

        @NonNull
        private final Set<CardType> cardTypes;

        private QuickSaveRequest(@NonNull Builder builder) {
            this.word = builder.word;
            this.meaning = builder.meaning;
            this.deckId = builder.deckId;
            this.phonetic = builder.phonetic;
            this.partOfSpeech = builder.partOfSpeech;
            this.exampleSentence = builder.exampleSentence;
            this.exampleMeaning = builder.exampleMeaning;
            this.audioUrl = builder.audioUrl;
            this.imageUrl = builder.imageUrl;
            this.flagId = builder.flagId;
            this.duplicatePolicy = builder.duplicatePolicy;
            EnumSet<CardType> typesCopy = EnumSet.noneOf(CardType.class);
            for (CardType type : builder.cardTypes) {
                if (type != null) {
                    typesCopy.add(type);
                }
            }
            if (typesCopy.isEmpty()) {
                typesCopy.add(CardType.FRONT_TO_BACK);
            }
            this.cardTypes = Collections.unmodifiableSet(typesCopy);
        }

        @NonNull
        public String getWord() {
            return word;
        }

        @NonNull
        public String getMeaning() {
            return meaning;
        }

        @Nullable
        public String getDeckId() {
            return deckId;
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

        @Nullable
        public String getImageUrl() {
            return imageUrl;
        }

        @Nullable
        public String getFlagId() {
            return flagId;
        }

        @NonNull
        public DuplicatePolicy getDuplicatePolicy() {
            return duplicatePolicy;
        }

        /**
         * Tập các chiều học {@link CardType} cần sinh thẻ cho Note mới.
         * Mặc định là {@code {CardType.FRONT_TO_BACK}} và luôn không rỗng.
         */
        @NonNull
        public Set<CardType> getCardTypes() {
            return cardTypes;
        }

        /**
         * Tạo {@link Builder} mới sao chép toàn bộ cấu hình hiện tại (tiện đổi {@link DuplicatePolicy} khi thử lại).
         */
        @NonNull
        public Builder toBuilder() {
            return new Builder(word, meaning)
                    .deckId(deckId)
                    .phonetic(phonetic)
                    .partOfSpeech(partOfSpeech)
                    .exampleSentence(exampleSentence)
                    .exampleMeaning(exampleMeaning)
                    .audioUrl(audioUrl)
                    .imageUrl(imageUrl)
                    .flagId(flagId)
                    .duplicatePolicy(duplicatePolicy)
                    .cardTypes(cardTypes);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof QuickSaveRequest)) {
                return false;
            }
            QuickSaveRequest that = (QuickSaveRequest) o;
            return word.equals(that.word)
                    && meaning.equals(that.meaning)
                    && Objects.equals(deckId, that.deckId)
                    && Objects.equals(phonetic, that.phonetic)
                    && Objects.equals(partOfSpeech, that.partOfSpeech)
                    && Objects.equals(exampleSentence, that.exampleSentence)
                    && Objects.equals(exampleMeaning, that.exampleMeaning)
                    && Objects.equals(audioUrl, that.audioUrl)
                    && Objects.equals(imageUrl, that.imageUrl)
                    && Objects.equals(flagId, that.flagId)
                    && duplicatePolicy == that.duplicatePolicy
                    && cardTypes.equals(that.cardTypes);
        }

        @Override
        public int hashCode() {
            return Objects.hash(word, meaning, deckId, phonetic, partOfSpeech,
                    exampleSentence, exampleMeaning, audioUrl, imageUrl, flagId,
                    duplicatePolicy, cardTypes);
        }

        @NonNull
        @Override
        public String toString() {
            return "QuickSaveRequest{"
                    + "word='" + word + '\''
                    + ", deckId='" + deckId + '\''
                    + ", duplicatePolicy=" + duplicatePolicy
                    + ", cardTypes=" + cardTypes
                    + '}';
        }

        public static final class Builder {
            @NonNull
            private final String word;

            @NonNull
            private final String meaning;

            @Nullable
            private String deckId;

            @Nullable
            private String phonetic;

            @Nullable
            private String partOfSpeech;

            @Nullable
            private String exampleSentence;

            @Nullable
            private String exampleMeaning;

            @Nullable
            private String audioUrl;

            @Nullable
            private String imageUrl;

            @Nullable
            private String flagId;

            @NonNull
            private DuplicatePolicy duplicatePolicy = DuplicatePolicy.REJECT_WITH_EXISTING;

            @NonNull
            private Set<CardType> cardTypes = EnumSet.of(CardType.FRONT_TO_BACK);

            public Builder(@NonNull String word, @NonNull String meaning) {
                this.word = Objects.requireNonNull(word, "word must not be null");
                this.meaning = Objects.requireNonNull(meaning, "meaning must not be null");
            }

            @NonNull
            public Builder deckId(@Nullable String deckId) {
                this.deckId = deckId;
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
            public Builder imageUrl(@Nullable String imageUrl) {
                this.imageUrl = imageUrl;
                return this;
            }

            @NonNull
            public Builder flagId(@Nullable String flagId) {
                this.flagId = flagId;
                return this;
            }

            @NonNull
            public Builder duplicatePolicy(@Nullable DuplicatePolicy duplicatePolicy) {
                this.duplicatePolicy = duplicatePolicy != null
                        ? duplicatePolicy
                        : DuplicatePolicy.REJECT_WITH_EXISTING;
                return this;
            }

            /**
             * Thiết lập tập chiều học {@link CardType}. Nếu null hoặc rỗng sẽ quay về mặc định {@code {FRONT_TO_BACK}}.
             */
            @NonNull
            public Builder cardTypes(@Nullable Set<CardType> cardTypes) {
                EnumSet<CardType> copy = EnumSet.noneOf(CardType.class);
                if (cardTypes != null) {
                    for (CardType type : cardTypes) {
                        if (type != null) {
                            copy.add(type);
                        }
                    }
                }
                if (copy.isEmpty()) {
                    copy.add(CardType.FRONT_TO_BACK);
                }
                this.cardTypes = copy;
                return this;
            }

            @NonNull
            public Builder addCardType(@NonNull CardType cardType) {
                Objects.requireNonNull(cardType, "cardType must not be null");
                this.cardTypes.add(cardType);
                return this;
            }

            @NonNull
            public QuickSaveRequest build() {
                return new QuickSaveRequest(this);
            }
        }
    }

    /**
     * Kết quả trả về sau khi gọi {@link #saveQuickWord(QuickSaveRequest, SaveCallback)} (immutable).
     */
    final class SaveResult {

        public enum Status {
            SAVED,
            UPDATED,
            DUPLICATE_FOUND
        }

        @NonNull
        private final Status status;

        @NonNull
        private final String noteId;

        @NonNull
        private final String deckId;

        @NonNull
        private final List<String> createdCardIds;

        public SaveResult(@NonNull Status status,
                          @NonNull String noteId,
                          @NonNull String deckId,
                          @Nullable List<String> createdCardIds) {
            this.status = Objects.requireNonNull(status, "status must not be null");
            this.noteId = Objects.requireNonNull(noteId, "noteId must not be null");
            this.deckId = Objects.requireNonNull(deckId, "deckId must not be null");
            if (createdCardIds == null || createdCardIds.isEmpty()) {
                this.createdCardIds = Collections.emptyList();
            } else {
                List<String> copy = new ArrayList<>(createdCardIds.size());
                for (String cardId : createdCardIds) {
                    if (cardId != null) {
                        copy.add(cardId);
                    }
                }
                this.createdCardIds = Collections.unmodifiableList(copy);
            }
        }

        @NonNull
        public static SaveResult saved(@NonNull String noteId,
                                       @NonNull String deckId,
                                       @Nullable List<String> createdCardIds) {
            return new SaveResult(Status.SAVED, noteId, deckId, createdCardIds);
        }

        @NonNull
        public static SaveResult updated(@NonNull String noteId, @NonNull String deckId) {
            return new SaveResult(Status.UPDATED, noteId, deckId, Collections.emptyList());
        }

        @NonNull
        public static SaveResult duplicateFound(@NonNull String existingNoteId,
                                                @NonNull String existingDeckId) {
            return new SaveResult(Status.DUPLICATE_FOUND, existingNoteId, existingDeckId, Collections.emptyList());
        }

        @NonNull
        public Status getStatus() {
            return status;
        }

        @NonNull
        public String getNoteId() {
            return noteId;
        }

        @NonNull
        public String getDeckId() {
            return deckId;
        }

        @NonNull
        public List<String> getCreatedCardIds() {
            return createdCardIds;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof SaveResult)) {
                return false;
            }
            SaveResult that = (SaveResult) o;
            return status == that.status
                    && noteId.equals(that.noteId)
                    && deckId.equals(that.deckId)
                    && createdCardIds.equals(that.createdCardIds);
        }

        @Override
        public int hashCode() {
            return Objects.hash(status, noteId, deckId, createdCardIds);
        }

        @NonNull
        @Override
        public String toString() {
            return "SaveResult{"
                    + "status=" + status
                    + ", noteId='" + noteId + '\''
                    + ", deckId='" + deckId + '\''
                    + ", createdCardIds=" + createdCardIds
                    + '}';
        }
    }

    /**
     * Dữ liệu ghi nhận một lượt dịch vào bảng lịch sử dịch cục bộ ({@code translation_history}).
     */
    final class TranslationLogRequest {

        @NonNull
        private final String sourceText;

        @NonNull
        private final String translatedText;

        @NonNull
        private final String sourceLang;

        @NonNull
        private final String targetLang;

        public TranslationLogRequest(@NonNull String sourceText,
                                     @NonNull String translatedText,
                                     @NonNull String sourceLang,
                                     @NonNull String targetLang) {
            this.sourceText = Objects.requireNonNull(sourceText, "sourceText must not be null");
            this.translatedText = Objects.requireNonNull(translatedText, "translatedText must not be null");
            this.sourceLang = Objects.requireNonNull(sourceLang, "sourceLang must not be null");
            this.targetLang = Objects.requireNonNull(targetLang, "targetLang must not be null");
        }

        @NonNull
        public String getSourceText() {
            return sourceText;
        }

        @NonNull
        public String getTranslatedText() {
            return translatedText;
        }

        @NonNull
        public String getSourceLang() {
            return sourceLang;
        }

        @NonNull
        public String getTargetLang() {
            return targetLang;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof TranslationLogRequest)) {
                return false;
            }
            TranslationLogRequest that = (TranslationLogRequest) o;
            return sourceText.equals(that.sourceText)
                    && translatedText.equals(that.translatedText)
                    && sourceLang.equals(that.sourceLang)
                    && targetLang.equals(that.targetLang);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sourceText, translatedText, sourceLang, targetLang);
        }

        @NonNull
        @Override
        public String toString() {
            return "TranslationLogRequest{"
                    + "sourceLang='" + sourceLang + '\''
                    + ", targetLang='" + targetLang + '\''
                    + ", sourceTextLength=" + sourceText.length()
                    + '}';
        }
    }

    /**
     * Callback cho thao tác lưu từ vựng nhanh.
     */
    interface SaveCallback {
        void onSuccess(@NonNull SaveResult result);

        void onError(@NonNull Exception e);
    }

    /**
     * Callback kiểm tra từ đã được lưu trong từ điển cá nhân hay chưa.
     */
    interface ExistsCallback {
        void onResult(boolean exists, @Nullable String existingNoteId, @Nullable String existingDeckId);

        void onError(@NonNull Exception e);
    }

    /**
     * Lưu nhanh một từ vựng vào từ điển cá nhân (tự tạo Default Deck nếu {@code deckId} null/rỗng).
     */
    void saveQuickWord(@NonNull QuickSaveRequest request, @NonNull SaveCallback callback);

    /**
     * Kiểm tra một từ đã được lưu hay chưa (trong {@code deckId} cụ thể nếu không null,
     * hoặc trên toàn bộ các bộ thẻ của người dùng hiện tại nếu {@code deckId} là null).
     */
    void isWordSaved(@NonNull String word,
                     @Nullable String deckId,
                     @NonNull ExistsCallback callback);

    /**
     * Ghi nhận một bản dịch vào lịch sử dịch cục bộ trên thiết bị (có chống lưu trùng liên tiếp).
     */
    void logTranslationHistory(@NonNull TranslationLogRequest request);
}
