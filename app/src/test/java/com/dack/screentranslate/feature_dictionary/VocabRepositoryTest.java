package com.dack.screentranslate.feature_dictionary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.auth.UserSessionProvider;
import com.dack.screentranslate.feature_dictionary.data.local.dao.CardDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DeckDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.NoteDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.local.model.NoteWithCards;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryFilter;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;
import com.dack.screentranslate.feature_dictionary.viewmodel.SortMode;

import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Pure JVM JUnit 4 unit tests for {@link VocabRepository} using in-memory fake DAOs and fake {@link RemoteSyncGateway}.
 */
public class VocabRepositoryTest {

    private static final String TEST_USER_ID = "user_test_001";

    private FakeDeckDao deckDao;
    private FakeNoteDao noteDao;
    private FakeCardDao cardDao;
    private FakeRemoteSyncGateway syncGateway;
    private AtomicLong clock;
    private VocabRepository repository;

    @Before
    public void setUp() {
        deckDao = new FakeDeckDao();
        noteDao = new FakeNoteDao(deckDao);
        cardDao = new FakeCardDao(deckDao);
        syncGateway = new FakeRemoteSyncGateway();
        clock = new AtomicLong(1_700_000_000_000L);

        UserSessionProvider sessionProvider = new UserSessionProvider() {
            @NonNull
            @Override
            public String getCurrentUserId() {
                return TEST_USER_ID;
            }

            @Override
            public boolean isAuthenticated() {
                return true;
            }
        };

        repository = new VocabRepository(
                deckDao,
                noteDao,
                cardDao,
                syncGateway,
                sessionProvider,
                AppExecutors.immediate(),
                Runnable::run,
                clock::get
        );
    }

    // ==================== a. Auto Default Deck & Single NEW Card ====================

    @Test
    public void saveNoteWithPolicy_noDeckProvided_autoCreatesDefaultDeckAndSingleNewFrontToBackCard() {
        VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder("Apple", "quả táo")
                .phonetic("/ˈæp.əl/")
                .partOfSpeech("noun")
                .exampleSentence("I eat an apple.")
                .exampleMeaning("Tôi ăn một quả táo.")
                .build();

        ResultHolder<VocabRepository.SaveNoteOutcome> holder = new ResultHolder<>();
        repository.saveNoteWithPolicy(input, VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING, holder);

        assertNull(holder.error);
        assertNotNull(holder.data);
        assertEquals(VocabRepository.SaveNoteOutcome.Status.SAVED, holder.data.getStatus());

        // Kiểm tra Default Deck "Từ đã lưu" đã tự tạo và đẩy lên remote
        List<DeckEntity> decks = deckDao.getDecksByUserSync(TEST_USER_ID);
        assertEquals(1, decks.size());
        DeckEntity defaultDeck = decks.get(0);
        assertEquals(VocabRepository.DEFAULT_DECK_NAME, defaultDeck.getName());
        assertEquals(SyncStatus.SYNCED, defaultDeck.getSyncStatus());
        assertEquals(1, syncGateway.createdDecks.size());

        // Kiểm tra Note & đúng 1 Card FRONT_TO_BACK chuẩn NEW theo database.docx
        Note createdNote = holder.data.getNote();
        assertEquals(defaultDeck.getId(), createdNote.getDeckId());
        assertEquals("Apple", createdNote.getWord());

        List<Card> createdCards = holder.data.getCreatedCards();
        assertEquals(1, createdCards.size());
        Card card = createdCards.get(0);
        assertEquals(createdNote.getId(), card.getNoteId());
        assertEquals(defaultDeck.getId(), card.getDeckId());
        assertEquals(CardType.FRONT_TO_BACK, card.getCardType());
        assertEquals(CardStatus.NEW, card.getStatus());
        assertNull(card.getDifficulty());
        assertFalse(card.isSuspended());
        assertEquals(0, card.getInterval());
        assertNull(card.getLastReviewedAt());
        assertNotNull(card.getDueDate());
        assertEquals(1, syncGateway.createdNotesWithCards.size());

        // Khi gateway thành công, bản ghi trong Room được đánh dấu SYNCED
        NoteEntity storedNote = noteDao.getByIdSync(createdNote.getId());
        assertNotNull(storedNote);
        assertEquals("apple", storedNote.getNormalizedWord());
        assertEquals(SyncStatus.SYNCED, storedNote.getSyncStatus());
        CardEntity storedCard = cardDao.getByIdSync(card.getId());
        assertNotNull(storedCard);
        assertEquals(SyncStatus.SYNCED, storedCard.getSyncStatus());
    }

    // ==================== b. Multiple CardTypes ====================

    @Test
    public void saveNoteWithPolicy_multipleCardTypes_createsAllRequestedCards() {
        VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder("Study", "học tập")
                .cardTypes(EnumSet.of(CardType.FRONT_TO_BACK, CardType.BACK_TO_FRONT))
                .build();

        ResultHolder<VocabRepository.SaveNoteOutcome> holder = new ResultHolder<>();
        repository.saveNoteWithPolicy(input, VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING, holder);

        assertNull(holder.error);
        assertNotNull(holder.data);
        assertEquals(2, holder.data.getCreatedCards().size());

        Set<CardType> types = EnumSet.noneOf(CardType.class);
        for (Card c : holder.data.getCreatedCards()) {
            types.add(c.getCardType());
            assertEquals(CardStatus.NEW, c.getStatus());
            assertNull(c.getDifficulty());
            assertEquals(0, c.getInterval());
            assertNull(c.getLastReviewedAt());
        }
        assertEquals(EnumSet.of(CardType.FRONT_TO_BACK, CardType.BACK_TO_FRONT), types);
    }

    // ==================== c. All 3 DuplicatePolicies ====================

