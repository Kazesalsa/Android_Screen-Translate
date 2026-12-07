package com.dack.screentranslate.feature_dictionary.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Bộ phân tích (parser) và tuần tự hóa (serializer) JSON thuần Java cho Free Dictionary API
 * ({@code https://api.dictionaryapi.dev/api/v2/entries/en/{word}}) và {@code DictionaryCacheEntity}.
 * <p>
 * Sử dụng bộ đọc/ghi JSON RFC 8259 tự chứa hoàn toàn bằng {@code java.util.*} (không dùng
 * {@code org.json.*} hay bất kỳ class {@code android.*} nào) nên chạy giống hệt nhau trên cả
 * Android runtime và JVM Unit Test ({@code testDebugUnitTest}) mà không cần thêm dependency Gradle.
 */
public final class DictionaryApiParser {

    private static final String KEY_WORD = "word";
    private static final String KEY_PHONETIC = "phonetic";
    private static final String KEY_PHONETICS = "phonetics";
    private static final String KEY_TEXT = "text";
    private static final String KEY_AUDIO = "audio";
    private static final String KEY_AUDIO_URL = "audioUrl";
    private static final String KEY_MEANINGS = "meanings";
    private static final String KEY_PART_OF_SPEECH = "partOfSpeech";
    private static final String KEY_DEFINITIONS = "definitions";
    private static final String KEY_DEFINITION = "definition";
    private static final String KEY_EXAMPLE = "example";
    private static final String KEY_SYNONYMS = "synonyms";
    private static final String KEY_ANTONYMS = "antonyms";

    private static final int MAX_JSON_DEPTH = 64;

    private DictionaryApiParser() {
        // Ngăn khởi tạo instance
    }

    /**
     * Phân tích JSON mảng trả về từ Free Dictionary API thành {@link DictionaryEntryDto}.
     * <ul>
     *     <li>Chọn phiên âm IPA tốt nhất: trường {@code phonetic} gốc, fallback sang phần tử có
     *     {@code text} khác rỗng đầu tiên trong mảng {@code phonetics[]}.</li>
     *     <li>Ưu tiên URL phát âm chứa {@code -us}, sau đó {@code -uk}, cuối cùng là bất kỳ URL
     *     {@code audio} khác rỗng nào (tự thêm {@code https:} nếu URL bắt đầu bằng {@code //}).</li>
     *     <li>Gộp an toàn danh sách {@code meanings} và {@code synonyms}/{@code antonyms} ở cả cấp
     *     {@code definition} lẫn cấp {@code meaning}.</li>
     * </ul>
     * Trả về {@code null} nếu JSON rỗng, sai cú pháp, là JSON lỗi (404 object) hoặc không có từ hợp lệ.
     */
    @Nullable
    public static DictionaryEntryDto parseApiResponse(@Nullable String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }

        Object parsedRoot;
        try {
            parsedRoot = new JsonReader(json).parse();
        } catch (JsonParseException e) {
            return null;
        }

        if (!(parsedRoot instanceof List<?>)) {
            return null;
        }

        List<?> entries = (List<?>) parsedRoot;
        if (entries.isEmpty()) {
            return null;
        }

        String resolvedWord = null;
        String resolvedPhonetic = null;
        String usAudio = null;
        String ukAudio = null;
        String fallbackAudio = null;
        List<DictionaryEntryDto.MeaningDto> allMeanings = new ArrayList<>();

        for (Object item : entries) {
            Map<String, Object> entryObj = asObject(item);
            if (entryObj == null) {
                continue;
            }

            if (resolvedWord == null) {
                resolvedWord = asNonEmptyString(entryObj.get(KEY_WORD));
            }

            // 1. Lấy phonetic gốc trước, fallback sang phonetics[].text
            String rootPhonetic = asNonEmptyString(entryObj.get(KEY_PHONETIC));
            if (resolvedPhonetic == null && rootPhonetic != null) {
                resolvedPhonetic = rootPhonetic;
            }

            List<?> phoneticsList = asArray(entryObj.get(KEY_PHONETICS));
            if (phoneticsList != null) {
                for (Object phoneticItem : phoneticsList) {
                    Map<String, Object> phoneticObj = asObject(phoneticItem);
                    if (phoneticObj == null) {
                        continue;
                    }
                    if (resolvedPhonetic == null) {
                        resolvedPhonetic = asNonEmptyString(phoneticObj.get(KEY_TEXT));
                    }
                    String rawAudio = normalizeAudioUrl(asNonEmptyString(phoneticObj.get(KEY_AUDIO)));
                    if (rawAudio != null) {
                        String lower = rawAudio.toLowerCase(Locale.ROOT);
                        if (usAudio == null && lower.contains("-us")) {
                            usAudio = rawAudio;
                        } else if (ukAudio == null && lower.contains("-uk")) {
                            ukAudio = rawAudio;
                        }
                        if (fallbackAudio == null) {
                            fallbackAudio = rawAudio;
                        }
                    }
                }
            }

            // 2. Lấy danh sách meanings & definitions
            List<?> meaningsList = asArray(entryObj.get(KEY_MEANINGS));
            if (meaningsList != null) {
                for (Object meaningItem : meaningsList) {
                    Map<String, Object> meaningObj = asObject(meaningItem);
                    if (meaningObj == null) {
                        continue;
                    }
                    String partOfSpeech = asNonEmptyString(meaningObj.get(KEY_PART_OF_SPEECH));
                    List<String> meaningSynonyms = asStringList(meaningObj.get(KEY_SYNONYMS));
                    List<String> meaningAntonyms = asStringList(meaningObj.get(KEY_ANTONYMS));

                    List<?> definitionsList = asArray(meaningObj.get(KEY_DEFINITIONS));
                    if (definitionsList == null) {
                        continue;
                    }
                    for (Object defItem : definitionsList) {
                        Map<String, Object> defObj = asObject(defItem);
                        if (defObj == null) {
                            continue;
                        }
                        String definition = asNonEmptyString(defObj.get(KEY_DEFINITION));
                        if (definition == null) {
                            continue;
                        }
                        String example = asNonEmptyString(defObj.get(KEY_EXAMPLE));
                        List<String> defSynonyms = mergeUnique(
                                asStringList(defObj.get(KEY_SYNONYMS)),
                                meaningSynonyms
                        );
                        List<String> defAntonyms = mergeUnique(
                                asStringList(defObj.get(KEY_ANTONYMS)),
                                meaningAntonyms
                        );
                        allMeanings.add(new DictionaryEntryDto.MeaningDto(
                                partOfSpeech,
                                definition,
                                example,
                                defSynonyms,
                                defAntonyms
                        ));
                    }
                }
            }
        }

        if (resolvedWord == null) {
            return null;
        }

        String bestAudio = usAudio != null ? usAudio : (ukAudio != null ? ukAudio : fallbackAudio);
        return new DictionaryEntryDto(resolvedWord, resolvedPhonetic, bestAudio, allMeanings);
    }

    /**
     * Tuần tự hóa {@link DictionaryEntryDto} thành chuỗi JSON gọn để lưu vào {@code DictionaryCacheEntity}.
     * Trả về chuỗi rỗng {@code ""} nếu {@code entry} là {@code null}.
     */
    @NonNull
    public static String toCacheJson(@Nullable DictionaryEntryDto entry) {
        if (entry == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        appendKeyValue(sb, KEY_WORD, entry.getWord(), false);
        appendKeyValue(sb, KEY_PHONETIC, entry.getPhonetic(), true);
        appendKeyValue(sb, KEY_AUDIO_URL, entry.getAudioUrl(), true);

        sb.append(',');
        appendJsonString(sb, KEY_MEANINGS);
        sb.append(':');
        sb.append('[');
        List<DictionaryEntryDto.MeaningDto> meanings = entry.getMeanings();
        for (int i = 0; i < meanings.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            DictionaryEntryDto.MeaningDto meaning = meanings.get(i);
            sb.append('{');
            appendKeyValue(sb, KEY_PART_OF_SPEECH, meaning.getPartOfSpeech(), false);
            appendKeyValue(sb, KEY_DEFINITION, meaning.getDefinition(), true);
            appendKeyValue(sb, KEY_EXAMPLE, meaning.getExample(), true);

            sb.append(',');
            appendJsonString(sb, KEY_SYNONYMS);
            sb.append(':');
            appendStringArray(sb, meaning.getSynonyms());

            sb.append(',');
            appendJsonString(sb, KEY_ANTONYMS);
            sb.append(':');
            appendStringArray(sb, meaning.getAntonyms());
            sb.append('}');
        }
        sb.append(']');
        sb.append('}');
        return sb.toString();
    }

    /**
     * Khôi phục {@link DictionaryEntryDto} từ chuỗi JSON lưu trong {@code DictionaryCacheEntity}.
     * Trả về {@code null} nếu chuỗi null, rỗng, hỏng cú pháp hoặc thiếu trường {@code word}.
     */
    @Nullable
    public static DictionaryEntryDto fromCacheJson(@Nullable String cacheJson) {
        if (cacheJson == null || cacheJson.trim().isEmpty()) {
            return null;
        }

        Object parsedRoot;
        try {
            parsedRoot = new JsonReader(cacheJson).parse();
        } catch (JsonParseException e) {
            return null;
        }

        Map<String, Object> rootObj = asObject(parsedRoot);
        if (rootObj == null) {
            return null;
        }

        String word = asNonEmptyString(rootObj.get(KEY_WORD));
        if (word == null) {
            return null;
        }

        String phonetic = asNonEmptyString(rootObj.get(KEY_PHONETIC));
        String audioUrl = normalizeAudioUrl(asNonEmptyString(rootObj.get(KEY_AUDIO_URL)));

        List<DictionaryEntryDto.MeaningDto> meanings = new ArrayList<>();
        List<?> meaningsRaw = asArray(rootObj.get(KEY_MEANINGS));
        if (meaningsRaw != null) {
            for (Object item : meaningsRaw) {
                Map<String, Object> meaningObj = asObject(item);
                if (meaningObj == null) {
                    continue;
                }
                String definition = asNonEmptyString(meaningObj.get(KEY_DEFINITION));
                if (definition == null) {
                    continue;
                }
                String partOfSpeech = asNonEmptyString(meaningObj.get(KEY_PART_OF_SPEECH));
                String example = asNonEmptyString(meaningObj.get(KEY_EXAMPLE));
                List<String> synonyms = asStringList(meaningObj.get(KEY_SYNONYMS));
                List<String> antonyms = asStringList(meaningObj.get(KEY_ANTONYMS));
                meanings.add(new DictionaryEntryDto.MeaningDto(
                        partOfSpeech,
                        definition,
                        example,
                        synonyms,
                        antonyms
                ));
            }
        }

        return new DictionaryEntryDto(word, phonetic, audioUrl, meanings);
    }

    @Nullable
    private static String normalizeAudioUrl(@Nullable String rawUrl) {
        if (rawUrl == null) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.startsWith("//")) {
            return "https:" + trimmed;
        }
        return trimmed;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private static Map<String, Object> asObject(@Nullable Object value) {
        if (value instanceof Map<?, ?>) {
            return (Map<String, Object>) value;
        }
        return null;
    }

    @Nullable
    private static List<?> asArray(@Nullable Object value) {
        if (value instanceof List<?>) {
            return (List<?>) value;
        }
        return null;
    }

    @Nullable
    private static String asNonEmptyString(@Nullable Object value) {
        if (!(value instanceof String)) {
            return null;
        }
        String trimmed = ((String) value).trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @NonNull
    private static List<String> asStringList(@Nullable Object value) {
        List<?> rawList = asArray(value);
        if (rawList == null || rawList.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>(rawList.size());
        for (Object element : rawList) {
            String str = asNonEmptyString(element);
            if (str != null) {
                result.add(str);
            }
        }
        return result;
    }

    @NonNull
    private static List<String> mergeUnique(@NonNull List<String> first, @NonNull List<String> second) {
        if (first.isEmpty() && second.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> merged = new LinkedHashSet<>(first.size() + second.size());
        merged.addAll(first);
        merged.addAll(second);
        return new ArrayList<>(merged);
    }

    private static void appendKeyValue(@NonNull StringBuilder sb,
                                       @NonNull String key,
                                       @Nullable String value,
                                       boolean prependComma) {
        if (prependComma) {
            sb.append(',');
        }
        appendJsonString(sb, key);
        sb.append(':');
        if (value == null) {
            sb.append("null");
        } else {
            appendJsonString(sb, value);
        }
    }

    private static void appendStringArray(@NonNull StringBuilder sb, @NonNull List<String> items) {
        sb.append('[');
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            appendJsonString(sb, items.get(i));
        }
        sb.append(']');
    }

    private static void appendJsonString(@NonNull StringBuilder sb, @NonNull String value) {
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (ch < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                    break;
            }
        }
        sb.append('"');
    }

    /**
     * Ngoại lệ nội bộ khi chuỗi JSON đầu vào không hợp lệ theo chuẩn RFC 8259.
     */
    private static final class JsonParseException extends Exception {
        JsonParseException(@NonNull String message) {
            super(message);
        }
    }

    /**
     * Bộ đọc JSON đệ quy thuần Java (RFC 8259) hỗ trợ đầy đủ object, array, string (kể cả
     * chuỗi thoát Unicode), number, boolean và null mà không phụ thuộc {@code org.json.*}.
     */
    private static final class JsonReader {

        private final String input;
        private final int length;
        private int pos;

        JsonReader(@NonNull String input) {
            this.input = input;
            this.length = input.length();
            this.pos = 0;
        }

        @Nullable
        Object parse() throws JsonParseException {
            skipWhitespace();
            Object value = parseValue(0);
            skipWhitespace();
            if (pos != length) {
                throw new JsonParseException("Unexpected trailing character at position " + pos);
            }
            return value;
        }

        @Nullable
        private Object parseValue(int depth) throws JsonParseException {
            if (depth > MAX_JSON_DEPTH) {
                throw new JsonParseException("Maximum JSON nesting depth exceeded");
            }
            skipWhitespace();
            if (pos >= length) {
                throw new JsonParseException("Unexpected end of JSON input");
            }
            char ch = input.charAt(pos);
            switch (ch) {
                case '{':
                    return parseObject(depth + 1);
                case '[':
                    return parseArray(depth + 1);
                case '"':
                    return parseString();
                case 't':
                    return parseLiteral("true", Boolean.TRUE);
                case 'f':
                    return parseLiteral("false", Boolean.FALSE);
                case 'n':
                    return parseLiteral("null", null);
                default:
                    if (ch == '-' || (ch >= '0' && ch <= '9')) {
                        return parseNumber();
                    }
                    throw new JsonParseException("Unexpected character '" + ch + "' at position " + pos);
            }
        }

        @NonNull
        private Map<String, Object> parseObject(int depth) throws JsonParseException {
            pos++; // consume '{'
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (pos < length && input.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                if (pos >= length || input.charAt(pos) != '"') {
                    throw new JsonParseException("Expected string key at position " + pos);
                }
                String key = parseString();
                skipWhitespace();
                if (pos >= length || input.charAt(pos) != ':') {
                    throw new JsonParseException("Expected ':' after key at position " + pos);
                }
                pos++; // consume ':'
                Object value = parseValue(depth);
                map.put(key, value);

                skipWhitespace();
                if (pos >= length) {
                    throw new JsonParseException("Unterminated JSON object");
                }
                char next = input.charAt(pos);
                if (next == '}') {
                    pos++;
                    return map;
                }
                if (next != ',') {
                    throw new JsonParseException("Expected ',' or '}' at position " + pos);
                }
                pos++; // consume ','
            }
        }

        @NonNull
        private List<Object> parseArray(int depth) throws JsonParseException {
            pos++; // consume '['
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (pos < length && input.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                Object element = parseValue(depth);
                list.add(element);

                skipWhitespace();
                if (pos >= length) {
                    throw new JsonParseException("Unterminated JSON array");
                }
                char next = input.charAt(pos);
                if (next == ']') {
                    pos++;
                    return list;
                }
                if (next != ',') {
                    throw new JsonParseException("Expected ',' or ']' at position " + pos);
                }
                pos++; // consume ','
            }
        }

        @NonNull
        private String parseString() throws JsonParseException {
            pos++; // consume opening '"'
            StringBuilder sb = new StringBuilder();
            while (pos < length) {
                char ch = input.charAt(pos++);
                if (ch == '"') {
                    return sb.toString();
                }
                if (ch < 0x20) {
                    throw new JsonParseException("Unescaped control character in string at position " + (pos - 1));
                }
                if (ch == '\\') {
                    if (pos >= length) {
                        throw new JsonParseException("Unterminated escape sequence");
                    }
                    char escaped = input.charAt(pos++);
                    switch (escaped) {
                        case '"':
                            sb.append('"');
                            break;
                        case '\\':
                            sb.append('\\');
                            break;
                        case '/':
                            sb.append('/');
                            break;
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            sb.append(parseUnicodeEscape());
                            break;
                        default:
                            throw new JsonParseException("Invalid escape character '\\" + escaped + "'");
                    }
                } else {
                    sb.append(ch);
                }
            }
            throw new JsonParseException("Unterminated JSON string");
        }

        private char parseUnicodeEscape() throws JsonParseException {
            if (pos + 4 > length) {
                throw new JsonParseException("Incomplete unicode escape at position " + pos);
            }
            int codeUnit = 0;
            for (int i = 0; i < 4; i++) {
                char hex = input.charAt(pos++);
                int digit = Character.digit(hex, 16);
                if (digit < 0) {
                    throw new JsonParseException("Invalid hex digit '" + hex + "' in unicode escape");
                }
                codeUnit = (codeUnit << 4) | digit;
            }
            return (char) codeUnit;
        }

        @Nullable
        private Object parseLiteral(@NonNull String expected, @Nullable Object value) throws JsonParseException {
            if (input.regionMatches(pos, expected, 0, expected.length())) {
                pos += expected.length();
                return value;
            }
            throw new JsonParseException("Invalid literal at position " + pos);
        }

        @NonNull
        private Number parseNumber() throws JsonParseException {
            int start = pos;
            if (pos < length && input.charAt(pos) == '-') {
                pos++;
            }
            if (pos >= length) {
                throw new JsonParseException("Invalid number at position " + start);
            }
            char firstDigit = input.charAt(pos);
            if (firstDigit == '0') {
                pos++;
            } else if (firstDigit >= '1' && firstDigit <= '9') {
                pos++;
                while (pos < length && isAsciiDigit(input.charAt(pos))) {
                    pos++;
                }
            } else {
                throw new JsonParseException("Invalid number at position " + start);
            }

            boolean isFloating = false;
            if (pos < length && input.charAt(pos) == '.') {
                isFloating = true;
                pos++;
                if (pos >= length || !isAsciiDigit(input.charAt(pos))) {
                    throw new JsonParseException("Invalid fraction in number at position " + pos);
                }
                while (pos < length && isAsciiDigit(input.charAt(pos))) {
                    pos++;
                }
            }

            if (pos < length && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                isFloating = true;
                pos++;
                if (pos < length && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                    pos++;
                }
                if (pos >= length || !isAsciiDigit(input.charAt(pos))) {
                    throw new JsonParseException("Invalid exponent in number at position " + pos);
                }
                while (pos < length && isAsciiDigit(input.charAt(pos))) {
                    pos++;
                }
            }

            String token = input.substring(start, pos);
            try {
                if (!isFloating) {
                    return Long.parseLong(token);
                }
                return Double.parseDouble(token);
            } catch (NumberFormatException e) {
                try {
                    return Double.parseDouble(token);
                } catch (NumberFormatException ex) {
                    throw new JsonParseException("Number out of range: " + token);
                }
            }
        }

        private void skipWhitespace() {
            while (pos < length) {
                char ch = input.charAt(pos);
                if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private static boolean isAsciiDigit(char ch) {
            return ch >= '0' && ch <= '9';
        }
    }
}
