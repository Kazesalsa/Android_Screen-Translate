package com.dack.screentranslate.feature_anki;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.model.enums.Difficulty;
import com.dack.screentranslate.common.utils.ValidationUtils;
import com.dack.screentranslate.feature_anki.data.repository.CardRepository;
import com.dack.screentranslate.feature_anki.srs.AnswerEvaluator;
import com.dack.screentranslate.feature_anki.srs.ErrorSeverityTier;
import com.dack.screentranslate.feature_anki.srs.SrsConfig;
import com.dack.screentranslate.feature_anki.srs.SrsScheduler;
import com.dack.screentranslate.feature_anki.srs.TypedAnswerEvaluation;
import com.google.firebase.Timestamp;

import org.junit.Before;
import org.junit.Test;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    @Test
    public void testPersonalizedSrsPresetsAndOrdering() {
        SrsConfig intensive = SrsConfig.fromPreset(SrsConfig.PacePreset.INTENSIVE);
        SrsConfig standard = SrsConfig.fromPreset(SrsConfig.PacePreset.STANDARD);
        SrsConfig relaxed = SrsConfig.fromPreset(SrsConfig.PacePreset.RELAXED);

        TypedAnswerEvaluation perfect = evaluator.evaluateAgainstExpected("apple", "apple");
        Card newCard = createNewCard();

        assertEquals(2, scheduler.previewIntervalDays(newCard, perfect, Difficulty.MEDIUM, intensive));
        assertEquals(3, scheduler.previewIntervalDays(newCard, perfect, Difficulty.MEDIUM, standard));
        assertEquals(4, scheduler.previewIntervalDays(newCard, perfect, Difficulty.MEDIUM, relaxed));

        Card reviewCard = createReviewCard(10);
        int daysIntensive = scheduler.previewIntervalDays(reviewCard, perfect, Difficulty.MEDIUM, intensive);
        int daysStandard = scheduler.previewIntervalDays(reviewCard, perfect, Difficulty.MEDIUM, standard);
        int daysRelaxed = scheduler.previewIntervalDays(reviewCard, perfect, Difficulty.MEDIUM, relaxed);

        assertEquals(14, daysIntensive);
        assertEquals(15, daysStandard);
        assertEquals(17, daysRelaxed);
        assertTrue(daysIntensive < daysStandard);
        assertTrue(daysStandard < daysRelaxed);
    }

    @Test
    public void testCustomSrsConfigClampingAndMaxIntervalCap() {
        SrsConfig custom = SrsConfig.custom(2, 5, 10, 1.50, 25);
        assertEquals(SrsConfig.PacePreset.CUSTOM, custom.getPreset());
        assertEquals(150, custom.getModifierPercent());

        TypedAnswerEvaluation perfect = evaluator.evaluateAgainstExpected("apple", "apple");
        Card nearCapCard = createReviewCard(20);

        assertEquals(25, scheduler.previewIntervalDays(nearCapCard, perfect, Difficulty.MEDIUM, custom));
        assertEquals(25, scheduler.previewIntervalDays(nearCapCard, perfect, Difficulty.EASY, custom));

        SrsConfig clamped = SrsConfig.custom(10, 3, 1, 5.0, 4);
        assertEquals(SrsConfig.MIN_MAX_INTERVAL_DAYS, clamped.getMaxIntervalDays());
        assertEquals(7, clamped.getHardDays());
        assertEquals(7, clamped.getMediumDays());
        assertEquals(7, clamped.getEasyDays());
        assertEquals(SrsConfig.MAX_INTERVAL_MODIFIER, clamped.getIntervalModifier(), 0.0001);
    }

    @Test
    public void testSimulatePerfectScheduleMatchesUserPace() {
        List<Integer> intensive = scheduler.simulatePerfectSchedule(
                SrsConfig.fromPreset(SrsConfig.PacePreset.INTENSIVE), Difficulty.MEDIUM, 5);
        List<Integer> standard = scheduler.simulatePerfectSchedule(
                SrsConfig.standard(), Difficulty.MEDIUM, 5);
        List<Integer> relaxed = scheduler.simulatePerfectSchedule(
                SrsConfig.fromPreset(SrsConfig.PacePreset.RELAXED), Difficulty.MEDIUM, 5);

        assertEquals(Arrays.asList(2, 3, 4, 5, 7), intensive);
        assertEquals(Arrays.asList(3, 5, 8, 12, 18), standard);
        assertEquals(Arrays.asList(4, 7, 12, 20, 33), relaxed);
    }

    @Test
    public void testIntensiveConfigShortensPenalizedIntervalOnMistakes() {
        Card reviewCard = createReviewCard(20);
        TypedAnswerEvaluation minorErr = evaluator.evaluateAgainstExpected("abcdefghij", "abcdefghXX");

        int standardDays = scheduler.previewIntervalDays(reviewCard, minorErr, Difficulty.MEDIUM, SrsConfig.standard());
        int intensiveDays = scheduler.previewIntervalDays(
                reviewCard, minorErr, Difficulty.MEDIUM, SrsConfig.fromPreset(SrsConfig.PacePreset.INTENSIVE));

        assertEquals(13, standardDays);
        assertEquals(9, intensiveDays);
        assertTrue(intensiveDays < standardDays);
    }

    @Test
    public void testUserSrsConfigSerializationAndBackwardCompatibleDefaults() {
        User user = new User();
        user.setId("u_123");
        user.setUsername("tai");
        user.setFullName("Tan Tai");
        user.setEmail("tai@example.com");
        SrsConfig custom = SrsConfig.custom(2, 4, 8, 0.85, 60);
        user.setSrsConfig(custom);

        Map<String, Object> firestoreMap = user.toMap();
        User restored = User.fromMap("u_123", firestoreMap);
        assertEquals(custom, restored.getSrsConfig());

        Map<String, Object> legacyDoc = new HashMap<>();
        legacyDoc.put(User.FIELD_USERNAME, "legacy");
        legacyDoc.put(User.FIELD_FULL_NAME, "Legacy User");
        legacyDoc.put(User.FIELD_EMAIL, "legacy@example.com");
        User legacyUser = User.fromMap("u_old", legacyDoc);
        assertEquals(SrsConfig.standard(), legacyUser.getSrsConfig());
    }

    @Test
    public void testFlexibleCardDayCycleSetsFixedDueDateWithoutSrsGrowth() {
        Card card = createNewCard();
        card.setFlexible(true);
        card.setFlexibleIntervalValue(1);
        card.setFlexibleIntervalUnit(Card.FLEXIBLE_UNIT_DAYS);

        TypedAnswerEvaluation perfect = evaluator.evaluateAgainstExpected("apple", "apple");
        assertEquals("Lặp lại", scheduler.previewIntervalLabel(card, perfect, Difficulty.AGAIN, SrsConfig.standard()));
        assertEquals("1 ngày", scheduler.previewIntervalLabel(card, perfect, Difficulty.HARD, SrsConfig.standard()));
        assertEquals("1 ngày", scheduler.previewIntervalLabel(card, perfect, Difficulty.MEDIUM, SrsConfig.standard()));
        assertEquals("1 ngày", scheduler.previewIntervalLabel(card, perfect, Difficulty.EASY, SrsConfig.standard()));

        for (int i = 0; i < 3; i++) {
            scheduler.applyCombinedReview(card, perfect, Difficulty.EASY);
            assertEquals(CardStatus.REVIEW, card.getStatus());
            assertEquals(1, card.getInterval());
            long diffMillis = card.getDueDate().toDate().getTime() - card.getLastReviewedAt().toDate().getTime();
            assertEquals(TimeUnit.DAYS.toMillis(1), diffMillis);
        }
    }

    @Test
    public void testFlexibleCardHourCycleSetsFixedHourlyDueDate() {
        Card card = createReviewCard(10);
        card.setFlexible(true);
        card.setFlexibleIntervalValue(2);
        card.setFlexibleIntervalUnit(Card.FLEXIBLE_UNIT_HOURS);

        TypedAnswerEvaluation perfect = evaluator.evaluateAgainstExpected("apple", "apple");
        assertEquals("2 giờ", scheduler.previewIntervalLabel(card, perfect, Difficulty.MEDIUM, SrsConfig.standard()));

        scheduler.applyCombinedReview(card, perfect, Difficulty.MEDIUM);
        assertEquals(CardStatus.REVIEW, card.getStatus());
        assertEquals(10, card.getInterval());
        long diffMillis = card.getDueDate().toDate().getTime() - card.getLastReviewedAt().toDate().getTime();
        assertEquals(TimeUnit.HOURS.toMillis(2), diffMillis);
    }

    @Test
    public void testDisablingFlexibleReturnsCardToNormalSrsAlgorithm() {
        Card card = createReviewCard(10);
        card.setFlexible(true);
        card.setFlexibleIntervalValue(1);
        card.setFlexibleIntervalUnit(Card.FLEXIBLE_UNIT_DAYS);

        TypedAnswerEvaluation perfect = evaluator.evaluateAgainstExpected("apple", "apple");
        assertEquals(1, scheduler.previewIntervalDays(card, perfect, Difficulty.MEDIUM));

        card.setFlexible(false);
        assertEquals(15, scheduler.previewIntervalDays(card, perfect, Difficulty.MEDIUM));
        assertEquals("15 ngày", scheduler.previewIntervalLabel(card, perfect, Difficulty.MEDIUM, SrsConfig.standard()));

        scheduler.applyCombinedReview(card, perfect, Difficulty.MEDIUM);
        assertEquals(15, card.getInterval());
        assertEquals(CardStatus.REVIEW, card.getStatus());
    }

    @Test
    public void testFlexibleCardFirestoreAndRoomEntitySerialization() {
        Card card = createReviewCard(5);
        card.setNoteId("n_1");
        card.setDeckId("d_1");
        card.setFlexible(true);
        card.setFlexibleIntervalValue(3);
        card.setFlexibleIntervalUnit(Card.FLEXIBLE_UNIT_HOURS);

        Card fromFirestore = Card.fromMap("card_1", card.toMap());
        assertTrue(fromFirestore.isFlexible());
        assertEquals(3, fromFirestore.getFlexibleIntervalValue());
        assertEquals(Card.FLEXIBLE_UNIT_HOURS, fromFirestore.getFlexibleIntervalUnit());

        Card roundTripped = com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper.toModel(
                com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper.toEntity(card));
        assertTrue(roundTripped.isFlexible());
        assertEquals(3, roundTripped.getFlexibleIntervalValue());
        assertEquals(Card.FLEXIBLE_UNIT_HOURS, roundTripped.getFlexibleIntervalUnit());

        Map<String, Object> legacyCardDoc = new HashMap<>();
        legacyCardDoc.put(Card.FIELD_NOTE_ID, "n_old");
        legacyCardDoc.put(Card.FIELD_DECK_ID, "d_old");
        Card legacyCard = Card.fromMap("c_old", legacyCardDoc);
        assertFalse(legacyCard.isFlexible());
        assertEquals(1, legacyCard.getFlexibleIntervalValue());
        assertEquals(Card.FLEXIBLE_UNIT_DAYS, legacyCard.getFlexibleIntervalUnit());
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
