package com.dack.screentranslate.feature_anki;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.ValidationUtils;
import com.dack.screentranslate.feature_anki.data.repository.CardRepository;
import com.dack.screentranslate.feature_anki.srs.AnswerEvaluator;
import com.dack.screentranslate.feature_anki.srs.ErrorSeverityTier;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.dack.screentranslate.feature_anki.srs.TypedAnswerEvaluation;
import com.google.firebase.Timestamp;

import org.junit.Before;
import org.junit.Test;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TypedAnswerSrsTest {

    private AnswerEvaluator evaluator;
    private SrsScheduler scheduler;

    @Before
    public void setUp() {
        evaluator = new AnswerEvaluator();
        scheduler = new SrsScheduler();
    }

    @Test
    public void testPositionalComparisonAnd60PercentError() {
        TypedAnswerEvaluation eval = evaluator.evaluateAgainstExpected("blind", "xlxxd");

        assertEquals(5, eval.getTotalExpectedChars());
        assertEquals(2, eval.getMatchedChars());
        assertEquals(3, eval.getWrongChars());
        assertEquals(60, eval.getErrorPercentage());
        assertEquals(ErrorSeverityTier.MAJOR, eval.getSeverityTier());
        assertFalse(eval.isExactMatch());
        assertFalse(eval.isSkipped());
        assertArrayEquals(new boolean[]{false, true, false, false, true}, eval.getMatchedPositions());
        assertEquals(3, eval.getWrongTypedGraphemes().size());
    }

    @Test
    public void testVietnameseDiacriticsCountAsSingleCharacter() {
        String nfcWord = Normalizer.normalize("tiếng", Normalizer.Form.NFC);
        String nfdInput = Normalizer.normalize("tiếng", Normalizer.Form.NFD);

        TypedAnswerEvaluation exactEval = evaluator.evaluateAgainstExpected(nfcWord, nfdInput);
        assertEquals(5, exactEval.getTotalExpectedChars());
        assertEquals(5, exactEval.getMatchedChars());
        assertEquals(0, exactEval.getWrongChars());
        assertTrue(exactEval.isExactMatch());
        assertEquals(ErrorSeverityTier.PERFECT, exactEval.getSeverityTier());

        TypedAnswerEvaluation wrongToneEval = evaluator.evaluateAgainstExpected("tiếng", "tiêng");
        assertEquals(5, wrongToneEval.getTotalExpectedChars());
        assertEquals(4, wrongToneEval.getMatchedChars());
        assertEquals(1, wrongToneEval.getWrongChars());
        assertEquals(20, wrongToneEval.getErrorPercentage());
        assertEquals(ErrorSeverityTier.MINOR, wrongToneEval.getSeverityTier());
        assertArrayEquals(new boolean[]{true, true, false, true, true}, wrongToneEval.getMatchedPositions());
    }

    @Test
    public void testSkippedEvaluationDefaultsToPerfectCorrect() {
        Note note = new Note();
        note.setWord("blind");
        note.setMeaning("mù");

        TypedAnswerEvaluation skipped = evaluator.createSkippedEvaluation(CardType.BACK_TO_FRONT, note);
        assertTrue(skipped.isSkipped());
        assertTrue(skipped.isExactMatch());
        assertEquals(0, skipped.getWrongChars());
        assertEquals(0, skipped.getErrorPercentage());
        assertEquals(ErrorSeverityTier.PERFECT, skipped.getSeverityTier());

        Card newCard = createNewCard();
        assertEquals(0, scheduler.previewIntervalDays(newCard, skipped, Difficulty.AGAIN));
        assertEquals(1, scheduler.previewIntervalDays(newCard, skipped, Difficulty.HARD));
        assertEquals(3, scheduler.previewIntervalDays(newCard, skipped, Difficulty.MEDIUM));
        assertEquals(5, scheduler.previewIntervalDays(newCard, skipped, Difficulty.EASY));

        scheduler.applyCombinedReview(newCard, skipped, Difficulty.MEDIUM);
        assertEquals(CardStatus.RELEARNING, newCard.getStatus());
        assertEquals(Difficulty.MEDIUM, newCard.getDifficulty());
        assertEquals(3, newCard.getInterval());
        assertEquals(newCard.getLastReviewedAt(), newCard.getDueDate());

        scheduler.applyCombinedReview(newCard, skipped, Difficulty.MEDIUM);
        assertEquals(CardStatus.REVIEW, newCard.getStatus());
        assertTrue(newCard.getDueDate().compareTo(newCard.getLastReviewedAt()) > 0);
    }

    @Test
    public void testCombinedReviewAppliesBothErrorTierAndSelectedDifficulty() {
        Card reviewCard = createReviewCard(20);
        TypedAnswerEvaluation eval60 = evaluator.evaluateAgainstExpected("blind", "xlxxd");

        assertEquals(0, scheduler.previewIntervalDays(reviewCard, eval60, Difficulty.AGAIN));
        assertEquals(4, scheduler.previewIntervalDays(reviewCard, eval60, Difficulty.HARD));
        assertEquals(5, scheduler.previewIntervalDays(reviewCard, eval60, Difficulty.MEDIUM));
        assertEquals(6, scheduler.previewIntervalDays(reviewCard, eval60, Difficulty.EASY));

        scheduler.applyCombinedReview(reviewCard, eval60, Difficulty.MEDIUM);
        assertEquals(CardStatus.RELEARNING, reviewCard.getStatus());
        assertEquals(Difficulty.MEDIUM, reviewCard.getDifficulty());
        assertEquals(5, reviewCard.getInterval());
    }

    @Test
    public void testCombinedReviewIntervalsStrictlyDecreaseAsErrorIncreases() {
        int perfect = simulateCombinedReview(20, "abcdefghij", "abcdefghij", Difficulty.MEDIUM);
        int slight = simulateCombinedReview(20, "abcdefghij", "abcdefghiX", Difficulty.MEDIUM);
        int minor = simulateCombinedReview(20, "abcdefghij", "abcdefghXX", Difficulty.MEDIUM);
        int moderate = simulateCombinedReview(20, "abcdefghij", "abcdefXXXX", Difficulty.MEDIUM);
        int major = simulateCombinedReview(20, "abcdefghij", "abcdXXXXXX", Difficulty.MEDIUM);
        int severe = simulateCombinedReview(20, "abcdefghij", "abXXXXXXXX", Difficulty.MEDIUM);
        int critical = simulateCombinedReview(20, "abcdefghij", "XXXXXXXXXX", Difficulty.MEDIUM);

        assertEquals(30, perfect);
        assertEquals(17, slight);
        assertEquals(13, minor);
        assertEquals(9, moderate);
        assertEquals(5, major);
        assertEquals(2, severe);
        assertEquals(0, critical);

        assertTrue(perfect > slight);
        assertTrue(slight > minor);
        assertTrue(minor > moderate);
        assertTrue(moderate > major);
        assertTrue(major > severe);
        assertTrue(severe > critical);
    }

    @Test
    public void testAgainAlwaysResetsToZeroEvenWhenSkipped() {
        Note note = new Note();
        note.setWord("blind");
        note.setMeaning("mù");

        Card reviewCard = createReviewCard(15);
        TypedAnswerEvaluation skipped = evaluator.createSkippedEvaluation(CardType.BACK_TO_FRONT, note);

        scheduler.applyCombinedReview(reviewCard, skipped, Difficulty.AGAIN);
        assertEquals(CardStatus.RELEARNING, reviewCard.getStatus());
        assertEquals(Difficulty.AGAIN, reviewCard.getDifficulty());
        assertEquals(0, reviewCard.getInterval());
        assertEquals(reviewCard.getLastReviewedAt(), reviewCard.getDueDate());
    }

    @Test
    public void testValidationUtilsHexColorCheck() {
        assertTrue(ValidationUtils.isValidHexColor("#3B82F6"));
        assertTrue(ValidationUtils.isValidHexColor(" #a855f7 "));
        assertEquals("#A855F7", ValidationUtils.normalizeHexColor(" #a855f7 "));
        assertFalse(ValidationUtils.isValidHexColor("3B82F6"));
        assertFalse(ValidationUtils.isValidHexColor("#FFF"));
        assertFalse(ValidationUtils.isValidHexColor("#ZZZZZZ"));
        assertFalse(ValidationUtils.isValidHexColor(null));
    }

    @Test
    public void testBuildStudyQueueAccountsForTodayReviewedQuotaAndImmediateRetries() {
        CardRepository repository = new CardRepository(null, null, scheduler, evaluator);
        long nowMillis = System.currentTimeMillis();
        long startOfToday = nowMillis - TimeUnit.HOURS.toMillis(4);
        Timestamp now = new Timestamp(new Date(nowMillis));
        Timestamp past = new Timestamp(new Date(nowMillis - TimeUnit.HOURS.toMillis(2)));
        Timestamp future = new Timestamp(new Date(nowMillis + TimeUnit.DAYS.toMillis(3)));

        Card alreadyLearnedToday = new Card("c_done_today", "n1", "d1", null, CardType.FRONT_TO_BACK,
                CardStatus.RELEARNING, Difficulty.MEDIUM, false, 3, past, future);
        Card immediateRetry = new Card("c_retry", "n2", "d1", null, CardType.FRONT_TO_BACK,
                CardStatus.RELEARNING, Difficulty.AGAIN, false, 0, past, past);
        Card dueReview = new Card("c_due", "n3", "d1", null, CardType.FRONT_TO_BACK,
                CardStatus.REVIEW, Difficulty.MEDIUM, false, 5, null, past);
        Card newCard1 = new Card("c_new1", "n4", "d1", null, CardType.FRONT_TO_BACK,
                CardStatus.NEW, null, false, 0, null, past);
        Card newCard2 = new Card("c_new2", "n5", "d1", null, CardType.FRONT_TO_BACK,
                CardStatus.NEW, null, false, 0, null, now);
        Card suspended = new Card("c_susp", "n6", "d1", null, CardType.FRONT_TO_BACK,
                CardStatus.NEW, null, true, 0, null, past);

        List<Card> queue = repository.buildStudyQueue(
                Arrays.asList(alreadyLearnedToday, immediateRetry, dueReview, newCard1, newCard2, suspended),
                2,
                1,
                now,
                startOfToday
        );

        assertEquals(2, queue.size());
        assertEquals("c_retry", queue.get(0).getId());
        assertEquals("c_new1", queue.get(1).getId());
    }

    private int simulateCombinedReview(int initialInterval,
                                       String expected,
                                       String typed,
                                       Difficulty selectedDifficulty) {
        Card card = createReviewCard(initialInterval);
        TypedAnswerEvaluation eval = evaluator.evaluateAgainstExpected(expected, typed);
        scheduler.applyCombinedReview(card, eval, selectedDifficulty);
        return card.getInterval();
    }

    private Card createNewCard() {
        Card card = new Card();
        card.setId("card_new");
        card.setCardType(CardType.BACK_TO_FRONT);
        card.setStatus(CardStatus.NEW);
        card.setDifficulty(null);
        card.setInterval(0);
        return card;
    }

    private Card createReviewCard(int interval) {
        Card card = new Card();
        card.setId("card_1");
        card.setCardType(CardType.BACK_TO_FRONT);
        card.setStatus(CardStatus.REVIEW);
        card.setDifficulty(Difficulty.MEDIUM);
        card.setInterval(interval);
        return card;
    }
}