    @Test
    public void saveNoteWithPolicy_allThreeDuplicatePoliciesWorkAndProtectSrs() {
        Deck deck = createTestDeck("English");

        VocabRepository.NoteCreateInput firstInput = new VocabRepository.NoteCreateInput.Builder("Run", "chạy")
                .deckId(deck.getId())
                .phonetic("/rʌn/")
                .build();
        ResultHolder<VocabRepository.SaveNoteOutcome> first = new ResultHolder<>();
        repository.saveNoteWithPolicy(firstInput, VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING, first);
        assertEquals(VocabRepository.SaveNoteOutcome.Status.SAVED, first.data.getStatus());
        String originalNoteId = first.data.getNote().getId();
        String originalCardId = first.data.getCreatedCards().get(0).getId();

        // Giả lập TV4 (feature_anki) đã ôn tập thẻ và cập nhật tiến độ SRS
        CardEntity reviewedCard = cardDao.getByIdSync(originalCardId);
        assertNotNull(reviewedCard);
        reviewedCard.setStatus(CardStatus.REVIEW.name());
        reviewedCard.setDifficulty(Difficulty.HARD.name());
        reviewedCard.setInterval(12);
        reviewedCard.setLastReviewedAt(1_700_000_005_000L);
        reviewedCard.setDueDate(1_701_000_000_000L);
        cardDao.upsert(reviewedCard);

        // 1. REJECT_WITH_EXISTING (không phân biệt hoa/thường & khoảng trắng)
        VocabRepository.NoteCreateInput dupInput = new VocabRepository.NoteCreateInput.Builder("  RUN ", "chạy nhanh")
                .deckId(deck.getId())
                .exampleSentence("He runs every day.")
                .build();
        ResultHolder<VocabRepository.SaveNoteOutcome> rejected = new ResultHolder<>();
        repository.saveNoteWithPolicy(dupInput, VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING, rejected);
        assertNull(rejected.error);
        assertEquals(VocabRepository.SaveNoteOutcome.Status.DUPLICATE_FOUND, rejected.data.getStatus());
        assertEquals(originalNoteId, rejected.data.getNote().getId());
        assertTrue(rejected.data.getCreatedCards().isEmpty());
        assertEquals(1, noteDao.countAll());

        // 2. UPDATE_EXISTING: cập nhật metadata Note, giữ nguyên phonetic cũ (vì dupInput.phonetic == null) & bảo toàn SRS
        clock.addAndGet(5_000L);
        ResultHolder<VocabRepository.SaveNoteOutcome> updated = new ResultHolder<>();
        repository.saveNoteWithPolicy(dupInput, VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING, updated);
        assertNull(updated.error);
        assertEquals(VocabRepository.SaveNoteOutcome.Status.UPDATED, updated.data.getStatus());
        assertEquals(originalNoteId, updated.data.getNote().getId());
        assertEquals("chạy nhanh", updated.data.getNote().getMeaning());
        assertEquals("/rʌn/", updated.data.getNote().getPhonetic());
        assertEquals("He runs every day.", updated.data.getNote().getExampleSentence());
        assertEquals(1, syncGateway.updatedNoteMetadatas.size());

        // Tiến độ SRS của thẻ không bị thay đổi 1 bit nào
        CardEntity cardAfterUpdate = cardDao.getByIdSync(originalCardId);
        assertNotNull(cardAfterUpdate);
        assertEquals(CardStatus.REVIEW.name(), cardAfterUpdate.getStatus());
        assertEquals(Difficulty.HARD.name(), cardAfterUpdate.getDifficulty());
        assertEquals(12, cardAfterUpdate.getInterval());
        assertEquals(Long.valueOf(1_700_000_005_000L), cardAfterUpdate.getLastReviewedAt());
        assertEquals(1_701_000_000_000L, cardAfterUpdate.getDueDate());

        // 3. ALLOW_DUPLICATE: cho phép tạo Note thứ 2 cùng từ trong cùng Deck
        ResultHolder<VocabRepository.SaveNoteOutcome> allowed = new ResultHolder<>();
        repository.saveNoteWithPolicy(dupInput, VocabSaveContract.DuplicatePolicy.ALLOW_DUPLICATE, allowed);
        assertNull(allowed.error);
        assertEquals(VocabRepository.SaveNoteOutcome.Status.SAVED, allowed.data.getStatus());
        assertNotEquals(originalNoteId, allowed.data.getNote().getId());
        assertEquals(1, allowed.data.getCreatedCards().size());
        assertEquals(2, noteDao.countAll());
    }

    // ==================== d. Anki CardType Add & Remove Guards ====================

    @Test
    public void addAndRemoveCardType_enforcesNoDuplicateAndNeverRemovesLastCard() {
        VocabRepository.SaveNoteOutcome created = saveSimpleNote(null, "Book", "quyển sách");
        String noteId = created.getNote().getId();

        // Không được thêm trùng FRONT_TO_BACK
        ResultHolder<Card> dupAdd = new ResultHolder<>();
        repository.addCardTypeToNote(noteId, CardType.FRONT_TO_BACK, dupAdd);
        assertNotNull(dupAdd.error);
        assertTrue(dupAdd.error instanceof IllegalStateException);

        // Không được xóa khi chỉ còn 1 thẻ duy nhất
        ResultHolder<Void> removeLast = new ResultHolder<>();
        repository.removeCardTypeFromNote(noteId, CardType.FRONT_TO_BACK, removeLast);
        assertNotNull(removeLast.error);
        assertTrue(removeLast.error instanceof IllegalStateException);
        assertEquals(1, cardDao.getCardsByNoteIdSync(noteId).size());

        // Thêm chiều BACK_TO_FRONT thành công
        ResultHolder<Card> addedBack = new ResultHolder<>();
        repository.addCardTypeToNote(noteId, CardType.BACK_TO_FRONT, addedBack);
        assertNull(addedBack.error);
        assertNotNull(addedBack.data);
        assertEquals(CardType.BACK_TO_FRONT, addedBack.data.getCardType());
        assertEquals(CardStatus.NEW, addedBack.data.getStatus());
        assertEquals(2, cardDao.getCardsByNoteIdSync(noteId).size());
        assertEquals(1, syncGateway.createdCards.size());

        // Xóa chiều BACK_TO_FRONT khi có >= 2 thẻ -> thành công
        ResultHolder<Void> removedBack = new ResultHolder<>();
        repository.removeCardTypeFromNote(noteId, CardType.BACK_TO_FRONT, removedBack);
        assertNull(removedBack.error);
        assertEquals(1, cardDao.getCardsByNoteIdSync(noteId).size());
        assertEquals(1, syncGateway.deletedCardIds.size());
        assertEquals(addedBack.data.getId(), syncGateway.deletedCardIds.get(0));
    }

