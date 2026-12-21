package com.dack.screentranslate.feature_dictionary;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.auth.UserSessionProvider;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryApiClient;
import com.dack.screentranslate.feature_dictionary.data.remote.FirestoreSyncManager;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.data.repository.DictionaryLookupRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.TranslationHistoryRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.lookup.DictionaryLookupService;
import com.dack.screentranslate.feature_dictionary.domain.quicksave.VocabSaveManager;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveController;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryViewModel;
import com.dack.screentranslate.feature_dictionary.viewmodel.HistoryViewModel;
import com.dack.screentranslate.feature_dictionary.viewmodel.VocabDetailViewModel;

import java.util.List;
import java.util.Objects;

/**
 * Service Locator gọn nhẹ (Singleton thread-safe) khởi tạo và kết nối toàn bộ tầng Backend của
 * phân hệ Từ điển ({@code feature_dictionary} - TV3).
 * <p>
 * Điểm vào thống nhất cho:
 * <ul>
 *     <li>TV1 ({@code feature_overlay}): lấy {@link VocabSaveContract} và {@link QuickSaveController}.</li>
 *     <li>TV2 ({@code feature_pro_ml} / {@code MainActivity}): đăng ký {@link WordTranslateContract}
 *         qua {@link #registerWordTranslator(WordTranslateContract)}.</li>
 *     <li>UI Fragments/Activities của TV3: lấy {@link ViewModelProvider.Factory} từ {@link #getViewModelFactory()}.</li>
 * </ul>
 */
public final class DictionaryModule {

    private static volatile DictionaryModule instance;

    @NonNull
    private final AppExecutors appExecutors;

    @NonNull
    private final AppDatabase appDatabase;

    @NonNull
    private final UserSessionProvider userSessionProvider;

    @NonNull
    private final RemoteSyncGateway remoteSyncGateway;

    @NonNull
    private final VocabRepository vocabRepository;

    @NonNull
    private final TranslationHistoryRepository translationHistoryRepository;

    @NonNull
    private final DictionaryApiClient dictionaryApiClient;

    @NonNull
    private final DictionaryLookupService dictionaryLookupService;

    @NonNull
    private final DictionaryLookupRepository dictionaryLookupRepository;

    @NonNull
    private final VocabSaveContract vocabSaveContract;

    @NonNull
    private final QuickSaveController quickSaveController;

    @NonNull
    private final ViewModelProvider.Factory viewModelFactory;

    private DictionaryModule(@NonNull Context appContext) {
        this.appExecutors = AppExecutors.getInstance();
        this.appDatabase = AppDatabase.getInstance(appContext);
        this.userSessionProvider = UserSessionProvider.createDefault();
        this.remoteSyncGateway = createRemoteSyncGateway(this.appDatabase, this.appExecutors);
        this.vocabRepository = new VocabRepository(
                this.appDatabase,
                this.remoteSyncGateway,
                this.userSessionProvider,
                this.appExecutors
        );
        this.translationHistoryRepository = new TranslationHistoryRepository(
                this.appDatabase.translationHistoryDao(),
                this.userSessionProvider,
                this.appExecutors
        );
        this.dictionaryApiClient = new DictionaryApiClient();
        this.dictionaryLookupService = new DictionaryLookupService(
                this.appDatabase.dictionaryCacheDao(),
                this.dictionaryApiClient,
                this.vocabRepository,
                null,
                this.appExecutors
        );
        this.dictionaryLookupRepository = new DictionaryLookupRepository(
                this.dictionaryLookupService,
                this.appDatabase.dictionaryCacheDao(),
                this.appExecutors
        );
        this.vocabSaveContract = new VocabSaveManager(
                this.vocabRepository,
                this.translationHistoryRepository,
                this.appExecutors
        );
        this.quickSaveController = new QuickSaveController(
                this.dictionaryLookupRepository,
                this.vocabRepository,
                this.vocabSaveContract,
                this.appExecutors
        );
        this.viewModelFactory = new DictionaryViewModelFactory(
                this.vocabRepository,
                this.dictionaryLookupRepository,
                this.translationHistoryRepository
        );
    }

    /**
     * Lấy Singleton instance của {@link DictionaryModule} (luôn dùng {@code context.getApplicationContext()}).
     */
    @NonNull
    public static DictionaryModule getInstance(@NonNull Context context) {
        Objects.requireNonNull(context, "context must not be null");
        if (instance == null) {
            synchronized (DictionaryModule.class) {
                if (instance == null) {
                    Context appContext = context.getApplicationContext();
                    instance = new DictionaryModule(appContext != null ? appContext : context);
                }
            }
        }
        return instance;
    }

    /**
     * Đăng ký bộ dịch từ/câu ML Kit (TV2) cho pipeline tra cứu từ điển.
     * Truyền {@code null} để quay về {@code FallbackWordTranslator}.
     */
    public void registerWordTranslator(@Nullable WordTranslateContract translator) {
        dictionaryLookupService.setWordTranslator(translator);
    }

    @NonNull
    public VocabSaveContract getVocabSaveContract() {
        return vocabSaveContract;
    }

    @NonNull
    public VocabRepository getVocabRepository() {
        return vocabRepository;
    }

