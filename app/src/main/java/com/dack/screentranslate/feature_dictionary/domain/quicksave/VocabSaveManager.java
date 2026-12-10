package com.dack.screentranslate.feature_dictionary.domain.quicksave;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.repository.TranslationHistoryRepository;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Triển khai chính thức của {@link VocabSaveContract} làm cầu nối giữa Overlay ({@code feature_overlay} - TV1)
 * và các Repository cục bộ/đồng bộ của phân hệ Từ điển ({@code feature_dictionary} - TV3).
 */
public class VocabSaveManager implements VocabSaveContract {

    @NonNull
    private final VocabRepository vocabRepository;

    @NonNull
    private final TranslationHistoryRepository historyRepository;

    @NonNull
    private final AppExecutors executors;

    public VocabSaveManager(@NonNull VocabRepository vocabRepository,
                            @NonNull TranslationHistoryRepository historyRepository,
                            @NonNull AppExecutors executors) {
        this.vocabRepository = Objects.requireNonNull(vocabRepository, "vocabRepository must not be null");
        this.historyRepository = Objects.requireNonNull(historyRepository, "historyRepository must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
    }

    @Override
    public void saveQuickWord(@NonNull QuickSaveRequest request, @NonNull SaveCallback callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        if (request == null) {
            executors.mainThread().execute(() ->
                    callback.onError(new IllegalArgumentException("QuickSaveRequest must not be null")));
            return;
        }

        VocabRepository.NoteCreateInput input = new VocabRepository.NoteCreateInput.Builder(
                request.getWord(),
                request.getMeaning()
        )
                .deckId(request.getDeckId())
                .phonetic(request.getPhonetic())
                .partOfSpeech(request.getPartOfSpeech())
                .exampleSentence(request.getExampleSentence())
                .exampleMeaning(request.getExampleMeaning())
                .audioUrl(request.getAudioUrl())
                .imageUrl(request.getImageUrl())
                .flagId(request.getFlagId())
                .cardTypes(request.getCardTypes())
                .build();

        vocabRepository.saveNoteWithPolicy(
                input,
                request.getDuplicatePolicy(),
                new ResultCallback<VocabRepository.SaveNoteOutcome>() {
                    @Override
                    public void onSuccess(@Nullable VocabRepository.SaveNoteOutcome outcome) {
                        if (outcome == null) {
                            callback.onError(new IllegalStateException("SaveNoteOutcome was null"));
                            return;
                        }
                        callback.onSuccess(toSaveResult(outcome));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        callback.onError(e);
                    }
                }
        );
    }

    @Override
    public void isWordSaved(@NonNull String word,
                            @Nullable String deckId,
                            @NonNull ExistsCallback callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String normalized = WordTokenizer.normalizeWord(word);
                if (normalized.isEmpty()) {
                    executors.mainThread().execute(() -> callback.onResult(false, null, null));
                    return;
                }
                Note existing = vocabRepository.findExistingNoteSync(normalized, deckId);
                if (existing != null) {
                    String noteId = existing.getId();
                    String existingDeckId = existing.getDeckId();
                    executors.mainThread().execute(() -> callback.onResult(true, noteId, existingDeckId));
                } else {
                    executors.mainThread().execute(() -> callback.onResult(false, null, null));
                }
            } catch (Exception e) {
                executors.mainThread().execute(() -> callback.onError(e));
            }
        });
    }

    @Override
    public void logTranslationHistory(@NonNull TranslationLogRequest request) {
        if (request == null) {
            return;
        }
        historyRepository.saveHistory(request);
    }

    @NonNull
    private static SaveResult toSaveResult(@NonNull VocabRepository.SaveNoteOutcome outcome) {
        Note note = outcome.getNote();
        String noteId = note.getId() != null ? note.getId() : "";
        String deckId = note.getDeckId() != null ? note.getDeckId() : "";

        switch (outcome.getStatus()) {
            case SAVED:
                List<Card> createdCards = outcome.getCreatedCards();
                List<String> createdCardIds = new ArrayList<>(createdCards.size());
                for (Card card : createdCards) {
                    if (card != null && card.getId() != null) {
                        createdCardIds.add(card.getId());
                    }
                }
                return SaveResult.saved(noteId, deckId, createdCardIds);
            case UPDATED:
                return SaveResult.updated(noteId, deckId);
            case DUPLICATE_FOUND:
            default:
                return SaveResult.duplicateFound(noteId, deckId);
        }
    }
}