    // ==================== e. Move Note / Batch Move (SRS-Safe) ====================

    @Test
    public void moveNoteToDeck_updatesNoteAndCardsDeckIdWhilePreservingSrsFields() {
        Deck deckA = createTestDeck("Deck A");
        Deck deckB = createTestDeck("Deck B");
        VocabRepository.SaveNoteOutcome created = saveSimpleNote(deckA.getId(), "Bridge", "cây cầu");
        String noteId = created.getNote().getId();
        String cardId = created.getCreatedCards().get(0).getId();

        seedSrsProgress(cardId, CardStatus.REVIEW, Difficulty.EASY, 21, 1_700_000_111_000L, 1_702_000_000_000L);

        clock.addAndGet(10_000L);
        ResultHolder<Void> moveResult = new ResultHolder<>();
        repository.moveNoteToDeck(noteId, deckB.getId(), moveResult);

        assertNull(moveResult.error);
        assertEquals(deckB.getId(), noteDao.getByIdSync(noteId).getDeckId());
        assertEquals(1, syncGateway.movedSingleNoteCalls.size());
        assertEquals(deckB.getId(), syncGateway.movedSingleNoteCalls.get(0).newDeckId);

        CardEntity movedCard = cardDao.getByIdSync(cardId);
        assertNotNull(movedCard);
        assertEquals(deckB.getId(), movedCard.getDeckId());
        assertEquals(CardStatus.REVIEW.name(), movedCard.getStatus());
        assertEquals(Difficulty.EASY.name(), movedCard.getDifficulty());
        assertEquals(21, movedCard.getInterval());
        assertEquals(Long.valueOf(1_700_000_111_000L), movedCard.getLastReviewedAt());
        assertEquals(1_702_000_000_000L, movedCard.getDueDate());
    }

    @Test
    public void moveNotesToDeck_batchMovesAllNotesAndCardsWhilePreservingSrsFields() {
        Deck deckA = createTestDeck("Deck A");
        Deck deckB = createTestDeck("Deck B");
        VocabRepository.SaveNoteOutcome note1 = saveSimpleNote(deckA.getId(), "Cat", "con mèo");
        VocabRepository.SaveNoteOutcome note2 = saveSimpleNote(deckA.getId(), "Dog", "con chó");

        String card1Id = note1.getCreatedCards().get(0).getId();
        String card2Id = note2.getCreatedCards().get(0).getId();
        seedSrsProgress(card1Id, CardStatus.RELEARNING, Difficulty.AGAIN, 1, 1_700_000_222_000L, 1_700_100_000_000L);
        seedSrsProgress(card2Id, CardStatus.REVIEW, Difficulty.MEDIUM, 7, 1_700_000_333_000L, 1_700_700_000_000L);

        ResultHolder<Void> batchResult = new ResultHolder<>();
        repository.moveNotesToDeck(
                Arrays.asList(note1.getNote().getId(), note2.getNote().getId()),
                deckB.getId(),
                batchResult
        );

        assertNull(batchResult.error);
        assertEquals(1, syncGateway.movedBatchNoteCalls.size());
        assertEquals(2, syncGateway.movedBatchNoteCalls.get(0).noteIds.size());
        assertEquals(2, syncGateway.movedBatchNoteCalls.get(0).cardIds.size());
        assertEquals(deckB.getId(), noteDao.getByIdSync(note1.getNote().getId()).getDeckId());
        assertEquals(deckB.getId(), noteDao.getByIdSync(note2.getNote().getId()).getDeckId());

        CardEntity movedCard1 = cardDao.getByIdSync(card1Id);
        CardEntity movedCard2 = cardDao.getByIdSync(card2Id);
        assertEquals(deckB.getId(), movedCard1.getDeckId());
        assertEquals(CardStatus.RELEARNING.name(), movedCard1.getStatus());
        assertEquals(Difficulty.AGAIN.name(), movedCard1.getDifficulty());
        assertEquals(1, movedCard1.getInterval());
        assertEquals(Long.valueOf(1_700_000_222_000L), movedCard1.getLastReviewedAt());
        assertEquals(1_700_100_000_000L, movedCard1.getDueDate());

        assertEquals(deckB.getId(), movedCard2.getDeckId());
        assertEquals(CardStatus.REVIEW.name(), movedCard2.getStatus());
        assertEquals(Difficulty.MEDIUM.name(), movedCard2.getDifficulty());
        assertEquals(7, movedCard2.getInterval());
        assertEquals(Long.valueOf(1_700_000_333_000L), movedCard2.getLastReviewedAt());
        assertEquals(1_700_700_000_000L, movedCard2.getDueDate());
    }

    // ==================== f. Flag & Suspend (SRS-Safe) ====================

