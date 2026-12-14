package com.dack.screentranslate.feature_anki.srs;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.google.firebase.Timestamp;

import java.util.Date;
import java.util.concurrent.TimeUnit;

public class SrsScheduler {

    private static final double FACTOR_HARD = 1.2;
    private static final double FACTOR_MEDIUM = 1.5;
    private static final double FACTOR_EASY = 2.0;
    private static final double FACTOR_DEFAULT = 1.5;

    public SrsScheduler() {
    }

    public Card applyDifficultySelection(Card card, Difficulty selectedDifficulty, int fixedIntervalDays) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        if (selectedDifficulty == null) {
            throw new IllegalArgumentException("Difficulty must not be null");
        }

        Timestamp now = Timestamp.now();
        CardStatus previousStatus = card.getStatus();

        card.setDifficulty(selectedDifficulty);
        card.setLastReviewedAt(now);

        if (selectedDifficulty == Difficulty.AGAIN) {
            card.setStatus(CardStatus.RELEARNING);
            card.setInterval(0);
            card.setDueDate(now);
            return card;
        }

        int sanitizedDays = Math.max(0, fixedIntervalDays);
        if (previousStatus == CardStatus.NEW) {
            card.setStatus(CardStatus.RELEARNING);
        } else {
            card.setStatus(CardStatus.REVIEW);
        }
        card.setInterval(sanitizedDays);
        card.setDueDate(addDays(now, sanitizedDays));
        return card;
    }

    public Card applyAnswerResult(Card card, boolean isCorrect) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }

        Timestamp now = Timestamp.now();
        card.setLastReviewedAt(now);

        if (isCorrect) {
            int baseInterval = Math.max(1, card.getInterval());
            double factor = resolveFactor(card.getDifficulty());
            int newInterval = Math.max(1, (int) Math.round(baseInterval * factor));

            card.setStatus(CardStatus.REVIEW);
            card.setInterval(newInterval);
            card.setDueDate(addDays(now, newInterval));
        } else {
            int newInterval = Math.max(1, card.getInterval() / 2);

            card.setStatus(CardStatus.RELEARNING);
            card.setInterval(newInterval);
            card.setDueDate(addDays(now, newInterval));
        }
        return card;
    }

    private double resolveFactor(Difficulty difficulty) {
        if (difficulty == null) {
            return FACTOR_DEFAULT;
        }
        switch (difficulty) {
            case HARD:
                return FACTOR_HARD;
            case MEDIUM:
                return FACTOR_MEDIUM;
            case EASY:
                return FACTOR_EASY;
            default:
                return FACTOR_DEFAULT;
        }
    }

    private Timestamp addDays(Timestamp base, int days) {
        long targetMillis = base.toDate().getTime() + TimeUnit.DAYS.toMillis(days);
        return new Timestamp(new Date(targetMillis));
    }
}
