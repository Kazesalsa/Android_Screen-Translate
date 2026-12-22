package com.dack.screentranslate.feature_anki;

import android.content.Context;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.data.remote.CardRemoteDataSource;
import com.dack.screentranslate.feature_anki.data.repository.CardRepository;
import com.dack.screentranslate.feature_anki.data.repository.DeckRepository;
import com.dack.screentranslate.feature_anki.data.repository.FlagRepository;
import com.dack.screentranslate.feature_anki.data.repository.NoteRepository;
import com.dack.screentranslate.feature_anki.data.repository.UserRepository;
import com.dack.screentranslate.feature_anki.srs.AnswerEvaluator;
import com.dack.screentranslate.feature_anki.srs.DeckStudyStats;
import com.dack.screentranslate.feature_anki.srs.SrsConfig;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.dack.screentranslate.feature_anki.srs.TypedAnswerEvaluation;
import com.dack.screentranslate.feature_anki.srs.TypedReviewResult;
import com.dack.screentranslate.feature_anki.worker.StudyReminderScheduler;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class AnkiBackendFacade {

    private static volatile AnkiBackendFacade instance;

    private final UserRepository userRepository;
    private final FlagRepository flagRepository;
    private final DeckRepository deckRepository;
    private final NoteRepository noteRepository;
    private final CardRepository cardRepository;
    private final StudyReminderScheduler reminderScheduler;

    public AnkiBackendFacade() {
        DeckRepository sharedDeckRepository = new DeckRepository();
        this.userRepository = new UserRepository();
        this.flagRepository = new FlagRepository();
        this.deckRepository = sharedDeckRepository;
        this.noteRepository = new NoteRepository();
        this.cardRepository = new CardRepository(
                new CardRemoteDataSource(),
                sharedDeckRepository,
                new SrsScheduler(),
                new AnswerEvaluator()
        );
        this.reminderScheduler = new StudyReminderScheduler();
    }

    public AnkiBackendFacade(UserRepository userRepository,
                             FlagRepository flagRepository,
                             DeckRepository deckRepository,
                             NoteRepository noteRepository,
                             CardRepository cardRepository,
                             StudyReminderScheduler reminderScheduler) {
        this.userRepository = userRepository;
        this.flagRepository = flagRepository;
        this.deckRepository = deckRepository;
        this.noteRepository = noteRepository;
        this.cardRepository = cardRepository;
        this.reminderScheduler = reminderScheduler;
    }

    public static AnkiBackendFacade getInstance() {
        if (instance == null) {
            synchronized (AnkiBackendFacade.class) {
                if (instance == null) {
                    instance = new AnkiBackendFacade();
                }
            }
        }
        return instance;
    }

    public void createUserWithDefaultFlags(User user, DataCallback<User> callback) {
        userRepository.createUserWithDefaultFlags(user, callback);
    }

    public void getUserById(String userId, DataCallback<User> callback) {
        userRepository.getUserById(userId, callback);
    }

    public void updateDailyLimits(String userId,
                                  int dailyNewLimit,
                                  int dailyReviewLimit,
                                  DataCallback<Void> callback) {
        userRepository.updateDailyLimits(userId, dailyNewLimit, dailyReviewLimit, callback);
    }

    public void updateSrsConfig(String userId,
                                SrsConfig config,
                                DataCallback<Void> callback) {
        userRepository.updateSrsConfig(userId, config, callback);
    }

    public void getFlagsByUser(String userId, DataCallback<List<Flag>> callback) {
        flagRepository.getFlagsByUser(userId, callback);
    }

    public void createFlag(Flag flag, DataCallback<Flag> callback) {
        flagRepository.createFlag(flag, callback);
    }

    public void updateFlag(Flag flag, DataCallback<Void> callback) {
        flagRepository.updateFlag(flag, callback);
    }

    public void deleteFlag(String flagId, DataCallback<Void> callback) {
        flagRepository.deleteFlag(flagId, callback);
    }

    public void createDeck(Deck deck, DataCallback<Deck> callback) {
        deckRepository.createDeck(deck, callback);
    }

    public void getDecksByUser(String userId, DataCallback<List<Deck>> callback) {
        deckRepository.getDecksByUser(userId, callback);
    }

    public void updateDeck(Deck deck, DataCallback<Void> callback) {
        deckRepository.updateDeck(deck, callback);
    }

    public void deleteDeck(String deckId, DataCallback<Void> callback) {
        deckRepository.deleteDeck(deckId, callback);
    }

    public void createNoteWithCards(Note note, List<CardType> cardTypes, DataCallback<Note> callback) {
        noteRepository.createNoteWithCards(note, cardTypes, callback);
    }

    public void getNotesByDeck(String deckId, DataCallback<List<Note>> callback) {
        noteRepository.getNotesByDeck(deckId, callback);
    }

    public void getNotesByDecks(List<String> deckIds, DataCallback<List<Note>> callback) {
        noteRepository.getNotesByDecks(deckIds, callback);
    }

    public void updateNote(Note note, DataCallback<Void> callback) {
        noteRepository.updateNote(note, callback);
    }

    public void deleteNoteCascade(String noteId, DataCallback<Void> callback) {
        noteRepository.deleteNoteCascade(noteId, callback);
    }

    public void getCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        cardRepository.getCardsByDeck(deckId, callback);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        cardRepository.getCardsByNote(noteId, callback);
    }

    public void getCardsByFlag(String flagId, DataCallback<List<Card>> callback) {
        cardRepository.getCardsByFlag(flagId, callback);
    }

    public void assignFlagToCard(String cardId, String flagId, DataCallback<Void> callback) {
        cardRepository.assignFlagToCard(cardId, flagId, callback);
    }

    public void toggleSuspendCard(String cardId, boolean isSuspended, DataCallback<Void> callback) {
        cardRepository.toggleSuspendCard(cardId, isSuspended, callback);
    }

    public void updateCardFlexibleSchedule(String cardId,
                                           boolean isFlexible,
                                           int flexibleIntervalValue,
                                           String flexibleIntervalUnit,
                                           DataCallback<Void> callback) {
        cardRepository.updateCardFlexibleSchedule(cardId, isFlexible, flexibleIntervalValue, flexibleIntervalUnit, callback);
    }

    public void getStudyQueue(String deckId,
                              int dailyNewLimit,
                              int dailyReviewLimit,
                              DataCallback<List<Card>> callback) {
        cardRepository.getStudyQueue(deckId, dailyNewLimit, dailyReviewLimit, true, callback);
    }

    public void getStudyQueue(String deckId,
                              int dailyNewLimit,
                              int dailyReviewLimit,
                              boolean includeSubDecks,
                              DataCallback<List<Card>> callback) {
        cardRepository.getStudyQueue(deckId, dailyNewLimit, dailyReviewLimit, includeSubDecks, callback);
    }

    public void getDeckStudyStats(String deckId,
                                  boolean includeSubDecks,
                                  DataCallback<DeckStudyStats> callback) {
        cardRepository.getDeckStudyStats(deckId, includeSubDecks, callback);
    }

    public void getStudyStatsForDecks(List<Deck> userDecks,
                                      DataCallback<Map<String, DeckStudyStats>> callback) {
        cardRepository.getStudyStatsForDecks(userDecks, callback);
    }

    public TypedAnswerEvaluation evaluateTypedAnswer(Card card, Note note, String userInput) {
        return cardRepository.evaluateTypedAnswer(card, note, userInput);
    }

    public TypedAnswerEvaluation createSkippedEvaluation(Card card, Note note) {
        return cardRepository.createSkippedEvaluation(card, note);
    }

    public int previewNextIntervalDays(Card card,
                                       TypedAnswerEvaluation evaluation,
                                       Difficulty selectedDifficulty) {
        return cardRepository.previewNextIntervalDays(card, evaluation, selectedDifficulty);
    }

    public int previewNextIntervalDays(Card card,
                                       TypedAnswerEvaluation evaluation,
                                       Difficulty selectedDifficulty,
                                       SrsConfig config) {
        return cardRepository.previewNextIntervalDays(card, evaluation, selectedDifficulty, config);
    }

    public String previewNextIntervalLabel(Card card,
                                           TypedAnswerEvaluation evaluation,
                                           Difficulty selectedDifficulty,
                                           SrsConfig config) {
        return cardRepository.previewNextIntervalLabel(card, evaluation, selectedDifficulty, config);
    }

    public void submitStudyReview(Card card,
                                  TypedAnswerEvaluation evaluation,
                                  Difficulty selectedDifficulty,
                                  DataCallback<TypedReviewResult> callback) {
        cardRepository.submitStudyReview(card, evaluation, selectedDifficulty, callback);
    }

    public void submitStudyReview(Card card,
                                  TypedAnswerEvaluation evaluation,
                                  Difficulty selectedDifficulty,
                                  SrsConfig config,
                                  DataCallback<TypedReviewResult> callback) {
        cardRepository.submitStudyReview(card, evaluation, selectedDifficulty, config, callback);
    }

    public UUID schedulePeriodicReminder(Context context, String userId) {
        return reminderScheduler.schedulePeriodicReminder(context, userId);
    }

    public UUID schedulePeriodicReminder(Context context, String userId, long repeatIntervalHours) {
        return reminderScheduler.schedulePeriodicReminder(context, userId, repeatIntervalHours);
    }

    public void cancelPeriodicReminder(Context context) {
        reminderScheduler.cancelPeriodicReminder(context);
    }

    public UUID triggerImmediateReminder(Context context, String userId) {
        return reminderScheduler.triggerImmediateReminder(context, userId);
    }
}
