package com.dack.screentranslate.feature_anki.srs;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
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

    private final SrsConfig defaultConfig;

    public SrsScheduler() {
        this(SrsConfig.standard());
    }

    public SrsScheduler(SrsConfig defaultConfig) {
        this.defaultConfig = defaultConfig != null ? defaultConfig : SrsConfig.standard();
    }

    public int previewIntervalDays(Card card,
                                   TypedAnswerEvaluation evaluation,
                                   Difficulty selectedDifficulty) {
        return previewIntervalDays(card, evaluation, selectedDifficulty, defaultConfig);
    }

    public int previewIntervalDays(Card card,
                                   TypedAnswerEvaluation evaluation,
                                   Difficulty selectedDifficulty,
                                   SrsConfig config) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        if (evaluation == null) {
            throw new IllegalArgumentException("TypedAnswerEvaluation must not be null");
        }
        if (selectedDifficulty == null) {
            throw new IllegalArgumentException("Difficulty must not be null");
        }

        if (card.isFlexible()) {
            if (selectedDifficulty == Difficulty.AGAIN) {
                return DEFAULT_DAYS_AGAIN;
            }
            return card.isFlexibleHourly() ? 0 : card.getFlexibleIntervalValue();
        }

        SrsConfig resolvedConfig = config != null ? config : defaultConfig;
        boolean isFirstLearn = card.getStatus() == CardStatus.NEW || card.getInterval() <= 0;
        return computeIntervalDays(
                isFirstLearn,
                card.getInterval(),
                evaluation.getSeverityTier(),
                selectedDifficulty,
                resolvedConfig
        );
    }

    public String previewIntervalLabel(Card card,
                                       TypedAnswerEvaluation evaluation,
                                       Difficulty selectedDifficulty,
                                       SrsConfig config) {
        if (card == null) {
            throw new IllegalArgumentException("Card must not be null");
        }
        if (selectedDifficulty == Difficulty.AGAIN) {
            return "Lặp lại";
        }
        if (card.isFlexible()) {
            return card.formatFlexibleCycleLabel();
        }
        int days = previewIntervalDays(card, evaluation, selectedDifficulty, config);
        if (days <= 0) {
            return "Lặp lại";
        }
        return days + " ngày";
    }

    public Card applyCombinedReview(Card card,
                                    TypedAnswerEvaluation evaluation,
                                    Difficulty selectedDifficulty) {
        return applyCombinedReview(card, evaluation, selectedDifficulty, defaultConfig);
    }

    public Card applyCombinedReview(Card card,
                                    TypedAnswerEvaluation evaluation,
                                    Difficulty selectedDifficulty,
                                    SrsConfig config) {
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
        if (card.isFlexible()) {
            card.setDifficulty(selectedDifficulty);
            card.setLastReviewedAt(now);
            if (selectedDifficulty == Difficulty.AGAIN) {
                card.setStatus(CardStatus.RELEARNING);
                card.setDueDate(now);
                return card;
            }
            card.setStatus(CardStatus.REVIEW);
            if (!card.isFlexibleHourly()) {
                card.setInterval(card.getFlexibleIntervalValue());
            }
            card.setDueDate(addMillis(now, card.getFlexibleDurationMillis()));
            return card;
        }

        SrsConfig resolvedConfig = config != null ? config : defaultConfig;
        CardStatus previousStatus = card.getStatus();
        ErrorSeverityTier tier = evaluation.getSeverityTier();
        int newInterval = previewIntervalDays(card, evaluation, selectedDifficulty, resolvedConfig);

        card.setDifficulty(selectedDifficulty);
        card.setLastReviewedAt(now);
        card.setInterval(newInterval);

        if (newInterval == 0 || previousStatus == CardStatus.NEW) {
            card.setStatus(CardStatus.RELEARNING);
            card.setDueDate(now);
            return card;
        }

        CardStatus nextStatus;
        if (tier == ErrorSeverityTier.PERFECT || tier == ErrorSeverityTier.SLIGHT) {
            nextStatus = CardStatus.REVIEW;
        } else {
            nextStatus = CardStatus.RELEARNING;
        }

        card.setStatus(nextStatus);
        card.setDueDate(addDays(now, newInterval));
        return card;
    }

    /**
     * Mô phỏng lộ trình số ngày quay lại liên tiếp cho một thẻ mới nếu người dùng trả lời chính xác
     * theo cấu hình SRS cá nhân hóa. Dùng để hiển thị bản xem trước trực quan trong Cài đặt.
     */
    public List<Integer> simulatePerfectSchedule(SrsConfig config,
                                                 Difficulty difficulty,
                                                 int steps) {
        List<Integer> schedule = new ArrayList<>();
        if (steps <= 0) {
            return schedule;
        }
        SrsConfig resolvedConfig = config != null ? config : defaultConfig;
        Difficulty resolvedDifficulty = (difficulty == null || difficulty == Difficulty.AGAIN)
                ? Difficulty.MEDIUM
                : difficulty;

        int currentInterval = 0;
        for (int step = 0; step < steps; step++) {
            boolean isFirstLearn = (step == 0 || currentInterval <= 0);
            int nextInterval = computeIntervalDays(
                    isFirstLearn,
                    currentInterval,
                    ErrorSeverityTier.PERFECT,
                    resolvedDifficulty,
                    resolvedConfig
            );
            schedule.add(nextInterval);
            currentInterval = nextInterval;
        }
        return schedule;
    }

    private int computeIntervalDays(boolean isFirstLearn,
                                    int currentInterval,
                                    ErrorSeverityTier tier,
                                    Difficulty selectedDifficulty,
                                    SrsConfig config) {
        if (selectedDifficulty == Difficulty.AGAIN) {
            return DEFAULT_DAYS_AGAIN;
        }

        if (tier == ErrorSeverityTier.CRITICAL) {
            return 0;
        }

        int defaultDays = resolveDefaultDays(selectedDifficulty, config);

        if (tier == ErrorSeverityTier.PERFECT) {
            if (isFirstLearn) {
                return clampInterval(defaultDays, config);
            }
            int baseInterval = Math.max(1, currentInterval);
            double effectiveFactor = resolveEffectiveGrowthFactor(selectedDifficulty, config);
            int grown = (int) Math.round(baseInterval * effectiveFactor);
            if (grown <= baseInterval && baseInterval < config.getMaxIntervalDays()) {
                grown = baseInterval + 1;
            }
            return clampInterval(Math.max(defaultDays, grown), config);
        }

        if (isFirstLearn) {
            int firstPenalized = Math.max(1, (int) Math.round(defaultDays * tier.getIntervalRetentionFactor()));
            return clampInterval(firstPenalized, config);
        }

        int baseInterval = Math.max(1, currentInterval);
        double modifierPenaltyScale = Math.min(1.0, config.getIntervalModifier());
        double effectiveFactor = tier.getIntervalRetentionFactor()
                * resolvePenaltyDifficultyScale(selectedDifficulty)
                * modifierPenaltyScale;
        int penalized = Math.max(1, (int) Math.round(baseInterval * effectiveFactor));
        return Math.min(Math.min(penalized, baseInterval), config.getMaxIntervalDays());
    }

    private int resolveDefaultDays(Difficulty difficulty, SrsConfig config) {
        switch (difficulty) {
            case AGAIN:
                return DEFAULT_DAYS_AGAIN;
            case HARD:
                return config.getHardDays();
            case MEDIUM:
                return config.getMediumDays();
            case EASY:
                return config.getEasyDays();
            default:
                return config.getMediumDays();
        }
    }

    private double resolveEffectiveGrowthFactor(Difficulty difficulty, SrsConfig config) {
        double baseFactor = resolveFactor(difficulty);
        return 1.0 + (baseFactor - 1.0) * config.getIntervalModifier();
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

    private int clampInterval(int days, SrsConfig config) {
        return Math.max(1, Math.min(days, config.getMaxIntervalDays()));
    }

    private Timestamp addDays(Timestamp base, int days) {
        return addMillis(base, TimeUnit.DAYS.toMillis(days));
    }

    private Timestamp addMillis(Timestamp base, long millis) {
        long targetMillis = base.toDate().getTime() + millis;
        return new Timestamp(new Date(targetMillis));
    }
}
