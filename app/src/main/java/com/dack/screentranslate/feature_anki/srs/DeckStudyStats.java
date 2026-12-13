package com.dack.screentranslate.feature_anki.srs;

public class DeckStudyStats {

    private final String deckId;
    private final int newCount;
    private final int relearningDueCount;
    private final int reviewDueCount;
    private final int suspendedCount;
    private final int totalCount;

    public DeckStudyStats(String deckId,
                          int newCount,
                          int relearningDueCount,
                          int reviewDueCount,
                          int suspendedCount,
                          int totalCount) {
        this.deckId = deckId;
        this.newCount = newCount;
        this.relearningDueCount = relearningDueCount;
        this.reviewDueCount = reviewDueCount;
        this.suspendedCount = suspendedCount;
        this.totalCount = totalCount;
    }

    public String getDeckId() {
        return deckId;
    }

    public int getNewCount() {
        return newCount;
    }

    public int getRelearningDueCount() {
        return relearningDueCount;
    }

    public int getReviewDueCount() {
        return reviewDueCount;
    }

    public int getSuspendedCount() {
        return suspendedCount;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public int getDueReviewTotal() {
        return relearningDueCount + reviewDueCount;
    }

    public int getTotalStudyReady() {
        return newCount + relearningDueCount + reviewDueCount;
    }
}
