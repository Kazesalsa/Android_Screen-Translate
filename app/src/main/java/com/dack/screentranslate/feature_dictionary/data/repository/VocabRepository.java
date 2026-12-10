package com.dack.screentranslate.feature_dictionary.data.repository;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.auth.UserSessionProvider;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.local.dao.CardDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DeckDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.NoteDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.local.model.DeckWithNoteCount;
import com.dack.screentranslate.feature_dictionary.data.local.model.DictionaryItemSummary;
import com.dack.screentranslate.feature_dictionary.data.local.model.NoteWithCards;
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.dack.screentranslate.feature_dictionary.data.remote.RemoteSyncGateway;
import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;
import com.dack.screentranslate.feature_dictionary.viewmodel.DictionaryFilter;
import com.dack.screentranslate.feature_dictionary.viewmodel.ResultCallback;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Repository trung tâm cho dữ liệu từ vựng cá nhân ({@code decks}, {@code notes}, {@code cards}).
 * <p>
 * Vận hành theo mô hình Offline-First Hybrid:
 * <ul>
 *     <li>Đọc trực tiếp từ Room DB cục bộ (0ms offline, hỗ trợ Smart Search Ranking &amp; multi-filter).</li>
 *     <li>Ghi vào Room DB trước với trạng thái {@link SyncStatus#PENDING_UPSERT}/{@link SyncStatus#PENDING_DELETE}
 *         rồi đẩy bất đồng bộ lên Cloud Firestore qua {@link RemoteSyncGateway}.</li>
 *     <li>Bảo vệ tuyệt đối các trường SRS ({@code status}, {@code difficulty}, {@code interval},
 *         {@code last_reviewed_at}, {@code due_date}) của phân hệ Anki (TV4) khi cập nhật từ phân hệ Từ điển.</li>
 * </ul>
 */
public class VocabRepository {

    public static final String DEFAULT_DECK_NAME = "Từ đã lưu";

    /**
     * Giao diện chạy tác vụ trong một Room transaction (có thể thay thế bằng runner giả lập trong Unit Test JVM).
     */
    public interface TransactionRunner {
        void runInTransaction(@NonNull Runnable action);
    }

    @NonNull
    private final DeckDao deckDao;

    @NonNull
    private final NoteDao noteDao;

    @NonNull
    private final CardDao cardDao;

    @NonNull
    private final RemoteSyncGateway remoteSyncGateway;

    @NonNull
    private final UserSessionProvider userSessionProvider;

    @NonNull
    private final AppExecutors executors;

    @NonNull
    private final TransactionRunner transactionRunner;

    @NonNull
    private final LongSupplier nowMillisProvider;

    private final Object defaultDeckLock = new Object();

    public VocabRepository(@NonNull AppDatabase appDatabase,
                           @NonNull RemoteSyncGateway remoteSyncGateway,
                           @NonNull UserSessionProvider userSessionProvider,
                           @NonNull AppExecutors executors) {
        this(
                Objects.requireNonNull(appDatabase, "appDatabase must not be null").deckDao(),
                appDatabase.noteDao(),
                appDatabase.cardDao(),
                remoteSyncGateway,
                userSessionProvider,
                executors,
                appDatabase::runInTransaction,
                System::currentTimeMillis
        );
    }

    public VocabRepository(@NonNull DeckDao deckDao,
                           @NonNull NoteDao noteDao,
                           @NonNull CardDao cardDao,
                           @NonNull RemoteSyncGateway remoteSyncGateway,
                           @NonNull UserSessionProvider userSessionProvider,
                           @NonNull AppExecutors executors,
                           @NonNull TransactionRunner transactionRunner) {
        this(
                deckDao,
                noteDao,
                cardDao,
                remoteSyncGateway,
                userSessionProvider,
                executors,
                transactionRunner,
                System::currentTimeMillis
        );
    }

    public VocabRepository(@NonNull DeckDao deckDao,
                           @NonNull NoteDao noteDao,
                           @NonNull CardDao cardDao,
                           @NonNull RemoteSyncGateway remoteSyncGateway,
                           @NonNull UserSessionProvider userSessionProvider,
                           @NonNull AppExecutors executors,
                           @NonNull TransactionRunner transactionRunner,
                           @NonNull LongSupplier nowMillisProvider) {
        this.deckDao = Objects.requireNonNull(deckDao, "deckDao must not be null");
        this.noteDao = Objects.requireNonNull(noteDao, "noteDao must not be null");
        this.cardDao = Objects.requireNonNull(cardDao, "cardDao must not be null");
        this.remoteSyncGateway = Objects.requireNonNull(remoteSyncGateway, "remoteSyncGateway must not be null");
        this.userSessionProvider = Objects.requireNonNull(userSessionProvider, "userSessionProvider must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner must not be null");
        this.nowMillisProvider = Objects.requireNonNull(nowMillisProvider, "nowMillisProvider must not be null");
    }

    // ==================== Read / Observe APIs ====================

    @NonNull
    public LiveData<List<DictionaryItemSummary>> observeDictionaryItems(@Nullable DictionaryFilter filter) {
        DictionaryFilter effective = filter != null ? filter : DictionaryFilter.empty();
        String userId = userSessionProvider.getCurrentUserId();

        String normalizedQuery = WordTokenizer.normalizeWord(effective.getQuery());
        String exactQuery = null;
        String prefixQuery = null;
        String containsQuery = null;
        if (!normalizedQuery.isEmpty()) {
            String escaped = escapeLikePattern(normalizedQuery);
            exactQuery = normalizedQuery;
            prefixQuery = escaped + "%";
            containsQuery = "%" + escaped + "%";
        }

        String cardStatus = effective.getCardStatus() != null
                ? effective.getCardStatus().name()
                : null;

        return noteDao.observeDictionaryItems(
                userId,
                effective.getDeckId(),
                effective.getPartOfSpeech(),
                cardStatus,
                effective.getFlagId(),
                exactQuery,
                prefixQuery,
                containsQuery,
                effective.getSortMode().name()
        );
    }

    @NonNull
    public LiveData<NoteWithCards> observeNoteDetail(@NonNull String noteId) {
        Objects.requireNonNull(noteId, "noteId must not be null");
        return noteDao.observeNoteWithCards(noteId);
    }

    @NonNull
    public LiveData<List<DeckWithNoteCount>> observeDecksWithCount() {
        return deckDao.observeDecksWithNoteCount(userSessionProvider.getCurrentUserId());
    }

    public void getDecks(@NonNull ResultCallback<List<Deck>> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String userId = userSessionProvider.getCurrentUserId();
                List<DeckEntity> entities = deckDao.getDecksByUserSync(userId);
                deliverSuccess(callback, DictionaryEntityMapper.toDeckModels(entities));
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    /**
     * Kiểm tra đồng bộ một từ đã tồn tại trong từ điển cá nhân hay chưa (phải gọi trên background thread).
     * Nếu {@code deckId} khác rỗng sẽ chỉ kiểm tra trong bộ thẻ đó; ngược lại kiểm tra trên toàn bộ các bộ thẻ của user.
     */
    @Nullable
    public Note findExistingNoteSync(@NonNull String word, @Nullable String deckId) {
        String normalized = WordTokenizer.normalizeWord(word);
        if (normalized.isEmpty()) {
            return null;
        }
        String cleanDeckId = trimToNull(deckId);
        NoteEntity entity;
        if (cleanDeckId != null) {
            entity = noteDao.findByNormalizedWordAndDeckSync(normalized, cleanDeckId);
        } else {
            String userId = userSessionProvider.getCurrentUserId();
            entity = noteDao.findAnyByNormalizedWordForUserSync(userId, normalized);
        }
        return entity != null ? DictionaryEntityMapper.toModel(entity) : null;
    }

    // ==================== Deck Operations ====================

    /**
     * Đảm bảo tồn tại bộ thẻ mặc định {@link #DEFAULT_DECK_NAME} cho {@code userId} (phải gọi trên background thread).
     */
    @NonNull
    public Deck ensureDefaultDeckSync(@NonNull String userId) {
        String cleanUserId = trimToNull(userId);
        if (cleanUserId == null) {
            throw new IllegalArgumentException("userId must not be blank");
        }
        synchronized (defaultDeckLock) {
            DeckEntity existing = deckDao.findByNameSync(cleanUserId, DEFAULT_DECK_NAME);
            if (existing != null && existing.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                return DictionaryEntityMapper.toModel(existing);
            }

            long now = nowMillisProvider.getAsLong();
            String deckId = generateId();
            DeckEntity created = new DeckEntity(
                    deckId,
                    cleanUserId,
                    null,
                    DEFAULT_DECK_NAME,
                    null,
                    now,
                    now,
                    SyncStatus.PENDING_UPSERT
            );
            deckDao.upsert(created);
            Deck model = DictionaryEntityMapper.toModel(created);
            remoteSyncGateway.pushCreateDeck(model, markDeckSyncedCallback(deckId));
            return model;
        }
    }

    public void ensureDefaultDeck(@NonNull ResultCallback<Deck> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                Deck deck = ensureDefaultDeckSync(userSessionProvider.getCurrentUserId());
                deliverSuccess(callback, deck);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void createDeck(@NonNull String name,
                           @Nullable String parentDeckId,
                           @Nullable String description,
                           @NonNull ResultCallback<Deck> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String cleanName = trimToNull(name);
                if (cleanName == null) {
                    deliverError(callback, new IllegalArgumentException("Deck name must not be blank"));
                    return;
                }
                String cleanParentId = trimToNull(parentDeckId);
                if (cleanParentId != null) {
                    DeckEntity parent = deckDao.getByIdSync(cleanParentId);
                    if (parent == null || parent.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                        deliverError(callback, new IllegalArgumentException("Parent deck not found: " + cleanParentId));
                        return;
                    }
                }

                String userId = userSessionProvider.getCurrentUserId();
                long now = nowMillisProvider.getAsLong();
                String deckId = generateId();
                DeckEntity entity = new DeckEntity(
                        deckId,
                        userId,
                        cleanParentId,
                        cleanName,
                        trimToNull(description),
                        now,
                        now,
                        SyncStatus.PENDING_UPSERT
                );
                deckDao.upsert(entity);

                Deck deck = DictionaryEntityMapper.toModel(entity);
                remoteSyncGateway.pushCreateDeck(deck, markDeckSyncedCallback(deckId));
                deliverSuccess(callback, deck);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    // ==================== Note & Card Write Operations ====================

    public void saveNoteWithPolicy(@NonNull NoteCreateInput input,
                                   @NonNull VocabSaveContract.DuplicatePolicy duplicatePolicy,
                                   @NonNull ResultCallback<SaveNoteOutcome> callback) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(callback, "callback must not be null");
        VocabSaveContract.DuplicatePolicy policy = duplicatePolicy != null
                ? duplicatePolicy
                : VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING;

        executors.diskIO().execute(() -> {
            try {
                String cleanWord = trimToNull(input.getWord());
                String normalizedWord = WordTokenizer.normalizeWord(cleanWord);
                if (cleanWord == null || normalizedWord.isEmpty()) {
                    deliverError(callback, new IllegalArgumentException("Word must not be blank"));
                    return;
                }
                String cleanMeaning = trimToNull(input.getMeaning());
                if (cleanMeaning == null) {
                    deliverError(callback, new IllegalArgumentException("Meaning must not be blank"));
                    return;
                }

                String userId = userSessionProvider.getCurrentUserId();
                String targetDeckId = trimToNull(input.getDeckId());
                if (targetDeckId == null) {
                    Deck defaultDeck = ensureDefaultDeckSync(userId);
                    targetDeckId = defaultDeck.getId();
                } else {
                    DeckEntity targetDeck = deckDao.getByIdSync(targetDeckId);
                    if (targetDeck == null || targetDeck.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                        deliverError(callback, new IllegalArgumentException("Target deck not found: " + targetDeckId));
                        return;
                    }
                }

                if (policy != VocabSaveContract.DuplicatePolicy.ALLOW_DUPLICATE) {
                    NoteEntity existing = noteDao.findByNormalizedWordAndDeckSync(normalizedWord, targetDeckId);
                    if (existing != null) {
                        if (policy == VocabSaveContract.DuplicatePolicy.REJECT_WITH_EXISTING) {
                            deliverSuccess(callback, SaveNoteOutcome.duplicateFound(
                                    DictionaryEntityMapper.toModel(existing)
                            ));
                            return;
                        }
                        // UPDATE_EXISTING: chỉ cập nhật metadata Note, bảo toàn nguyên vẹn toàn bộ Card & tiến độ SRS
                        long now = nowMillisProvider.getAsLong();
                        existing.setWord(cleanWord);
                        existing.setNormalizedWord(normalizedWord);
                        existing.setMeaning(cleanMeaning);
                        if (input.getPhonetic() != null) {
                            existing.setPhonetic(trimToNull(input.getPhonetic()));
                        }
                        if (input.getPartOfSpeech() != null) {
                            existing.setPartOfSpeech(trimToNull(input.getPartOfSpeech()));
                        }
                        if (input.getExampleSentence() != null) {
                            existing.setExampleSentence(trimToNull(input.getExampleSentence()));
                        }
                        if (input.getExampleMeaning() != null) {
                            existing.setExampleMeaning(trimToNull(input.getExampleMeaning()));
                        }
                        if (input.getAudioUrl() != null) {
                            existing.setAudioUrl(trimToNull(input.getAudioUrl()));
                        }
                        if (input.getImageUrl() != null) {
                            existing.setImageUrl(trimToNull(input.getImageUrl()));
                        }
                        existing.setUpdatedAt(now);
                        existing.setSyncStatus(SyncStatus.PENDING_UPSERT);

                        transactionRunner.runInTransaction(() -> noteDao.upsert(existing));

                        Note updatedNote = DictionaryEntityMapper.toModel(existing);
                        remoteSyncGateway.pushUpdateNoteMetadata(
                                updatedNote,
                                markNoteSyncedCallback(existing.getId())
                        );
                        deliverSuccess(callback, SaveNoteOutcome.updated(updatedNote));
                        return;
                    }
                }

                long now = nowMillisProvider.getAsLong();
                String noteId = generateId();
                String finalDeckId = targetDeckId;

                NoteEntity noteEntity = new NoteEntity(
                        noteId,
                        finalDeckId,
                        cleanWord,
                        normalizedWord,
                        trimToNull(input.getPhonetic()),
                        trimToNull(input.getPartOfSpeech()),
                        cleanMeaning,
                        trimToNull(input.getExampleSentence()),
                        trimToNull(input.getExampleMeaning()),
                        trimToNull(input.getAudioUrl()),
                        trimToNull(input.getImageUrl()),
                        now,
                        now,
                        SyncStatus.PENDING_UPSERT
                );

                Set<CardType> cardTypes = input.getCardTypes();
                List<CardEntity> cardEntities = new ArrayList<>(cardTypes.size());
                List<String> createdCardIds = new ArrayList<>(cardTypes.size());
                String initialFlagId = trimToNull(input.getFlagId());
                for (CardType cardType : cardTypes) {
                    String cardId = generateId();
                    createdCardIds.add(cardId);
                    cardEntities.add(createNewCardEntity(cardId, noteId, finalDeckId, initialFlagId, cardType, now));
                }

                transactionRunner.runInTransaction(() -> {
                    noteDao.upsert(noteEntity);
                    cardDao.upsertAll(cardEntities);
                });

                Note createdNote = DictionaryEntityMapper.toModel(noteEntity);
                List<Card> createdCards = DictionaryEntityMapper.toCardModels(cardEntities);
                remoteSyncGateway.pushCreateNoteWithCards(
                        createdNote,
                        createdCards,
                        markNoteAndCardsSyncedCallback(noteId, createdCardIds)
                );
                deliverSuccess(callback, SaveNoteOutcome.saved(createdNote, createdCards));
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void addNoteWithCards(@NonNull NoteCreateInput input, @NonNull ResultCallback<Note> callback) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(callback, "callback must not be null");
        saveNoteWithPolicy(input, VocabSaveContract.DuplicatePolicy.ALLOW_DUPLICATE, new ResultCallback<SaveNoteOutcome>() {
            @Override
            public void onSuccess(@Nullable SaveNoteOutcome data) {
                callback.onSuccess(data != null ? data.getNote() : null);
            }

            @Override
            public void onError(@NonNull Exception e) {
                callback.onError(e);
            }
        });
    }

    public void updateNote(@NonNull NoteUpdateInput input, @NonNull ResultCallback<Note> callback) {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(callback, "callback must not be null");

        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(input.getNoteId());
                if (cleanNoteId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId must not be blank"));
                    return;
                }
                String cleanWord = trimToNull(input.getWord());
                String normalizedWord = WordTokenizer.normalizeWord(cleanWord);
                if (cleanWord == null || normalizedWord.isEmpty()) {
                    deliverError(callback, new IllegalArgumentException("Word must not be blank"));
                    return;
                }
                String cleanMeaning = trimToNull(input.getMeaning());
                if (cleanMeaning == null) {
                    deliverError(callback, new IllegalArgumentException("Meaning must not be blank"));
                    return;
                }

                NoteEntity existing = noteDao.getByIdSync(cleanNoteId);
                if (existing == null || existing.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Note not found: " + cleanNoteId));
                    return;
                }

                long now = nowMillisProvider.getAsLong();
                existing.setWord(cleanWord);
                existing.setNormalizedWord(normalizedWord);
                existing.setPhonetic(trimToNull(input.getPhonetic()));
                existing.setPartOfSpeech(trimToNull(input.getPartOfSpeech()));
                existing.setMeaning(cleanMeaning);
                existing.setExampleSentence(trimToNull(input.getExampleSentence()));
                existing.setExampleMeaning(trimToNull(input.getExampleMeaning()));
                existing.setAudioUrl(trimToNull(input.getAudioUrl()));
                existing.setImageUrl(trimToNull(input.getImageUrl()));
                existing.setUpdatedAt(now);
                existing.setSyncStatus(SyncStatus.PENDING_UPSERT);

                transactionRunner.runInTransaction(() -> noteDao.upsert(existing));

                Note updatedNote = DictionaryEntityMapper.toModel(existing);
                remoteSyncGateway.pushUpdateNoteMetadata(updatedNote, markNoteSyncedCallback(cleanNoteId));
                deliverSuccess(callback, updatedNote);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void moveNoteToDeck(@NonNull String noteId,
                               @NonNull String targetDeckId,
                               @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(noteId);
                String cleanTargetDeckId = trimToNull(targetDeckId);
                if (cleanNoteId == null || cleanTargetDeckId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId and targetDeckId must not be blank"));
                    return;
                }
                DeckEntity targetDeck = deckDao.getByIdSync(cleanTargetDeckId);
                if (targetDeck == null || targetDeck.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Target deck not found: " + cleanTargetDeckId));
                    return;
                }
                NoteEntity existingNote = noteDao.getByIdSync(cleanNoteId);
                if (existingNote == null || existingNote.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Note not found: " + cleanNoteId));
                    return;
                }

                long now = nowMillisProvider.getAsLong();
                List<CardEntity> cards = cardDao.getCardsByNoteIdSync(cleanNoteId);
                List<String> cardIds = extractCardIds(cards);

                transactionRunner.runInTransaction(() -> {
                    noteDao.updateDeckForNote(cleanNoteId, cleanTargetDeckId, now, SyncStatus.PENDING_UPSERT);
                    cardDao.updateDeckIdByNoteId(cleanNoteId, cleanTargetDeckId, SyncStatus.PENDING_UPSERT);
                });

                remoteSyncGateway.pushMoveNoteToDeck(
                        cleanNoteId,
                        cleanTargetDeckId,
                        cardIds,
                        now,
                        markNoteAndCardsSyncedCallback(cleanNoteId, cardIds)
                );
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void moveNotesToDeck(@NonNull List<String> noteIds,
                                @NonNull String targetDeckId,
                                @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String cleanTargetDeckId = trimToNull(targetDeckId);
                if (cleanTargetDeckId == null) {
                    deliverError(callback, new IllegalArgumentException("targetDeckId must not be blank"));
                    return;
                }
                List<String> cleanNoteIds = sanitizeUniqueIds(noteIds);
                if (cleanNoteIds.isEmpty()) {
                    deliverSuccess(callback, null);
                    return;
                }
                DeckEntity targetDeck = deckDao.getByIdSync(cleanTargetDeckId);
                if (targetDeck == null || targetDeck.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Target deck not found: " + cleanTargetDeckId));
                    return;
                }

                List<NoteEntity> existingNotes = noteDao.getByIdsSync(cleanNoteIds);
                List<String> activeNoteIds = new ArrayList<>(existingNotes.size());
                for (NoteEntity note : existingNotes) {
                    if (note != null && note.getSyncStatus() != SyncStatus.PENDING_DELETE) {
                        activeNoteIds.add(note.getId());
                    }
                }
                if (activeNoteIds.isEmpty()) {
                    deliverSuccess(callback, null);
                    return;
                }

                long now = nowMillisProvider.getAsLong();
                List<CardEntity> cards = cardDao.getCardsByNoteIdsSync(activeNoteIds);
                List<String> cardIds = extractCardIds(cards);

                transactionRunner.runInTransaction(() -> {
                    noteDao.updateDeckForNotes(activeNoteIds, cleanTargetDeckId, now, SyncStatus.PENDING_UPSERT);
                    cardDao.updateDeckIdByNoteIds(activeNoteIds, cleanTargetDeckId, SyncStatus.PENDING_UPSERT);
                });

                remoteSyncGateway.pushMoveNotesBatchToDeck(
                        activeNoteIds,
                        cleanTargetDeckId,
                        cardIds,
                        now,
                        markNotesAndCardsSyncedCallback(activeNoteIds, cardIds)
                );
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void deleteNoteCascade(@NonNull String noteId, @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(noteId);
                if (cleanNoteId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId must not be blank"));
                    return;
                }

                long now = nowMillisProvider.getAsLong();
                transactionRunner.runInTransaction(() -> {
                    cardDao.markPendingDeleteByNoteId(cleanNoteId);
                    noteDao.markPendingDelete(cleanNoteId, now);
                });

                remoteSyncGateway.pushDeleteNoteCascade(cleanNoteId, new RemoteSyncGateway.SyncCallback() {
                    @Override
                    public void onSuccess() {
                        executors.diskIO().execute(() -> transactionRunner.runInTransaction(() -> {
                            cardDao.deleteByNoteId(cleanNoteId);
                            noteDao.deleteHardById(cleanNoteId);
                        }));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        // Giữ PENDING_DELETE cục bộ để flushPendingSync tự thử lại khi có mạng
                    }
                });
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void deleteNotesCascade(@NonNull List<String> noteIds, @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                List<String> cleanNoteIds = sanitizeUniqueIds(noteIds);
                if (cleanNoteIds.isEmpty()) {
                    deliverSuccess(callback, null);
                    return;
                }

                long now = nowMillisProvider.getAsLong();
                transactionRunner.runInTransaction(() -> {
                    cardDao.markPendingDeleteByNoteIds(cleanNoteIds);
                    noteDao.markPendingDeleteBatch(cleanNoteIds, now);
                });

                remoteSyncGateway.pushDeleteNotesCascade(cleanNoteIds, new RemoteSyncGateway.SyncCallback() {
                    @Override
                    public void onSuccess() {
                        executors.diskIO().execute(() -> transactionRunner.runInTransaction(() -> {
                            for (String id : cleanNoteIds) {
                                cardDao.deleteByNoteId(id);
                            }
                            noteDao.deleteHardByIds(cleanNoteIds);
                        }));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        // Giữ PENDING_DELETE cục bộ để flushPendingSync tự thử lại khi có mạng
                    }
                });
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    // ==================== Anki-Faithful Card Type / Flag / Suspend Operations ====================

    public void addCardTypeToNote(@NonNull String noteId,
                                  @NonNull CardType cardType,
                                  @NonNull ResultCallback<Card> callback) {
        Objects.requireNonNull(cardType, "cardType must not be null");
        Objects.requireNonNull(callback, "callback must not be null");

        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(noteId);
                if (cleanNoteId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId must not be blank"));
                    return;
                }
                NoteEntity note = noteDao.getByIdSync(cleanNoteId);
                if (note == null || note.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Note not found: " + cleanNoteId));
                    return;
                }
                CardEntity duplicate = cardDao.findByNoteIdAndCardTypeSync(cleanNoteId, cardType.name());
                if (duplicate != null) {
                    deliverError(callback, new IllegalStateException(
                            "CardType " + cardType.name() + " already exists for note: " + cleanNoteId
                    ));
                    return;
                }

                long now = nowMillisProvider.getAsLong();
                String cardId = generateId();
                CardEntity cardEntity = createNewCardEntity(
                        cardId,
                        note.getId(),
                        note.getDeckId(),
                        null,
                        cardType,
                        now
                );
                cardDao.upsert(cardEntity);

                Card cardModel = DictionaryEntityMapper.toModel(cardEntity);
                remoteSyncGateway.pushCreateCard(cardModel, markCardSyncedCallback(cardId));
                deliverSuccess(callback, cardModel);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void removeCardTypeFromNote(@NonNull String noteId,
                                       @NonNull CardType cardType,
                                       @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(cardType, "cardType must not be null");
        Objects.requireNonNull(callback, "callback must not be null");

        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(noteId);
                if (cleanNoteId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId must not be blank"));
                    return;
                }
                List<CardEntity> activeCards = cardDao.getCardsByNoteIdSync(cleanNoteId);
                CardEntity targetCard = null;
                for (CardEntity card : activeCards) {
                    if (card != null && cardType.name().equals(card.getCardType())) {
                        targetCard = card;
                        break;
                    }
                }
                if (targetCard == null) {
                    deliverError(callback, new IllegalArgumentException(
                            "CardType " + cardType.name() + " not found for note: " + cleanNoteId
                    ));
                    return;
                }
                if (activeCards.size() <= 1) {
                    deliverError(callback, new IllegalStateException(
                            "Cannot remove the last remaining card of a note; delete the note instead."
                    ));
                    return;
                }

                String cardId = targetCard.getId();
                cardDao.markPendingDeleteById(cardId);
                remoteSyncGateway.pushDeleteCard(cardId, new RemoteSyncGateway.SyncCallback() {
                    @Override
                    public void onSuccess() {
                        executors.diskIO().execute(() -> cardDao.deleteById(cardId));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        // Giữ PENDING_DELETE cục bộ để flushPendingSync xóa sau khi có mạng
                    }
                });
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void updateNoteCardsFlag(@NonNull String noteId,
                                    @Nullable String flagId,
                                    @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(noteId);
                if (cleanNoteId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId must not be blank"));
                    return;
                }
                NoteEntity existingNote = noteDao.getByIdSync(cleanNoteId);
                if (existingNote == null || existingNote.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Note not found: " + cleanNoteId));
                    return;
                }

                String cleanFlagId = trimToNull(flagId);
                List<CardEntity> cards = cardDao.getCardsByNoteIdSync(cleanNoteId);
                List<String> cardIds = extractCardIds(cards);

                cardDao.updateFlagByNoteId(cleanNoteId, cleanFlagId, SyncStatus.PENDING_UPSERT);
                if (!cardIds.isEmpty()) {
                    remoteSyncGateway.pushUpdateCardsFlag(
                            cardIds,
                            cleanFlagId,
                            markCardsSyncedCallback(cardIds)
                    );
                }
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    public void setNoteCardsSuspended(@NonNull String noteId,
                                      boolean suspended,
                                      @NonNull ResultCallback<Void> callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        executors.diskIO().execute(() -> {
            try {
                String cleanNoteId = trimToNull(noteId);
                if (cleanNoteId == null) {
                    deliverError(callback, new IllegalArgumentException("noteId must not be blank"));
                    return;
                }
                NoteEntity existingNote = noteDao.getByIdSync(cleanNoteId);
                if (existingNote == null || existingNote.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                    deliverError(callback, new IllegalArgumentException("Note not found: " + cleanNoteId));
                    return;
                }

                List<CardEntity> cards = cardDao.getCardsByNoteIdSync(cleanNoteId);
                List<String> cardIds = extractCardIds(cards);

                cardDao.updateSuspendedByNoteId(cleanNoteId, suspended, SyncStatus.PENDING_UPSERT);
                if (!cardIds.isEmpty()) {
                    remoteSyncGateway.pushUpdateCardsSuspended(
                            cardIds,
                            suspended,
                            markCardsSyncedCallback(cardIds)
                    );
                }
                deliverSuccess(callback, null);
            } catch (Exception e) {
                deliverError(callback, e);
            }
        });
    }

    // ==================== Sync Lifecycle APIs ====================

    public void syncNow(@Nullable RemoteSyncGateway.SyncCallback callback) {
        remoteSyncGateway.syncUserData(userSessionProvider.getCurrentUserId(), wrapSyncCallbackOnMain(callback));
    }

    public void flushPendingSync(@Nullable RemoteSyncGateway.SyncCallback callback) {
        remoteSyncGateway.flushPendingOperations(userSessionProvider.getCurrentUserId(), wrapSyncCallbackOnMain(callback));
    }

    public void startRealtimeSync() {
        remoteSyncGateway.startRealtimeSync(userSessionProvider.getCurrentUserId());
    }

    public void stopRealtimeSync() {
        remoteSyncGateway.stopRealtimeSync();
    }

    // ==================== Internal Helpers ====================

    /**
     * Escape các ký tự đặc biệt của SQLite {@code LIKE ... ESCAPE '\'} ({@code \}, {@code %}, {@code _}).
     */
    @NonNull
    public static String escapeLikePattern(@NonNull String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '\\' || ch == '%' || ch == '_') {
                sb.append('\\');
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    @NonNull
    private static CardEntity createNewCardEntity(@NonNull String cardId,
                                                  @NonNull String noteId,
                                                  @NonNull String deckId,
                                                  @Nullable String flagId,
                                                  @NonNull CardType cardType,
                                                  long nowMillis) {
        return new CardEntity(
                cardId,
                noteId,
                deckId,
                flagId,
                cardType.name(),
                CardStatus.NEW.name(),
                null,
                false,
                0,
                null,
                nowMillis,
                SyncStatus.PENDING_UPSERT
        );
    }

    @NonNull
    private RemoteSyncGateway.SyncCallback markDeckSyncedCallback(@NonNull String deckId) {
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                executors.diskIO().execute(() -> deckDao.markSynced(deckId));
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ PENDING_UPSERT để flushPendingSync đồng bộ lại sau
            }
        };
    }

    @NonNull
    private RemoteSyncGateway.SyncCallback markNoteSyncedCallback(@NonNull String noteId) {
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                executors.diskIO().execute(() -> noteDao.markSynced(noteId));
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ PENDING_UPSERT để flushPendingSync đồng bộ lại sau
            }
        };
    }

    @NonNull
    private RemoteSyncGateway.SyncCallback markCardSyncedCallback(@NonNull String cardId) {
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                executors.diskIO().execute(() -> cardDao.markSynced(cardId));
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ PENDING_UPSERT để flushPendingSync đồng bộ lại sau
            }
        };
    }

    @NonNull
    private RemoteSyncGateway.SyncCallback markCardsSyncedCallback(@NonNull List<String> cardIds) {
        List<String> idsCopy = new ArrayList<>(cardIds);
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                if (!idsCopy.isEmpty()) {
                    executors.diskIO().execute(() -> cardDao.markSyncedBatch(idsCopy));
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ PENDING_UPSERT để flushPendingSync đồng bộ lại sau
            }
        };
    }

    @NonNull
    private RemoteSyncGateway.SyncCallback markNoteAndCardsSyncedCallback(@NonNull String noteId,
                                                                          @NonNull List<String> cardIds) {
        List<String> cardIdsCopy = new ArrayList<>(cardIds);
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                executors.diskIO().execute(() -> transactionRunner.runInTransaction(() -> {
                    noteDao.markSynced(noteId);
                    if (!cardIdsCopy.isEmpty()) {
                        cardDao.markSyncedBatch(cardIdsCopy);
                    }
                }));
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ PENDING_UPSERT để flushPendingSync đồng bộ lại sau
            }
        };
    }

    @NonNull
    private RemoteSyncGateway.SyncCallback markNotesAndCardsSyncedCallback(@NonNull List<String> noteIds,
                                                                           @NonNull List<String> cardIds) {
        List<String> noteIdsCopy = new ArrayList<>(noteIds);
        List<String> cardIdsCopy = new ArrayList<>(cardIds);
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                executors.diskIO().execute(() -> transactionRunner.runInTransaction(() -> {
                    if (!noteIdsCopy.isEmpty()) {
                        noteDao.markSyncedBatch(noteIdsCopy);
                    }
                    if (!cardIdsCopy.isEmpty()) {
                        cardDao.markSyncedBatch(cardIdsCopy);
                    }
                }));
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ PENDING_UPSERT để flushPendingSync đồng bộ lại sau
            }
        };
    }

    @Nullable
    private RemoteSyncGateway.SyncCallback wrapSyncCallbackOnMain(@Nullable RemoteSyncGateway.SyncCallback callback) {
        if (callback == null) {
            return null;
        }
        return new RemoteSyncGateway.SyncCallback() {
            @Override
            public void onSuccess() {
                executors.mainThread().execute(callback::onSuccess);
            }

            @Override
            public void onError(@NonNull Exception e) {
                executors.mainThread().execute(() -> callback.onError(e));
            }
        };
    }

    private <T> void deliverSuccess(@NonNull ResultCallback<T> callback, @Nullable T data) {
        executors.mainThread().execute(() -> callback.onSuccess(data));
    }

    private <T> void deliverError(@NonNull ResultCallback<T> callback, @NonNull Exception e) {
        executors.mainThread().execute(() -> callback.onError(e));
    }

    @NonNull
    private static List<String> extractCardIds(@Nullable List<CardEntity> cards) {
        if (cards == null || cards.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>(cards.size());
        for (CardEntity card : cards) {
            if (card != null && !card.getId().isEmpty()) {
                ids.add(card.getId());
            }
        }
        return ids;
    }

    @NonNull
    private static List<String> sanitizeUniqueIds(@Nullable List<String> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String id : rawIds) {
            String trimmed = trimToNull(id);
            if (trimmed != null) {
                unique.add(trimmed);
            }
        }
        return new ArrayList<>(unique);
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @NonNull
    private static String generateId() {
        return UUID.randomUUID().toString();
    }

    // ==================== Nested Input / Outcome DTOs ====================

    /**
     * Dữ liệu đầu vào bất biến để tạo mới (hoặc cập nhật theo chính sách trùng lặp) một {@link Note} cùng các {@link Card}.
     */
    public static final class NoteCreateInput {

        @Nullable
        private final String deckId;

        @NonNull
        private final String word;

        @NonNull
        private final String meaning;

        @Nullable
        private final String phonetic;

        @Nullable
        private final String partOfSpeech;

        @Nullable
        private final String exampleSentence;

        @Nullable
        private final String exampleMeaning;

        @Nullable
        private final String audioUrl;

        @Nullable
        private final String imageUrl;

        @Nullable
        private final String flagId;

        @NonNull
        private final Set<CardType> cardTypes;

        private NoteCreateInput(@NonNull Builder builder) {
            this.deckId = builder.deckId;
            this.word = Objects.requireNonNull(builder.word, "word must not be null");
            this.meaning = Objects.requireNonNull(builder.meaning, "meaning must not be null");
            this.phonetic = builder.phonetic;
            this.partOfSpeech = builder.partOfSpeech;
            this.exampleSentence = builder.exampleSentence;
            this.exampleMeaning = builder.exampleMeaning;
            this.audioUrl = builder.audioUrl;
            this.imageUrl = builder.imageUrl;
            this.flagId = builder.flagId;

            EnumSet<CardType> copy = EnumSet.noneOf(CardType.class);
            for (CardType type : builder.cardTypes) {
                if (type != null) {
                    copy.add(type);
                }
            }
            if (copy.isEmpty()) {
                copy.add(CardType.FRONT_TO_BACK);
            }
            this.cardTypes = Collections.unmodifiableSet(copy);
        }

        @Nullable
        public String getDeckId() {
            return deckId;
        }

        @NonNull
        public String getWord() {
            return word;
        }

        @NonNull
        public String getMeaning() {
            return meaning;
        }

        @Nullable
        public String getPhonetic() {
            return phonetic;
        }

        @Nullable
        public String getPartOfSpeech() {
            return partOfSpeech;
        }

        @Nullable
        public String getExampleSentence() {
            return exampleSentence;
        }

        @Nullable
        public String getExampleMeaning() {
            return exampleMeaning;
        }

        @Nullable
        public String getAudioUrl() {
            return audioUrl;
        }

        @Nullable
        public String getImageUrl() {
            return imageUrl;
        }

        @Nullable
        public String getFlagId() {
            return flagId;
        }

        @NonNull
        public Set<CardType> getCardTypes() {
            return cardTypes;
        }

        public static final class Builder {
            @Nullable
            private String deckId;

            private String word;
            private String meaning;

            @Nullable
            private String phonetic;

            @Nullable
            private String partOfSpeech;

            @Nullable
            private String exampleSentence;

            @Nullable
            private String exampleMeaning;

            @Nullable
            private String audioUrl;

            @Nullable
            private String imageUrl;

            @Nullable
            private String flagId;

            @NonNull
            private Set<CardType> cardTypes = EnumSet.of(CardType.FRONT_TO_BACK);

            public Builder() {
            }

            public Builder(@NonNull String word, @NonNull String meaning) {
                this.word = Objects.requireNonNull(word, "word must not be null");
                this.meaning = Objects.requireNonNull(meaning, "meaning must not be null");
            }

            @NonNull
            public Builder deckId(@Nullable String deckId) {
                this.deckId = deckId;
                return this;
            }

            @NonNull
            public Builder word(@NonNull String word) {
                this.word = Objects.requireNonNull(word, "word must not be null");
                return this;
            }

            @NonNull
            public Builder meaning(@NonNull String meaning) {
                this.meaning = Objects.requireNonNull(meaning, "meaning must not be null");
                return this;
            }

            @NonNull
            public Builder phonetic(@Nullable String phonetic) {
                this.phonetic = phonetic;
                return this;
            }

            @NonNull
            public Builder partOfSpeech(@Nullable String partOfSpeech) {
                this.partOfSpeech = partOfSpeech;
                return this;
            }

            @NonNull
            public Builder exampleSentence(@Nullable String exampleSentence) {
                this.exampleSentence = exampleSentence;
                return this;
            }

            @NonNull
            public Builder exampleMeaning(@Nullable String exampleMeaning) {
                this.exampleMeaning = exampleMeaning;
                return this;
            }

            @NonNull
            public Builder audioUrl(@Nullable String audioUrl) {
                this.audioUrl = audioUrl;
                return this;
            }

            @NonNull
            public Builder imageUrl(@Nullable String imageUrl) {
                this.imageUrl = imageUrl;
                return this;
            }

            @NonNull
            public Builder flagId(@Nullable String flagId) {
                this.flagId = flagId;
                return this;
            }

            @NonNull
            public Builder cardTypes(@Nullable Set<CardType> cardTypes) {
                EnumSet<CardType> copy = EnumSet.noneOf(CardType.class);
                if (cardTypes != null) {
                    for (CardType type : cardTypes) {
                        if (type != null) {
                            copy.add(type);
                        }
                    }
                }
                if (copy.isEmpty()) {
                    copy.add(CardType.FRONT_TO_BACK);
                }
                this.cardTypes = copy;
                return this;
            }

            @NonNull
            public Builder addCardType(@NonNull CardType cardType) {
                Objects.requireNonNull(cardType, "cardType must not be null");
                this.cardTypes.add(cardType);
                return this;
            }

            @NonNull
            public NoteCreateInput build() {
                return new NoteCreateInput(this);
            }
        }
    }

    /**
     * Dữ liệu đầu vào bất biến để chỉnh sửa metadata của một {@link Note} hiện có.
     */
    public static final class NoteUpdateInput {

        @NonNull
        private final String noteId;

        @NonNull
        private final String word;

        @NonNull
        private final String meaning;

        @Nullable
        private final String phonetic;

        @Nullable
        private final String partOfSpeech;

        @Nullable
        private final String exampleSentence;

        @Nullable
        private final String exampleMeaning;

        @Nullable
        private final String audioUrl;

        @Nullable
        private final String imageUrl;

        private NoteUpdateInput(@NonNull Builder builder) {
            this.noteId = Objects.requireNonNull(builder.noteId, "noteId must not be null");
            this.word = Objects.requireNonNull(builder.word, "word must not be null");
            this.meaning = Objects.requireNonNull(builder.meaning, "meaning must not be null");
            this.phonetic = builder.phonetic;
            this.partOfSpeech = builder.partOfSpeech;
            this.exampleSentence = builder.exampleSentence;
            this.exampleMeaning = builder.exampleMeaning;
            this.audioUrl = builder.audioUrl;
            this.imageUrl = builder.imageUrl;
        }

        @NonNull
        public String getNoteId() {
            return noteId;
        }

        @NonNull
        public String getWord() {
            return word;
        }

        @NonNull
        public String getMeaning() {
            return meaning;
        }

        @Nullable
        public String getPhonetic() {
            return phonetic;
        }

        @Nullable
        public String getPartOfSpeech() {
            return partOfSpeech;
        }

        @Nullable
        public String getExampleSentence() {
            return exampleSentence;
        }

        @Nullable
        public String getExampleMeaning() {
            return exampleMeaning;
        }

        @Nullable
        public String getAudioUrl() {
            return audioUrl;
        }

        @Nullable
        public String getImageUrl() {
            return imageUrl;
        }

        public static final class Builder {
            private String noteId;
            private String word;
            private String meaning;

            @Nullable
            private String phonetic;

            @Nullable
            private String partOfSpeech;

            @Nullable
            private String exampleSentence;

            @Nullable
            private String exampleMeaning;

            @Nullable
            private String audioUrl;

            @Nullable
            private String imageUrl;

            public Builder() {
            }

            public Builder(@NonNull String noteId, @NonNull String word, @NonNull String meaning) {
                this.noteId = Objects.requireNonNull(noteId, "noteId must not be null");
                this.word = Objects.requireNonNull(word, "word must not be null");
                this.meaning = Objects.requireNonNull(meaning, "meaning must not be null");
            }

            @NonNull
            public Builder noteId(@NonNull String noteId) {
                this.noteId = Objects.requireNonNull(noteId, "noteId must not be null");
                return this;
            }

            @NonNull
            public Builder word(@NonNull String word) {
                this.word = Objects.requireNonNull(word, "word must not be null");
                return this;
            }

            @NonNull
            public Builder meaning(@NonNull String meaning) {
                this.meaning = Objects.requireNonNull(meaning, "meaning must not be null");
                return this;
            }

            @NonNull
            public Builder phonetic(@Nullable String phonetic) {
                this.phonetic = phonetic;
                return this;
            }

            @NonNull
            public Builder partOfSpeech(@Nullable String partOfSpeech) {
                this.partOfSpeech = partOfSpeech;
                return this;
            }

            @NonNull
            public Builder exampleSentence(@Nullable String exampleSentence) {
                this.exampleSentence = exampleSentence;
                return this;
            }

            @NonNull
            public Builder exampleMeaning(@Nullable String exampleMeaning) {
                this.exampleMeaning = exampleMeaning;
                return this;
            }

            @NonNull
            public Builder audioUrl(@Nullable String audioUrl) {
                this.audioUrl = audioUrl;
                return this;
            }

            @NonNull
            public Builder imageUrl(@Nullable String imageUrl) {
                this.imageUrl = imageUrl;
                return this;
            }

            @NonNull
            public NoteUpdateInput build() {
                return new NoteUpdateInput(this);
            }
        }
    }

    /**
     * Kết quả trả về của {@link #saveNoteWithPolicy(NoteCreateInput, VocabSaveContract.DuplicatePolicy, ResultCallback)}.
     */
    public static final class SaveNoteOutcome {

        public enum Status {
            SAVED,
            UPDATED,
            DUPLICATE_FOUND
        }

        @NonNull
        private final Status status;

        @NonNull
        private final Note note;

        @NonNull
        private final List<Card> createdCards;

        public SaveNoteOutcome(@NonNull Status status,
                               @NonNull Note note,
                               @Nullable List<Card> createdCards) {
            this.status = Objects.requireNonNull(status, "status must not be null");
            this.note = Objects.requireNonNull(note, "note must not be null");
            if (createdCards == null || createdCards.isEmpty()) {
                this.createdCards = Collections.emptyList();
            } else {
                this.createdCards = Collections.unmodifiableList(new ArrayList<>(createdCards));
            }
        }

        @NonNull
        public static SaveNoteOutcome saved(@NonNull Note note, @NonNull List<Card> createdCards) {
            return new SaveNoteOutcome(Status.SAVED, note, createdCards);
        }

        @NonNull
        public static SaveNoteOutcome updated(@NonNull Note note) {
            return new SaveNoteOutcome(Status.UPDATED, note, Collections.emptyList());
        }

        @NonNull
        public static SaveNoteOutcome duplicateFound(@NonNull Note existingNote) {
            return new SaveNoteOutcome(Status.DUPLICATE_FOUND, existingNote, Collections.emptyList());
        }

        @NonNull
        public Status getStatus() {
            return status;
        }

        @NonNull
        public Note getNote() {
            return note;
        }

        @NonNull
        public List<Card> getCreatedCards() {
            return createdCards;
        }
    }
}