    @Test
    public void updateFlagAndSuspended_preservesSrsFieldsCompletely() {
        VocabRepository.SaveNoteOutcome created = saveSimpleNote(null, "Focus", "tập trung");
        String noteId = created.getNote().getId();
        String cardId = created.getCreatedCards().get(0).getId();

        seedSrsProgress(cardId, CardStatus.REVIEW, Difficulty.MEDIUM, 10, 1_700_000_500_000L, 1_700_999_000_000L);

        ResultHolder<Void> flagResult = new ResultHolder<>();
        repository.updateNoteCardsFlag(noteId, "flag_orange", flagResult);
        assertNull(flagResult.error);
        assertEquals(1, syncGateway.updatedFlagCalls.size());
        assertEquals("flag_orange", cardDao.getByIdSync(cardId).getFlagId());

        ResultHolder<Void> suspendResult = new ResultHolder<>();
        repository.setNoteCardsSuspended(noteId, true, suspendResult);
        assertNull(suspendResult.error);
        assertEquals(1, syncGateway.updatedSuspendedCalls.size());
        assertTrue(cardDao.getByIdSync(cardId).isSuspended());

        // Xác nhận tiến độ SRS nguyên vẹn 100%
        CardEntity after = cardDao.getByIdSync(cardId);
        assertEquals(CardStatus.REVIEW.name(), after.getStatus());
        assertEquals(Difficulty.MEDIUM.name(), after.getDifficulty());
        assertEquals(10, after.getInterval());
        assertEquals(Long.valueOf(1_700_000_500_000L), after.getLastReviewedAt());
        assertEquals(1_700_999_000_000L, after.getDueDate());

        // Xóa cờ (null) và bỏ tạm ẩn
        ResultHolder<Void> clearFlagResult = new ResultHolder<>();
        repository.updateNoteCardsFlag(noteId, "   ", clearFlagResult);
        assertNull(clearFlagResult.error);
        assertNull(cardDao.getByIdSync(cardId).getFlagId());

        ResultHolder<Void> unsuspendResult = new ResultHolder<>();
        repository.setNoteCardsSuspended(noteId, false, unsuspendResult);
        assertNull(unsuspendResult.error);
        assertFalse(cardDao.getByIdSync(cardId).isSuspended());
    }

    // ==================== g. Cascade Delete (Single, Batch & Offline Pending) ====================

    @Test
    public void deleteNoteCascade_deletesNoteAndChildCardsAndPushesCascade() {
        VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder("Ocean", "đại dương")
                .cardTypes(EnumSet.of(CardType.FRONT_TO_BACK, CardType.LISTENING))
                .build();
        ResultHolder<VocabRepository.SaveNoteOutcome> saved = new ResultHolder<>();
        repository.saveNoteWithPolicy(input, VocabSaveContract.DuplicatePolicy.ALLOW_DUPLICATE, saved);
        String noteId = saved.data.getNote().getId();
        assertEquals(2, cardDao.getCardsByNoteIdSync(noteId).size());

        ResultHolder<Void> deleteResult = new ResultHolder<>();
        repository.deleteNoteCascade(noteId, deleteResult);

        assertNull(deleteResult.error);
        assertNull(noteDao.getByIdSync(noteId));
        assertTrue(cardDao.getAllCardsByNoteIdSync(noteId).isEmpty());
        assertEquals(Collections.singletonList(noteId), syncGateway.deletedSingleNoteIds);
    }

    @Test
    public void deleteNotesCascade_batchDeletesAllNotesAndChildCardsAndPushesCascade() {
        VocabRepository.SaveNoteOutcome n1 = saveSimpleNote(null, "Sun", "mặt trời");
        VocabRepository.SaveNoteOutcome n2 = saveSimpleNote(null, "Moon", "mặt trăng");

        ResultHolder<Void> deleteBatch = new ResultHolder<>();
        repository.deleteNotesCascade(Arrays.asList(n1.getNote().getId(), n2.getNote().getId()), deleteBatch);

        assertNull(deleteBatch.error);
        assertNull(noteDao.getByIdSync(n1.getNote().getId()));
        assertNull(noteDao.getByIdSync(n2.getNote().getId()));
        assertTrue(cardDao.getAllCardsByNoteIdSync(n1.getNote().getId()).isEmpty());
        assertTrue(cardDao.getAllCardsByNoteIdSync(n2.getNote().getId()).isEmpty());
        assertEquals(1, syncGateway.deletedBatchNoteIds.size());
        assertEquals(2, syncGateway.deletedBatchNoteIds.get(0).size());
    }

    @Test
    public void deleteNoteCascade_whenOffline_marksPendingDeleteForRetryAndHidesFromQueries() {
        VocabRepository.SaveNoteOutcome created = saveSimpleNote(null, "Cloud", "đám mây");
        String noteId = created.getNote().getId();
        String cardId = created.getCreatedCards().get(0).getId();

        // Giả lập mất mạng -> remote push trả lỗi
        syncGateway.autoSucceed = false;

        ResultHolder<Void> deleteResult = new ResultHolder<>();
        repository.deleteNoteCascade(noteId, deleteResult);
        assertNull(deleteResult.error);

        // Bản ghi vẫn còn trong Room ở trạng thái PENDING_DELETE để flushPendingSync retry, nhưng bị ẩn khỏi query active
        assertEquals(SyncStatus.PENDING_DELETE, noteDao.getByIdSync(noteId).getSyncStatus());
        assertEquals(SyncStatus.PENDING_DELETE, cardDao.getByIdSync(cardId).getSyncStatus());
        assertTrue(cardDao.getCardsByNoteIdSync(noteId).isEmpty());
        assertNull(repository.findExistingNoteSync("Cloud", null));
    }

    // ==================== h. SQLite LIKE Wildcard Escaping ====================

    @Test
    public void observeDictionaryItems_escapesLikeWildcardsBackslashPercentUnderscore() {
        assertEquals("100\\%\\_a\\\\b", VocabRepository.escapeLikePattern("100%_a\\b"));

        DictionaryFilter filter = new DictionaryFilter.Builder()
                .query("  100%_A\\B  ")
                .deckId("deck_1")
                .partOfSpeech("noun")
                .cardStatus(CardStatus.REVIEW)
                .flagId("flag_1")
                .sortMode(SortMode.ALPHA_ASC)
                .build();

        repository.observeDictionaryItems(filter);

        assertEquals(TEST_USER_ID, noteDao.lastQueryUserId);
        assertEquals("deck_1", noteDao.lastQueryDeckId);
        assertEquals("noun", noteDao.lastQueryPos);
        assertEquals("REVIEW", noteDao.lastQueryCardStatus);
        assertEquals("flag_1", noteDao.lastQueryFlagId);
        assertEquals("100%_a\\b", noteDao.lastExactQuery);
        assertEquals("100\\%\\_a\\\\b%", noteDao.lastPrefixQuery);
        assertEquals("%100\\%\\_a\\\\b%", noteDao.lastContainsQuery);
        assertEquals("ALPHA_ASC", noteDao.lastSortMode);
    }

