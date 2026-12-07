package com.dack.screentranslate.feature_dictionary.viewmodel;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.NoteWithCards;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;

import java.util.List;
import java.util.Objects;

/**
 * ViewModel cho màn hình Chi tiết &amp; Chỉnh sửa từ vựng ({@code VocabDetailActivity}).
 * Quan sát {@link NoteWithCards}, cho phép chỉnh sửa metadata Note, chuyển bộ thẻ,
 * bật/tắt thêm chiều học ({@link CardType}), gắn cờ ({@code flagId}), tạm ẩn ({@code isSuspended}) và xóa cascade.
 */
public class VocabDetailViewModel extends ViewModel {

    @NonNull
    private final VocabRepository vocabRepository;

    private final MutableLiveData<String> noteIdLiveData = new MutableLiveData<>();
    private final MediatorLiveData<NoteWithCards> noteDetail = new MediatorLiveData<>();

    @Nullable
    private LiveData<NoteWithCards> currentNoteSource;

    @Nullable
    private String activeNoteId;

    @NonNull
    private final LiveData<List<DeckWithNoteCount>> availableDecks;

    private final MutableLiveData<UiState<Note>> saveState = new MutableLiveData<>(UiState.idle());
    private final MutableLiveData<UiState<Void>> actionState = new MutableLiveData<>(UiState.idle());

    public VocabDetailViewModel(@NonNull VocabRepository vocabRepository) {
        this.vocabRepository = Objects.requireNonNull(vocabRepository, "vocabRepository must not be null");
        this.availableDecks = vocabRepository.observeDecksWithCount();

        this.noteDetail.addSource(noteIdLiveData, noteId -> {
            if (currentNoteSource != null) {
                noteDetail.removeSource(currentNoteSource);
                currentNoteSource = null;
            }
            if (noteId == null || noteId.trim().isEmpty()) {
                noteDetail.setValue(null);
                return;
            }
            currentNoteSource = vocabRepository.observeNoteDetail(noteId);
            noteDetail.addSource(currentNoteSource, noteDetail::setValue);
        });
    }

    // ==================== Load & Observable States ====================

    public void loadNote(@NonNull String noteId) {
        String cleanNoteId = noteId != null ? noteId.trim() : "";
        if (cleanNoteId.isEmpty()) {
            return;
        }
        if (cleanNoteId.equals(activeNoteId)) {
            return;
        }
        activeNoteId = cleanNoteId;
        noteIdLiveData.setValue(cleanNoteId);
    }

    @NonNull
    public LiveData<NoteWithCards> getNoteDetail() {
        return noteDetail;
    }

    @NonNull
    public LiveData<List<DeckWithNoteCount>> getAvailableDecks() {
        return availableDecks;
    }

    @NonNull
    public LiveData<UiState<Note>> getSaveState() {
        return saveState;
    }

    @NonNull
    public LiveData<UiState<Void>> getActionState() {
        return actionState;
    }

    // ==================== Edit & Card Operations ====================

    public void updateNote(@NonNull VocabRepository.NoteUpdateInput input) {
        Objects.requireNonNull(input, "input must not be null");
        saveState.setValue(UiState.loading());
        vocabRepository.updateNote(input, new ResultCallback<Note>() {
            @Override
            public void onSuccess(@Nullable Note data) {
                saveState.setValue(UiState.success(data));
            }

            @Override
            public void onError(@NonNull Exception e) {
                saveState.setValue(UiState.error(extractErrorMessage(e, "Failed to update note")));
            }
        });
    }

    public void moveToDeck(@NonNull String targetDeckId) {
        String noteId = requireActiveNoteId();
        if (noteId == null) {
            return;
        }
        actionState.setValue(UiState.loading());
        vocabRepository.moveNoteToDeck(noteId, targetDeckId, voidActionCallback("Failed to move note"));
    }

    public void addCardType(@NonNull CardType cardType) {
        Objects.requireNonNull(cardType, "cardType must not be null");
        String noteId = requireActiveNoteId();
        if (noteId == null) {
            return;
        }
        actionState.setValue(UiState.loading());
        vocabRepository.addCardTypeToNote(noteId, cardType, new ResultCallback<Card>() {
            @Override
            public void onSuccess(@Nullable Card data) {
                actionState.setValue(UiState.success(null));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, "Failed to add card type")));
            }
        });
    }

    public void removeCardType(@NonNull CardType cardType) {
        Objects.requireNonNull(cardType, "cardType must not be null");
        String noteId = requireActiveNoteId();
        if (noteId == null) {
            return;
        }
        actionState.setValue(UiState.loading());
        vocabRepository.removeCardTypeFromNote(noteId, cardType, voidActionCallback("Failed to remove card type"));
    }

    public void updateFlag(@Nullable String flagId) {
        String noteId = requireActiveNoteId();
        if (noteId == null) {
            return;
        }
        actionState.setValue(UiState.loading());
        vocabRepository.updateNoteCardsFlag(noteId, flagId, voidActionCallback("Failed to update flag"));
    }

    public void setSuspended(boolean suspended) {
        String noteId = requireActiveNoteId();
        if (noteId == null) {
            return;
        }
        actionState.setValue(UiState.loading());
        vocabRepository.setNoteCardsSuspended(noteId, suspended, voidActionCallback("Failed to update suspended state"));
    }

    public void deleteNote() {
        String noteId = requireActiveNoteId();
        if (noteId == null) {
            return;
        }
        actionState.setValue(UiState.loading());
        vocabRepository.deleteNoteCascade(noteId, voidActionCallback("Failed to delete note"));
    }

    @Nullable
    private String requireActiveNoteId() {
        if (activeNoteId == null || activeNoteId.isEmpty()) {
            actionState.setValue(UiState.error("No note loaded"));
            return null;
        }
        return activeNoteId;
    }

    @NonNull
    private ResultCallback<Void> voidActionCallback(@NonNull String fallbackError) {
        return new ResultCallback<Void>() {
            @Override
            public void onSuccess(@Nullable Void data) {
                actionState.setValue(UiState.success(null));
            }

            @Override
            public void onError(@NonNull Exception e) {
                actionState.setValue(UiState.error(extractErrorMessage(e, fallbackError)));
            }
        };
    }

    @NonNull
    private static String extractErrorMessage(@Nullable Exception e, @NonNull String fallback) {
        if (e != null && e.getMessage() != null && !e.getMessage().trim().isEmpty()) {
            return e.getMessage().trim();
        }
        return fallback;
    }
}
