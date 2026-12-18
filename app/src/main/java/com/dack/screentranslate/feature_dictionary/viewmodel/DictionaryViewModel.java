package com.dack.screentranslate.feature_dictionary.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DictionaryCacheEntity;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.data.repository.DictionaryLookupRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.lookup.LookupResponse;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ViewModel chính cho màn hình Từ điển cá nhân ({@code DictionaryFragment}).
 * Quản lý tìm kiếm/lọc/sắp xếp, tra cứu nhanh, thao tác đơn &amp; hàng loạt (tạo, chuyển bộ thẻ, xóa cascade)
 * và vòng đời đồng bộ với Cloud Firestore.
 */
public class DictionaryViewModel extends ViewModel {

    @NonNull
    private final VocabRepository vocabRepository;

    @NonNull
    private final DictionaryLookupRepository lookupRepository;

    private final MutableLiveData<DictionaryFilter> filterLiveData = new MutableLiveData<>(DictionaryFilter.empty());
    private final MediatorLiveData<List<DictionaryItemSummary>> dictionaryItems = new MediatorLiveData<>();

    @Nullable
    private LiveData<List<DictionaryItemSummary>> currentItemsSource;

    @NonNull
    private final LiveData<List<DeckWithNoteCount>> decksWithCount;

    @NonNull
    private final LiveData<List<DictionaryCacheEntity>> recentLookups;

    private final MutableLiveData<UiState<LookupResponse>> quickLookupState = new MutableLiveData<>(UiState.idle());
    private final MutableLiveData<UiState<Void>> syncState = new MutableLiveData<>(UiState.idle());
    private final MutableLiveData<UiState<String>> actionState = new MutableLiveData<>(UiState.idle());

    private final AtomicLong lookupSequence = new AtomicLong(0L);

    public DictionaryViewModel(@NonNull VocabRepository vocabRepository,
                               @NonNull DictionaryLookupRepository lookupRepository) {
        this.vocabRepository = Objects.requireNonNull(vocabRepository, "vocabRepository must not be null");
        this.lookupRepository = Objects.requireNonNull(lookupRepository, "lookupRepository must not be null");

        this.decksWithCount = vocabRepository.observeDecksWithCount();
        this.recentLookups = lookupRepository.observeRecentLookups(
                DictionaryLookupRepository.DEFAULT_RECENT_LOOKUPS_LIMIT
        );

        this.dictionaryItems.addSource(filterLiveData, filter -> {
            if (currentItemsSource != null) {
                dictionaryItems.removeSource(currentItemsSource);
            }
            currentItemsSource = vocabRepository.observeDictionaryItems(filter);
            dictionaryItems.addSource(currentItemsSource, dictionaryItems::setValue);
        });
    }

    // ==================== Observable States ====================

    @NonNull
    public LiveData<DictionaryFilter> getFilter() {
        return filterLiveData;
    }

    @NonNull
    public LiveData<List<DictionaryItemSummary>> getDictionaryItems() {
        return dictionaryItems;
    }

    @NonNull
    public LiveData<List<DeckWithNoteCount>> getDecksWithCount() {
        return decksWithCount;
    }

    @NonNull
    public LiveData<List<DictionaryCacheEntity>> getRecentLookups() {
        return recentLookups;
    }

    @NonNull
    public LiveData<UiState<LookupResponse>> getQuickLookupState() {
        return quickLookupState;
    }

    @NonNull
    public LiveData<UiState<Void>> getSyncState() {
        return syncState;
    }

    @NonNull
    public LiveData<UiState<String>> getActionState() {
        return actionState;
    }

    // ==================== Search / Filter / Sort Actions ====================

    public void setSearchQuery(@Nullable String query) {
        updateFilter(currentFilter().toBuilder().query(query).build());
    }

    public void setDeckFilter(@Nullable String deckId) {
        updateFilter(currentFilter().toBuilder().deckId(deckId).build());
    }

    public void setPartOfSpeechFilter(@Nullable String partOfSpeech) {
        updateFilter(currentFilter().toBuilder().partOfSpeech(partOfSpeech).build());
    }

    public void setCardStatusFilter(@Nullable CardStatus cardStatus) {
        updateFilter(currentFilter().toBuilder().cardStatus(cardStatus).build());
    }

    public void setFlagFilter(@Nullable String flagId) {
        updateFilter(currentFilter().toBuilder().flagId(flagId).build());
    }

    public void setSortMode(@NonNull SortMode sortMode) {
        Objects.requireNonNull(sortMode, "sortMode must not be null");
        updateFilter(currentFilter().toBuilder().sortMode(sortMode).build());
    }

    public void clearFilters() {
        updateFilter(DictionaryFilter.empty());
    }

    private void updateFilter(@NonNull DictionaryFilter updated) {
        if (!updated.equals(filterLiveData.getValue())) {
            filterLiveData.setValue(updated);
        }
    }

