package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.data.remote.CardRemoteDataSource;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class CardRepository {

    private final CardRemoteDataSource remoteDataSource;
    private final SrsScheduler srsScheduler;

    public CardRepository() {
        this(new CardRemoteDataSource(), new SrsScheduler());
    }

    public CardRepository(CardRemoteDataSource remoteDataSource) {
        this(remoteDataSource, new SrsScheduler());
    }

    public CardRepository(CardRemoteDataSource remoteDataSource, SrsScheduler srsScheduler) {
        this.remoteDataSource = remoteDataSource;
        this.srsScheduler = srsScheduler;
    }

    public void getCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        if (isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByDeck(deckId.trim(), callback);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        if (isBlank(noteId)) {
            callback.onError(new IllegalArgumentException("Note ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByNote(noteId.trim(), callback);
    }

    public void assignFlagToCard(String cardId, String flagId, DataCallback<Void> callback) {
        if (isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        String normalizedFlagId = normalizeNullable(flagId);
        remoteDataSource.assignFlagToCard(cardId.trim(), normalizedFlagId, callback);
    }

    public void toggleSuspendCard(String cardId, boolean isSuspended, DataCallback<Void> callback) {
        if (isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        remoteDataSource.toggleSuspendCard(cardId.trim(), isSuspended, callback);
    }

    public void getStudyQueue(String deckId,
                              int dailyNewLimit,
                              int dailyReviewLimit,
                              DataCallback<List<Card>> callback) {
        if (isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        int safeNewLimit = Math.max(0, dailyNewLimit);
        int safeReviewLimit = Math.max(0, dailyReviewLimit);

        remoteDataSource.getActiveCardsByDeck(deckId.trim(), new DataCallback<List<Card>>() {
            @Override
            public void onSuccess(List<Card> activeCards) {
                Timestamp now = Timestamp.now();
                List<Card> relearningDue = new ArrayList<>();
                List<Card> reviewDue = new ArrayList<>();
                List<Card> newCards = new ArrayList<>();

                for (Card card : activeCards) {
                    if (card.isSuspended()) {
                        continue;
                    }
                    CardStatus status = card.getStatus();
                    if (status == CardStatus.RELEARNING && isDue(card, now)) {
                        relearningDue.add(card);
                    } else if (status == CardStatus.REVIEW && isDue(card, now)) {
                        reviewDue.add(card);
                    } else if (status == CardStatus.NEW) {
                        newCards.add(card);
                    }
                }

                Comparator<Card> dueDateAsc = Comparator.comparingLong(CardRepository.this::dueDateMillis);
                relearningDue.sort(dueDateAsc);
                reviewDue.sort(dueDateAsc);
                newCards.sort(dueDateAsc);

                List<Card> studyQueue = new ArrayList<>();
                int reviewsAdded = 0;

                for (Card card : relearningDue) {
                    if (reviewsAdded >= safeReviewLimit) {
                        break;
                    }
                    studyQueue.add(card);
                    reviewsAdded++;
                }

                for (Card card : reviewDue) {
                    if (reviewsAdded >= safeReviewLimit) {
                        break;
                    }
                    studyQueue.add(card);
                    reviewsAdded++;
                }

                int newAdded = 0;
                for (Card card : newCards) {
                    if (newAdded >= safeNewLimit) {
                        break;
                    }
                    studyQueue.add(card);
                    newAdded++;
                }

                callback.onSuccess(studyQueue);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    public void submitDifficultyReview(Card card,
                                       Difficulty difficulty,
                                       int fixedDays,
                                       DataCallback<Card> callback) {
        if (card == null || isBlank(card.getId())) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        if (difficulty == null) {
            callback.onError(new IllegalArgumentException("Difficulty must not be null"));
            return;
        }
        if (fixedDays < 0) {
            callback.onError(new IllegalArgumentException("Fixed interval days must be non-negative"));
            return;
        }
        srsScheduler.applyDifficultySelection(card, difficulty, fixedDays);
        remoteDataSource.updateCardReviewState(card, callback);
    }

    public void submitAnswerReview(Card card, boolean isCorrect, DataCallback<Card> callback) {
        if (card == null || isBlank(card.getId())) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        srsScheduler.applyAnswerResult(card, isCorrect);
        remoteDataSource.updateCardReviewState(card, callback);
    }

    private boolean isDue(Card card, Timestamp now) {
        Timestamp dueDate = card.getDueDate();
        return dueDate == null || dueDate.compareTo(now) <= 0;
    }

    private long dueDateMillis(Card card) {
        Timestamp dueDate = card.getDueDate();
        return dueDate != null ? dueDate.toDate().getTime() : 0L;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
