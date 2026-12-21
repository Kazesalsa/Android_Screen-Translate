package com.dack.screentranslate.feature_dictionary;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.auth.UserSessionProvider;
import com.dack.screentranslate.feature_dictionary.data.local.dao.CardDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DeckDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DictionaryCacheDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.NoteDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.TranslationHistoryDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DictionaryCacheEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryApiClient;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.data.repository.DictionaryLookupRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.TranslationHistoryRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.lookup.DictionaryLookupService;
import com.dack.screentranslate.feature_dictionary.domain.lookup.FallbackWordTranslator;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;
import com.dack.screentranslate.feature_dictionary.domain.quicksave.VocabSaveManager;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;

import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit Test thuần JVM cho {@link DictionaryLookupService}, {@link DictionaryLookupRepository},
 * {@link TranslationHistoryRepository}, {@link VocabSaveManager} và {@link QuickSaveController}.
 */
public class DictionaryLookupAndHistoryTest {

    private static final String RUN_JSON = "["
            + "{\"word\":\"run\",\"phonetic\":\"/r\\u028cn/\","
            + "\"phonetics\":[{\"audio\":\"https://api.dictionaryapi.dev/media/run-us.mp3\"}],"
            + "\"meanings\":[{\"partOfSpeech\":\"verb\",\"definitions\":["
            + "{\"definition\":\"move at a speed faster than a walk\",\"example\":\"I run every day.\"}"
            + "]}]}]";

    private static final String HELLO_JSON = "["
            + "{\"word\":\"hello\",\"phonetic\":\"/h\\u0259\\u02c8lo\\u028a/\","
            + "\"phonetics\":[{\"audio\":\"https://api.dictionaryapi.dev/media/hello-us.mp3\"}],"
            + "\"meanings\":[{\"partOfSpeech\":\"exclamation\",\"definitions\":["
            + "{\"definition\":\"used as a greeting\",\"example\":\"Hello there!\"}"
            + "]}]}]";

    private AppExecutors immediateExecutors;
    private AtomicLong clock;
    private UserSessionProvider sessionProvider;

    private Map<String, DictionaryCacheEntity> cacheStore;
    private AtomicInteger touchCount;
    private AtomicLong lastPurgeCutoff;
    private DictionaryCacheDao cacheDao;

    private List<TranslationHistoryEntity> historyStore;
    private AtomicLong historyIdSeq;
    private AtomicReference<String> lastObservedHistoryQuery;
    private AtomicInteger lastObservedRecentLimit;
    private AtomicInteger trimCalls;
    private TranslationHistoryDao historyDao;

    private Map<String, DeckEntity> deckStore;
    private Map<String, NoteEntity> noteStore;
    private Map<String, CardEntity> cardStore;
    private VocabRepository vocabRepository;
    private TranslationHistoryRepository historyRepository;
    private VocabSaveManager vocabSaveManager;

    @Before
    public void setUp() {
        immediateExecutors = AppExecutors.immediate();
        clock = new AtomicLong(1_000_000_000L);
        sessionProvider = new UserSessionProvider() {
            @NonNull
            @Override
            public String getCurrentUserId() {
                return "test_user_001";
            }

            @Override
            public boolean isAuthenticated() {
                return true;
            }
        };

        cacheStore = new LinkedHashMap<>();
        touchCount = new AtomicInteger();
        lastPurgeCutoff = new AtomicLong(-1L);
        cacheDao = (DictionaryCacheDao) Proxy.newProxyInstance(
                DictionaryCacheDao.class.getClassLoader(),
                new Class<?>[]{DictionaryCacheDao.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getByKeySync":
                            return cacheStore.get(args[0]);
                        case "upsert":
                            DictionaryCacheEntity entry = (DictionaryCacheEntity) args[0];
                            cacheStore.put(entry.getCacheKey(), entry);
                            return null;
                        case "touchLastAccessed":
                            touchCount.incrementAndGet();
                            DictionaryCacheEntity existing = cacheStore.get(args[0]);
                            if (existing != null) {
                                existing.setLastAccessedAt((Long) args[1]);
                            }
                            return null;
                        case "deleteByKey":
                            cacheStore.remove(args[0]);
                            return null;
                        case "deleteAll":
                            cacheStore.clear();
                            return null;
                        case "deleteExpired":
                            long cutoff = (Long) args[0];
                            lastPurgeCutoff.set(cutoff);
                            cacheStore.values().removeIf(it -> it.getCachedAt() < cutoff);
                            return null;
                        default:
                            return null;
                    }
                }
        );

