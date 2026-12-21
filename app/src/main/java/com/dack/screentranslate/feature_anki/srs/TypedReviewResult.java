package com.dack.screentranslate.feature_anki.srs;

import com.dack.screentranslate.common.model.Card;

public class TypedReviewResult {

    private final Card updatedCard;
    private final TypedAnswerEvaluation evaluation;
    private final int previousInterval;
    private final int newInterval;

    public TypedReviewResult(Card updatedCard,
                             TypedAnswerEvaluation evaluation,
                             int previousInterval,
                             int newInterval) {
        this.updatedCard = updatedCard;
        this.evaluation = evaluation;
        this.previousInterval = previousInterval;
        this.newInterval = newInterval;
    }

    public Card getUpdatedCard() {
        return updatedCard;
    }

    public TypedAnswerEvaluation getEvaluation() {
        return evaluation;
    }

    public int getPreviousInterval() {
        return previousInterval;
    }

    public int getNewInterval() {
        return newInterval;
    }
}
