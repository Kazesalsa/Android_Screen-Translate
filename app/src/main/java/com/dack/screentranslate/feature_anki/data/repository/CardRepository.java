package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.ValidationUtils;
import com.dack.screentranslate.feature_anki.data.remote.CardRemoteDataSource;
import com.dack.screentranslate.feature_anki.srs.AnswerEvaluator;
import com.dack.screentranslate.feature_anki.srs.DeckStudyStats;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.dack.screentranslate.feature_anki.srs.TypedAnswerEvaluation;
import com.dack.screentranslate.feature_anki.srs.TypedReviewResult;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class CardRepository {

    private final CardRemoteDataSource remoteDataSource;
    private final DeckRepository deckRepository;
    private final SrsScheduler srsScheduler;
    private final AnswerEvaluator answerEvaluator;

    public CardRepository() {
        this(new CardRemoteDataSource(), new DeckRepository(), new SrsScheduler(), new AnswerEvaluator());
    }

    public CardRepository(CardRemoteDataSource remoteDataSource) {
        this(remoteDataSource, new DeckRepository(), new SrsScheduler(), new AnswerEvaluator());
    }

    public CardRepository(CardRemoteDataSource remoteDataSource,
                          DeckRepository deckRepository,
                          SrsScheduler srsScheduler,
                          AnswerEvaluator answerEvaluator) {
        this.remoteDataSource = remoteDataSource;
        this.deckRepository = deckRepository;
        this.srsScheduler = srsScheduler;
        this.answerEvaluator = answerEvaluator;
    }

    public void getCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        if (ValidationUtils.isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByDeck(deckId.trim(), callback);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        if (ValidationUtils.isBlank(noteId)) {
            callback.onError(new IllegalArgumentException("Note ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByNote(noteId.trim(), callback);
    }

    public void getCardsByFlag(String flagId, DataCallback<List<Card>> callback) {
        if (ValidationUtils.isBlank(flagId)) {
            callback.onError(new IllegalArgumentException("Flag ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByFlag(flagId.trim(), callback);
    }

    public void assignFlagToCard(String cardId, String flagId, DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        String normalizedFlagId = ValidationUtils.normalizeNullable(flagId);
        remoteDataSource.assignFlagToCard(cardId.trim(), normalizedFlagId, callback);
    }

    public void toggleSuspendCard(String cardId, boolean isSuspended, DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        remoteDataSource.toggleSuspendCard(cardId.trim(), isSuspended, callback);
    }

    public void updateCardFlexibleSchedule(String cardId,
                                           boolean isFlexible,
                                           int flexibleIntervalValue,
                                           String flexibleIntervalUnit,
                                           DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        int safeValue = Math.max(1, flexibleIntervalValue);
        String safeUnit = Card.normalizeFlexibleUnit(flexibleIntervalUnit);
        remoteDataSource.updateCardFlexibleSchedule(cardId.trim(), isFlexible, safeValue, safeUnit, callback);
    }

    public void getStudyQueue(String deckId,
                              int dailyNewLimit,
                              int dailyReviewLimit,
                              DataCallback<List<Card>> callback) {
        getStudyQueue(deckId, dailyNewLimit, dailyReviewLimit, true, callback);
    }

    public void getStudyQueue(String deckId,
                              int dailyNewLimit,
                              int dailyReviewLimit,
                              boolean includeSubDecks,
                              DataCallback<List<Card>> callback) {
        if (ValidationUtils.isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        int safeNewLimit = Math.max(0, dailyNewLimit);
        int safeReviewLimit = Math.max(0, dailyReviewLimit);
        String trimmedDeckId = deckId.trim();

        DataCallback<List<Card>> cardsHandler = new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> deckCards) {
                List<Card> queue = buildStudyQueue(
                        deckCards,
                        safeNewLimit,
                        safeReviewLimit,
                        Timestamp.now(),
                        resolveStartOfTodayMillis()
                );
                callback.onSuccess(queue);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        };

        if (!includeSubDecks) {
            remoteDataSource.getCardsByDeck(trimmedDeckId, cardsHandler);
            return;
        }

        deckRepository.collectSubtreeDeckIds(trimmedDeckId, new DataCallback<List<String>>() {
            @Override
            public void onSuccess(List<String> deckIds) {
                remoteDataSource.getCardsByDecks(deckIds, cardsHandler);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    public List<Card> buildStudyQueue(List<Card> allCards,
                                      int dailyNewLimit,
                                      int dailyReviewLimit,
                                      Timestamp now,
                                      long startOfTodayMillis) {
        int safeNewLimit = Math.max(0, dailyNewLimit);
        int safeReviewLimit = Math.max(0, dailyReviewLimit);

        List<Card> immediateRelearning = new ArrayList<>();
        List<Card> scheduledRelearningDue = new ArrayList<>();
        List<Card> reviewDue = new ArrayList<>();
        List<Card> newCards = new ArrayList<>();

        int reviewedTodayCount = 0;
        int newStartedTodayCount = 0;

        for (Card card : allCards) {
            if (card == null) {
                continue;
            }
            if (isReviewedSince(card, startOfTodayMillis)) {
                boolean isImmediateLearning = card.getStatus() == CardStatus.RELEARNING
                        && isDue(card, now);
                if (isImmediateLearning) {
                    if (card.getInterval() > 0) {
                        newStartedTodayCount++;
                    }
                } else {
                    reviewedTodayCount++;
                    if (card.getStatus() == CardStatus.RELEARNING && card.getInterval() > 0) {
                        newStartedTodayCount++;
                    }
                }
            }
            if (card.isSuspended()) {
                continue;
            }

            CardStatus status = card.getStatus();
            if (status == CardStatus.RELEARNING && isDue(card, now)) {
                if (card.getInterval() == 0 || isReviewedSince(card, startOfTodayMillis)) {
                    immediateRelearning.add(card);
                } else {
                    scheduledRelearningDue.add(card);
                }
            } else if (status == CardStatus.REVIEW && isDue(card, now)) {
                reviewDue.add(card);
            } else if (status == CardStatus.NEW) {
                newCards.add(card);
            }
        }

        Comparator<Card> dueDateAsc = Comparator.comparingLong(this::dueDateMillis);
        immediateRelearning.sort(dueDateAsc);
        scheduledRelearningDue.sort(dueDateAsc);
        reviewDue.sort(dueDateAsc);
        newCards.sort(dueDateAsc);

        int remainingReviewQuota = Math.max(0, safeReviewLimit - reviewedTodayCount);
        int remainingNewQuota = Math.max(0, safeNewLimit - newStartedTodayCount);

        List<Card> studyQueue = new ArrayList<>(immediateRelearning);

        int scheduledReviewsAdded = 0;
        for (Card card : scheduledRelearningDue) {
            if (scheduledReviewsAdded >= remainingReviewQuota) {
                break;
            }
            studyQueue.add(card);
            scheduledReviewsAdded++;
        }

        for (Card card : reviewDue) {
            if (scheduledReviewsAdded >= remainingReviewQuota) {
                break;
            }
            studyQueue.add(card);
            scheduledReviewsAdded++;
        }

        int newAdded = 0;
        for (Card card : newCards) {
            if (newAdded >= remainingNewQuota) {
                break;
            }
            studyQueue.add(card);
            newAdded++;
        }

        return studyQueue;
    }

    public void getDeckStudyStats(String deckId,
                                  boolean includeSubDecks,
                                  DataCallback<DeckStudyStats> callback) {
        if (ValidationUtils.isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        String trimmedId = deckId.trim();
        DataCallback<List<Card>> statsHandler = new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> cards) {
                callback.onSuccess(computeStatsForCards(trimmedId, cards, Timestamp.now()));
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        };

        if (!includeSubDecks) {
            remoteDataSource.getCardsByDeck(trimmedId, statsHandler);
            return;
        }

        deckRepository.collectSubtreeDeckIds(trimmedId, new DataCallback<List<String>>() {
            @Override
            public void onSuccess(List<String> deckIds) {
                remoteDataSource.getCardsByDecks(deckIds, statsHandler);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    public void getStudyStatsForDecks(List<Deck> userDecks,
                                      DataCallback<Map<String, DeckStudyStats>> callback) {
        if (userDecks == null || userDecks.isEmpty()) {
            callback.onSuccess(new HashMap<>());
            return;
        }

        List<String> deckIds = new ArrayList<>();
        Map<String, List<String>> childrenByParent = new HashMap<>();
        for (Deck deck : userDecks) {
            if (deck.getId() != null) {
                deckIds.add(deck.getId());
                if (deck.getParentDeckId() != null) {
                    childrenByParent.computeIfAbsent(deck.getParentDeckId(), k -> new ArrayList<>())
                            .add(deck.getId());
                }
            }
        }

        remoteDataSource.getCardsByDecks(deckIds, new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> allCards) {
                Timestamp now = Timestamp.now();
                Map<String, List<Card>> cardsByDeck = new HashMap<>();
                for (Card card : allCards) {
                    if (card.getDeckId() != null) {
                        cardsByDeck.computeIfAbsent(card.getDeckId(), k -> new ArrayList<>()).add(card);
                    }
                }

                Map<String, DeckStudyStats> result = new HashMap<>();
                for (String deckId : deckIds) {
                    List<Card> subtreeCards = collectCardsInSubtree(deckId, childrenByParent, cardsByDeck);
                    result.put(deckId, computeStatsForCards(deckId, subtreeCards, now));
                }
                callback.onSuccess(result);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    public TypedAnswerEvaluation evaluateTypedAnswer(Card card, Note note, String userInput) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        return answerEvaluator.evaluate(card.getCardType(), note, userInput);
    }

    public TypedAnswerEvaluation createSkippedEvaluation(Card card, Note note) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        return answerEvaluator.createSkippedEvaluation(card.getCardType(), note);
    }

    public int previewNextIntervalDays(Card card,
                                       TypedAnswerEvaluation evaluation,
                                       Difficulty selectedDifficulty) {
        return previewNextIntervalDays(card, evaluation, selectedDifficulty, null);
    }

    public int previewNextIntervalDays(Card card,
                                       TypedAnswerEvaluation evaluation,
                                       Difficulty selectedDifficulty,
                                       com.dack.screentranslate.feature_anki.srs.SrsConfig config) {
        return srsScheduler.previewIntervalDays(card, evaluation, selectedDifficulty, config);
    }

    public String previewNextIntervalLabel(Card card,
                                           TypedAnswerEvaluation evaluation,
                                           Difficulty selectedDifficulty,
                                           com.dack.screentranslate.feature_anki.srs.SrsConfig config) {
        return srsScheduler.previewIntervalLabel(card, evaluation, selectedDifficulty, config);
    }

    public void submitStudyReview(Card card,
                                  TypedAnswerEvaluation evaluation,
                                  Difficulty selectedDifficulty,
                                  DataCallback<TypedReviewResult> callback) {
        submitStudyReview(card, evaluation, selectedDifficulty, null, callback);
    }

    public void submitStudyReview(Card card,
                                  TypedAnswerEvaluation evaluation,
                                  Difficulty selectedDifficulty,
                                  com.dack.screentranslate.feature_anki.srs.SrsConfig config,
                                  DataCallback<TypedReviewResult> callback) {
        if (card == null || ValidationUtils.isBlank(card.getId())) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        if (evaluation == null) {
            callback.onError(new IllegalArgumentException("TypedAnswerEvaluation must not be null"));
            return;
        }
        if (selectedDifficulty == null) {
            callback.onError(new IllegalArgumentException("Difficulty must not be null"));
            return;
        }

        CardStatus previousStatus = card.getStatus();
        Difficulty previousDifficulty = card.getDifficulty();
        int previousInterval = card.getInterval();
        Timestamp previousLastReviewedAt = card.getLastReviewedAt();
        Timestamp previousDueDate = card.getDueDate();

        srsScheduler.applyCombinedReview(card, evaluation, selectedDifficulty, config);

        remoteDataSource.updateCardReviewState(card, new DataCallback<Card>() {
            @Override
            public void onSuccess(Card updatedCard) {
                callback.onSuccess(new TypedReviewResult(
                        updatedCard,
                        evaluation,
                        previousInterval,
                        updatedCard.getInterval()
                ));
            }

            @Override
            public void onError(Exception e) {
                card.setStatus(previousStatus);
                card.setDifficulty(previousDifficulty);
                card.setInterval(previousInterval);
                card.setLastReviewedAt(previousLastReviewedAt);
                card.setDueDate(previousDueDate);
                callback.onError(e);
            }
        });
    }

    private List<Card> collectCardsInSubtree(String rootDeckId,
                                             Map<String, List<String>> childrenByParent,
                                             Map<String, List<Card>> cardsByDeck) {
        List<Card> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        List<String> queue = new ArrayList<>(Collections.singletonList(rootDeckId));
        visited.add(rootDeckId);

        int index = 0;
        while (index < queue.size()) {
            String currentId = queue.get(index++);
            List<Card> directCards = cardsByDeck.get(currentId);
            if (directCards != null) {
                result.addAll(directCards);
            }
            List<String> children = childrenByParent.get(currentId);
            if (children != null) {
                for (String childId : children) {
                    if (visited.add(childId)) {
                        queue.add(childId);
                    }
                }
            }
        }
        return result;
    }

    private DeckStudyStats computeStatsForCards(String deckId, List<Card> cards, Timestamp now) {
        int newCount = 0;
        int relearningDue = 0;
        int reviewDue = 0;
        int suspended = 0;
        int total = cards != null ? cards.size() : 0;

        if (cards != null) {
            for (Card card : cards) {
                if (card.isSuspended()) {
                    suspended++;
                    continue;
                }
                CardStatus status = card.getStatus();
                if (status == CardStatus.NEW) {
                    newCount++;
                } else if (status == CardStatus.RELEARNING && isDue(card, now)) {
                    relearningDue++;
                } else if (status == CardStatus.REVIEW && isDue(card, now)) {
                    reviewDue++;
                }
            }
        }
        return new DeckStudyStats(deckId, newCount, relearningDue, reviewDue, suspended, total);
    }

    private boolean isReviewedSince(Card card, long startOfTodayMillis) {
        Timestamp lastReviewed = card.getLastReviewedAt();
        return lastReviewed != null && lastReviewed.toDate().getTime() >= startOfTodayMillis;
    }

    private long resolveStartOfTodayMillis() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private boolean isDue(Card card, Timestamp now) {
        Timestamp dueDate = card.getDueDate();
        return dueDate == null || dueDate.compareTo(now) <= 0;
    }

    private long dueDateMillis(Card card) {
        Timestamp dueDate = card.getDueDate();
        return dueDate != null ? dueDate.toDate().getTime() : 0L;
    }
}