    @Test
    public void findExistingNoteSync_findsInDeckOrAcrossAllUserDecks() {
        Deck deckA = createTestDeck("Deck A");
        Deck deckB = createTestDeck("Deck B");
        VocabRepository.SaveNoteOutcome saved = saveSimpleNote(deckA.getId(), "Galaxy", "thiên hà");

        assertNotNull(repository.findExistingNoteSync("GALAXY", deckA.getId()));
        assertNull(repository.findExistingNoteSync("GALAXY", deckB.getId()));

        Note foundAny = repository.findExistingNoteSync("  galaxy  ", null);
        assertNotNull(foundAny);
        assertEquals(saved.getNote().getId(), foundAny.getId());
    }

    // ==================== Test Helpers ====================

    private Deck createTestDeck(@NonNull String name) {
        ResultHolder<Deck> holder = new ResultHolder<>();
        repository.createDeck(name, null, null, holder);
        assertNull(holder.error);
        assertNotNull(holder.data);
        return holder.data;
    }

    private VocabRepository.SaveNoteOutcome saveSimpleNote(@Nullable String deckId,
                                                           @NonNull String word,
                                                           @NonNull String meaning) {
        VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder(word, meaning)
                .deckId(deckId)
                .build();
        ResultHolder<VocabRepository.SaveNoteOutcome> holder = new ResultHolder<>();
        repository.saveNoteWithPolicy(input, VocabSaveContract.DuplicatePolicy.ALLOW_DUPLICATE, holder);
        assertNull(holder.error);
        assertNotNull(holder.data);
        return holder.data;
    }

    private void seedSrsProgress(@NonNull String cardId,
                                 @NonNull CardStatus status,
                                 @Nullable Difficulty difficulty,
                                 int interval,
                                 @Nullable Long lastReviewedAt,
                                 long dueDate) {
        CardEntity card = cardDao.getByIdSync(cardId);
        assertNotNull(card);
        card.setStatus(status.name());
        card.setDifficulty(difficulty != null ? difficulty.name() : null);
        card.setInterval(interval);
        card.setLastReviewedAt(lastReviewedAt);
        card.setDueDate(dueDate);
        cardDao.upsert(card);
    }

    private static final class ResultHolder<T> implements ResultCallback<T> {
        @Nullable
        T data;
        @Nullable
        Exception error;

        @Override
        public void onSuccess(@Nullable T data) {
            this.data = data;
        }

        @Override
        public void onError(@NonNull Exception e) {
            this.error = e;
        }
    }

    // ==================== In-Memory Fake DAOs & Gateway ====================

    private static final class FakeDeckDao implements DeckDao {
        private final Map<String, DeckEntity> store = new LinkedHashMap<>();

        @Override
        public LiveData<List<DeckWithNoteCount>> observeDecksWithNoteCount(@NonNull String userId) {
            return new LiveData<List<DeckWithNoteCount>>() {
            };
        }

        @Override
        public List<DeckEntity> getDecksByUserSync(@NonNull String userId) {
            List<DeckEntity> list = new ArrayList<>();
            for (DeckEntity d : store.values()) {
                if (userId.equals(d.getUserId()) && d.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    list.add(d);
                }
            }
            list.sort(Comparator.comparingLong(DeckEntity::getCreatedAt));
            return list;
        }

        @Nullable
        @Override
        public DeckEntity getByIdSync(@NonNull String deckId) {
            return store.get(deckId);
        }

        @Nullable
        @Override
        public DeckEntity findByNameSync(@NonNull String userId, @NonNull String name) {
            String target = name.trim().toLowerCase(Locale.ROOT);
            for (DeckEntity d : getDecksByUserSync(userId)) {
                if (d.getName().trim().toLowerCase(Locale.ROOT).equals(target)) {
                    return d;
                }
            }
            return null;
        }

        @Override
        public void upsert(@NonNull DeckEntity deck) {
            store.put(deck.getId(), deck);
        }

        @Override
        public void upsertAll(@NonNull List<DeckEntity> decks) {
            for (DeckEntity d : decks) {
                upsert(d);
            }
        }

        @Override
        public List<DeckEntity> getPendingSyncDecks(@NonNull String userId) {
            List<DeckEntity> out = new ArrayList<>();
            for (DeckEntity d : store.values()) {
                if (userId.equals(d.getUserId()) && d.getSyncStatus() != SyncStatus.SYNCED) {
                    out.add(d);
                }
            }
            return out;
        }

        @Override
        public List<String> getPendingSyncDeckIds(@NonNull String userId) {
            List<String> ids = new ArrayList<>();
            for (DeckEntity d : getPendingSyncDecks(userId)) {
                ids.add(d.getId());
            }
            return ids;
        }

        @Override
        public void markSynced(@NonNull String deckId) {
            DeckEntity d = store.get(deckId);
            if (d != null) {
                d.setSyncStatus(SyncStatus.SYNCED);
            }
        }

        @Override
        public void markSyncedBatch(@NonNull List<String> deckIds) {
            for (String id : deckIds) {
                markSynced(id);
            }
        }

        @Override
        public void markPendingDelete(@NonNull String deckId, long updatedAt) {
            DeckEntity d = store.get(deckId);
            if (d != null) {
                d.setSyncStatus(SyncStatus.PENDING_DELETE);
                d.setUpdatedAt(updatedAt);
            }
        }

        @Override
        public void deleteSyncedDecksNotIn(@NonNull String userId, @NonNull List<String> remoteIds) {
            Set<String> keep = new HashSet<>(remoteIds);
            store.values().removeIf(d -> userId.equals(d.getUserId())
                    && d.getSyncStatus() == SyncStatus.SYNCED
                    && !keep.contains(d.getId()));
        }