    @NonNull
    public TranslationHistoryRepository getTranslationHistoryRepository() {
        return translationHistoryRepository;
    }

    @NonNull
    public DictionaryLookupRepository getDictionaryLookupRepository() {
        return dictionaryLookupRepository;
    }

    @NonNull
    public QuickSaveController getQuickSaveController() {
        return quickSaveController;
    }

    /**
     * Tạo instance {@link QuickSaveController} có bộ đếm {@code lookupSequence} độc lập cho từng cửa sổ UI
     * (tránh việc hủy Fragment làm ngắt lượt tra từ đang chạy trên popup Overlay và ngược lại).
     */
    @NonNull
    public QuickSaveController createQuickSaveController() {
        return new QuickSaveController(
                this.dictionaryLookupRepository,
                this.vocabRepository,
                this.vocabSaveContract,
                this.appExecutors
        );
    }

    @NonNull
    public UserSessionProvider getUserSessionProvider() {
        return userSessionProvider;
    }

    @NonNull
    public AppExecutors getAppExecutors() {
        return appExecutors;
    }

    @NonNull
    public ViewModelProvider.Factory getViewModelFactory() {
        return viewModelFactory;
    }

    @NonNull
    private static RemoteSyncGateway createRemoteSyncGateway(@NonNull AppDatabase database,
                                                             @NonNull AppExecutors executors) {
        try {
            return new FirestoreSyncManager(database, executors);
        } catch (RuntimeException | LinkageError initError) {
            // Cho phép tầng Room offline vẫn khởi tạo an toàn khi chạy cục bộ chưa có google-services.json
            return new OfflineFallbackSyncGateway(initError);
        }
    }

    private static final class DictionaryViewModelFactory implements ViewModelProvider.Factory {

        @NonNull
        private final VocabRepository vocabRepository;

        @NonNull
        private final DictionaryLookupRepository dictionaryLookupRepository;

        @NonNull
        private final TranslationHistoryRepository translationHistoryRepository;

        DictionaryViewModelFactory(@NonNull VocabRepository vocabRepository,
                                   @NonNull DictionaryLookupRepository dictionaryLookupRepository,
                                   @NonNull TranslationHistoryRepository translationHistoryRepository) {
            this.vocabRepository = vocabRepository;
            this.dictionaryLookupRepository = dictionaryLookupRepository;
            this.translationHistoryRepository = translationHistoryRepository;
        }

        @NonNull
        @Override
        @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
            if (DictionaryViewModel.class.equals(modelClass)) {
                return (T) new DictionaryViewModel(vocabRepository, dictionaryLookupRepository);
            }
            if (VocabDetailViewModel.class.equals(modelClass)) {
                return (T) new VocabDetailViewModel(vocabRepository);
            }
            if (HistoryViewModel.class.equals(modelClass)) {
                return (T) new HistoryViewModel(translationHistoryRepository);
            }
            throw new IllegalArgumentException("Unknown ViewModel class: " + modelClass.getName());
        }
    }

    /**
     * Gateway dự phòng an toàn khi FirebaseApp chưa được cấu hình trên môi trường phát triển cục bộ.
     */
    private static final class OfflineFallbackSyncGateway implements RemoteSyncGateway {

        @NonNull
        private final Throwable initError;

        OfflineFallbackSyncGateway(@NonNull Throwable initError) {
            this.initError = initError;
        }

        private void reportUnavailable(@Nullable SyncCallback callback) {
            if (callback != null) {
                callback.onError(new IllegalStateException(
                        "Firebase Firestore is unavailable; data remains queued offline in Room.",
                        initError
                ));
            }
        }

        @Override
        public void syncUserData(@NonNull String userId, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void flushPendingOperations(@NonNull String userId, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void startRealtimeSync(@NonNull String userId) {
            // No-op khi chưa cấu hình Firebase
        }

        @Override
        public void stopRealtimeSync() {
            // No-op khi chưa cấu hình Firebase
        }

        @Override
        public void pushCreateDeck(@NonNull Deck deck, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushCreateNoteWithCards(@NonNull Note note,
                                            @NonNull List<Card> cards,
                                            @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushUpdateNoteMetadata(@NonNull Note note, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushMoveNoteToDeck(@NonNull String noteId,
                                       @NonNull String newDeckId,
                                       @NonNull List<String> cardIds,
                                       long updatedAtMillis,
                                       @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushMoveNotesBatchToDeck(@NonNull List<String> noteIds,
                                             @NonNull String newDeckId,
                                             @NonNull List<String> cardIds,
                                             long updatedAtMillis,
                                             @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushCreateCard(@NonNull Card card, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushDeleteCard(@NonNull String cardId, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushUpdateCardsFlag(@NonNull List<String> cardIds,
                                        @Nullable String flagId,
                                        @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushUpdateCardsSuspended(@NonNull List<String> cardIds,
                                             boolean suspended,
                                             @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushDeleteNoteCascade(@NonNull String noteId, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }

        @Override
        public void pushDeleteNotesCascade(@NonNull List<String> noteIds, @Nullable SyncCallback callback) {
            reportUnavailable(callback);
        }
    }
}
