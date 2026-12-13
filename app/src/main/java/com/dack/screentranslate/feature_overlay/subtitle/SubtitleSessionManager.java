package com.dack.screentranslate.feature_overlay.subtitle;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.feature_pro_ml.ml.MlKitOcrManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Quản lý phiên dịch phụ đề trực tiếp (Live Pinned Subtitle) &amp; Bản ghi hội thoại song ngữ (Transcript):
 * <ul>
 *     <li>Gộp các khối OCR nhiều dòng trong khung phụ đề theo đúng thứ tự đọc (trên xuống dưới, trái sang phải)
 *         thành câu hoàn chỉnh trước khi dịch để giữ ngữ pháp tự nhiên.</li>
 *     <li>Chống nhiễu &amp; khử trùng lặp thông minh (Normalized Levenshtein Similarity): khi video chuyển động
 *         phía sau dòng phụ đề đứng yên gây sai lệch 1–2 ký tự OCR, hệ thống tự nhận biết là cùng 1 câu để
 *         không dịch lại, không nhấp nháy và không ghi trùng vào Transcript.</li>
 *     <li>Bộ nhớ đệm dịch nhanh (LRU 128 câu) giúp tua lại video hoặc gặp câu lặp phản hồi tức thì 0ms.</li>
 * </ul>
 */
public class SubtitleSessionManager {

    private static final int MAX_TRANSCRIPT_ENTRIES = 500;
    private static final int MAX_TRANSLATION_CACHE_SIZE = 128;
    private static final int MAX_SIMILARITY_COMPARE_LEN = 260;
    private static final float EQUIVALENT_SIMILARITY_THRESHOLD = 0.86f;
    private static final int MIN_LEN_FOR_FUZZY_MATCH = 8;

    private static volatile SubtitleSessionManager instance;

    public interface SessionListener {
        void onTranscriptUpdated(@NonNull List<SubtitleEntry> entries);
    }

    /**
     * Một dòng phụ đề song ngữ đã ghi nhận trong phiên xem video / chơi game.
     */
    public static final class SubtitleEntry {
        private final long id;
        private final long createdAtMs;
        private final long elapsedSessionSec;
        @NonNull
        private final String originalText;
        @NonNull
        private final String translatedText;
        @NonNull
        private final String sourceLang;
        @NonNull
        private final String targetLang;

        public SubtitleEntry(long id,
                             long createdAtMs,
                             long elapsedSessionSec,
                             @NonNull String originalText,
                             @NonNull String translatedText,
                             @NonNull String sourceLang,
                             @NonNull String targetLang) {
            this.id = id;
            this.createdAtMs = createdAtMs;
            this.elapsedSessionSec = Math.max(0L, elapsedSessionSec);
            this.originalText = originalText;
            this.translatedText = translatedText;
            this.sourceLang = sourceLang;
            this.targetLang = targetLang;
        }

        public long getId() {
            return id;
        }

        public long getCreatedAtMs() {
            return createdAtMs;
        }

        public long getElapsedSessionSec() {
            return elapsedSessionSec;
        }

        @NonNull
        public String getOriginalText() {
            return originalText;
        }

        @NonNull
        public String getTranslatedText() {
            return translatedText;
        }

        @NonNull
        public String getSourceLang() {
            return sourceLang;
        }

        @NonNull
        public String getTargetLang() {
            return targetLang;
        }

