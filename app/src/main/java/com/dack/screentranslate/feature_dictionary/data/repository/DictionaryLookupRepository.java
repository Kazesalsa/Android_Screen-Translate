package com.dack.screentranslate.feature_dictionary.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DictionaryCacheDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DictionaryCacheEntity;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.domain.lookup.DictionaryLookupService;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;

import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Repository điều phối tra cứu từ điển online/offline và quản lý lịch sử tra từ gần đây
 * ({@code dictionary_cache}).
 */
public class DictionaryLookupRepository {

    public static final int DEFAULT_RECENT_LOOKUPS_LIMIT = 20;

    @NonNull
    private final DictionaryLookupService lookupService;

    @NonNull
    private final DictionaryCacheDao cacheDao;

    @NonNull
    private final AppExecutors executors;

    @NonNull
    private final LongSupplier nowMillisProvider;

    public DictionaryLookupRepository(@NonNull DictionaryLookupService lookupService,
                                      @NonNull DictionaryCacheDao cacheDao,
                                      @NonNull AppExecutors executors) {
        this(lookupService, cacheDao, executors, System::currentTimeMillis);
    }

    public DictionaryLookupRepository(@NonNull DictionaryLookupService lookupService,
                                      @NonNull DictionaryCacheDao cacheDao,
                                      @NonNull AppExecutors executors,
                                      @NonNull LongSupplier nowMillisProvider) {
        this.lookupService = Objects.requireNonNull(lookupService, "lookupService must not be null");
        this.cacheDao = Objects.requireNonNull(cacheDao, "cacheDao must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
        this.nowMillisProvider = Objects.requireNonNull(nowMillisProvider, "nowMillisProvider must not be null");
    }

    /**
     * Đăng ký hoặc thay đổi bộ dịch từ {@link WordTranslateContract} cho pipeline tra cứu.
     */
    public void setWordTranslator(@Nullable WordTranslateContract translator) {
        lookupService.setWordTranslator(translator);
    }

    /**
     * Tra cứu một từ đơn không kèm câu ngữ cảnh.
     */
    public void lookupWord(@NonNull String word,
                           @NonNull String sourceLang,
                           @NonNull String targetLang,
                           @NonNull ResultCallback<LookupResponse> callback) {
        lookupService.lookup(word, sourceLang, targetLang, callback);
    }

    /**
     * Tra cứu một từ kèm câu ngữ cảnh (ví dụ câu OCR chứa từ được chạm) để dịch cả ví dụ ngữ cảnh.
     */
    public void lookupWordWithContext(@NonNull String word,
                                      @Nullable String contextSentence,
                                      @NonNull String sourceLang,
                                      @NonNull String targetLang,
                                      @NonNull ResultCallback<LookupResponse> callback) {
        lookupService.lookup(word, contextSentence, sourceLang, targetLang, callback);
    }

    public void translateMeaning(@NonNull LookupResponse original,
                                 @NonNull DictionaryEntryDto.MeaningDto selected,
                                 @NonNull ResultCallback<LookupResponse> callback) {
        lookupService.translateMeaning(original, selected, callback);
    }

    /**
     * Quan sát danh sách các từ tra cứu gần đây sắp xếp theo {@code last_accessed_at DESC}.
     */
    @NonNull
    public LiveData<List<DictionaryCacheEntity>> observeRecentLookups(int limit) {
        int safeLimit = limit > 0 ? limit : DEFAULT_RECENT_LOOKUPS_LIMIT;
        return cacheDao.observeRecentLookups(safeLimit);
    }

    /**
     * Xóa một mục cụ thể khỏi danh sách tra từ gần đây / cache theo {@code cacheKey}.
     */
    public void deleteRecentLookup(@NonNull String cacheKey) {
        if (cacheKey == null || cacheKey.trim().isEmpty()) {
            return;
        }
        String key = cacheKey.trim();
        executors.diskIO().execute(() -> cacheDao.deleteByKey(key));
    }

    /**
     * Xóa toàn bộ danh sách tra từ gần đây và bộ nhớ đệm từ điển.
     */
    public void clearRecentLookups() {
        executors.diskIO().execute(cacheDao::deleteAll);
    }

    /**
     * Dọn sạch các mục cache đã quá hạn TTL ({@link DictionaryLookupService#CACHE_TTL_MS}).
     */
    public void purgeExpiredCache() {
        executors.diskIO().execute(() -> {
            long cutoffMillis = nowMillisProvider.getAsLong() - DictionaryLookupService.CACHE_TTL_MS;
            cacheDao.deleteExpired(cutoffMillis);
        });
    }
}
