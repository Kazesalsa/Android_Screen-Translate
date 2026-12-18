package com.dack.screentranslate.feature_dictionary.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.auth.UserSessionProvider;
import com.dack.screentranslate.feature_dictionary.data.local.dao.TranslationHistoryDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Repository quản lý lịch sử dịch màn hình cục bộ trên thiết bị ({@code translation_history}).
 * <p>
 * Hỗ trợ:
 * <ul>
 *     <li>Chống ghi trùng bản dịch liên tiếp trong cửa sổ {@link #DEDUPE_WINDOW_MS} (15 giây).</li>
 *     <li>Tự động dọn giữ tối đa {@link #MAX_UNPINNED_HISTORY} (500) bản ghi chưa ghim.</li>
 *     <li>Escape ký tự đại diện SQLite LIKE ({@code \}, {@code %}, {@code _}) an toàn.</li>
 * </ul>
 */
public class TranslationHistoryRepository {

    /** Cửa sổ chống lưu trùng liên tiếp khi Auto-Translate quét cùng một khung hình (15 giây). */
    public static final long DEDUPE_WINDOW_MS = 15_000L;

    /** Số bản ghi chưa ghim tối đa được giữ lại cho mỗi người dùng. */
    public static final int MAX_UNPINNED_HISTORY = 500;

    private static final String DEFAULT_LANG_CODE = "auto";

    @NonNull
    private final TranslationHistoryDao historyDao;

    @NonNull
    private final UserSessionProvider sessionProvider;

    @NonNull
    private final AppExecutors executors;

    @NonNull
    private final LongSupplier nowMillisProvider;

    public TranslationHistoryRepository(@NonNull TranslationHistoryDao historyDao,
                                        @NonNull UserSessionProvider sessionProvider,
                                        @NonNull AppExecutors executors) {
        this(historyDao, sessionProvider, executors, System::currentTimeMillis);
    }

    public TranslationHistoryRepository(@NonNull TranslationHistoryDao historyDao,
                                        @NonNull UserSessionProvider sessionProvider,
                                        @NonNull AppExecutors executors,
                                        @NonNull LongSupplier nowMillisProvider) {
        this.historyDao = Objects.requireNonNull(historyDao, "historyDao must not be null");
        this.sessionProvider = Objects.requireNonNull(sessionProvider, "sessionProvider must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
        this.nowMillisProvider = Objects.requireNonNull(nowMillisProvider, "nowMillisProvider must not be null");
    }

    /**
     * Quan sát danh sách lịch sử dịch của người dùng hiện tại, hỗ trợ tìm kiếm an toàn và lọc mục đã ghim.
     */
    @NonNull
    public LiveData<List<TranslationHistoryEntity>> observeHistory(@Nullable String query, boolean pinnedOnly) {
        String userId = sessionProvider.getCurrentUserId();
        String escapedQuery = escapeLikeQuery(query);
        return historyDao.observeHistory(userId, escapedQuery, pinnedOnly);
    }

    /**
     * Quan sát tối đa {@code limit} bản dịch gần nhất theo thời gian tạo giảm dần (phục vụ Trang chủ).
     */
    @NonNull
    public LiveData<List<TranslationHistoryEntity>> observeRecentHistory(int limit) {
        String userId = sessionProvider.getCurrentUserId();
        int safeLimit = limit > 0 ? limit : 3;
        return historyDao.observeRecentHistory(userId, safeLimit);
    }

    /**
     * Ghi nhận một bản dịch mới vào bảng {@code translation_history}.
     * Bỏ qua văn bản rỗng, tự động chống trùng bản ghi gần nhất trong vòng {@link #DEDUPE_WINDOW_MS},
     * và tự dọn còn tối đa {@link #MAX_UNPINNED_HISTORY} bản ghi chưa ghim.
     */
    public void saveHistory(@NonNull VocabSaveContract.TranslationLogRequest request) {
        if (request == null) {
            return;
        }
        String cleanSource = normalizeDisplayWhitespace(request.getSourceText());
        String cleanTranslated = normalizeDisplayWhitespace(request.getTranslatedText());
        if (cleanSource.isEmpty() || cleanTranslated.isEmpty()) {
            return;
        }

        String sourceLang = normalizeLangCode(request.getSourceLang());
        String targetLang = normalizeLangCode(request.getTargetLang());

        executors.diskIO().execute(() -> {
            String userId = sessionProvider.getCurrentUserId();
            long now = nowMillisProvider.getAsLong();

            TranslationHistoryEntity latest = historyDao.getLatestEntrySync(userId);
            if (isConsecutiveDuplicate(latest, cleanSource, cleanTranslated, now)) {
                return;
            }

            TranslationHistoryEntity entity = new TranslationHistoryEntity(
                    userId,
                    cleanSource,
                    cleanTranslated,
                    sourceLang,
                    targetLang,
                    false,
                    now
            );
            historyDao.insert(entity);
            historyDao.trimOldUnpinned(userId, MAX_UNPINNED_HISTORY);
        });
    }

    /**
     * Ghim hoặc bỏ ghim một mục lịch sử dịch.
     */
    public void togglePin(long id, boolean pinned) {
        executors.diskIO().execute(() -> historyDao.setPinned(id, pinned));
    }

    /**
     * Xóa một mục lịch sử dịch theo ID.
     */
    public void deleteItem(long id) {
        executors.diskIO().execute(() -> historyDao.deleteById(id));
    }

    /**
     * Xóa lịch sử dịch của người dùng hiện tại.
     *
     * @param keepPinned {@code true} để giữ lại các mục đã ghim; {@code false} để xóa toàn bộ.
     */
    public void clearHistory(boolean keepPinned) {
        executors.diskIO().execute(() -> {
            String userId = sessionProvider.getCurrentUserId();
            if (keepPinned) {
                historyDao.deleteUnpinned(userId);
            } else {
                historyDao.deleteAll(userId);
            }
        });
    }

    /**
     * Escape các ký tự đặc biệt của SQLite {@code LIKE ... ESCAPE '\'} ({@code \}, {@code %}, {@code _}).
     */
    @Nullable
    public static String escapeLikeQuery(@Nullable String rawQuery) {
        if (rawQuery == null) {
            return null;
        }
        String trimmed = rawQuery.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '\\' || ch == '%' || ch == '_') {
                sb.append('\\');
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    private static boolean isConsecutiveDuplicate(@Nullable TranslationHistoryEntity latest,
                                                  @NonNull String cleanSource,
                                                  @NonNull String cleanTranslated,
                                                  long nowMillis) {
        if (latest == null) {
            return false;
        }
        long elapsed = nowMillis - latest.getCreatedAt();
        if (elapsed < 0 || elapsed >= DEDUPE_WINDOW_MS) {
            return false;
        }
        return cleanSource.equals(normalizeDisplayWhitespace(latest.getSourceText()))
                && cleanTranslated.equals(normalizeDisplayWhitespace(latest.getTranslatedText()));
    }

    /**
     * Cắt khoảng trắng hai đầu và gộp chuỗi khoảng trắng liên tiếp thành 1 dấu cách đơn,
     * giữ nguyên chữ hoa/thường để hiển thị đẹp trong màn hình Lịch sử dịch.
     */
    @NonNull
    static String normalizeDisplayWhitespace(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        boolean inWhitespace = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isWhitespace(ch) || ch == '\u00A0' || ch == '\u2007' || ch == '\u202F') {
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
        return sb.toString();
    }

    @NonNull
    private static String normalizeLangCode(@Nullable String lang) {
        if (lang == null) {
            return DEFAULT_LANG_CODE;
        }
        String trimmed = lang.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? DEFAULT_LANG_CODE : trimmed;
    }
}
