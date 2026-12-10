package com.dack.screentranslate.feature_dictionary;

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
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.google.firebase.Timestamp;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Pure JVM JUnit 4 unit tests for {@link DictionaryEntityMapper}.
 */
public class DictionaryEntityMapperTest {

    @Test
    public void timestampConversions_preserveMillisecondPrecisionAndNulls() {
        long millis = 1_735_689_601_789L;
        Timestamp ts = DictionaryEntityMapper.toTimestamp(millis);

        assertEquals(millis, DictionaryEntityMapper.toEpochMillis(ts, -1L));
        assertEquals(Long.valueOf(millis), DictionaryEntityMapper.toEpochMillisNullable(ts));
        assertEquals(millis, DictionaryEntityMapper.toEpochMillis(new Timestamp(1_735_689_601L, 789_999_999), -1L));

        assertEquals(42L, DictionaryEntityMapper.toEpochMillis(null, 42L));
        assertNull(DictionaryEntityMapper.toEpochMillisNullable(null));
        assertNull(DictionaryEntityMapper.toTimestampNullable(null));
        assertEquals(0L, DictionaryEntityMapper.toEpochMillis(DictionaryEntityMapper.toTimestamp(0L), -1L));
    }

    @Test
    public void deckRoundTrip_preservesAllFieldsAndSyncStatus() {
        long createdMillis = 1_700_000_123_456L;
        Deck model = new Deck(
                "deck_1",
                "user_1",
                "deck_root",
                "IELTS Writing",
                "Academic vocabulary",
                new Timestamp(new Date(createdMillis))
        );

        DeckEntity entity = DictionaryEntityMapper.toEntity(model, SyncStatus.PENDING_UPSERT);
        assertEquals("deck_1", entity.getId());
        assertEquals("user_1", entity.getUserId());
        assertEquals("deck_root", entity.getParentDeckId());
        assertEquals("IELTS Writing", entity.getName());
        assertEquals("Academic vocabulary", entity.getDescription());
        assertEquals(createdMillis, entity.getCreatedAt());
        assertEquals(createdMillis, entity.getUpdatedAt());
        assertEquals(SyncStatus.PENDING_UPSERT, entity.getSyncStatus());

        Deck roundTripped = DictionaryEntityMapper.toModel(entity);
        assertEquals(model.getId(), roundTripped.getId());
        assertEquals(model.getUserId(), roundTripped.getUserId());
        assertEquals(model.getParentDeckId(), roundTripped.getParentDeckId());
        assertEquals(model.getName(), roundTripped.getName());
        assertEquals(model.getDescription(), roundTripped.getDescription());
        assertNotNull(roundTripped.getCreatedAt());
        assertEquals(createdMillis, DictionaryEntityMapper.toEpochMillis(roundTripped.getCreatedAt(), -1L));
    }

    @Test
    public void deckRoundTrip_preservesNullableFieldsAsNull() {
        Deck rootDeck = new Deck(
                "deck_root",
                "user_1",
                null,
                "Từ đã lưu",
                null,
                null
        );

        DeckEntity entity = DictionaryEntityMapper.toEntity(rootDeck);
        assertNull(entity.getParentDeckId());
        assertNull(entity.getDescription());
        assertEquals(SyncStatus.SYNCED, entity.getSyncStatus());
        assertEquals(entity.getCreatedAt(), entity.getUpdatedAt());

        Deck roundTripped = DictionaryEntityMapper.toModel(entity);
        assertNull(roundTripped.getParentDeckId());
        assertNull(roundTripped.getDescription());
        assertNotNull(roundTripped.getCreatedAt());
    }

