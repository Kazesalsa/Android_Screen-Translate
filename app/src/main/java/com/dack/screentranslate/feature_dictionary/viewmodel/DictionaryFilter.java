package com.dack.screentranslate.feature_dictionary.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.model.enums.CardStatus;

import java.util.Objects;

/**
 * Bộ lọc tìm kiếm, phân loại và sắp xếp bất biến cho danh sách từ điển cá nhân.
 */
public final class DictionaryFilter {

    private static final DictionaryFilter EMPTY = new Builder().build();

    @Nullable
    private final String query;

    @Nullable
    private final String deckId;

    @Nullable
    private final String partOfSpeech;

    @Nullable
    private final CardStatus cardStatus;

    @Nullable
    private final String flagId;

    @NonNull
    private final SortMode sortMode;

    private DictionaryFilter(@NonNull Builder builder) {
        this.query = trimToNull(builder.query);
        this.deckId = trimToNull(builder.deckId);
        this.partOfSpeech = trimToNull(builder.partOfSpeech);
        this.cardStatus = builder.cardStatus;
        this.flagId = trimToNull(builder.flagId);
        this.sortMode = builder.sortMode != null ? builder.sortMode : SortMode.NEWEST;
    }

    /**
     * Trả về bộ lọc rỗng mặc định (không lọc, sắp xếp theo {@link SortMode#NEWEST}).
     */
    @NonNull
    public static DictionaryFilter empty() {
        return EMPTY;
    }

    @Nullable
    public String getQuery() {
        return query;
    }

    @Nullable
    public String getDeckId() {
        return deckId;
    }

    @Nullable
    public String getPartOfSpeech() {
        return partOfSpeech;
    }

    @Nullable
    public CardStatus getCardStatus() {
        return cardStatus;
    }

    @Nullable
    public String getFlagId() {
        return flagId;
    }

    @NonNull
    public SortMode getSortMode() {
        return sortMode;
    }

    /**
     * Kiểm tra xem người dùng có đang áp dụng tiêu chí tìm kiếm/lọc nào hay không.
     */
    public boolean hasActiveFilters() {
        return query != null
                || deckId != null
                || partOfSpeech != null
                || cardStatus != null
                || flagId != null;
    }

    @NonNull
    public Builder toBuilder() {
        return new Builder()
                .query(query)
                .deckId(deckId)
                .partOfSpeech(partOfSpeech)
                .cardStatus(cardStatus)
                .flagId(flagId)
                .sortMode(sortMode);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DictionaryFilter)) {
            return false;
        }
        DictionaryFilter that = (DictionaryFilter) o;
        return Objects.equals(query, that.query)
                && Objects.equals(deckId, that.deckId)
                && Objects.equals(partOfSpeech, that.partOfSpeech)
                && cardStatus == that.cardStatus
                && Objects.equals(flagId, that.flagId)
                && sortMode == that.sortMode;
    }

    @Override
    public int hashCode() {
        return Objects.hash(query, deckId, partOfSpeech, cardStatus, flagId, sortMode);
    }

    @NonNull
    @Override
    public String toString() {
        return "DictionaryFilter{"
                + "query='" + query + '\''
                + ", deckId='" + deckId + '\''
                + ", partOfSpeech='" + partOfSpeech + '\''
                + ", cardStatus=" + cardStatus
                + ", flagId='" + flagId + '\''
                + ", sortMode=" + sortMode
                + '}';
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static final class Builder {
        @Nullable
        private String query;

        @Nullable
        private String deckId;

        @Nullable
        private String partOfSpeech;

        @Nullable
        private CardStatus cardStatus;

        @Nullable
        private String flagId;

        @NonNull
        private SortMode sortMode = SortMode.NEWEST;

        public Builder() {
        }

        @NonNull
        public Builder query(@Nullable String query) {
            this.query = query;
            return this;
        }

        @NonNull
        public Builder deckId(@Nullable String deckId) {
            this.deckId = deckId;
            return this;
        }

        @NonNull
        public Builder partOfSpeech(@Nullable String partOfSpeech) {
            this.partOfSpeech = partOfSpeech;
            return this;
        }

        @NonNull
        public Builder cardStatus(@Nullable CardStatus cardStatus) {
            this.cardStatus = cardStatus;
            return this;
        }

        @NonNull
        public Builder flagId(@Nullable String flagId) {
            this.flagId = flagId;
            return this;
        }

        @NonNull
        public Builder sortMode(@Nullable SortMode sortMode) {
            this.sortMode = sortMode != null ? sortMode : SortMode.NEWEST;
            return this;
        }

        @NonNull
        public DictionaryFilter build() {
            return new DictionaryFilter(this);
        }
    }
}