        @NonNull
        public String getFormattedTimestamp() {
            long totalSec = elapsedSessionSec;
            long minutes = totalSec / 60L;
            long seconds = totalSec % 60L;
            if (minutes >= 60L) {
                long hours = minutes / 60L;
                minutes = minutes % 60L;
                return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds);
            }
            return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
        }
    }

    private final Object lock = new Object();
    private final AtomicLong idGenerator = new AtomicLong(1L);
    private final List<SubtitleEntry> entries = new ArrayList<>();
    private final Set<SessionListener> listeners = new CopyOnWriteArraySet<>();
    private final Map<String, String> translationCache = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > MAX_TRANSLATION_CACHE_SIZE;
        }
    };

    private long sessionStartedAtMs = 0L;
    @NonNull
    private String currentLiveOriginal = "";

    @NonNull
    public static SubtitleSessionManager getInstance() {
        if (instance == null) {
            synchronized (SubtitleSessionManager.class) {
                if (instance == null) {
                    instance = new SubtitleSessionManager();
                }
            }
        }
        return instance;
    }

    public SubtitleSessionManager() {
    }

    public void addListener(@NonNull SessionListener listener) {
        listeners.add(listener);
    }

    public void removeListener(@NonNull SessionListener listener) {
        listeners.remove(listener);
    }

    /**
     * Khởi động hoặc tiếp tục phiên phụ đề trực tiếp mới, đặt lại bộ lọc câu hiện hành
     * nhưng giữ nguyên các câu đã ghi trong phiên trừ khi người dùng bấm Xóa phiên.
     */
    public void beginOrResumeLiveSession(long nowMs) {
        synchronized (lock) {
            if (sessionStartedAtMs <= 0L || entries.isEmpty()) {
                sessionStartedAtMs = nowMs;
            }
            currentLiveOriginal = "";
        }
    }

    public void resetCurrentLiveLine() {
        synchronized (lock) {
            currentLiveOriginal = "";
        }
    }

    public void clearSession() {
        List<SubtitleEntry> snapshot;
        synchronized (lock) {
            entries.clear();
            currentLiveOriginal = "";
            sessionStartedAtMs = 0L;
            snapshot = Collections.emptyList();
        }
        notifyListeners(snapshot);
    }

    public int getEntryCount() {
        synchronized (lock) {
            return entries.size();
        }
    }

    @NonNull
    public List<SubtitleEntry> getEntriesSnapshot() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    /**
     * Kiểm tra chuỗi OCR mới có thực sự là câu phụ đề mới hợp lệ cần dịch hay không.
     */
    public boolean shouldTranslateCandidate(@Nullable String candidateText) {
        if (isNoiseOnly(candidateText)) {
            return false;
        }
        synchronized (lock) {
            return !areSubtitlesEquivalent(candidateText, currentLiveOriginal);
        }
    }

    /**
     * Đánh dấu câu OCR hiện đang hiển thị trên thanh phụ đề để các khung hình kế tiếp không dịch lặp lại.
     */
    public void markLiveOriginal(@NonNull String originalText) {
        synchronized (lock) {
            currentLiveOriginal = originalText.trim();
        }
    }

    @Nullable
    public String getCachedTranslation(@NonNull String sourceLang,
                                       @NonNull String targetLang,
                                       @NonNull String originalText) {
        String key = buildCacheKey(sourceLang, targetLang, originalText);
        synchronized (lock) {
            return translationCache.get(key);
        }
    }

    public void putCachedTranslation(@NonNull String sourceLang,
                                     @NonNull String targetLang,
                                     @NonNull String originalText,
                                     @NonNull String translatedText) {
        if (originalText.trim().isEmpty() || translatedText.trim().isEmpty()) {
            return;
        }
        String key = buildCacheKey(sourceLang, targetLang, originalText);
        synchronized (lock) {
            translationCache.put(key, translatedText);
        }
    }

    /**
     * Ghi nhận 1 câu phụ đề đã dịch vào bản ghi phiên (tự bỏ qua nếu trùng với câu ngay trước đó).
     *
     * @return {@code true} nếu đây là câu mới được thêm vào Transcript, {@code false} nếu bị khử trùng.
     */
    public boolean recordSubtitle(@NonNull String originalText,
                                  @NonNull String translatedText,
                                  @NonNull String sourceLang,
                                  @NonNull String targetLang,
                                  long nowMs) {
        String cleanOriginal = originalText.trim();
        String cleanTranslated = translatedText.trim();
        if (isNoiseOnly(cleanOriginal) || cleanTranslated.isEmpty()) {
            return false;
        }

        List<SubtitleEntry> snapshot;
        synchronized (lock) {
            currentLiveOriginal = cleanOriginal;
            if (sessionStartedAtMs <= 0L) {
                sessionStartedAtMs = nowMs;
            }

            if (!entries.isEmpty()) {
                SubtitleEntry last = entries.get(entries.size() - 1);
                if (areSubtitlesEquivalent(cleanOriginal, last.getOriginalText())) {
                    return false;
                }
            }

            if (entries.size() >= MAX_TRANSCRIPT_ENTRIES) {
                entries.remove(0);
            }

            long elapsedSec = Math.max(0L, (nowMs - sessionStartedAtMs) / 1_000L);
            SubtitleEntry entry = new SubtitleEntry(
                    idGenerator.getAndIncrement(),
                    nowMs,
                    elapsedSec,
                    cleanOriginal,
                    cleanTranslated,
                    sourceLang,
                    targetLang
            );
            entries.add(entry);
            snapshot = Collections.unmodifiableList(new ArrayList<>(entries));
        }

        notifyListeners(snapshot);
        return true;
    }

    /**
     * Xuất toàn bộ bản ghi phụ đề song ngữ ra văn bản thuần để sao chép / chia sẻ ghi chú học tập.
     */
    @NonNull
    public String exportFormattedTranscript() {
        List<SubtitleEntry> snapshot = getEntriesSnapshot();
        if (snapshot.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < snapshot.size(); i++) {
            SubtitleEntry item = snapshot.get(i);
            if (i > 0) {
                sb.append("\n\n");
            }
            sb.append('[').append(item.getFormattedTimestamp()).append("] ")
                    .append(item.getOriginalText())
                    .append("\n→ ")
                    .append(item.getTranslatedText());
        }
        return sb.toString();
    }

    /**
     * Gộp danh sách khối OCR trong vùng ghim thành 1 câu phụ đề liền mạch theo thứ tự đọc tự nhiên
     * (từ trên xuống dưới, cùng dòng thì từ trái sang phải).
     */
    @NonNull
    public static String mergeBlocksIntoSubtitleSentence(
            @Nullable List<MlKitOcrManager.OcrBlock> blocks,
            @Nullable String sourceLang) {
        if (blocks == null || blocks.isEmpty()) {
            return "";
        }

        List<MlKitOcrManager.OcrBlock> sorted = new ArrayList<>(blocks);
        sorted.sort((a, b) -> {
            Rect ra = a.getBoundingBox();
            Rect rb = b.getBoundingBox();
            if (ra == null && rb == null) {
                return 0;
            }
            if (ra == null) {
                return 1;
            }
            if (rb == null) {
                return -1;
            }
            int heightA = Math.max(1, Math.abs(ra.bottom - ra.top));
            int heightB = Math.max(1, Math.abs(rb.bottom - rb.top));
            int avgHeight = Math.max(12, (heightA + heightB) / 2);
            int centerYA = (ra.top + ra.bottom) / 2;
            int centerYB = (rb.top + rb.bottom) / 2;
            int centerDiffY = Math.abs(centerYA - centerYB);
            if (centerDiffY <= avgHeight / 2) {
                return Integer.compare(ra.left, rb.left);
            }
            return Integer.compare(ra.top, rb.top);
        });

        boolean isCjkNoSpace = isNoSpaceCjkLanguage(sourceLang);
        String delimiter = isCjkNoSpace ? "" : " ";
        StringBuilder sb = new StringBuilder();

        for (MlKitOcrManager.OcrBlock block : sorted) {
            String raw = block.getText();
            if (raw == null) {
                continue;
            }
            String[] lines = raw.split("\\r?\\n");
            for (String line : lines) {
                String cleaned = line.trim();
                if (cleaned.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    // Xử lý từ tiếng Anh bị gạch nối cuối dòng (vd "inter-\nnational")
                    if (!isCjkNoSpace && sb.charAt(sb.length() - 1) == '-' && sb.length() >= 2
                            && Character.isLetter(sb.charAt(sb.length() - 2))
                            && Character.isLowerCase(cleaned.charAt(0))) {
                        sb.setLength(sb.length() - 1);
                    } else {
                        sb.append(delimiter);
                    }
                }
                sb.append(cleaned);
            }
        }

        String merged = sb.toString().replaceAll("[ \\t\\x0B\\f]+", " ").trim();
        return stripEdgeArtifacts(merged);
    }

    /**
     * Loại bỏ nhiễu OCR không phải phụ đề thật (vd chỉ có 1 ký tự rác hoặc toàn dấu câu từ nền video).
     */
    public static boolean isNoiseOnly(@Nullable String rawText) {
        if (rawText == null) {
            return true;
        }
        String trimmed = rawText.trim();
        if (trimmed.isEmpty()) {
            return true;
        }
        int meaningfulChars = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (isCjkIdeographOrKanaHangul(c)) {
                // 1 chữ Hán/Nhật/Hàn đơn lẻ (vd: "何", "네") vẫn là lời thoại hợp lệ
                return false;
            }
            if (Character.isLetterOrDigit(c)) {
                meaningfulChars++;
                if (meaningfulChars >= 2) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * So sánh 2 câu phụ đề có tương đương nhau không (bỏ qua khác biệt hoa/thường, dấu câu
     * và sai số 1–2 ký tự OCR khi hình nền video chuyển động phía sau chữ).
     */
    public static boolean areSubtitlesEquivalent(@Nullable String textA, @Nullable String textB) {
        String normA = normalizeForComparison(textA);
        String normB = normalizeForComparison(textB);
        if (normA.isEmpty() && normB.isEmpty()) {
            return true;
        }
        if (normA.isEmpty() || normB.isEmpty()) {
            return false;
        }
        if (normA.equals(normB)) {
            return true;
        }

        int maxLen = Math.max(normA.length(), normB.length());
        int minLen = Math.min(normA.length(), normB.length());
        if (maxLen < MIN_LEN_FOR_FUZZY_MATCH) {
            return false;
        }
        // Chênh lệch độ dài quá 20% chắc chắn là câu mới, thoát nhanh O(1)
        if ((float) minLen / (float) maxLen < 0.80f) {
            return false;
        }
        return calculateNormalizedSimilarity(normA, normB) >= EQUIVALENT_SIMILARITY_THRESHOLD;
    }

    @NonNull
    public static String normalizeForComparison(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        boolean lastWasSpace = true;
        String lower = raw.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
                lastWasSpace = false;
            } else if (Character.isWhitespace(c) && !lastWasSpace) {
                sb.append(' ');
                lastWasSpace = true;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }

    public static float calculateNormalizedSimilarity(@NonNull String normA, @NonNull String normB) {
        if (normA.equals(normB)) {
            return 1.0f;
        }
        String a = normA.length() > MAX_SIMILARITY_COMPARE_LEN
                ? normA.substring(0, MAX_SIMILARITY_COMPARE_LEN)
                : normA;
        String b = normB.length() > MAX_SIMILARITY_COMPARE_LEN
                ? normB.substring(0, MAX_SIMILARITY_COMPARE_LEN)
                : normB;

        int lenA = a.length();
        int lenB = b.length();
        int maxLen = Math.max(lenA, lenB);
        if (maxLen == 0) {
            return 1.0f;
        }

        int[] prev = new int[lenB + 1];
        int[] curr = new int[lenB + 1];
        for (int j = 0; j <= lenB; j++) {
            prev[j] = j;
        }

        for (int i = 1; i <= lenA; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= lenB; j++) {
                int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(
                        Math.min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                );
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }

        int distance = prev[lenB];
        return Math.max(0.0f, 1.0f - ((float) distance / (float) maxLen));
    }

    private static boolean isNoSpaceCjkLanguage(@Nullable String lang) {
        if (lang == null) {
            return false;
        }
        String lower = lang.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("ja") || lower.startsWith("zh");
    }

    private static boolean isCjkIdeographOrKanaHangul(char c) {
        return (c >= 0x3040 && c <= 0x30FF)   // Hiragana & Katakana
                || (c >= 0x4E00 && c <= 0x9FFF) // CJK Unified Ideographs
                || (c >= 0xAC00 && c <= 0xD7AF); // Hangul Syllables
    }

    @NonNull
    private static String stripEdgeArtifacts(@NonNull String text) {
        int start = 0;
        int end = text.length();
        while (start < end && (text.charAt(start) == '|' || text.charAt(start) == '_' || text.charAt(start) == '~')) {
            start++;
        }
        while (end > start && (text.charAt(end - 1) == '|' || text.charAt(end - 1) == '_')) {
            end--;
        }
        return text.substring(start, end).trim();
    }

    @NonNull
    private static String buildCacheKey(@NonNull String sourceLang,
                                        @NonNull String targetLang,
                                        @NonNull String originalText) {
        return sourceLang.trim().toLowerCase(Locale.ROOT)
                + "->"
                + targetLang.trim().toLowerCase(Locale.ROOT)
                + "::"
                + normalizeForComparison(originalText);
    }

    private void notifyListeners(@NonNull List<SubtitleEntry> snapshot) {
        for (SessionListener listener : listeners) {
            listener.onTranscriptUpdated(snapshot);
        }
    }
}