        @Override
        public void deleteAllSyncedDecksForUser(@NonNull String userId) {
            store.values().removeIf(d -> userId.equals(d.getUserId()) && d.getSyncStatus() == SyncStatus.SYNCED);
        }

        @Override
        public void deleteHardById(@NonNull String deckId) {
            store.remove(deckId);
        }
    }

    private static final class FakeNoteDao implements NoteDao {
        private final FakeDeckDao deckDao;
        private final Map<String, NoteEntity> store = new LinkedHashMap<>();

        String lastQueryUserId;
        String lastQueryDeckId;
        String lastQueryPos;
        String lastQueryCardStatus;
        String lastQueryFlagId;
        String lastExactQuery;
        String lastPrefixQuery;
        String lastContainsQuery;
        String lastSortMode;

        FakeNoteDao(FakeDeckDao deckDao) {
            this.deckDao = deckDao;
        }

        int countAll() {
            return store.size();
        }

        @Override
        public LiveData<List<DictionaryItemSummary>> observeDictionaryItems(@NonNull String userId,
                                                                            @Nullable String deckId,
                                                                            @Nullable String partOfSpeech,
                                                                            @Nullable String cardStatus,
                                                                            @Nullable String flagId,
                                                                            @Nullable String exactQuery,
                                                                            @Nullable String prefixQuery,
                                                                            @Nullable String containsQuery,
                                                                            @NonNull String sortMode) {
            this.lastQueryUserId = userId;
            this.lastQueryDeckId = deckId;
            this.lastQueryPos = partOfSpeech;
            this.lastQueryCardStatus = cardStatus;
            this.lastQueryFlagId = flagId;
            this.lastExactQuery = exactQuery;
            this.lastPrefixQuery = prefixQuery;
            this.lastContainsQuery = containsQuery;
            this.lastSortMode = sortMode;
            return new LiveData<List<DictionaryItemSummary>>() {
            };
        }

        @Override
        public LiveData<NoteWithCards> observeNoteWithCards(@NonNull String noteId) {
            return new LiveData<NoteWithCards>() {
            };
        }

        @Nullable
        @Override
        public NoteWithCards getNoteWithCardsSync(@NonNull String noteId) {
            NoteEntity n = store.get(noteId);
            if (n == null || n.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                return null;
            }
            return new NoteWithCards(n, Collections.emptyList());
        }

        @Nullable
        @Override
        public NoteEntity findByNormalizedWordAndDeckSync(@NonNull String normalizedWord, @NonNull String deckId) {
            for (NoteEntity n : store.values()) {
                if (deckId.equals(n.getDeckId())
                        && normalizedWord.equals(n.getNormalizedWord())
                        && n.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    return n;
                }
            }
            return null;
        }

        @Nullable
        @Override
        public NoteEntity findAnyByNormalizedWordForUserSync(@NonNull String userId, @NonNull String normalizedWord) {
            for (NoteEntity n : store.values()) {
                if (normalizedWord.equals(n.getNormalizedWord()) && n.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    DeckEntity d = deckDao.getByIdSync(n.getDeckId());
                    if (d != null && userId.equals(d.getUserId()) && d.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                        return n;
                    }
                }
            }
            return null;
        }

        @Override
        public void upsert(@NonNull NoteEntity note) {
            store.put(note.getId(), note);
        }

        @Override
        public void upsertAll(@NonNull List<NoteEntity> notes) {
            for (NoteEntity n : notes) {
                upsert(n);
            }
        }

        @Nullable
        @Override
        public NoteEntity getByIdSync(@NonNull String noteId) {
            return store.get(noteId);
        }

        @Override
        public List<NoteEntity> getByIdsSync(@NonNull List<String> noteIds) {
            List<NoteEntity> out = new ArrayList<>();
            for (String id : noteIds) {
                NoteEntity n = store.get(id);
                if (n != null) {
                    out.add(n);
                }
            }
            return out;
        }

        @Override
        public void updateDeckForNote(@NonNull String noteId, @NonNull String newDeckId, long updatedAt, int syncStatus) {
            NoteEntity n = store.get(noteId);
            if (n != null) {
                n.setDeckId(newDeckId);
                n.setUpdatedAt(updatedAt);
                n.setSyncStatus(syncStatus);
            }
        }

        @Override
        public void updateDeckForNotes(@NonNull List<String> noteIds, @NonNull String newDeckId, long updatedAt, int syncStatus) {
            for (String id : noteIds) {
                updateDeckForNote(id, newDeckId, updatedAt, syncStatus);
            }
        }

        @Override
        public void markPendingDelete(@NonNull String noteId, long updatedAt) {
            NoteEntity n = store.get(noteId);
            if (n != null) {
                n.setSyncStatus(SyncStatus.PENDING_DELETE);
                n.setUpdatedAt(updatedAt);
            }
        }

        @Override
        public void markPendingDeleteBatch(@NonNull List<String> noteIds, long updatedAt) {
            for (String id : noteIds) {
                markPendingDelete(id, updatedAt);
            }
        }

        @Override
        public void deleteHardById(@NonNull String noteId) {
            store.remove(noteId);
        }

        @Override
        public void deleteHardByIds(@NonNull List<String> noteIds) {
            for (String id : noteIds) {
                store.remove(id);
            }
        }

        @Override
        public List<NoteEntity> getPendingSyncNotes(@NonNull String userId) {
            List<NoteEntity> out = new ArrayList<>();
            for (NoteEntity n : store.values()) {
                DeckEntity d = deckDao.getByIdSync(n.getDeckId());
                if (d != null && userId.equals(d.getUserId()) && n.getSyncStatus() != SyncStatus.SYNCED) {
                    out.add(n);
                }
            }
            return out;
        }

        @Override
        public List<String> getPendingSyncNoteIds(@NonNull String userId) {
            List<String> ids = new ArrayList<>();
            for (NoteEntity n : getPendingSyncNotes(userId)) {
                ids.add(n.getId());
            }
            return ids;
        }

