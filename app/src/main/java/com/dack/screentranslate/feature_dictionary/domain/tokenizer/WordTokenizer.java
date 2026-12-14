package com.dack.screentranslate.feature_dictionary.domain.tokenizer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Bộ tách từ, chuẩn hóa từ vựng, lọc nhiễu OCR và sinh dạng gốc tiếng Anh cơ bản (basic stemmer).
 * <p>
 * Thuần Java (không dùng bất kỳ class {@code android.*} nào) để chạy độc lập trên JVM Unit Test.
 */
public final class WordTokenizer {

    private static final int MAX_LOOKUP_WORD_LENGTH = 64;
    private static final int MAX_CONSECUTIVE_IDENTICAL_CHARS = 3;

    /**
     * Tập dấu câu bao quanh thường gặp trong kết quả OCR hoặc câu văn chuẩn.
     */
    private static final String SURROUNDING_PUNCTUATION =
            ".,!?;:\"'()[]{}<>«»\u201C\u201D\u2018\u2019\u2026\u2013\u2014-_~`|/\\@#$%^&*+=•·";

    private WordTokenizer() {
        // Ngăn khởi tạo instance
    }

    /**
     * Chuẩn hóa chuỗi từ vựng: cắt khoảng trắng đầu/cuối, gộp mọi chuỗi khoảng trắng bên trong
     * thành 1 dấu cách đơn và chuyển về chữ thường theo {@link Locale#ROOT}.
     * Trả về chuỗi rỗng {@code ""} nếu {@code raw} null hoặc chỉ chứa khoảng trắng.
     */
    @NonNull
    public static String normalizeWord(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        boolean inWhitespace = false;
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (isWhitespaceChar(ch)) {
                if (sb.length() > 0) {
                    inWhitespace = true;
                }
            } else {
                if (inWhitespace) {
                    sb.append(' ');
                    inWhitespace = false;
                }
                sb.append(ch);
            }
        }
        if (sb.length() == 0) {
            return "";
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /**
     * Chuẩn hóa chuỗi từ vựng và loại bỏ dấu câu/khoảng trắng bao quanh
     * (ví dụ {@code "\"running\"!"} -&gt; {@code "running"}, {@code "Hello,"} -&gt; {@code "hello"})
     * để dùng nhất quán cho tra từ điển, khóa cache, stem fallback và kiểm tra từ đã lưu.
     * Trả về chuỗi rỗng {@code ""} nếu {@code raw} null, rỗng hoặc chỉ chứa dấu câu/khoảng trắng.
     */
    @NonNull
    public static String cleanLookupWord(@Nullable String raw) {
        String current = normalizeWord(raw);
        if (current.isEmpty()) {
            return "";
        }
        while (!current.isEmpty()) {
            String stripped = normalizeWord(stripSurroundingPunctuation(current));
            if (stripped.equals(current)) {
                break;
            }
            current = stripped;
        }
        return current;
    }

    /**
     * Tách một câu (thường từ OCR) thành danh sách {@link WordToken} hợp lệ để người dùng chạm tra từ.
     * <p>
     * Loại bỏ dấu câu bao quanh ({@code .,!?;:"'()[]{}<>«»""''…}), giữ nguyên dấu gạch nối nội bộ
     * ({@code well-known}) và dấu nháy đơn nội bộ ({@code don't}), đồng thời lọc bỏ số thuần và nhiễu OCR.
     */
    @NonNull
    public static List<WordToken> tokenize(@Nullable String sentence) {
        if (sentence == null || sentence.isEmpty()) {
            return Collections.emptyList();
        }

        List<WordToken> tokens = new ArrayList<>();
        int length = sentence.length();
        int i = 0;

        while (i < length) {
            if (!isWordCoreChar(sentence.charAt(i))) {
                i++;
                continue;
            }

            int start = i;
            i++;
            while (i < length) {
                char current = sentence.charAt(i);
                if (isWordCoreChar(current)) {
                    i++;
                } else if (current == '-'
                        && i + 1 < length
                        && isWordCoreChar(sentence.charAt(i - 1))
                        && isWordCoreChar(sentence.charAt(i + 1))) {
                    // Giữ gạch nối nội bộ như "well-known", "state-of-the-art"
                    i++;
                } else if (isApostrophe(current)
                        && i + 1 < length
                        && isLetterOrCombiningMark(sentence.charAt(i - 1))
                        && Character.isLetter(sentence.charAt(i + 1))) {
                    // Giữ apostrophe nội bộ như "don't", "it's", "O'Brien"
                    i++;
                } else {
                    break;
                }
            }

            int end = i;
            String displayText = sentence.substring(start, end);
            if (isValidLookupWord(displayText)) {
                String normalized = normalizeWord(displayText);
                tokens.add(new WordToken(displayText, normalized, start, end));
            }
        }

        return Collections.unmodifiableList(tokens);
    }

    /**
     * Kiểm tra một chuỗi có phải từ hợp lệ để tra từ điển hay không.
     * Lọc bỏ chuỗi rỗng, chỉ chứa số, chỉ chứa dấu câu, ký tự lạ hoặc nhiễu OCR.
     */
    public static boolean isValidLookupWord(@Nullable String raw) {
        if (raw == null) {
            return false;
        }
        String cleaned = cleanLookupWord(raw);
        if (cleaned.isEmpty() || cleaned.length() > MAX_LOOKUP_WORD_LENGTH) {
            return false;
        }

        int letterCount = 0;
        int digitCount = 0;
        int consecutiveSame = 1;
        char prevChar = 0;

        for (int i = 0; i < cleaned.length(); i++) {
            char ch = cleaned.charAt(i);

            if (i > 0 && ch == prevChar) {
                consecutiveSame++;
                if (consecutiveSame > MAX_CONSECUTIVE_IDENTICAL_CHARS) {
                    return false;
                }
            } else {
                consecutiveSame = 1;
            }

            if (Character.isLetter(ch)) {
                letterCount++;
            } else if (Character.isDigit(ch)) {
                digitCount++;
            } else if (isCombiningMark(ch) || ch == ' ') {
                // Hợp lệ (dấu thanh tổ hợp Unicode hoặc dấu cách giữa cụm từ)
            } else if (ch == '-' || isApostrophe(ch)) {
                // Không cho phép 2 dấu nối liên tiếp (ví dụ "a--b", "don''t")
                if (i == 0 || i == cleaned.length() - 1 || prevChar == '-' || isApostrophe(prevChar)) {
                    return false;
                }
            } else {
                // Ký tự lạ / symbol giữa từ (ví dụ URL, email, rác OCR "@#$%")
                return false;
            }

            prevChar = ch;
        }

        if (letterCount == 0) {
            return false;
        }

        // Loại bỏ token thiên về số/mã đo đạc (ví dụ "100px", "1234a", "2025s")
        if (digitCount > letterCount) {
            return false;
        }

        // Với token 1 ký tự duy nhất: chỉ chấp nhận chữ tượng hình CJK hoặc từ đơn tiếng Anh ("a", "i")
        if (cleaned.length() == 1) {
            int codePoint = cleaned.codePointAt(0);
            if (isEastAsianWordChar(codePoint)) {
                return true;
            }
            char single = cleaned.charAt(0);
            return single == 'a' || single == 'i';
        }

        return true;
    }

    /**
     * Sinh danh sách ứng viên dạng gốc tiếng Anh theo thứ tự ưu tiên (không trùng lặp)
     * để fallback khi tra Free Dictionary API trả về 404.
     * <p>
     * Ví dụ:
     * <ul>
     *     <li>{@code studied -> study}</li>
     *     <li>{@code running -> run}</li>
     *     <li>{@code making -> make}</li>
     *     <li>{@code boxes -> box}</li>
     *     <li>{@code books -> book}</li>
     *     <li>{@code played -> play}</li>
     * </ul>
     */
    @NonNull
    public static List<String> generateStemCandidates(@Nullable String normalizedWord) {
        String word = normalizeWord(normalizedWord);
        if (word.length() < 3 || word.indexOf(' ') >= 0) {
            return Collections.emptyList();
        }

        Set<String> candidates = new LinkedHashSet<>();
        int len = word.length();

        // 0. Sở hữu cách ('s / ’s): teacher's -> teacher
        if ((word.endsWith("'s") || word.endsWith("\u2019s")) && len > 3) {
            addCandidate(candidates, word, word.substring(0, len - 2));
        }

        // 1. Đuôi -ies: studies -> study, cities -> city, lies -> lie, movies -> movie
        if (word.endsWith("ies") && len > 3) {
            if (len > 4) {
                addCandidate(candidates, word, word.substring(0, len - 3) + "y");
                addCandidate(candidates, word, word.substring(0, len - 1));
            } else {
                addCandidate(candidates, word, word.substring(0, len - 1));
                addCandidate(candidates, word, word.substring(0, len - 3) + "y");
            }
        }

        // 2. Đuôi -ied: studied -> study, carried -> carry, died -> die
        if (word.endsWith("ied") && len > 3) {
            if (len > 4) {
                addCandidate(candidates, word, word.substring(0, len - 3) + "y");
                addCandidate(candidates, word, word.substring(0, len - 1));
            } else {
                addCandidate(candidates, word, word.substring(0, len - 1));
                addCandidate(candidates, word, word.substring(0, len - 3) + "y");
            }
        }

        // 3. Đuôi -ing: running -> run, making -> make, lying -> lie, playing -> play
        if (word.endsWith("ing") && len > 4) {
            String base = word.substring(0, len - 3);
            if (word.endsWith("ying") && base.length() <= 3) {
                // lying -> lie, dying -> die, tying -> tie
                addCandidate(candidates, word, word.substring(0, len - 4) + "ie");
                addCandidate(candidates, word, base);
            } else if (hasDoubledEndingConsonant(base)) {
                String undoubled = base.substring(0, base.length() - 1);
                if (isNaturallyDoubledConsonant(base.charAt(base.length() - 1))) {
                    // falling -> fall, passing -> pass, travelling -> travel
                    addCandidate(candidates, word, base);
                    addCandidate(candidates, word, undoubled);
                } else {
                    // running -> run, stopping -> stop, swimming -> swim
                    addCandidate(candidates, word, undoubled);
                    addCandidate(candidates, word, base);
                }
                addCandidate(candidates, word, base + "e");
            } else if (likelyDroppedSilentE(base)) {
                // making -> make, writing -> write, loving -> love, dancing -> dance
                addCandidate(candidates, word, base + "e");
                addCandidate(candidates, word, base);
            } else {
                // playing -> play, working -> work, visiting -> visit
                addCandidate(candidates, word, base);
                addCandidate(candidates, word, base + "e");
            }
        }

        // 4. Đuôi -ed (ngoài -ied): played -> play, stopped -> stop, loved -> love, created -> create
        if (word.endsWith("ed") && !word.endsWith("ied") && len > 3) {
            String baseEd = word.substring(0, len - 2);
            String baseD = word.substring(0, len - 1);
            if (hasDoubledEndingConsonant(baseEd)) {
                String undoubled = baseEd.substring(0, baseEd.length() - 1);
                if (isNaturallyDoubledConsonant(baseEd.charAt(baseEd.length() - 1))) {
                    addCandidate(candidates, word, baseEd);
                    addCandidate(candidates, word, undoubled);
                } else {
                    addCandidate(candidates, word, undoubled);
                    addCandidate(candidates, word, baseEd);
                }
                addCandidate(candidates, word, baseD);
            } else if (likelyDroppedSilentE(baseEd)) {
                addCandidate(candidates, word, baseD);
                addCandidate(candidates, word, baseEd);
            } else {
                addCandidate(candidates, word, baseEd);
                addCandidate(candidates, word, baseD);
            }
        }

        // 5. Đuôi -ves: knives -> knife, leaves -> leaf, loves -> love
        if (word.endsWith("ves") && len > 4) {
            String stem = word.substring(0, len - 3);
            addCandidate(candidates, word, word.substring(0, len - 1));
            addCandidate(candidates, word, stem + "f");
            addCandidate(candidates, word, stem + "fe");
        }

        // 6. Đuôi -es: boxes -> box, watches -> watch, dishes -> dish, makes -> make
        if (word.endsWith("es") && !word.endsWith("ies") && len > 3) {
            String withoutEs = word.substring(0, len - 2);
            String withoutS = word.substring(0, len - 1);
            if (takesEsPlural(withoutEs)) {
                addCandidate(candidates, word, withoutEs);
                addCandidate(candidates, word, withoutS);
            } else {
                addCandidate(candidates, word, withoutS);
                addCandidate(candidates, word, withoutEs);
            }
        }

        // 7. Đuôi -s: books -> book, cats -> cat, runs -> run (tránh từ kết thúc bằng "ss")
        if (word.endsWith("s") && !word.endsWith("ss") && len > 3) {
            addCandidate(candidates, word, word.substring(0, len - 1));
        }

        // 8. So sánh hơn / nhất cơ bản (-ier/-iest, -er/-est)
        if (word.endsWith("iest") && len > 5) {
            addCandidate(candidates, word, word.substring(0, len - 4) + "y");
        } else if (word.endsWith("est") && len > 5) {
            String base = word.substring(0, len - 3);
            if (hasDoubledEndingConsonant(base)) {
                addCandidate(candidates, word, base.substring(0, base.length() - 1));
            }
            if (likelyDroppedSilentE(base)) {
                addCandidate(candidates, word, base + "e");
                addCandidate(candidates, word, base);
            } else {
                addCandidate(candidates, word, base);
                addCandidate(candidates, word, base + "e");
            }
        } else if (word.endsWith("ier") && len > 4) {
            addCandidate(candidates, word, word.substring(0, len - 3) + "y");
        } else if (word.endsWith("er") && len > 4) {
            String base = word.substring(0, len - 2);
            if (hasDoubledEndingConsonant(base)) {
                addCandidate(candidates, word, base.substring(0, base.length() - 1));
            }
            if (likelyDroppedSilentE(base)) {
                addCandidate(candidates, word, base + "e");
                addCandidate(candidates, word, base);
            } else {
                addCandidate(candidates, word, base);
                addCandidate(candidates, word, base + "e");
            }
        }

        if (candidates.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<>(candidates));
    }

    private static void addCandidate(@NonNull Set<String> candidates,
                                     @NonNull String original,
                                     @Nullable String candidate) {
        if (candidate != null && candidate.length() >= 2 && !candidate.equals(original)) {
            candidates.add(candidate);
        }
    }

    @NonNull
    private static String stripSurroundingPunctuation(@NonNull String input) {
        int start = 0;
        int end = input.length();
        while (start < end && isSurroundingPunctuation(input.charAt(start))) {
            start++;
        }
        while (end > start && isSurroundingPunctuation(input.charAt(end - 1))) {
            end--;
        }
        return input.substring(start, end);
    }

    private static boolean isSurroundingPunctuation(char ch) {
        if (SURROUNDING_PUNCTUATION.indexOf(ch) >= 0) {
            return true;
        }
        int type = Character.getType(ch);
        return type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION
                || type == Character.DASH_PUNCTUATION;
    }

    private static boolean isWhitespaceChar(char ch) {
        return Character.isWhitespace(ch) || ch == '\u00A0' || ch == '\u2007' || ch == '\u202F';
    }

    private static boolean isWordCoreChar(char ch) {
        return Character.isLetterOrDigit(ch) || isCombiningMark(ch);
    }

    private static boolean isLetterOrCombiningMark(char ch) {
        return Character.isLetter(ch) || isCombiningMark(ch);
    }

    private static boolean isCombiningMark(char ch) {
        int type = Character.getType(ch);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
    }

    private static boolean isApostrophe(char ch) {
        return ch == '\'' || ch == '\u2019';
    }

    private static boolean isEastAsianWordChar(int codePoint) {
        if (Character.isIdeographic(codePoint)) {
            return true;
        }
        Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
        return script == Character.UnicodeScript.HAN
                || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA
                || script == Character.UnicodeScript.HANGUL;
    }

    private static boolean isAsciiVowel(char ch) {
        return ch == 'a' || ch == 'e' || ch == 'i' || ch == 'o' || ch == 'u';
    }

    private static boolean isAsciiConsonant(char ch) {
        return ch >= 'a' && ch <= 'z' && !isAsciiVowel(ch);
    }

    private static boolean hasDoubledEndingConsonant(@NonNull String base) {
        int len = base.length();
        if (len < 3) {
            return false;
        }
        char last = base.charAt(len - 1);
        char prev = base.charAt(len - 2);
        return last == prev && isAsciiConsonant(last);
    }

    private static boolean isNaturallyDoubledConsonant(char ch) {
        return ch == 'l' || ch == 's' || ch == 'f' || ch == 'z';
    }

    /**
     * Heuristic nhẹ xác định gốc có khả năng đã lược bỏ âm 'e' câm trước -ing/-ed/-er/-est
     * (ví dụ: mak -> make, writ -> write, lov -> love, danc -> dance, us -> use).
     */
    private static boolean likelyDroppedSilentE(@NonNull String base) {
        int len = base.length();
        if (len < 2) {
            return false;
        }
        char last = base.charAt(len - 1);
        if (last == 'v' || last == 'c' || last == 'z') {
            return true;
        }
        if (last == 'y' || last == 'w' || last == 'x' || !isAsciiConsonant(last)) {
            return false;
        }
        char prev = base.charAt(len - 2);
        if (!isAsciiVowel(prev)) {
            return false;
        }
        // Nếu trước nguyên âm lại là nguyên âm khác (vd: eat, read, feel) -> không phải silent-e
        if (len >= 3 && isAsciiVowel(base.charAt(len - 3))) {
            return false;
        }
        // Ưu tiên gốc 1 âm tiết (1 cụm nguyên âm) như mak, tak, writ, smil, us, bak, hop
        return countVowelGroups(base) == 1;
    }

    private static int countVowelGroups(@NonNull String text) {
        int groups = 0;
        boolean prevVowel = false;
        for (int i = 0; i < text.length(); i++) {
            boolean vowel = isAsciiVowel(text.charAt(i));
            if (vowel && !prevVowel) {
                groups++;
            }
            prevVowel = vowel;
        }
        return groups;
    }

    private static boolean takesEsPlural(@NonNull String stem) {
        return stem.endsWith("x")
                || stem.endsWith("ch")
                || stem.endsWith("sh")
                || stem.endsWith("ss")
                || stem.endsWith("zz")
                || stem.endsWith("o");
    }
}
