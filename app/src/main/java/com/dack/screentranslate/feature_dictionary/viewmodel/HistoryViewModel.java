package com.dack.screentranslate.feature_dictionary.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.dack.screentranslate.feature_dictionary.data.local.entity.TranslationHistoryEntity;
import com.dack.screentranslate.feature_dictionary.data.repository.TranslationHistoryRepository;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordToken;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;

import java.util.List;
import java.util.Objects;

/**
 * ViewModel cho màn hình Lịch sử dịch ({@code HistoryActivity}).
 * Quản lý tìm kiếm, lọc mục đã ghim, thao tác ghim/xóa và tách câu thành các từ để lưu nhanh vào từ điển.
 */
public class HistoryViewModel extends ViewModel {

    @NonNull
    private final TranslationHistoryRepository historyRepository;

    private final MutableLiveData<String> searchQuery = new MutableLiveData<>("");
    private final MutableLiveData<Boolean> pinnedOnly = new MutableLiveData<>(false);
    private final MediatorLiveData<List<TranslationHistoryEntity>> historyItems = new MediatorLiveData<>();

    @Nullable
    private LiveData<List<TranslationHistoryEntity>> currentHistorySource;

    @Nullable
    private String lastBoundQuery;

    @Nullable
    private Boolean lastBoundPinnedOnly;

    public HistoryViewModel(@NonNull TranslationHistoryRepository historyRepository) {
        this.historyRepository = Objects.requireNonNull(historyRepository, "historyRepository must not be null");
        this.historyItems.addSource(searchQuery, query -> rebindHistorySource());
        this.historyItems.addSource(pinnedOnly, pinned -> rebindHistorySource());
    }

    private void rebindHistorySource() {
        String query = searchQuery.getValue();
        boolean pinned = Boolean.TRUE.equals(pinnedOnly.getValue());
        if (currentHistorySource != null
                && Objects.equals(query, lastBoundQuery)
                && Boolean.valueOf(pinned).equals(lastBoundPinnedOnly)) {
            return;
        }
        if (currentHistorySource != null) {
            historyItems.removeSource(currentHistorySource);
        }
        lastBoundQuery = query;
        lastBoundPinnedOnly = pinned;
        currentHistorySource = historyRepository.observeHistory(query, pinned);
        historyItems.addSource(currentHistorySource, historyItems::setValue);
    }

    // ==================== Observable States ====================

    @NonNull
    public LiveData<List<TranslationHistoryEntity>> getHistoryItems() {
        return historyItems;
    }

    @NonNull
    public LiveData<String> getSearchQuery() {
        return searchQuery;
    }

    @NonNull
    public LiveData<Boolean> getPinnedOnly() {
        return pinnedOnly;
    }

    // ==================== Actions ====================

    public void setSearchQuery(@Nullable String query) {
        String normalized = query != null ? query : "";
        if (!Objects.equals(normalized, searchQuery.getValue())) {
            searchQuery.setValue(normalized);
        }
    }

    public void setPinnedOnly(boolean pinned) {
        if (!Boolean.valueOf(pinned).equals(pinnedOnly.getValue())) {
            pinnedOnly.setValue(pinned);
        }
    }

    public void togglePin(long id, boolean pinned) {
        historyRepository.togglePin(id, pinned);
    }

    public void deleteItem(long id) {
        historyRepository.deleteItem(id);
    }

    public void clearHistory(boolean keepPinned) {
        historyRepository.clearHistory(keepPinned);
    }

    /**
     * Tách một câu dịch trong lịch sử thành các {@link WordToken} sạch để người dùng chạm lưu nhanh vào từ điển.
     */
    @NonNull
    public List<WordToken> tokenizeForQuickSave(@Nullable String text) {
        return WordTokenizer.tokenize(text);
    }
}