        @Override
        public void markSynced(@NonNull String noteId) {
            NoteEntity n = store.get(noteId);
            if (n != null) {
                n.setSyncStatus(SyncStatus.SYNCED);
            }
        }

        @Override
        public void markSyncedBatch(@NonNull List<String> noteIds) {
            for (String id : noteIds) {
                markSynced(id);
            }
        }

        @Override
        public void deleteSyncedNotesNotInForDecks(@NonNull List<String> deckIds, @NonNull List<String> remoteNoteIds) {
            Set<String> deckSet = new HashSet<>(deckIds);
            Set<String> keep = new HashSet<>(remoteNoteIds);
            store.values().removeIf(n -> deckSet.contains(n.getDeckId())
                    && n.getSyncStatus() == SyncStatus.SYNCED
                    && !keep.contains(n.getId()));
        }

        @Override
        public void deleteAllSyncedNotesForDecks(@NonNull List<String> deckIds) {
            Set<String> deckSet = new HashSet<>(deckIds);
            store.values().removeIf(n -> deckSet.contains(n.getDeckId()) && n.getSyncStatus() == SyncStatus.SYNCED);
        }
    }

    private static final class FakeCardDao implements CardDao {
        private final FakeDeckDao deckDao;
        private final Map<String, CardEntity> store = new LinkedHashMap<>();

        FakeCardDao(FakeDeckDao deckDao) {
            this.deckDao = deckDao;
        }

        @Override
        public void upsert(@NonNull CardEntity card) {
            store.put(card.getId(), card);
        }

        @Override
        public void upsertAll(@NonNull List<CardEntity> cards) {
            for (CardEntity c : cards) {
                upsert(c);
            }
        }

        @Nullable
        @Override
        public CardEntity getByIdSync(@NonNull String cardId) {
            return store.get(cardId);
        }

        @Override
        public List<CardEntity> getCardsByNoteIdSync(@NonNull String noteId) {
            List<CardEntity> out = new ArrayList<>();
            for (CardEntity c : store.values()) {
                if (noteId.equals(c.getNoteId()) && c.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    out.add(c);
                }
            }
            return out;
        }

        @Override
        public List<CardEntity> getAllCardsByNoteIdSync(@NonNull String noteId) {
            List<CardEntity> out = new ArrayList<>();
            for (CardEntity c : store.values()) {
                if (noteId.equals(c.getNoteId())) {
                    out.add(c);
                }
            }
            return out;
        }

        @Override
        public List<CardEntity> getCardsByNoteIdsSync(@NonNull List<String> noteIds) {
            Set<String> set = new HashSet<>(noteIds);
            List<CardEntity> out = new ArrayList<>();
            for (CardEntity c : store.values()) {
                if (set.contains(c.getNoteId()) && c.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    out.add(c);
                }
            }
            return out;
        }

        @Nullable
        @Override
        public CardEntity findByNoteIdAndCardTypeSync(@NonNull String noteId, @NonNull String cardType) {
            for (CardEntity c : getCardsByNoteIdSync(noteId)) {
                if (cardType.equals(c.getCardType())) {
                    return c;
                }
            }
            return null;
        }

        @Override
        public void updateDeckIdByNoteId(@NonNull String noteId, @NonNull String newDeckId, int syncStatus) {
            for (CardEntity c : store.values()) {
                if (noteId.equals(c.getNoteId()) && c.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    c.setDeckId(newDeckId);
                    c.setSyncStatus(syncStatus);
                }
            }
        }

        @Override
        public void updateDeckIdByNoteIds(@NonNull List<String> noteIds, @NonNull String newDeckId, int syncStatus) {
            for (String id : noteIds) {
                updateDeckIdByNoteId(id, newDeckId, syncStatus);
            }
        }

        @Override
        public void updateFlagByNoteId(@NonNull String noteId, @Nullable String flagId, int syncStatus) {
            for (CardEntity c : store.values()) {
                if (noteId.equals(c.getNoteId()) && c.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    c.setFlagId(flagId);
                    c.setSyncStatus(syncStatus);
                }
            }
        }

        @Override
        public void updateSuspendedByNoteId(@NonNull String noteId, boolean isSuspended, int syncStatus) {
            for (CardEntity c : store.values()) {
                if (noteId.equals(c.getNoteId()) && c.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                    c.setSuspended(isSuspended);
                    c.setSyncStatus(syncStatus);
                }
            }
        }

        @Override
        public void markPendingDeleteById(@NonNull String cardId) {
            CardEntity c = store.get(cardId);
            if (c != null) {
                c.setSyncStatus(SyncStatus.PENDING_DELETE);
            }
        }

        @Override
        public void markPendingDeleteByNoteId(@NonNull String noteId) {
            for (CardEntity c : store.values()) {
                if (noteId.equals(c.getNoteId())) {
                    c.setSyncStatus(SyncStatus.PENDING_DELETE);
                }
            }
        }

        @Override
        public void markPendingDeleteByNoteIds(@NonNull List<String> noteIds) {
            for (String id : noteIds) {
                markPendingDeleteByNoteId(id);
            }
        }

        @Override
        public void deleteById(@NonNull String cardId) {
            store.remove(cardId);
        }

        @Override
        public void deleteByIds(@NonNull List<String> cardIds) {
            for (String id : cardIds) {
                store.remove(id);
            }
        }

        @Override
        public void deleteByNoteId(@NonNull String noteId) {
            store.values().removeIf(c -> noteId.equals(c.getNoteId()));
        }

        @Override
        public List<CardEntity> getPendingSyncCards(@NonNull String userId) {
            List<CardEntity> out = new ArrayList<>();
            for (CardEntity c : store.values()) {
                DeckEntity d = deckDao.getByIdSync(c.getDeckId());
                if (d != null && userId.equals(d.getUserId()) && c.getSyncStatus() != SyncStatus.SYNCED) {
                    out.add(c);
                }
            }
            return out;
        }

