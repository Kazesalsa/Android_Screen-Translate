package com.dack.screentranslate.feature_dictionary.data.mapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Lớp ánh xạ 2 chiều an toàn giữa các model Cloud Firestore (common/model/{Deck, Note, Card})
 * và các thực thể Room cục bộ ({DeckEntity, NoteEntity, CardEntity}).
 */
public final class DictionaryEntityMapper {

    private DictionaryEntityMapper() {
        // Ngăn khởi tạo instance
    }

    // ==================== Timestamp <-> Epoch Millis ====================

    /**
     * Chuyển đổi Firebase Timestamp sang epoch millis; trả về fallbackMillis nếu timestamp null.
     */
    public static long toEpochMillis(@Nullable Timestamp timestamp, long fallbackMillis) {
        if (timestamp == null) {
            return fallbackMillis;
        }
        return timestamp.getSeconds() * 1000L + timestamp.getNanoseconds() / 1_000_000L;
    }

    /**
     * Chuyển đổi Firebase Timestamp sang epoch millis có thể null (dùng cho lastReviewedAt).
     */
    @Nullable
    public static Long toEpochMillisNullable(@Nullable Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        return timestamp.getSeconds() * 1000L + timestamp.getNanoseconds() / 1_000_000L;
    }

    /**
     * Chuyển đổi epoch millis sang Firebase Timestamp.
     */
    @NonNull
    public static Timestamp toTimestamp(long epochMillis) {
        return new Timestamp(new Date(epochMillis));
    }

    /**
     * Chuyển đổi epoch millis có thể null sang Firebase Timestamp.
     */
    @Nullable
    public static Timestamp toTimestampNullable(@Nullable Long epochMillis) {
        if (epochMillis == null) {
            return null;
        }
        return new Timestamp(new Date(epochMillis));
    }

    // ==================== Deck <-> DeckEntity ====================

    @NonNull
    public static DeckEntity toEntity(@NonNull Deck deck) {
        return toEntity(deck, SyncStatus.SYNCED);
    }

    @NonNull
    public static DeckEntity toEntity(@NonNull Deck deck, int syncStatus) {
        long createdAtMillis = toEpochMillis(deck.getCreatedAt(), System.currentTimeMillis());
        return buildDeckEntity(deck, createdAtMillis, createdAtMillis, syncStatus);
    }

    @NonNull
    public static DeckEntity toEntity(@NonNull Deck deck, long updatedAtMillis, int syncStatus) {
        long createdAtMillis = toEpochMillis(deck.getCreatedAt(), updatedAtMillis);
        return buildDeckEntity(deck, createdAtMillis, updatedAtMillis, syncStatus);
    }

    @NonNull
    private static DeckEntity buildDeckEntity(@NonNull Deck deck,
                                              long createdAtMillis,
                                              long updatedAtMillis,
                                              int syncStatus) {
        return new DeckEntity(
                nonNullOrEmpty(deck.getId()),
                nonNullOrEmpty(deck.getUserId()),
                deck.getParentDeckId(),
                nonNullOrEmpty(deck.getName()),
                deck.getDescription(),
                createdAtMillis,
                updatedAtMillis,
                syncStatus
        );
    }

    @NonNull
    public static Deck toModel(@NonNull DeckEntity entity) {
        return new Deck(
                entity.getId(),
                entity.getUserId(),
                entity.getParentDeckId(),
                entity.getName(),
                entity.getDescription(),
                toTimestamp(entity.getCreatedAt())
        );
    }

    @NonNull
    public static List<DeckEntity> toDeckEntities(@Nullable List<Deck> decks, int syncStatus) {
        if (decks == null || decks.isEmpty()) {
            return Collections.emptyList();
        }
        List<DeckEntity> result = new ArrayList<>(decks.size());
        for (Deck deck : decks) {
            if (deck != null) {
                result.add(toEntity(deck, syncStatus));
            }
        }
        return result;
    }

    @NonNull
    public static List<Deck> toDeckModels(@Nullable List<DeckEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        List<Deck> result = new ArrayList<>(entities.size());
        for (DeckEntity entity : entities) {
            if (entity != null) {
                result.add(toModel(entity));
            }
        }
        return result;
    }

    // ==================== Note <-> NoteEntity ====================

    @NonNull
    public static NoteEntity toEntity(@NonNull Note note) {
        return toEntity(note, SyncStatus.SYNCED);
    }

