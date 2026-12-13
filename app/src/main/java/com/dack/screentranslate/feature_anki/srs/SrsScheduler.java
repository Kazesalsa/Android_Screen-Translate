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

    private static final double PENALTY_SCALE_HARD = 0.85;
    private static final double PENALTY_SCALE_MEDIUM = 1.0;
    private static final double PENALTY_SCALE_EASY = 1.2;

    private static final int DEFAULT_DAYS_AGAIN = 0;
    private static final int DEFAULT_DAYS_HARD = 1;
    private static final int DEFAULT_DAYS_MEDIUM = 3;
    private static final int DEFAULT_DAYS_EASY = 5;

    public SrsScheduler() {
    }

    public int previewIntervalDays(Card card,
                                   TypedAnswerEvaluation evaluation,
                                   Difficulty selectedDifficulty) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        if (evaluation == null) {
            throw new IllegalArgumentException("TypedAnswerEvaluation must not be null");
        }
        if (selectedDifficulty == null) {
            throw new IllegalArgumentException("Difficulty must not be null");
        }

        if (selectedDifficulty == Difficulty.AGAIN) {
            return DEFAULT_DAYS_AGAIN;
        }

        ErrorSeverityTier tier = evaluation.getSeverityTier();
        if (tier == ErrorSeverityTier.CRITICAL) {
            return 0;
        }

        boolean isFirstLearn = card.getStatus() == CardStatus.NEW || card.getInterval() <= 0;
        int defaultDays = resolveDefaultDays(selectedDifficulty);

        if (tier == ErrorSeverityTier.PERFECT) {
            if (isFirstLearn) {
                return defaultDays;
            }
            int baseInterval = Math.max(1, card.getInterval());
            int grown = (int) Math.round(baseInterval * resolveFactor(selectedDifficulty));
            return Math.max(defaultDays, grown);
        }

        if (isFirstLearn) {
            return Math.max(1, (int) Math.round(defaultDays * tier.getIntervalRetentionFactor()));
        }

        int baseInterval = Math.max(1, card.getInterval());
        double effectiveFactor = tier.getIntervalRetentionFactor() * resolvePenaltyDifficultyScale(selectedDifficulty);
        int penalized = Math.max(1, (int) Math.round(baseInterval * effectiveFactor));
        return Math.min(penalized, baseInterval);
    }

    public Card applyCombinedReview(Card card,
                                    TypedAnswerEvaluation evaluation,
                                    Difficulty selectedDifficulty) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        if (evaluation == null) {
            throw new IllegalArgumentException("TypedAnswerEvaluation must not be null");
        }
        if (selectedDifficulty == null) {
            throw new IllegalArgumentException("Difficulty must not be null");
        }

        Timestamp now = Timestamp.now();
        CardStatus previousStatus = card.getStatus();
        ErrorSeverityTier tier = evaluation.getSeverityTier();
        int newInterval = previewIntervalDays(card, evaluation, selectedDifficulty);

        card.setDifficulty(selectedDifficulty);
        card.setLastReviewedAt(now);
        card.setInterval(newInterval);

        if (newInterval == 0) {
            card.setStatus(CardStatus.RELEARNING);
            card.setDueDate(now);
            return card;
        }

        CardStatus nextStatus;
        if (previousStatus == CardStatus.NEW) {
            nextStatus = CardStatus.RELEARNING;
        } else if (tier == ErrorSeverityTier.PERFECT || tier == ErrorSeverityTier.SLIGHT) {
            nextStatus = CardStatus.REVIEW;
        } else {
            nextStatus = CardStatus.RELEARNING;
        }

        card.setStatus(nextStatus);
        card.setDueDate(addDays(now, newInterval));
        return card;
    }

    private int resolveDefaultDays(Difficulty difficulty) {
        switch (difficulty) {
            case AGAIN:
                return DEFAULT_DAYS_AGAIN;
            case HARD:
                return DEFAULT_DAYS_HARD;
            case MEDIUM:
                return DEFAULT_DAYS_MEDIUM;
            case EASY:
                return DEFAULT_DAYS_EASY;
            default:
                return DEFAULT_DAYS_MEDIUM;
        }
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

    private double resolvePenaltyDifficultyScale(Difficulty difficulty) {
        switch (difficulty) {
            case HARD:
                return PENALTY_SCALE_HARD;
            case EASY:
                return PENALTY_SCALE_EASY;
            case MEDIUM:
            default:
                return PENALTY_SCALE_MEDIUM;
        }
    }

    private Timestamp addDays(Timestamp base, int days) {
        long targetMillis = base.toDate().getTime() + TimeUnit.DAYS.toMillis(days);
        return new Timestamp(new Date(targetMillis));
    }
}
