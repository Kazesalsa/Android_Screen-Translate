package com.dack.screentranslate.feature_dictionary.domain.lookup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DictionaryCacheDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DictionaryCacheEntity;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryApiClient;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryApiParser;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * Pipeline tra cứu từ điển đa nguồn (Multi-source Fallback Enrichment Pipeline):
 * <ol>
 *     <li>Chuẩn hóa &amp; kiểm tra tính hợp lệ của từ bằng {@link WordTokenizer}.</li>
 *     <li>Kiểm tra trạng thái đã lưu trong từ điển cá nhân ({@link VocabRepository#findExistingNoteSync}).</li>
 *     <li>Kiểm tra bộ nhớ đệm Room ({@link DictionaryCacheDao}) với TTL 30 ngày và cập nhật {@code last_accessed_at}.</li>
 *     <li>Nếu cache miss và ngôn ngữ nguồn tiếng Anh ({@code en*}) → gọi {@link DictionaryApiClient}
 *         kèm tối đa 4 ứng viên stem fallback khi gặp 404, sau đó lưu vào cache.</li>
 *     <li>Bổ sung nghĩa dịch và dịch câu ngữ cảnh/ví dụ bằng {@link WordTranslateContract} có timeout chống treo.</li>
 *     <li>Graceful degradation: không bao giờ văng lỗi trắng màn hình khi mất mạng, 404, ngôn ngữ khác Anh
 *         hoặc chưa kết nối ML Kit.</li>
 * </ol>
 */
public class DictionaryLookupService {

    /** Thời hạn lưu cache từ điển cục bộ: 30 ngày. */
    public static final long CACHE_TTL_MS = 30L * 24 * 60 * 60 * 1000L;

    /** Số lượng tối đa ứng viên dạng gốc (stem) thử gọi API khi gặp HTTP 404. */
    public static final int MAX_STEM_FALLBACK_ATTEMPTS = 4;

    /** Thời gian chờ tối đa cho mỗi lời gọi dịch ML Kit tránh treo pipeline. */
    public static final long TRANSLATE_TIMEOUT_MS = 5_000L;

    private static final String DEFAULT_SOURCE_LANG = "en";
    private static final String DEFAULT_TARGET_LANG = "vi";

    @NonNull
    private final DictionaryCacheDao cacheDao;

    @NonNull
    private final DictionaryApiClient apiClient;

    @NonNull
    private final VocabRepository vocabRepository;

    @NonNull
    private final AppExecutors executors;

    @NonNull
    private final LongSupplier nowMillisProvider;

    private final long translateTimeoutMs;

    @NonNull
    private volatile WordTranslateContract wordTranslator;

    public DictionaryLookupService(@NonNull DictionaryCacheDao cacheDao,
                                   @NonNull DictionaryApiClient apiClient,
                                   @NonNull VocabRepository vocabRepository,
                                   @Nullable WordTranslateContract wordTranslator,
                                   @NonNull AppExecutors executors) {
        this(cacheDao, apiClient, vocabRepository, wordTranslator, executors,
                System::currentTimeMillis, TRANSLATE_TIMEOUT_MS);
    }

    public DictionaryLookupService(@NonNull DictionaryCacheDao cacheDao,
                                   @NonNull DictionaryApiClient apiClient,
                                   @NonNull VocabRepository vocabRepository,
                                   @Nullable WordTranslateContract wordTranslator,
                                   @NonNull AppExecutors executors,
                                   @NonNull LongSupplier nowMillisProvider) {
        this(cacheDao, apiClient, vocabRepository, wordTranslator, executors,
                nowMillisProvider, TRANSLATE_TIMEOUT_MS);
    }

    public DictionaryLookupService(@NonNull DictionaryCacheDao cacheDao,
                                   @NonNull DictionaryApiClient apiClient,
                                   @NonNull VocabRepository vocabRepository,
                                   @Nullable WordTranslateContract wordTranslator,
                                   @NonNull AppExecutors executors,
                                   @NonNull LongSupplier nowMillisProvider,
                                   long translateTimeoutMs) {
        this.cacheDao = Objects.requireNonNull(cacheDao, "cacheDao must not be null");
        this.apiClient = Objects.requireNonNull(apiClient, "apiClient must not be null");
        this.vocabRepository = Objects.requireNonNull(vocabRepository, "vocabRepository must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
        this.nowMillisProvider = Objects.requireNonNull(nowMillisProvider, "nowMillisProvider must not be null");
        this.translateTimeoutMs = translateTimeoutMs > 0 ? translateTimeoutMs : TRANSLATE_TIMEOUT_MS;
        this.wordTranslator = wordTranslator != null ? wordTranslator : new FallbackWordTranslator();
    }

    /**
     * Đăng ký hoặc thay thế bộ dịch từ/câu ({@link WordTranslateContract}) theo cách thread-safe.
     * Nếu truyền {@code null}, tự động quay về {@link FallbackWordTranslator}.
     */
    public void setWordTranslator(@Nullable WordTranslateContract translator) {
        this.wordTranslator = translator != null ? translator : new FallbackWordTranslator();
    }

    @NonNull
    public WordTranslateContract getWordTranslator() {
        return wordTranslator;
    }

    /**
     * Tra cứu một từ bất đồng bộ trên {@link AppExecutors#networkIO()} và trả kết quả về {@link AppExecutors#mainThread()}.
     */
    public void lookup(@NonNull String word,
                       @NonNull String sourceLang,
                       @NonNull String targetLang,
                       @NonNull ResultCallback<LookupResponse> callback) {
        lookup(word, null, sourceLang, targetLang, callback);
    }

    /**
     * Tra cứu một từ kèm câu ngữ cảnh tùy chọn (ví dụ câu OCR chứa từ vừa chạm) bất đồng bộ.
     */
    public void lookup(@NonNull String word,
                       @Nullable String contextSentence,
                       @NonNull String sourceLang,
                       @NonNull String targetLang,
                       @NonNull ResultCallback<LookupResponse> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.networkIO().execute(() -> {
            try {
                LookupResponse response = lookupSync(word, contextSentence, sourceLang, targetLang);
                executors.mainThread().execute(() -> callback.onSuccess(response));
            } catch (Exception e) {
                executors.mainThread().execute(() -> callback.onError(e));
            }
        });
    }

    /**
     * Dịch định nghĩa và ví dụ của một nghĩa cụ thể được chọn trong kết quả tra cứu.
     * Các nghĩa khác, phiên âm, âm thanh và thông tin từ đã lưu vẫn lấy từ kết quả ban đầu.
     */
    public void translateMeaning(@NonNull LookupResponse original,
                                 @NonNull DictionaryEntryDto.MeaningDto selected,
                                 @NonNull ResultCallback<LookupResponse> callback) {
        executors.networkIO().execute(() -> {
            try {
                if (!original.getMeanings().contains(selected)) {
                    throw new IllegalArgumentException("Meaning does not belong to the lookup result");
                }
                String source = original.getSourceLang();
                String target = original.getTargetLang();
                WordTranslateContract translator = wordTranslator;
                String definition = selected.getDefinition();
                String example = selected.getExample();
                String translatedDefinition = source.equals(target)
                        ? definition : translateWithTimeout(translator, definition, source, target, true);
                String translatedExample = null;
                if (example != null) {
                    translatedExample = source.equals(target)
                            ? example : translateWithTimeout(translator, example, source, target, true);
                }
                LookupResponse result = original.toBuilder()
                        .partOfSpeech(selected.getPartOfSpeech())
                        .englishDefinition(definition)
                        .vietnameseMeaning(translatedDefinition)
                        .exampleSentence(example)
                        .exampleMeaning(translatedExample)
                        .translationFound(translatedDefinition != null)
                        .build();
                executors.mainThread().execute(() -> callback.onSuccess(result));
            } catch (Exception e) {
                executors.mainThread().execute(() -> callback.onError(e));
            }
        });
    }

    /**
     * Thực thi đồng bộ pipeline tra cứu 4 tầng (nên chạy trên luồng nền {@code networkIO}).
     */
    @NonNull
    public LookupResponse lookupSync(@Nullable String word,
                                     @Nullable String contextSentence,
                                     @Nullable String sourceLang,
                                     @Nullable String targetLang) {
        String normalizedWord = WordTokenizer.cleanLookupWord(word);
        if (!WordTokenizer.isValidLookupWord(normalizedWord)) {
            throw new IllegalArgumentException("Invalid lookup word: " + word);
        }

        String normalizedSourceLang = normalizeLangCode(sourceLang, DEFAULT_SOURCE_LANG);
        String normalizedTargetLang = normalizeLangCode(targetLang, DEFAULT_TARGET_LANG);
        String cleanedContext = normalizeOptionalText(contextSentence);
        long now = nowMillisProvider.getAsLong();

        // Bước 1: Kiểm tra trạng thái đã lưu trong từ điển cá nhân
        boolean alreadySaved = false;
        String existingNoteId = null;
        String existingDeckId = null;
        try {
            Note existingNote = vocabRepository.findExistingNoteSync(normalizedWord, null);
            if (existingNote != null) {
                alreadySaved = true;
                existingNoteId = existingNote.getId();
                existingDeckId = existingNote.getDeckId();
            }
        } catch (RuntimeException ignored) {
            // Không để lỗi truy vấn cục bộ chặn toàn bộ quá trình tra cứu
        }

        // Bước 2: Kiểm tra DictionaryCacheDao với TTL 30 ngày
        String cacheKey = DictionaryCacheEntity.buildCacheKey(normalizedSourceLang, normalizedWord);
        DictionaryEntryDto entryDto = null;
        boolean fromCache = false;
        try {
            DictionaryCacheEntity cachedEntity = cacheDao.getByKeySync(cacheKey);
            if (cachedEntity != null && isCacheValid(cachedEntity.getCachedAt(), now)) {
                DictionaryEntryDto parsedCache = DictionaryApiParser.fromCacheJson(cachedEntity.getDefinitionsJson());
                if (parsedCache != null) {
                    entryDto = parsedCache;
                    fromCache = true;
                    cacheDao.touchLastAccessed(cacheKey, now);
                }
            }
        } catch (RuntimeException ignored) {
            // Cache hỏng hoặc chưa sẵn sàng -> bỏ qua để thử gọi nguồn tiếp theo
        }

        // Bước 3: Cache miss & ngôn ngữ nguồn là tiếng Anh -> gọi Free Dictionary API + stem fallback
        if (entryDto == null && normalizedSourceLang.startsWith("en")) {
            entryDto = fetchEnglishWithStemFallback(normalizedWord);
            if (entryDto != null) {
                saveToCacheQuietly(cacheKey, normalizedWord, normalizedSourceLang, entryDto, now);
            }
        }

        String matchedWord = entryDto != null ? entryDto.getWord() : normalizedWord;
        String exampleSentence = cleanedContext != null
                ? cleanedContext
                : (entryDto != null ? entryDto.getPrimaryExample() : null);

        // Bước 4: Làm giàu bằng WordTranslateContract (có timeout chống treo + graceful degradation)
        WordTranslateContract translator = this.wordTranslator;
        String vietnameseMeaning = translateWithTimeout(
                translator,
                normalizedWord,
                normalizedSourceLang,
                normalizedTargetLang,
                false
        );

        String exampleMeaning = null;
        if (exampleSentence != null) {
            exampleMeaning = translateWithTimeout(
                    translator,
                    exampleSentence,
                    normalizedSourceLang,
                    normalizedTargetLang,
                    true
            );
        }

        LookupResponse.Builder builder = new LookupResponse.Builder(
                normalizedWord,
                normalizedSourceLang,
                normalizedTargetLang
        )
                .matchedWord(matchedWord)
                .vietnameseMeaning(vietnameseMeaning)
                .exampleSentence(exampleSentence)
                .exampleMeaning(exampleMeaning)
                .fromCache(fromCache)
                .alreadySaved(alreadySaved)
                .existingNoteId(existingNoteId)
                .existingDeckId(existingDeckId)
                .metadataFound(entryDto != null)
                .translationFound(vietnameseMeaning != null);

        if (entryDto != null) {
            builder.phonetic(entryDto.getPhonetic())
                    .partOfSpeech(entryDto.getPrimaryPartOfSpeech())
                    .englishDefinition(entryDto.getPrimaryDefinition())
                    .audioUrl(entryDto.getAudioUrl())
                    .meanings(entryDto.getMeanings());
        }

        return builder.build();
    }

    @Nullable
    private DictionaryEntryDto fetchEnglishWithStemFallback(@NonNull String normalizedWord) {
        DictionaryApiClient.ApiResult primaryResult = apiClient.fetchWord(normalizedWord);
        if (primaryResult.isFound()) {
            return primaryResult.getEntry();
        }
        if (primaryResult.getOutcome() != DictionaryApiClient.LookupOutcome.NOT_FOUND) {
            return null;
        }

        List<String> stems = WordTokenizer.generateStemCandidates(normalizedWord);
        int limit = Math.min(stems.size(), MAX_STEM_FALLBACK_ATTEMPTS);
        for (int i = 0; i < limit; i++) {
            String candidate = stems.get(i);
            DictionaryApiClient.ApiResult stemResult = apiClient.fetchWord(candidate);
            if (stemResult.isFound()) {
                return stemResult.getEntry();
            }
            if (stemResult.getOutcome() == DictionaryApiClient.LookupOutcome.ERROR) {
                break;
            }
        }
        return null;
    }

    private void saveToCacheQuietly(@NonNull String cacheKey,
                                    @NonNull String normalizedWord,
                                    @NonNull String normalizedSourceLang,
                                    @NonNull DictionaryEntryDto entryDto,
                                    long now) {
        try {
            String serialized = DictionaryApiParser.toCacheJson(entryDto);
            DictionaryCacheEntity entity = new DictionaryCacheEntity(
                    cacheKey,
                    normalizedWord,
                    normalizedSourceLang,
                    entryDto.getWord(),
                    entryDto.getPhonetic(),
                    entryDto.getPrimaryPartOfSpeech(),
                    serialized,
                    entryDto.getAudioUrl(),
                    now,
                    now
            );
            cacheDao.upsert(entity);
        } catch (RuntimeException ignored) {
            // Không để lỗi ghi cache làm hỏng kết quả tra từ đã có
        }
    }

    @Nullable
    private String translateWithTimeout(@NonNull WordTranslateContract translator,
                                        @NonNull String text,
                                        @NonNull String sourceLang,
                                        @NonNull String targetLang,
                                        boolean isSentence) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> translatedRef = new AtomicReference<>();

        WordTranslateContract.TranslateCallback callback = new WordTranslateContract.TranslateCallback() {
            @Override
            public void onSuccess(@NonNull String translatedText) {
                String cleaned = normalizeOptionalText(translatedText);
                if (cleaned != null) {
                    translatedRef.set(cleaned);
                }
                latch.countDown();
            }

            @Override
            public void onError(@NonNull Exception e) {
                latch.countDown();
            }
        };

        try {
            if (isSentence) {
                translator.translateSentence(text, sourceLang, targetLang, callback);
            } else {
                translator.translateWord(text, sourceLang, targetLang, callback);
            }
        } catch (RuntimeException ignored) {
            return null;
        }

        try {
            boolean completed = latch.await(translateTimeoutMs, TimeUnit.MILLISECONDS);
            return completed ? translatedRef.get() : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private static boolean isCacheValid(long cachedAt, long nowMillis) {
        long age = nowMillis - cachedAt;
        return age >= 0 && age <= CACHE_TTL_MS;
    }

    @NonNull
    private static String normalizeLangCode(@Nullable String langCode, @NonNull String fallback) {
        if (langCode == null) {
            return fallback;
        }
        String trimmed = langCode.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    @Nullable
    private static String normalizeOptionalText(@Nullable String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