    @NonNull
    public static NoteEntity toEntity(@NonNull Note note, int syncStatus) {
        long now = System.currentTimeMillis();
        long createdAtMillis = toEpochMillis(note.getCreatedAt(), now);
        long updatedAtMillis = toEpochMillis(note.getUpdatedAt(), createdAtMillis);
        String word = nonNullOrEmpty(note.getWord());
        String normalizedWord = WordTokenizer.normalizeWord(word);
        return new NoteEntity(
                nonNullOrEmpty(note.getId()),
                nonNullOrEmpty(note.getDeckId()),
                word,
                normalizedWord,
                note.getPhonetic(),
                note.getPartOfSpeech(),
                nonNullOrEmpty(note.getMeaning()),
                note.getExampleSentence(),
                note.getExampleMeaning(),
                note.getAudioUrl(),
                note.getImageUrl(),
                createdAtMillis,
                updatedAtMillis,
                syncStatus
        );
    }

    @NonNull
    public static Note toModel(@NonNull NoteEntity entity) {
        return new Note(
                entity.getId(),
                entity.getDeckId(),
                entity.getWord(),
                entity.getPhonetic(),
                entity.getPartOfSpeech(),
                entity.getMeaning(),
                entity.getExampleSentence(),
                entity.getExampleMeaning(),
                entity.getAudioUrl(),
                entity.getImageUrl(),
                toTimestamp(entity.getCreatedAt()),
                toTimestamp(entity.getUpdatedAt())
        );
    }

    @NonNull
    public static List<NoteEntity> toNoteEntities(@Nullable List<Note> notes, int syncStatus) {
        if (notes == null || notes.isEmpty()) {
            return Collections.emptyList();
        }
        List<NoteEntity> result = new ArrayList<>(notes.size());
        for (Note note : notes) {
            if (note != null) {
                result.add(toEntity(note, syncStatus));
            }
        }
        return result;
    }

    @NonNull
    public static List<Note> toNoteModels(@Nullable List<NoteEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        List<Note> result = new ArrayList<>(entities.size());
        for (NoteEntity entity : entities) {
            if (entity != null) {
                result.add(toModel(entity));
            }
        }
        return result;
    }

    // ==================== Card <-> CardEntity ====================

    @NonNull
    public static CardEntity toEntity(@NonNull Card card) {
        return toEntity(card, SyncStatus.SYNCED);
    }

    @NonNull
    public static CardEntity toEntity(@NonNull Card card, int syncStatus) {
        long now = System.currentTimeMillis();
        CardType cardType = card.getCardType() != null ? card.getCardType() : CardType.FRONT_TO_BACK;
        CardStatus status = card.getStatus() != null ? card.getStatus() : CardStatus.NEW;
        Difficulty difficulty = card.getDifficulty();

        return new CardEntity(
                nonNullOrEmpty(card.getId()),
                nonNullOrEmpty(card.getNoteId()),
                nonNullOrEmpty(card.getDeckId()),
                card.getFlagId(),
                cardType.name(),
                status.name(),
                difficulty != null ? difficulty.name() : null,
                card.isSuspended(),
                card.isFlexible(),
                card.getFlexibleIntervalValue(),
                card.getFlexibleIntervalUnit(),
                card.getInterval(),
                toEpochMillisNullable(card.getLastReviewedAt()),
                toEpochMillis(card.getDueDate(), now),
                syncStatus
        );
    }

    @NonNull
    public static Card toModel(@NonNull CardEntity entity) {
        CardType cardType = CardType.fromValueOrDefault(entity.getCardType(), CardType.FRONT_TO_BACK);
        CardStatus status = CardStatus.fromValueOrDefault(entity.getStatus(), CardStatus.NEW);
        Difficulty difficulty = Difficulty.fromValue(entity.getDifficulty());

        return new Card(
                entity.getId(),
                entity.getNoteId(),
                entity.getDeckId(),
                entity.getFlagId(),
                cardType,
                status,
                difficulty,
                entity.isSuspended(),
                entity.isFlexible(),
                entity.getFlexibleIntervalValue(),
                entity.getFlexibleIntervalUnit(),
                entity.getInterval(),
                toTimestampNullable(entity.getLastReviewedAt()),
                toTimestamp(entity.getDueDate())
        );
    }

    @NonNull
    public static List<CardEntity> toCardEntities(@Nullable List<Card> cards, int syncStatus) {
        if (cards == null || cards.isEmpty()) {
            return Collections.emptyList();
        }
        List<CardEntity> result = new ArrayList<>(cards.size());
        for (Card card : cards) {
            if (card != null) {
                result.add(toEntity(card, syncStatus));
            }
        }
        return result;
    }

    @NonNull
    public static List<Card> toCardModels(@Nullable List<CardEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return Collections.emptyList();
        }
        List<Card> result = new ArrayList<>(entities.size());
        for (CardEntity entity : entities) {
            if (entity != null) {
                result.add(toModel(entity));
            }
        }
        return result;
    }

    @NonNull
    private static String nonNullOrEmpty(@Nullable String value) {
        return value != null ? value : "";
    }
}