        historyStore = new ArrayList<>();
        historyIdSeq = new AtomicLong(1L);
        lastObservedHistoryQuery = new AtomicReference<>();
        lastObservedRecentLimit = new AtomicInteger(-1);
        trimCalls = new AtomicInteger();
        historyDao = (TranslationHistoryDao) Proxy.newProxyInstance(
                TranslationHistoryDao.class.getClassLoader(),
                new Class<?>[]{TranslationHistoryDao.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "observeHistory":
                            lastObservedHistoryQuery.set((String) args[1]);
                            return null;
                        case "observeRecentHistory":
                            lastObservedRecentLimit.set((Integer) args[1]);
                            return null;
                        case "getLatestEntrySync":
                            String uid = (String) args[0];
                            TranslationHistoryEntity latest = null;
                            for (TranslationHistoryEntity item : historyStore) {
                                if (!uid.equals(item.getUserId())) {
                                    continue;
                                }
                                if (latest == null
                                        || item.getCreatedAt() > latest.getCreatedAt()
                                        || (item.getCreatedAt() == latest.getCreatedAt()
                                        && item.getId() > latest.getId())) {
                                    latest = item;
                                }
                            }
                            return latest;
                        case "insert":
                            TranslationHistoryEntity toInsert = (TranslationHistoryEntity) args[0];
                            if (toInsert.getId() == 0L) {
                                toInsert.setId(historyIdSeq.getAndIncrement());
                            }
                            historyStore.add(toInsert);
                            return toInsert.getId();
                        case "setPinned":
                            long pinId = (Long) args[0];
                            boolean pinned = (Boolean) args[1];
                            for (TranslationHistoryEntity item : historyStore) {
                                if (item.getId() == pinId) {
                                    item.setPinned(pinned);
                                }
                            }
                            return null;
                        case "deleteById":
                            long delId = (Long) args[0];
                            historyStore.removeIf(item -> item.getId() == delId);
                            return null;
                        case "deleteUnpinned":
                            String delUser = (String) args[0];
                            historyStore.removeIf(item -> delUser.equals(item.getUserId()) && !item.isPinned());
                            return null;
                        case "deleteAll":
                            String allUser = (String) args[0];
                            historyStore.removeIf(item -> allUser.equals(item.getUserId()));
                            return null;
                        case "trimOldUnpinned":
                            trimCalls.incrementAndGet();
                            String trimUser = (String) args[0];
                            int keepLimit = (Integer) args[1];
                            List<TranslationHistoryEntity> unpinned = new ArrayList<>();
                            for (TranslationHistoryEntity item : historyStore) {
                                if (trimUser.equals(item.getUserId()) && !item.isPinned()) {
                                    unpinned.add(item);
                                }
                            }
                            unpinned.sort(Comparator.comparingLong(TranslationHistoryEntity::getCreatedAt)
                                    .thenComparingLong(TranslationHistoryEntity::getId)
                                    .reversed());
                            if (unpinned.size() > keepLimit) {
                                List<TranslationHistoryEntity> toRemove = unpinned.subList(keepLimit, unpinned.size());
                                historyStore.removeAll(toRemove);
                            }
                            return null;
                        default:
                            return null;
                    }
                }
        );

        deckStore = new HashMap<>();
        noteStore = new HashMap<>();
        cardStore = new HashMap<>();

        DeckDao deckDao = (DeckDao) Proxy.newProxyInstance(
                DeckDao.class.getClassLoader(),
                new Class<?>[]{DeckDao.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getDecksByUserSync":
                            List<DeckEntity> out = new ArrayList<>();
                            for (DeckEntity d : deckStore.values()) {
                                if (d.getUserId().equals(args[0]) && d.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                                    out.add(d);
                                }
                            }
                            return out;
                        case "getByIdSync":
                            return deckStore.get(args[0]);
                        case "findByNameSync":
                            for (DeckEntity d : deckStore.values()) {
                                if (d.getUserId().equals(args[0])
                                        && d.getName().equals(args[1])
                                        && d.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                                    return d;
                                }
                            }
                            return null;
                        case "upsert":
                            DeckEntity d = (DeckEntity) args[0];
                            deckStore.put(d.getId(), d);
                            return null;
                        default:
                            return null;
                    }
                }
        );

        NoteDao noteDao = (NoteDao) Proxy.newProxyInstance(
                NoteDao.class.getClassLoader(),
                new Class<?>[]{NoteDao.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "findByNormalizedWordAndDeckSync":
                            for (NoteEntity n : noteStore.values()) {
                                if (n.getSyncStatus() != SyncStatus.PENDING_DELETE
                                        && n.getNormalizedWord().equals(args[0])
                                        && n.getDeckId().equals(args[1])) {
                                    return n;
                                }
                            }
                            return null;
                        case "findAnyByNormalizedWordForUserSync":
                            for (NoteEntity n : noteStore.values()) {
                                if (n.getSyncStatus() != SyncStatus.PENDING_DELETE
                                        && n.getNormalizedWord().equals(args[1])) {
                                    DeckEntity parent = deckStore.get(n.getDeckId());
                                    if (parent != null && parent.getUserId().equals(args[0])) {
                                        return n;
                                    }
                                }
                            }
                            return null;
                        case "upsert":
                            NoteEntity n = (NoteEntity) args[0];
                            noteStore.put(n.getId(), n);
                            return null;
                        case "getByIdSync":
                            return noteStore.get(args[0]);
                        default:
                            return null;
                    }
                }
        );

        CardDao cardDao = (CardDao) Proxy.newProxyInstance(
                CardDao.class.getClassLoader(),
                new Class<?>[]{CardDao.class},
                (proxy, method, args) -> {
                    if ("upsertAll".equals(method.getName())) {
                        @SuppressWarnings("unchecked")
                        List<CardEntity> list = (List<CardEntity>) args[0];
                        for (CardEntity c : list) {
                            cardStore.put(c.getId(), c);
                        }
                    }
                    return null;
                }
        );

        RemoteSyncGateway noopGateway = (RemoteSyncGateway) Proxy.newProxyInstance(
                RemoteSyncGateway.class.getClassLoader(),
                new Class<?>[]{RemoteSyncGateway.class},
                (proxy, method, args) -> null
        );

        vocabRepository = new VocabRepository(
                deckDao,
                noteDao,
                cardDao,
                noopGateway,
                sessionProvider,
                immediateExecutors,
                Runnable::run,
                clock::get
        );
        historyRepository = new TranslationHistoryRepository(
                historyDao,
                sessionProvider,
                immediateExecutors,
                clock::get
        );
        vocabSaveManager = new VocabSaveManager(vocabRepository, historyRepository, immediateExecutors);
    }

    // ==================== DictionaryLookupService & Repository Tests ====================

    @Test
    public void lookupService_cachesApiResultTouchesLastAccessedAndRefetchesAfterTtlExpiry() {
        AtomicInteger apiCalls = new AtomicInteger();
        DictionaryApiClient apiClient = new DictionaryApiClient((url, c, r) -> {
            apiCalls.incrementAndGet();
            if (url.endsWith("/hello")) {
                return new DictionaryApiClient.HttpResponse(200, HELLO_JSON);
            }
            return new DictionaryApiClient.HttpResponse(404, "{}");
        });
        WordTranslateContract translator = createSimpleTranslator();
        DictionaryLookupService service = new DictionaryLookupService(
                cacheDao, apiClient, vocabRepository, translator, immediateExecutors, clock::get, 50L
        );
        DictionaryLookupRepository repo = new DictionaryLookupRepository(
                service, cacheDao, immediateExecutors, clock::get
        );

        // 1. Cache miss -> calls API + saves cache
        LookupResponse first = awaitLookup(repo, "Hello,", null, "en", "vi");
        assertEquals("hello", first.getQueriedWord());
        assertEquals("hello", first.getMatchedWord());
        assertFalse(first.isFromCache());
        assertTrue(first.isMetadataFound());
        assertTrue(first.isTranslationFound());
        assertEquals("vi:hello", first.getVietnameseMeaning());
        assertEquals("sent:Hello there!", first.getExampleMeaning());
        assertEquals(1, apiCalls.get());
        assertTrue(cacheStore.containsKey("en:hello"));

        // 2. Repeat lookup within 30d TTL -> cache hit + touchLastAccessed, zero API calls
        clock.addAndGet(60_000L);
        LookupResponse second = awaitLookup(repo, "hello", null, "en", "vi");
        assertTrue(second.isFromCache());
        assertEquals(1, apiCalls.get());
        assertEquals(1, touchCount.get());
        assertEquals(clock.get(), cacheStore.get("en:hello").getLastAccessedAt());

        // 3. Advance beyond 30-day TTL -> cache miss -> re-fetches API
        clock.addAndGet(DictionaryLookupService.CACHE_TTL_MS + 1_000L);
        LookupResponse third = awaitLookup(repo, "hello", null, "en", "vi");
        assertFalse(third.isFromCache());
        assertEquals(2, apiCalls.get());

        // 4. Repository cache management helpers
        clock.addAndGet(DictionaryLookupService.CACHE_TTL_MS + 5_000L);
        repo.purgeExpiredCache();
        assertEquals(clock.get() - DictionaryLookupService.CACHE_TTL_MS, lastPurgeCutoff.get());
        assertTrue(cacheStore.isEmpty());
    }

    @Test
    public void lookupService_performsStemFallbackOn404AndHandlesPunctuatedInput() {
        AtomicInteger apiCalls = new AtomicInteger();
        DictionaryApiClient apiClient = new DictionaryApiClient((url, c, r) -> {
            apiCalls.incrementAndGet();
            if (url.endsWith("/running")) {
                return new DictionaryApiClient.HttpResponse(404, "{\"title\":\"No Definitions Found\"}");
            }
            if (url.endsWith("/run")) {
                return new DictionaryApiClient.HttpResponse(200, RUN_JSON);
            }
            return new DictionaryApiClient.HttpResponse(404, "{}");
        });

        DictionaryLookupService service = new DictionaryLookupService(
                cacheDao, apiClient, vocabRepository, createSimpleTranslator(), immediateExecutors, clock::get, 50L
        );
        LookupResponse response = service.lookupSync("\"running\"!", "He is running fast.", "en", "vi");

        assertEquals("running", response.getQueriedWord());
        assertEquals("run", response.getMatchedWord());
        assertEquals("verb", response.getPartOfSpeech());
        assertEquals("He is running fast.", response.getExampleSentence());
        assertEquals("sent:He is running fast.", response.getExampleMeaning());
        assertTrue(response.isMetadataFound());
        assertTrue(response.isTranslationFound());
        assertEquals(2, apiCalls.get());
        assertTrue(cacheStore.containsKey("en:running"));
    }

    @Test
    public void selectedMeaning_translatesSpecificDefinitionAndClearsPreviousExample() {
        DictionaryEntryDto.MeaningDto first = new DictionaryEntryDto.MeaningDto(
                "verb", "move quickly", "I run every day.", null, null);
        DictionaryEntryDto.MeaningDto second = new DictionaryEntryDto.MeaningDto(
                "noun", "an instance of running", null, List.of("sprint"), null);
        LookupResponse original = new LookupResponse.Builder("run", "en", "vi")
                .matchedWord("run")
                .phonetic("/run/")
                .partOfSpeech(first.getPartOfSpeech())
                .vietnameseMeaning("chạy")
                .englishDefinition(first.getDefinition())
                .exampleSentence(first.getExample())
                .exampleMeaning("Tôi chạy mỗi ngày.")
                .meanings(List.of(first, second))
                .alreadySaved(true)
                .existingNoteId("saved-note")
                .metadataFound(true)
                .translationFound(true)
                .build();
        DictionaryLookupService service = new DictionaryLookupService(
                cacheDao, new DictionaryApiClient(), vocabRepository,
                createSimpleTranslator(), immediateExecutors, clock::get, 50L);
        AtomicReference<LookupResponse> result = new AtomicReference<>();
        ResultCallback<LookupResponse> callback = new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                result.set(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        };

        service.translateMeaning(original, second, callback);
        LookupResponse translated = result.get();
        assertNotNull(translated);
        assertEquals("sent:an instance of running", translated.getBestDisplayMeaning());
        assertEquals("noun", translated.getPartOfSpeech());
        assertNull(translated.getExampleSentence());
        assertNull(translated.getExampleMeaning());
        assertEquals(original.getMeanings(), translated.getMeanings());
        assertEquals("saved-note", translated.getExistingNoteId());
        assertTrue(translated.isTranslationFound());

        service.setWordTranslator(null);
        service.translateMeaning(original, second, callback);
        assertEquals(second.getDefinition(), result.get().getBestDisplayMeaning());
        assertFalse(result.get().isTranslationFound());
        assertEquals("chạy", original.getBestDisplayMeaning());
    }

    @Test
    public void lookupService_degradesGracefullyOnTimeoutOfflineNonEnglishAndReportsSavedState() {
        // Save "hello" into personal dictionary first
        VocabSaveContract.SaveResult saved = saveSync(
                new VocabSaveContract.QuickSaveRequest.Builder("hello", "xin chao").build()
        );
        assertEquals(VocabSaveContract.SaveResult.Status.SAVED, saved.getStatus());

        // 1. Stalled translator times out cleanly (50ms) while still returning API metadata & alreadySaved
        DictionaryApiClient okClient = new DictionaryApiClient((url, c, r) ->
                new DictionaryApiClient.HttpResponse(200, HELLO_JSON));
        WordTranslateContract stalledTranslator = new WordTranslateContract() {
            @Override
            public void translateWord(@NonNull String w, @NonNull String s, @NonNull String t, @NonNull TranslateCallback cb) {
                // Intentionally never invokes callback to verify timeout guard
            }

            @Override
            public void translateSentence(@NonNull String sent, @NonNull String s, @NonNull String t, @NonNull TranslateCallback cb) {
                // Intentionally never invokes callback
            }
        };
        DictionaryLookupService timeoutService = new DictionaryLookupService(
                cacheDao, okClient, vocabRepository, stalledTranslator, immediateExecutors, clock::get, 40L
        );
        LookupResponse timedOut = timeoutService.lookupSync("hello", null, "en", "vi");
        assertTrue(timedOut.isAlreadySaved());
        assertEquals(saved.getNoteId(), timedOut.getExistingNoteId());
        assertEquals(saved.getDeckId(), timedOut.getExistingDeckId());
        assertTrue(timedOut.isMetadataFound());
        assertFalse(timedOut.isTranslationFound());

        // 2. Offline API + null translator (FallbackWordTranslator) -> graceful degradation
        cacheStore.clear();
        DictionaryApiClient offlineClient = new DictionaryApiClient((url, c, r) -> {
            throw new IOException("No internet");
        });
        DictionaryLookupService offlineService = new DictionaryLookupService(
                cacheDao, offlineClient, vocabRepository, null, immediateExecutors, clock::get, 40L
        );
        assertTrue(offlineService.getWordTranslator() instanceof FallbackWordTranslator);
        LookupResponse offlineResp = offlineService.lookupSync("hello", null, "en", "vi");
        assertTrue(offlineResp.isAlreadySaved());
        assertFalse(offlineResp.isMetadataFound());
        assertFalse(offlineResp.isTranslationFound());

        // 3. Non-English source skips English Free Dictionary API completely
        AtomicInteger nonEnApiCalls = new AtomicInteger();
        DictionaryApiClient spyClient = new DictionaryApiClient((url, c, r) -> {
            nonEnApiCalls.incrementAndGet();
            return new DictionaryApiClient.HttpResponse(200, HELLO_JSON);
        });
        DictionaryLookupService jaService = new DictionaryLookupService(
                cacheDao, spyClient, vocabRepository, createSimpleTranslator(), immediateExecutors, clock::get, 40L
        );
        LookupResponse jaResp = jaService.lookupSync("水", null, "ja", "vi");
        assertEquals(0, nonEnApiCalls.get());
        assertFalse(jaResp.isMetadataFound());
        assertTrue(jaResp.isTranslationFound());
        assertEquals("vi:水", jaResp.getVietnameseMeaning());

        // 4. Invalid lookup word invokes onError
        AtomicReference<Exception> errRef = new AtomicReference<>();
        jaService.lookup("12345", "en", "vi", new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                throw new AssertionError("Expected error for numeric lookup");
            }

            @Override
            public void onError(@NonNull Exception e) {
                errRef.set(e);
            }
        });
        assertTrue(errRef.get() instanceof IllegalArgumentException);
    }

    // ==================== TranslationHistoryRepository Tests ====================

    @Test
    public void translationHistory_dedupesWithin15sTrimsTo500PreservingPinnedAndEscapesLike() {
        // 1. Blank input skipped
        historyRepository.saveHistory(new VocabSaveContract.TranslationLogRequest("   ", "Xin chao", "en", "vi"));
        historyRepository.saveHistory(new VocabSaveContract.TranslationLogRequest("Hello", "   ", "en", "vi"));
        assertTrue(historyStore.isEmpty());

        // 2. Normalizes whitespace preserving case
        historyRepository.saveHistory(new VocabSaveContract.TranslationLogRequest("  Hello   World \n ", "  Xin   Chao ", "EN", "VI"));
        assertEquals(1, historyStore.size());
        assertEquals("Hello World", historyStore.get(0).getSourceText());
        assertEquals("Xin Chao", historyStore.get(0).getTranslatedText());
        assertEquals("en", historyStore.get(0).getSourceLang());
        assertEquals("vi", historyStore.get(0).getTargetLang());

        // 3. Consecutive duplicate within 15s window skipped
        clock.addAndGet(14_999L);
        historyRepository.saveHistory(new VocabSaveContract.TranslationLogRequest("Hello World", "Xin Chao", "en", "vi"));
        assertEquals(1, historyStore.size());

        // 4. At/after 15s window -> saved
        clock.addAndGet(1L);
        historyRepository.saveHistory(new VocabSaveContract.TranslationLogRequest("Hello World", "Xin Chao", "en", "vi"));
        assertEquals(2, historyStore.size());

        // 5. Pin first entry and insert 505 unpinned entries -> pinned preserved, unpinned capped at 500
        long pinnedId = historyStore.get(0).getId();
        historyRepository.togglePin(pinnedId, true);
        for (int i = 0; i < 505; i++) {
            clock.addAndGet(100L);
            historyRepository.saveHistory(new VocabSaveContract.TranslationLogRequest("Word " + i, "Nghia " + i, "en", "vi"));
        }
        int pinnedCount = 0;
        int unpinnedCount = 0;
        for (TranslationHistoryEntity item : historyStore) {
            if (item.isPinned()) {
                pinnedCount++;
            } else {
                unpinnedCount++;
            }
        }
        assertEquals(1, pinnedCount);
        assertEquals(TranslationHistoryRepository.MAX_UNPINNED_HISTORY, unpinnedCount);
        assertTrue(trimCalls.get() >= 505);

        // 6. LIKE wildcard escaping (\, %, _)
        historyRepository.observeHistory("  50%_\\path  ", false);
        assertEquals("50\\%\\_\\\\path", lastObservedHistoryQuery.get());
        historyRepository.observeHistory("   ", true);
        assertNull(lastObservedHistoryQuery.get());

        // 7. clearHistory(keepPinned=true) keeps pinned; keepPinned=false removes everything
        historyRepository.clearHistory(true);
        assertEquals(1, historyStore.size());
        assertEquals(pinnedId, historyStore.get(0).getId());

        historyRepository.clearHistory(false);
        assertTrue(historyStore.isEmpty());
    }

    // ==================== VocabSaveManager Tests ====================

    @Test
    public void vocabSaveManager_supportsAllDuplicatePoliciesIsWordSavedAndHistoryLogging() {
        VocabSaveContract.QuickSaveRequest request = new VocabSaveContract.QuickSaveRequest.Builder("Serendipity", "Su tinh co")
                .phonetic("/ˌser.ənˈdɪp.ə.ti/")
                .partOfSpeech("noun")
                .build();

        // 1. First save -> SAVED with 1 default FRONT_TO_BACK card
        VocabSaveContract.SaveResult first = saveSync(request);
        assertEquals(VocabSaveContract.SaveResult.Status.SAVED, first.getStatus());
        assertEquals(1, first.getCreatedCardIds().size());

        // 2. REJECT_WITH_EXISTING -> DUPLICATE_FOUND
        VocabSaveContract.SaveResult duplicate = saveSync(request);
        assertEquals(VocabSaveContract.SaveResult.Status.DUPLICATE_FOUND, duplicate.getStatus());
        assertEquals(first.getNoteId(), duplicate.getNoteId());
        assertEquals(first.getDeckId(), duplicate.getDeckId());
        assertTrue(duplicate.getCreatedCardIds().isEmpty());

        // 3. UPDATE_EXISTING -> UPDATED
        VocabSaveContract.SaveResult updated = saveSync(
                request.toBuilder()
                        .duplicatePolicy(VocabSaveContract.DuplicatePolicy.UPDATE_EXISTING)
                        .build()
        );
        assertEquals(VocabSaveContract.SaveResult.Status.UPDATED, updated.getStatus());
        assertEquals(first.getNoteId(), updated.getNoteId());

        // 4. ALLOW_DUPLICATE with 2 CardTypes -> SAVED with 2 createdCardIds
        VocabSaveContract.SaveResult allowed = saveSync(
                request.toBuilder()
                        .duplicatePolicy(VocabSaveContract.DuplicatePolicy.ALLOW_DUPLICATE)
                        .cardTypes(EnumSet.of(CardType.FRONT_TO_BACK, CardType.BACK_TO_FRONT))
                        .build()
        );
        assertEquals(VocabSaveContract.SaveResult.Status.SAVED, allowed.getStatus());
        assertEquals(2, allowed.getCreatedCardIds().size());

        // 5. isWordSaved (found vs absent)
        AtomicBoolean foundFlag = new AtomicBoolean(false);
        AtomicReference<String> foundNoteId = new AtomicReference<>();
        AtomicReference<String> foundDeckId = new AtomicReference<>();
        vocabSaveManager.isWordSaved("  SERENDIPITY ", null, new VocabSaveContract.ExistsCallback() {
            @Override
            public void onResult(boolean exists, @Nullable String existingNoteId, @Nullable String existingDeckId) {
                foundFlag.set(exists);
                foundNoteId.set(existingNoteId);
                foundDeckId.set(existingDeckId);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });
        assertTrue(foundFlag.get());
        assertNotNull(foundNoteId.get());
        assertEquals(first.getDeckId(), foundDeckId.get());

        vocabSaveManager.isWordSaved("nonexistent", null, new VocabSaveContract.ExistsCallback() {
            @Override
            public void onResult(boolean exists, @Nullable String existingNoteId, @Nullable String existingDeckId) {
                foundFlag.set(exists);
                foundNoteId.set(existingNoteId);
                foundDeckId.set(existingDeckId);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });
        assertFalse(foundFlag.get());
        assertNull(foundNoteId.get());
        assertNull(foundDeckId.get());

        // 6. logTranslationHistory delegates to TranslationHistoryRepository
        vocabSaveManager.logTranslationHistory(new VocabSaveContract.TranslationLogRequest("Good morning", "Chao buoi sang", "en", "vi"));
        assertEquals(1, historyStore.size());
    }

    // ==================== QuickSaveController Tests ====================

    @Test
    public void quickSaveController_cancelsStaleLookupsAndDelegatesOperations() {
        List<ResultCallback<LookupResponse>> deferredCallbacks = new ArrayList<>();
        DictionaryLookupService dummyService = new DictionaryLookupService(
                cacheDao,
                new DictionaryApiClient((u, c, r) -> new DictionaryApiClient.HttpResponse(404, "{}")),
                vocabRepository,
                null,
                immediateExecutors
        );
        DictionaryLookupRepository controllableLookupRepo = new DictionaryLookupRepository(
                dummyService, cacheDao, immediateExecutors
        ) {
            @Override
            public void lookupWordWithContext(@NonNull String word,
                                              @Nullable String contextSentence,
                                              @NonNull String sourceLang,
                                              @NonNull String targetLang,
                                              @NonNull ResultCallback<LookupResponse> callback) {
                deferredCallbacks.add(callback);
            }
        };

        QuickSaveController controller = new QuickSaveController(
                controllableLookupRepo,
                vocabRepository,
                vocabSaveManager,
                immediateExecutors
        );

        // Tokenize delegates properly
        List<WordToken> tokens = controller.tokenize("It's well-known!");
        assertEquals(2, tokens.size());

        // Issue lookup #1 then immediately supersede with lookup #2
        AtomicReference<LookupResponse> cb1Result = new AtomicReference<>();
        AtomicReference<LookupResponse> cb2Result = new AtomicReference<>();
        controller.lookup("first", null, "en", "vi", new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                cb1Result.set(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });
        controller.lookup("second", null, "en", "vi", new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                cb2Result.set(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });

        // Complete lookup #1 late -> MUST be ignored as stale!
        deferredCallbacks.get(0).onSuccess(new LookupResponse.Builder("first", "en", "vi").build());
        assertNull(cb1Result.get());

        // Complete lookup #2 -> MUST be delivered!
        LookupResponse secondResp = new LookupResponse.Builder("second", "en", "vi").build();
        deferredCallbacks.get(1).onSuccess(secondResp);
        assertEquals(secondResp, cb2Result.get());

        // Issue lookup #3 then cancelPendingLookup() -> late completion MUST be ignored!
        AtomicReference<LookupResponse> cb3Result = new AtomicReference<>();
        AtomicReference<Exception> cb3Err = new AtomicReference<>();
        controller.lookup("third", "en", "vi", new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                cb3Result.set(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                cb3Err.set(e);
            }
        });
        controller.cancelPendingLookup();
        deferredCallbacks.get(2).onSuccess(new LookupResponse.Builder("third", "en", "vi").build());
        deferredCallbacks.get(2).onError(new IOException("late error"));
        assertNull(cb3Result.get());
        assertNull(cb3Err.get());

        // Save & loadDecks & checkWordSaved & logTranslation delegation
        AtomicReference<VocabSaveContract.SaveResult> saveResult = new AtomicReference<>();
        controller.save(
                new VocabSaveContract.QuickSaveRequest.Builder("ephemeral", "phu du").build(),
                new VocabSaveContract.SaveCallback() {
                    @Override
                    public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                        saveResult.set(result);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        throw new AssertionError(e);
                    }
                }
        );
        assertEquals(VocabSaveContract.SaveResult.Status.SAVED, saveResult.get().getStatus());

        AtomicReference<List<Deck>> loadedDecks = new AtomicReference<>();
        controller.loadDecks(new ResultCallback<List<Deck>>() {
            @Override
            public void onSuccess(@Nullable List<Deck> data) {
                loadedDecks.set(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });
        assertNotNull(loadedDecks.get());
        assertEquals(1, loadedDecks.get().size());
        assertEquals(VocabRepository.DEFAULT_DECK_NAME, loadedDecks.get().get(0).getName());

        controller.logTranslation(new VocabSaveContract.TranslationLogRequest("Ephemeral", "Phu du", "en", "vi"));
        assertEquals(1, historyStore.size());
    }

    @Test
    public void observeRecentHistory_clampsInvalidLimitToThreeAndPassesValidLimit() {
        historyRepository.observeRecentHistory(0);
        assertEquals(3, lastObservedRecentLimit.get());

        historyRepository.observeRecentHistory(5);
        assertEquals(5, lastObservedRecentLimit.get());
    }

    // ==================== Helpers ====================

    private static WordTranslateContract createSimpleTranslator() {
        return new WordTranslateContract() {
            @Override
            public void translateWord(@NonNull String word,
                                      @NonNull String sourceLang,
                                      @NonNull String targetLang,
                                      @NonNull TranslateCallback callback) {
                callback.onSuccess("vi:" + word);
            }

            @Override
            public void translateSentence(@NonNull String sentence,
                                          @NonNull String sourceLang,
                                          @NonNull String targetLang,
                                          @NonNull TranslateCallback callback) {
                callback.onSuccess("sent:" + sentence);
            }
        };
    }

    private static LookupResponse awaitLookup(@NonNull DictionaryLookupRepository repo,
                                              @NonNull String word,
                                              @Nullable String contextSentence,
                                              @NonNull String sourceLang,
                                              @NonNull String targetLang) {
        AtomicReference<LookupResponse> ref = new AtomicReference<>();
        repo.lookupWordWithContext(word, contextSentence, sourceLang, targetLang, new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                ref.set(data);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });
        assertNotNull(ref.get());
        return ref.get();
    }

    private VocabSaveContract.SaveResult saveSync(@NonNull VocabSaveContract.QuickSaveRequest request) {
        AtomicReference<VocabSaveContract.SaveResult> ref = new AtomicReference<>();
        vocabSaveManager.saveQuickWord(request, new VocabSaveContract.SaveCallback() {
            @Override
            public void onSuccess(@NonNull VocabSaveContract.SaveResult result) {
                ref.set(result);
            }

            @Override
            public void onError(@NonNull Exception e) {
                throw new AssertionError(e);
            }
        });
        assertNotNull(ref.get());
        return ref.get();
    }
}