    @Test
    public void noteRoundTrip_preservesAllFieldsAndComputesNormalizedWord() {
        long createdMillis = 1_710_000_000_321L;
        long updatedMillis = 1_710_000_999_654L;

        Note note = new Note(
                "note_1",
                "deck_1",
                "  Well-Known   Phrase  ",
                "/ˌwel ˈnəʊn/",
                "adjective",
                "cụm từ nổi tiếng",
                "This is a well-known phrase.",
                "Đây là một cụm từ nổi tiếng.",
                "https://cdn.example.com/audio.mp3",
                "https://cdn.example.com/img.png",
                new Timestamp(new Date(createdMillis)),
                new Timestamp(new Date(updatedMillis))
        );

        NoteEntity entity = DictionaryEntityMapper.toEntity(note, SyncStatus.PENDING_UPSERT);
        assertEquals("note_1", entity.getId());
        assertEquals("deck_1", entity.getDeckId());
        assertEquals("  Well-Known   Phrase  ", entity.getWord());
        assertEquals("well-known phrase", entity.getNormalizedWord());
        assertEquals("/ˌwel ˈnəʊn/", entity.getPhonetic());
        assertEquals("adjective", entity.getPartOfSpeech());
        assertEquals("cụm từ nổi tiếng", entity.getMeaning());
        assertEquals("This is a well-known phrase.", entity.getExampleSentence());
        assertEquals("Đây là một cụm từ nổi tiếng.", entity.getExampleMeaning());
        assertEquals("https://cdn.example.com/audio.mp3", entity.getAudioUrl());
        assertEquals("https://cdn.example.com/img.png", entity.getImageUrl());
        assertEquals(createdMillis, entity.getCreatedAt());
        assertEquals(updatedMillis, entity.getUpdatedAt());
        assertEquals(SyncStatus.PENDING_UPSERT, entity.getSyncStatus());

        Note roundTripped = DictionaryEntityMapper.toModel(entity);
        assertEquals(note.getId(), roundTripped.getId());
        assertEquals(note.getDeckId(), roundTripped.getDeckId());
        assertEquals(note.getWord(), roundTripped.getWord());
        assertEquals(note.getPhonetic(), roundTripped.getPhonetic());
        assertEquals(note.getPartOfSpeech(), roundTripped.getPartOfSpeech());
        assertEquals(note.getMeaning(), roundTripped.getMeaning());
        assertEquals(note.getExampleSentence(), roundTripped.getExampleSentence());
        assertEquals(note.getExampleMeaning(), roundTripped.getExampleMeaning());
        assertEquals(note.getAudioUrl(), roundTripped.getAudioUrl());
        assertEquals(note.getImageUrl(), roundTripped.getImageUrl());
        assertEquals(createdMillis, DictionaryEntityMapper.toEpochMillis(roundTripped.getCreatedAt(), -1L));
        assertEquals(updatedMillis, DictionaryEntityMapper.toEpochMillis(roundTripped.getUpdatedAt(), -1L));
    }

    @Test
    public void noteRoundTrip_preservesNullableFieldsAsNull() {
        Note note = new Note(
                "note_2",
                "deck_1",
                "Apple",
                null,
                null,
                "quả táo",
                null,
                null,
                null,
                null,
                new Timestamp(new Date(1_700_000_000_000L)),
                null
        );

        NoteEntity entity = DictionaryEntityMapper.toEntity(note);
        assertEquals("apple", entity.getNormalizedWord());
        assertNull(entity.getPhonetic());
        assertNull(entity.getPartOfSpeech());
        assertNull(entity.getExampleSentence());
        assertNull(entity.getExampleMeaning());
        assertNull(entity.getAudioUrl());
        assertNull(entity.getImageUrl());
        assertEquals(entity.getCreatedAt(), entity.getUpdatedAt());

        Note roundTripped = DictionaryEntityMapper.toModel(entity);
        assertNull(roundTripped.getPhonetic());
        assertNull(roundTripped.getPartOfSpeech());
        assertNull(roundTripped.getExampleSentence());
        assertNull(roundTripped.getExampleMeaning());
        assertNull(roundTripped.getAudioUrl());
        assertNull(roundTripped.getImageUrl());
    }

    @Test
    public void cardRoundTrip_newCardPreservesNullableSrsFields() {
        long dueMillis = 1_720_000_000_555L;
        Card newCard = new Card(
                "card_1",
                "note_1",
                "deck_1",
                null,
                CardType.FRONT_TO_BACK,
                CardStatus.NEW,
                null,
                false,
                0,
                null,
                new Timestamp(new Date(dueMillis))
        );

        CardEntity entity = DictionaryEntityMapper.toEntity(newCard, SyncStatus.PENDING_UPSERT);
        assertEquals("card_1", entity.getId());
        assertEquals("note_1", entity.getNoteId());
        assertEquals("deck_1", entity.getDeckId());
        assertNull(entity.getFlagId());
        assertEquals("FRONT_TO_BACK", entity.getCardType());
        assertEquals("NEW", entity.getStatus());
        assertNull(entity.getDifficulty());
        assertFalse(entity.isSuspended());
        assertEquals(0, entity.getInterval());
        assertNull(entity.getLastReviewedAt());
        assertEquals(dueMillis, entity.getDueDate());
        assertEquals(SyncStatus.PENDING_UPSERT, entity.getSyncStatus());

        Card roundTripped = DictionaryEntityMapper.toModel(entity);
        assertEquals(CardType.FRONT_TO_BACK, roundTripped.getCardType());
        assertEquals(CardStatus.NEW, roundTripped.getStatus());
        assertNull(roundTripped.getDifficulty());
        assertNull(roundTripped.getFlagId());
        assertNull(roundTripped.getLastReviewedAt());
        assertFalse(roundTripped.isSuspended());
        assertEquals(0, roundTripped.getInterval());
        assertEquals(dueMillis, DictionaryEntityMapper.toEpochMillis(roundTripped.getDueDate(), -1L));
    }

