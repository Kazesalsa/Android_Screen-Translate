package com.dack.screentranslate.feature_anki.srs;

import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardType;

import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class AnswerEvaluator {

    private static final Locale VIETNAMESE_LOCALE = Locale.forLanguageTag("vi");

    public AnswerEvaluator() {
    }

    public TypedAnswerEvaluation evaluate(CardType cardType, Note note, String userInput) {
        if (note == null) {
            throw new IllegalArgumentException("Note must not be null");
        }
        CardType resolvedType = cardType != null ? cardType : CardType.FRONT_TO_BACK;
        if (resolvedType == CardType.FRONT_TO_BACK) {
            return evaluateBestCandidate(extractMeaningCandidates(note.getMeaning()), userInput);
        }
        return evaluateAgainstExpected(note.getWord(), userInput);
    }

    public TypedAnswerEvaluation createSkippedEvaluation(CardType cardType, Note note) {
        if (note == null) {
            throw new IllegalArgumentException("Note must not be null");
        }
        CardType resolvedType = cardType != null ? cardType : CardType.FRONT_TO_BACK;
        String rawExpected = resolvedType == CardType.FRONT_TO_BACK ? note.getMeaning() : note.getWord();
        String normalizedExpected = normalize(rawExpected);
        List<String> expectedGraphemes = splitGraphemes(normalizedExpected);
        int expectedLen = expectedGraphemes.size();
        boolean[] allMatched = new boolean[expectedLen];
        Arrays.fill(allMatched, true);

        return new TypedAnswerEvaluation(
                normalizedExpected,
                normalizedExpected,
                expectedGraphemes,
                allMatched,
                Collections.emptyList(),
                expectedLen,
                expectedLen,
                0,
                0.0,
                ErrorSeverityTier.PERFECT,
                true
        );
    }

    public TypedAnswerEvaluation evaluateAgainstExpected(String expectedAnswer, String userInput) {
        String normalizedExpected = normalize(expectedAnswer);
        String normalizedInput = normalize(userInput);

        List<String> expectedGraphemes = splitGraphemes(normalizedExpected);
        List<String> inputGraphemes = splitGraphemes(normalizedInput);

        int expectedLen = expectedGraphemes.size();
        int inputLen = inputGraphemes.size();

        boolean[] matchedPositions = new boolean[expectedLen];
        List<String> wrongTyped = new ArrayList<>();
        int matchedChars = 0;

        for (int i = 0; i < expectedLen; i++) {
            if (i < inputLen && expectedGraphemes.get(i).equals(inputGraphemes.get(i))) {
                matchedPositions[i] = true;
                matchedChars++;
            } else {
                matchedPositions[i] = false;
                if (i < inputLen) {
                    wrongTyped.add(inputGraphemes.get(i));
                }
            }
        }

        for (int i = expectedLen; i < inputLen; i++) {
            wrongTyped.add(inputGraphemes.get(i));
        }

        int wrongInExpected = expectedLen - matchedChars;
        int extraChars = Math.max(0, inputLen - expectedLen);
        int totalWrongChars = wrongInExpected + extraChars;

        double errorRate;
        if (expectedLen == 0) {
            errorRate = inputLen == 0 ? 0.0 : 1.0;
        } else {
            errorRate = Math.min(1.0, (double) totalWrongChars / (double) expectedLen);
        }

        ErrorSeverityTier tier = ErrorSeverityTier.fromErrorRate(errorRate);

        return new TypedAnswerEvaluation(
                normalizedExpected,
                normalizedInput,
                expectedGraphemes,
                matchedPositions,
                wrongTyped,
                expectedLen,
                matchedChars,
                totalWrongChars,
                errorRate,
                tier,
                false
        );
    }

    private TypedAnswerEvaluation evaluateBestCandidate(List<String> candidates, String userInput) {
        if (candidates.isEmpty()) {
            return evaluateAgainstExpected("", userInput);
        }
        TypedAnswerEvaluation best = null;
        for (String candidate : candidates) {
            TypedAnswerEvaluation current = evaluateAgainstExpected(candidate, userInput);
            if (best == null
                    || current.getErrorRate() < best.getErrorRate()
                    || (current.getErrorRate() == best.getErrorRate()
                    && current.getMatchedChars() > best.getMatchedChars())) {
                best = current;
            }
        }
        return best;
    }

    private List<String> extractMeaningCandidates(String rawMeaning) {
        List<String> candidates = new ArrayList<>();
        if (rawMeaning == null || rawMeaning.trim().isEmpty()) {
            return candidates;
        }
        String trimmedFull = rawMeaning.trim();
        candidates.add(trimmedFull);
        String[] parts = trimmedFull.split("[,;/]");
        if (parts.length > 1) {
            for (String part : parts) {
                String cleaned = part.trim();
                if (!cleaned.isEmpty() && !cleaned.equals(trimmedFull)) {
                    candidates.add(cleaned);
                }
            }
        }
        return candidates;
    }

    private String normalize(String input) {
        if (input == null) {
            return "";
        }
        String nfc = Normalizer.normalize(input, Normalizer.Form.NFC);
        String collapsed = nfc.trim().replaceAll("\\s+", " ");
        return collapsed.toLowerCase(VIETNAMESE_LOCALE);
    }

    private List<String> splitGraphemes(String text) {
        List<String> graphemes = new ArrayList<>();
        if (text.isEmpty()) {
            return graphemes;
        }
        BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(text);
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
            graphemes.add(text.substring(start, end));
        }
        return graphemes;
    }
}
