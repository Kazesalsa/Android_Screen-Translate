package com.dack.screentranslate.feature_anki.srs;

import java.util.Collections;
import java.util.List;

public class TypedAnswerEvaluation {

    private final String expectedAnswer;
    private final String userAnswer;
    private final List<String> expectedGraphemes;
    private final boolean[] matchedPositions;
    private final List<String> wrongTypedGraphemes;
    private final int totalExpectedChars;
    private final int matchedChars;
    private final int wrongChars;
    private final double errorRate;
    private final ErrorSeverityTier severityTier;
    private final boolean skipped;

    public TypedAnswerEvaluation(String expectedAnswer,
                                 String userAnswer,
                                 List<String> expectedGraphemes,
                                 boolean[] matchedPositions,
                                 List<String> wrongTypedGraphemes,
                                 int totalExpectedChars,
                                 int matchedChars,
                                 int wrongChars,
                                 double errorRate,
                                 ErrorSeverityTier severityTier) {
        this(
                expectedAnswer,
                userAnswer,
                expectedGraphemes,
                matchedPositions,
                wrongTypedGraphemes,
                totalExpectedChars,
                matchedChars,
                wrongChars,
                errorRate,
                severityTier,
                false
        );
    }

    public TypedAnswerEvaluation(String expectedAnswer,
                                 String userAnswer,
                                 List<String> expectedGraphemes,
                                 boolean[] matchedPositions,
                                 List<String> wrongTypedGraphemes,
                                 int totalExpectedChars,
                                 int matchedChars,
                                 int wrongChars,
                                 double errorRate,
                                 ErrorSeverityTier severityTier,
                                 boolean skipped) {
        this.expectedAnswer = expectedAnswer;
        this.userAnswer = userAnswer;
        this.expectedGraphemes = Collections.unmodifiableList(expectedGraphemes);
        this.matchedPositions = matchedPositions.clone();
        this.wrongTypedGraphemes = Collections.unmodifiableList(wrongTypedGraphemes);
        this.totalExpectedChars = totalExpectedChars;
        this.matchedChars = matchedChars;
        this.wrongChars = wrongChars;
        this.errorRate = errorRate;
        this.severityTier = severityTier;
        this.skipped = skipped;
    }

    public String getExpectedAnswer() {
        return expectedAnswer;
    }

    public String getUserAnswer() {
        return userAnswer;
    }

    public List<String> getExpectedGraphemes() {
        return expectedGraphemes;
    }

    public boolean[] getMatchedPositions() {
        return matchedPositions.clone();
    }

    public List<String> getWrongTypedGraphemes() {
        return wrongTypedGraphemes;
    }

    public int getTotalExpectedChars() {
        return totalExpectedChars;
    }

    public int getMatchedChars() {
        return matchedChars;
    }

    public int getWrongChars() {
        return wrongChars;
    }

    public double getErrorRate() {
        return errorRate;
    }

    public int getErrorPercentage() {
        return (int) Math.round(errorRate * 100.0);
    }

    public ErrorSeverityTier getSeverityTier() {
        return severityTier;
    }

    public boolean isSkipped() {
        return skipped;
    }

    public boolean isExactMatch() {
        return severityTier == ErrorSeverityTier.PERFECT;
    }
}