        @Override
        public List<String> getPendingSyncCardIds(@NonNull String userId) {
            List<String> ids = new ArrayList<>();
            for (CardEntity c : getPendingSyncCards(userId)) {
                ids.add(c.getId());
            }
            return ids;
        }

        @Override
        public void markSynced(@NonNull String cardId) {
            CardEntity c = store.get(cardId);
            if (c != null) {
                c.setSyncStatus(SyncStatus.SYNCED);
            }
        }

        @Override
        public void markSyncedBatch(@NonNull List<String> cardIds) {
            for (String id : cardIds) {
                markSynced(id);
            }
        }

        @Override
        public void deleteSyncedCardsNotInForDecks(@NonNull List<String> deckIds, @NonNull List<String> remoteCardIds) {
            Set<String> deckSet = new HashSet<>(deckIds);
            Set<String> keep = new HashSet<>(remoteCardIds);
            store.values().removeIf(c -> deckSet.contains(c.getDeckId())
                    && c.getSyncStatus() == SyncStatus.SYNCED
                    && !keep.contains(c.getId()));
        }

        @Override
        public void deleteAllSyncedCardsForDecks(@NonNull List<String> deckIds) {
            Set<String> deckSet = new HashSet<>(deckIds);
            store.values().removeIf(c -> deckSet.contains(c.getDeckId()) && c.getSyncStatus() == SyncStatus.SYNCED);
        }
    }

    private static final class MoveCall {
        final List<String> noteIds;
        final String newDeckId;
        final List<String> cardIds;

        MoveCall(List<String> noteIds, String newDeckId, List<String> cardIds) {
            this.noteIds = new ArrayList<>(noteIds);
            this.newDeckId = newDeckId;
            this.cardIds = new ArrayList<>(cardIds);
        }
    }

    private static final class FakeRemoteSyncGateway implements RemoteSyncGateway {
        boolean autoSucceed = true;

        final List<Deck> createdDecks = new ArrayList<>();
        final List<Note> createdNotesWithCards = new ArrayList<>();
        final List<Note> updatedNoteMetadatas = new ArrayList<>();
        final List<MoveCall> movedSingleNoteCalls = new ArrayList<>();
        final List<MoveCall> movedBatchNoteCalls = new ArrayList<>();
        final List<Card> createdCards = new ArrayList<>();
        final List<String> deletedCardIds = new ArrayList<>();
        final List<List<String>> updatedFlagCalls = new ArrayList<>();
        final List<List<String>> updatedSuspendedCalls = new ArrayList<>();
        final List<String> deletedSingleNoteIds = new ArrayList<>();
        final List<List<String>> deletedBatchNoteIds = new ArrayList<>();

        private void complete(@Nullable SyncCallback callback) {
            if (callback == null) {
                return;
            }
            if (autoSucceed) {
                callback.onSuccess();
            } else {
                callback.onError(new IOException("Simulated offline"));
            }
        }

        @Override
        public void syncUserData(@NonNull String userId, @Nullable SyncCallback callback) {
            complete(callback);
        }

        @Override
        public void flushPendingOperations(@NonNull String userId, @Nullable SyncCallback callback) {
            complete(callback);
        }

        @Override
        public void startRealtimeSync(@NonNull String userId) {
        }

        @Override
        public void stopRealtimeSync() {
        }

        @Override
        public void pushCreateDeck(@NonNull Deck deck, @Nullable SyncCallback callback) {
            createdDecks.add(deck);
            complete(callback);
        }

        @Override
        public void pushCreateNoteWithCards(@NonNull Note note, @NonNull List<Card> cards, @Nullable SyncCallback callback) {
            createdNotesWithCards.add(note);
            complete(callback);
        }

        @Override
        public void pushUpdateNoteMetadata(@NonNull Note note, @Nullable SyncCallback callback) {
            updatedNoteMetadatas.add(note);
            complete(callback);
        }

        @Override
        public void pushMoveNoteToDeck(@NonNull String noteId,
                                       @NonNull String newDeckId,
                                       @NonNull List<String> cardIds,
                                       long updatedAtMillis,
                                       @Nullable SyncCallback callback) {
            movedSingleNoteCalls.add(new MoveCall(Collections.singletonList(noteId), newDeckId, cardIds));
            complete(callback);
        }

        @Override
        public void pushMoveNotesBatchToDeck(@NonNull List<String> noteIds,
                                             @NonNull String newDeckId,
                                             @NonNull List<String> cardIds,
                                             long updatedAtMillis,
                                             @Nullable SyncCallback callback) {
            movedBatchNoteCalls.add(new MoveCall(noteIds, newDeckId, cardIds));
            complete(callback);
        }

        @Override
        public void pushCreateCard(@NonNull Card card, @Nullable SyncCallback callback) {
            createdCards.add(card);
            complete(callback);
        }

        @Override
        public void pushDeleteCard(@NonNull String cardId, @Nullable SyncCallback callback) {
            deletedCardIds.add(cardId);
            complete(callback);
        }

        @Override
        public void pushUpdateCardsFlag(@NonNull List<String> cardIds, @Nullable String flagId, @Nullable SyncCallback callback) {
            updatedFlagCalls.add(new ArrayList<>(cardIds));
            complete(callback);
        }

        @Override
        public void pushUpdateCardsSuspended(@NonNull List<String> cardIds, boolean suspended, @Nullable SyncCallback callback) {
            updatedSuspendedCalls.add(new ArrayList<>(cardIds));
            complete(callback);
        }

        @Override
        public void pushDeleteNoteCascade(@NonNull String noteId, @Nullable SyncCallback callback) {
            deletedSingleNoteIds.add(noteId);
            complete(callback);
        }

        @Override
        public void pushDeleteNotesCascade(@NonNull List<String> noteIds, @Nullable SyncCallback callback) {
            deletedBatchNoteIds.add(new ArrayList<>(noteIds));
            complete(callback);
        }
    }
}