    @Test
    public void cardRoundTrip_reviewedCardPreservesFullSrsState() {
        long lastReviewedMillis = 1_725_000_111_222L;
        long dueMillis = 1_726_209_711_222L;

        Card reviewed = new Card(
                "card_2",
                "note_1",
                "deck_2",
                "flag_red",
                CardType.LISTENING,
                CardStatus.REVIEW,
                Difficulty.HARD,
                true,
                14,
                new Timestamp(new Date(lastReviewedMillis)),
                new Timestamp(new Date(dueMillis))
        );

        CardEntity entity = DictionaryEntityMapper.toEntity(reviewed);
        assertEquals("flag_red", entity.getFlagId());
        assertEquals("LISTENING", entity.getCardType());
        assertEquals("REVIEW", entity.getStatus());
        assertEquals("HARD", entity.getDifficulty());
        assertTrue(entity.isSuspended());
        assertEquals(14, entity.getInterval());
        assertEquals(Long.valueOf(lastReviewedMillis), entity.getLastReviewedAt());
        assertEquals(dueMillis, entity.getDueDate());

        Card roundTripped = DictionaryEntityMapper.toModel(entity);
        assertEquals("flag_red", roundTripped.getFlagId());
        assertEquals(CardType.LISTENING, roundTripped.getCardType());
        assertEquals(CardStatus.REVIEW, roundTripped.getStatus());
        assertEquals(Difficulty.HARD, roundTripped.getDifficulty());
        assertTrue(roundTripped.isSuspended());
        assertEquals(14, roundTripped.getInterval());
        assertEquals(Long.valueOf(lastReviewedMillis), DictionaryEntityMapper.toEpochMillisNullable(roundTripped.getLastReviewedAt()));
        assertEquals(dueMillis, DictionaryEntityMapper.toEpochMillis(roundTripped.getDueDate(), -1L));
    }

    @Test
    public void cardToModel_unknownOrMixedCaseEnumsFallbackSafely() {
        CardEntity invalidEntity = new CardEntity(
                "card_bad",
                "note_1",
                "deck_1",
                null,
                "UNKNOWN_TYPE",
                "INVALID_STATUS",
                "NOT_A_DIFFICULTY",
                false,
                3,
                null,
                1_700_000_000_000L,
                SyncStatus.SYNCED
        );

        Card invalidMapped = DictionaryEntityMapper.toModel(invalidEntity);
        assertEquals(CardType.FRONT_TO_BACK, invalidMapped.getCardType());
        assertEquals(CardStatus.NEW, invalidMapped.getStatus());
        assertNull(invalidMapped.getDifficulty());

        CardEntity lowerCaseEntity = new CardEntity(
                "card_lc",
                "note_1",
                "deck_1",
                null,
                " back_to_front ",
                " relearning ",
                " easy ",
                false,
                1,
                null,
                1_700_000_000_000L,
                SyncStatus.SYNCED
        );

        Card lowerMapped = DictionaryEntityMapper.toModel(lowerCaseEntity);
        assertEquals(CardType.BACK_TO_FRONT, lowerMapped.getCardType());
        assertEquals(CardStatus.RELEARNING, lowerMapped.getStatus());
        assertEquals(Difficulty.EASY, lowerMapped.getDifficulty());
    }

    @Test
    public void listHelpers_handleNullEmptyAndSkipNullElements() {
        assertTrue(DictionaryEntityMapper.toDeckEntities(null, SyncStatus.SYNCED).isEmpty());
        assertTrue(DictionaryEntityMapper.toNoteEntities(Collections.emptyList(), SyncStatus.SYNCED).isEmpty());
        assertTrue(DictionaryEntityMapper.toCardModels(null).isEmpty());

        Deck d = new Deck("d1", "u1", null, "Deck 1", null, new Timestamp(new Date(1000L)));
        List<DeckEntity> deckEntities = DictionaryEntityMapper.toDeckEntities(Arrays.asList(d, null), SyncStatus.SYNCED);
        assertEquals(1, deckEntities.size());
        assertEquals("d1", deckEntities.get(0).getId());

        List<Deck> decks = DictionaryEntityMapper.toDeckModels(Arrays.asList(deckEntities.get(0), null));
        assertEquals(1, decks.size());
        assertEquals("Deck 1", decks.get(0).getName());
    }
}