    @NonNull
    private DictionaryFilter currentFilter() {
        DictionaryFilter current = filterLiveData.getValue();
        return current != null ? current : DictionaryFilter.empty();
    }

    // ==================== Lookup & Recent Lookups Actions ====================

    public void lookupWord(@NonNull String word,
                           @NonNull String sourceLang,
                           @NonNull String targetLang) {
        final long requestId = lookupSequence.incrementAndGet();
        quickLookupState.setValue(UiState.loading());

        lookupRepository.lookupWord(word, sourceLang, targetLang, new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                if (lookupSequence.get() != requestId) {
                    return;
                }
                quickLookupState.setValue(UiState.success(data));
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (lookupSequence.get() != requestId) {
                    return;
                }
                quickLookupState.setValue(UiState.error(extractErrorMessage(e, "Lookup failed")));
            }
        });
    }

    public void translateLookupMeaning(@NonNull LookupResponse original,
                                       @NonNull DictionaryEntryDto.MeaningDto selected) {
        final long requestId = lookupSequence.incrementAndGet();
        quickLookupState.setValue(UiState.loading());

        lookupRepository.translateMeaning(original, selected, new ResultCallback<LookupResponse>() {
            @Override
            public void onSuccess(@Nullable LookupResponse data) {
                if (lookupSequence.get() != requestId) {
                    return;
                }
                quickLookupState.setValue(UiState.success(data));
            }

            @Override
            public void onError(@NonNull Exception e) {
                if (lookupSequence.get() != requestId) {
                    return;
                }
                quickLookupState.setValue(UiState.success(original));
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to translate sense")));
            }
        });
    }

    public void clearQuickLookup() {
        lookupSequence.incrementAndGet();
        quickLookupState.setValue(UiState.idle());
    }

    public void deleteRecentLookup(@NonNull String cacheKey) {
        lookupRepository.deleteRecentLookup(cacheKey);
    }

    public void clearRecentLookups() {
        lookupRepository.clearRecentLookups();
    }

    // ==================== Deck & Vocabulary CRUD Actions ====================

    public void createDeck(@NonNull String name,
                           @Nullable String parentDeckId,
                           @Nullable String description) {
        actionState.setValue(UiState.loading());
        vocabRepository.createDeck(name, parentDeckId, description, new ResultCallback<Deck>() {
            @Override
            public void onSuccess(@Nullable Deck data) {
                actionState.setValue(UiState.success(data != null ? data.getId() : null));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to create deck")));
            }
        });
    }

    public void addNote(@NonNull VocabRepository.NoteCreateInput input) {
        actionState.setValue(UiState.loading());
        vocabRepository.addNoteWithCards(input, new ResultCallback<Note>() {
            @Override
            public void onSuccess(@Nullable Note data) {
                actionState.setValue(UiState.success(data != null ? data.getId() : null));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to add note")));
            }
        });
    }

    public void moveNotesToDeck(@NonNull List<String> noteIds, @NonNull String targetDeckId) {
        actionState.setValue(UiState.loading());
        vocabRepository.moveNotesToDeck(noteIds, targetDeckId, new ResultCallback<Void>() {
            @Override
            public void onSuccess(@Nullable Void data) {
                actionState.setValue(UiState.success(targetDeckId));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to move notes")));
            }
        });
    }

    public void deleteNote(@NonNull String noteId) {
        actionState.setValue(UiState.loading());
        vocabRepository.deleteNoteCascade(noteId, new ResultCallback<Void>() {
            @Override
            public void onSuccess(@Nullable Void data) {
                actionState.setValue(UiState.success(noteId));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to delete note")));
            }
        });
    }

    public void deleteNotesBatch(@NonNull List<String> noteIds) {
        actionState.setValue(UiState.loading());
        vocabRepository.deleteNotesCascade(noteIds, new ResultCallback<Void>() {
            @Override
            public void onSuccess(@Nullable Void data) {
                actionState.setValue(UiState.success("DELETED_BATCH"));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to delete notes")));
            }
        });
    }

    // ==================== Sync Lifecycle Actions ====================

    public void refreshSync() {
        syncState.setValue(UiState.loading());
        vocabRepository.syncNow(new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                syncState.setValue(UiState.success(null));
            }

            @Override
            public void onError(@NonNull Exception e) {
                syncState.setValue(UiState.error(extractErrorMessage(e, "Sync failed")));
            }
        });
    }

    public void startRealtimeSync() {
        vocabRepository.startRealtimeSync();
    }

    public void stopRealtimeSync() {
        vocabRepository.stopRealtimeSync();
    }

    @Override
    protected void onCleared() {
        lookupSequence.incrementAndGet();
        stopRealtimeSync();
        super.onCleared();
    }

    @NonNull
    private static String extractErrorMessage(@Nullable Exception e, @NonNull String fallback) {
        if (e != null && e.getMessage() != null && !e.getMessage().trim().isEmpty()) {
            return e.getMessage().trim();
        }
        return fallback;
    }
}
