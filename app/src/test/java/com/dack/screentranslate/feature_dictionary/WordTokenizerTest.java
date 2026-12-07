package com.dack.screentranslate.feature_dictionary;

import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Unit Test thuần JVM cho {@link WordTokenizer} và {@link WordToken}.
 */
public class WordTokenizerTest {

    @Test
    public void normalizeWord_trimsCollapsesWhitespaceAndLowercases() {
        assertEquals("", WordTokenizer.normalizeWord(null));
        assertEquals("", WordTokenizer.normalizeWord(""));
        assertEquals("", WordTokenizer.normalizeWord("   \t\r\n\u00A0  "));
        assertEquals("hello", WordTokenizer.normalizeWord("  HeLLo  "));
        assertEquals("ice cream", WordTokenizer.normalizeWord("  Ice   \t\n  CREAM \u00A0 "));
        assertEquals("well-known", WordTokenizer.normalizeWord("Well-Known"));
        assertEquals("don't", WordTokenizer.normalizeWord("DON'T"));
    }

    @Test
    public void cleanLookupWord_stripsSurroundingPunctuationAndWhitespace() {
        assertEquals("", WordTokenizer.cleanLookupWord(null));
        assertEquals("", WordTokenizer.cleanLookupWord("   "));
        assertEquals("", WordTokenizer.cleanLookupWord("...!!!???"));
        assertEquals("hello", WordTokenizer.cleanLookupWord("Hello,"));
        assertEquals("running", WordTokenizer.cleanLookupWord("\"running\"!"));
        assertEquals("well-known", WordTokenizer.cleanLookupWord("(( \"Well-known\" ))!"));
        assertEquals("don't", WordTokenizer.cleanLookupWord("  don't! "));
        assertEquals("bonjour", WordTokenizer.cleanLookupWord("«Bonjour»…"));
    }

    @Test
    public void tokenize_handlesComplexPunctuationHyphensApostrophesAndIndices() {
        String sentence = "\"Hello,\" she said — it's a well-known (2025) state-of-the-art test… «bonjour»!";
        List<WordToken> tokens = WordTokenizer.tokenize(sentence);

        String[] expectedDisplay = {
                "Hello", "she", "said", "it's", "a", "well-known", "state-of-the-art", "test", "bonjour"
        };
        assertEquals(expectedDisplay.length, tokens.size());

        for (int i = 0; i < expectedDisplay.length; i++) {
            WordToken token = tokens.get(i);
            assertEquals(expectedDisplay[i], token.getDisplayText());
            assertEquals(WordTokenizer.normalizeWord(expectedDisplay[i]), token.getNormalizedWord());
            assertEquals(
                    token.getDisplayText(),
                    sentence.substring(token.getStartIndex(), token.getEndIndex())
            );
        }
    }

    @Test
    public void tokenize_stripsLeadingTrailingQuotesAndHyphensAndHandlesUnicode() {
        String sentence = "--Serendipity-- 'quoted' “amazing” ‘tiếng’ Việt 水 12345 $99.99";
        List<WordToken> tokens = WordTokenizer.tokenize(sentence);

        String[] expected = {"Serendipity", "quoted", "amazing", "tiếng", "Việt", "水"};
        assertEquals(expected.length, tokens.size());
        for (int i = 0; i < expected.length; i++) {
            WordToken token = tokens.get(i);
            assertEquals(expected[i], token.getDisplayText());
            assertEquals(expected[i], sentence.substring(token.getStartIndex(), token.getEndIndex()));
        }
    }

    @Test
    public void tokenize_returnsEmptyForNullBlankOrNoiseOnly() {
        assertTrue(WordTokenizer.tokenize(null).isEmpty());
        assertTrue(WordTokenizer.tokenize("   \n\t ").isEmpty());
        assertTrue(WordTokenizer.tokenize("12345 ... --- @#$% (2025)").isEmpty());
    }

    @Test
    public void isValidLookupWord_filtersEmptyNumericAndOcrNoise() {
        assertFalse(WordTokenizer.isValidLookupWord(null));
        assertFalse(WordTokenizer.isValidLookupWord(""));
        assertFalse(WordTokenizer.isValidLookupWord("   "));
        assertFalse(WordTokenizer.isValidLookupWord("12345"));
        assertFalse(WordTokenizer.isValidLookupWord("12.99"));
        assertFalse(WordTokenizer.isValidLookupWord("$100%"));
        assertFalse(WordTokenizer.isValidLookupWord("..."));
        assertFalse(WordTokenizer.isValidLookupWord("---"));
        assertFalse(WordTokenizer.isValidLookupWord("@#$%"));
        assertFalse(WordTokenizer.isValidLookupWord("100px"));
        assertFalse(WordTokenizer.isValidLookupWord("1234a"));
        assertFalse(WordTokenizer.isValidLookupWord("aaaaaa"));
        assertFalse(WordTokenizer.isValidLookupWord("a--b"));
        assertFalse(WordTokenizer.isValidLookupWord("x"));
        assertFalse(WordTokenizer.isValidLookupWord("a".repeat(65)));

        assertTrue(WordTokenizer.isValidLookupWord("hello"));
        assertTrue(WordTokenizer.isValidLookupWord("Hello,"));
        assertTrue(WordTokenizer.isValidLookupWord("well-known"));
        assertTrue(WordTokenizer.isValidLookupWord("don't"));
        assertTrue(WordTokenizer.isValidLookupWord("a"));
        assertTrue(WordTokenizer.isValidLookupWord("I"));
        assertTrue(WordTokenizer.isValidLookupWord("水"));
        assertTrue(WordTokenizer.isValidLookupWord("covid19"));
    }

    @Test
    public void generateStemCandidates_returnsExpectedEnglishRootsInPriorityOrder() {
        assertEquals("study", WordTokenizer.generateStemCandidates("studied").get(0));
        assertEquals("run", WordTokenizer.generateStemCandidates("running").get(0));
        assertEquals("make", WordTokenizer.generateStemCandidates("making").get(0));
        assertEquals("box", WordTokenizer.generateStemCandidates("boxes").get(0));
        assertEquals("book", WordTokenizer.generateStemCandidates("books").get(0));
        assertEquals("play", WordTokenizer.generateStemCandidates("played").get(0));
        assertEquals("city", WordTokenizer.generateStemCandidates("cities").get(0));
        assertEquals("stop", WordTokenizer.generateStemCandidates("stopped").get(0));
        assertEquals("watch", WordTokenizer.generateStemCandidates("watches").get(0));
        assertEquals("teacher", WordTokenizer.generateStemCandidates("teacher's").get(0));
        assertEquals("happy", WordTokenizer.generateStemCandidates("happier").get(0));
        assertTrue(WordTokenizer.generateStemCandidates("knives").contains("knife"));
    }

    @Test
    public void generateStemCandidates_handlesShortMultiWordAndUniqueness() {
        assertTrue(WordTokenizer.generateStemCandidates(null).isEmpty());
        assertTrue(WordTokenizer.generateStemCandidates("").isEmpty());
        assertTrue(WordTokenizer.generateStemCandidates("go").isEmpty());
        assertTrue(WordTokenizer.generateStemCandidates("ice cream").isEmpty());

        List<String> candidates = WordTokenizer.generateStemCandidates("STUDIED");
        assertFalse(candidates.isEmpty());
        assertFalse(candidates.contains("studied"));
        Set<String> unique = new HashSet<>(candidates);
        assertEquals(unique.size(), candidates.size());
    }
}
