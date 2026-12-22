package com.dack.screentranslate.feature_dictionary.data.remote;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.AppExecutors;
import com.dack.screentranslate.feature_dictionary.data.local.dao.AppDatabase;
import com.dack.screentranslate.feature_dictionary.data.local.dao.CardDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.DeckDao;
import com.dack.screentranslate.feature_dictionary.data.local.dao.NoteDao;
import com.dack.screentranslate.feature_dictionary.data.local.entity.CardEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.DeckEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.NoteEntity;
import com.dack.screentranslate.feature_dictionary.data.local.entity.SyncStatus;
import com.dack.screentranslate.feature_dictionary.data.mapper.DictionaryEntityMapper;
import com.dack.screentranslate.feature_dictionary.data.repository.VocabRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Triển khai {@link RemoteSyncGateway} đồng bộ 2 chiều giữa Room DB cục bộ và Cloud Firestore
 * cho 3 collection: {@code decks}, {@code notes}, {@code cards}.
 * <p>
 * Đảm bảo các quy tắc an toàn bắt buộc:
 * <ul>
 *     <li>Chia nhỏ truy vấn {@code whereIn} tối đa {@value #FIRESTORE_WHERE_IN_LIMIT} phần tử (tránh giới hạn 30 của Firestore)
 *         và không bao giờ gọi {@code whereIn} với danh sách rỗng.</li>
 *     <li>Chia nhỏ {@link WriteBatch} tối đa {@value #FIRESTORE_WRITE_BATCH_LIMIT} thao tác/batch (dưới ngưỡng cứng 500).</li>
 *     <li>Bảo vệ tiến độ SRS của TV4 ({@code feature_anki}): mọi cập nhật trên {@code cards} hiện có chỉ dùng
 *         partial {@code update(field, value)}, tuyệt đối không dùng {@code .set(card.toMap())} đè lên
 *         {@code status}, {@code difficulty}, {@code interval}, {@code last_reviewed_at}, {@code due_date}.</li>
 *     <li>Đối soát (reconcile) trong 1 Room transaction duy nhất, bảo toàn các bản ghi {@code PENDING_UPSERT}/{@code PENDING_DELETE}.</li>
 * </ul>
 */
public class FirestoreSyncManager implements RemoteSyncGateway {

    private static final String TAG = "FirestoreSyncManager";

    /** Giới hạn tối đa phần tử cho toán tử {@code whereIn} của Cloud Firestore. */
    public static final int FIRESTORE_WHERE_IN_LIMIT = 30;

    /** Số thao tác tối đa mỗi {@link WriteBatch} (giữ khoảng an toàn dưới giới hạn cứng 500 của Firestore). */
    public static final int FIRESTORE_WRITE_BATCH_LIMIT = 450;

    @NonNull
    private final FirebaseFirestore firestore;

    @NonNull
    private final DeckDao deckDao;

    @NonNull
    private final NoteDao noteDao;

    @NonNull
    private final CardDao cardDao;

    @NonNull
    private final VocabRepository.TransactionRunner transactionRunner;

    @NonNull
    private final AppExecutors executors;

    private final Object listenerLock = new Object();
    private final Object deferredCardsLock = new Object();

    private long realtimeGeneration = 0L;

    @Nullable
    private String activeRealtimeUserId;

    @Nullable
    private ListenerRegistration decksListenerRegistration;

    private final List<ListenerRegistration> childListenerRegistrations = new ArrayList<>();

    @NonNull
    private List<String> subscribedSortedDeckIds = Collections.emptyList();

    /**
     * Bộ đệm tạm giữ các Card realtime đến trước Note cha trong Room (tránh lỗi FK và tránh mất Card).
     * Key ngoài: {@code noteId}, Key trong: {@code cardId -> Card}.
     */
    private final Map<String, Map<String, Card>> deferredRealtimeCardsByNoteId = new HashMap<>();

    private interface BatchOp {
        void apply(@NonNull WriteBatch batch);
    }

    public FirestoreSyncManager(@NonNull AppDatabase appDatabase, @NonNull AppExecutors executors) {
        this(
                FirebaseConfig.getInstance().getFirestore(),
                Objects.requireNonNull(appDatabase, "appDatabase must not be null"),
                executors
        );
    }

    public FirestoreSyncManager(@NonNull FirebaseFirestore firestore,
                                @NonNull AppDatabase appDatabase,
                                @NonNull AppExecutors executors) {
        this(
                firestore,
                Objects.requireNonNull(appDatabase, "appDatabase must not be null").deckDao(),
                appDatabase.noteDao(),
                appDatabase.cardDao(),
                appDatabase::runInTransaction,
                executors
        );
    }

    public FirestoreSyncManager(@NonNull FirebaseFirestore firestore,
                                @NonNull DeckDao deckDao,
                                @NonNull NoteDao noteDao,
                                @NonNull CardDao cardDao,
                                @NonNull VocabRepository.TransactionRunner transactionRunner,
                                @NonNull AppExecutors executors) {
        this.firestore = Objects.requireNonNull(firestore, "firestore must not be null");
        this.deckDao = Objects.requireNonNull(deckDao, "deckDao must not be null");
        this.noteDao = Objects.requireNonNull(noteDao, "noteDao must not be null");
        this.cardDao = Objects.requireNonNull(cardDao, "cardDao must not be null");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner must not be null");
        this.executors = Objects.requireNonNull(executors, "executors must not be null");
    }

    // ==================== Full Pull Sync & Reconcile ====================

    @Override
    public void syncUserData(@NonNull String userId, @Nullable SyncCallback callback) {
        String cleanUserId = trimToNull(userId);
        if (cleanUserId == null) {
            notifyError(callback, new IllegalArgumentException("userId must not be blank"));
            return;
        }

        flushPendingOperations(cleanUserId, new SyncCallback() {
            @Override
            public void onSuccess() {
                pullAndReconcileUserData(cleanUserId, callback);
            }

            @Override
            public void onError(@NonNull Exception e) {
                notifyError(callback, e);
            }
        });
    }

    private void pullAndReconcileUserData(@NonNull String userId, @Nullable SyncCallback callback) {
        decksCollection()
                .whereEqualTo(Deck.FIELD_USER_ID, userId)
                .get()
                .addOnSuccessListener(executors.networkIO(), deckSnapshot -> {
                    List<Deck> remoteDecks = extractDecks(deckSnapshot);
                    List<String> remoteDeckIds = extractDeckIds(remoteDecks);

                    if (remoteDeckIds.isEmpty()) {
                        reconcileFullSnapshot(
                                userId,
                                remoteDecks,
                                remoteDeckIds,
                                Collections.emptyList(),
                                Collections.emptyList(),
                                callback
                        );
                        return;
                    }

                    List<List<String>> deckChunks = chunkList(remoteDeckIds, FIRESTORE_WHERE_IN_LIMIT);
                    List<Task<QuerySnapshot>> noteTasks = new ArrayList<>(deckChunks.size());
                    List<Task<QuerySnapshot>> cardTasks = new ArrayList<>(deckChunks.size());
                    for (List<String> chunk : deckChunks) {
                        noteTasks.add(notesCollection().whereIn(Note.FIELD_DECK_ID, chunk).get());
                        cardTasks.add(cardsCollection().whereIn(Card.FIELD_DECK_ID, chunk).get());
                    }

                    Task<List<QuerySnapshot>> allNotesTask = Tasks.whenAllSuccess(noteTasks);
                    Task<List<QuerySnapshot>> allCardsTask = Tasks.whenAllSuccess(cardTasks);
                    Tasks.whenAll(allNotesTask, allCardsTask)
                            .addOnSuccessListener(executors.networkIO(), unused -> {
                                List<Note> remoteNotes = extractNotes(allNotesTask.getResult());
                                List<Card> remoteCards = extractCards(allCardsTask.getResult());
                                reconcileFullSnapshot(
                                        userId,
                                        remoteDecks,
                                        remoteDeckIds,
                                        remoteNotes,
                                        remoteCards,
                                        callback
                                );
                            })
                            .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    private void reconcileFullSnapshot(@NonNull String userId,
                                       @NonNull List<Deck> remoteDecks,
                                       @NonNull List<String> remoteDeckIds,
                                       @NonNull List<Note> remoteNotes,
                                       @NonNull List<Card> remoteCards,
                                       @Nullable SyncCallback callback) {
        executors.diskIO().execute(() -> {
            try {
                transactionRunner.runInTransaction(() -> {
                    Set<String> pendingDeckIds = new HashSet<>(deckDao.getPendingSyncDeckIds(userId));
                    Set<String> pendingNoteIds = new HashSet<>(noteDao.getPendingSyncNoteIds(userId));
                    Set<String> pendingCardIds = new HashSet<>(cardDao.getPendingSyncCardIds(userId));

                    // 1. Đối soát Decks (bảo toàn bản ghi PENDING_UPSERT/PENDING_DELETE cục bộ)
                    List<DeckEntity> decksToUpsert = new ArrayList<>();
                    for (Deck remoteDeck : remoteDecks) {
                        String id = remoteDeck.getId();
                        if (id != null && !id.isEmpty() && !pendingDeckIds.contains(id)) {
                            decksToUpsert.add(DictionaryEntityMapper.toEntity(remoteDeck, SyncStatus.SYNCED));
                        }
                    }
                    if (!decksToUpsert.isEmpty()) {
                        deckDao.upsertAll(decksToUpsert);
                    }
                    if (remoteDeckIds.isEmpty()) {
                        deckDao.deleteAllSyncedDecksForUser(userId);
                    } else {
                        deckDao.deleteSyncedDecksNotIn(userId, remoteDeckIds);
                    }

                    // Tập các deck đang hiện hữu trong Room để bảo đảm toàn vẹn khóa ngoại cho notes
                    Set<String> existingDeckIds = new HashSet<>();
                    for (DeckEntity localDeck : deckDao.getDecksByUserSync(userId)) {
                        existingDeckIds.add(localDeck.getId());
                    }

                    // 2. Đối soát Notes
                    List<NoteEntity> notesToUpsert = new ArrayList<>();
                    List<String> remoteNoteIds = new ArrayList<>(remoteNotes.size());
                    Set<String> validNoteIds = new HashSet<>(pendingNoteIds);
                    for (Note remoteNote : remoteNotes) {
                        String noteId = remoteNote.getId();
                        if (noteId == null || noteId.isEmpty()) {
                            continue;
                        }
                        remoteNoteIds.add(noteId);
                        if (!pendingNoteIds.contains(noteId) && existingDeckIds.contains(remoteNote.getDeckId())) {
                            notesToUpsert.add(DictionaryEntityMapper.toEntity(remoteNote, SyncStatus.SYNCED));
                            validNoteIds.add(noteId);
                        }
                    }
                    if (!notesToUpsert.isEmpty()) {
                        noteDao.upsertAll(notesToUpsert);
                    }
                    if (!remoteDeckIds.isEmpty()) {
                        if (remoteNoteIds.isEmpty()) {
                            noteDao.deleteAllSyncedNotesForDecks(remoteDeckIds);
                        } else {
                            noteDao.deleteSyncedNotesNotInForDecks(remoteDeckIds, remoteNoteIds);
                        }
                    }

                    // 3. Đối soát Cards (chỉ upsert card có note_id tồn tại trong Room để tránh lỗi FK)
                    List<CardEntity> cardsToUpsert = new ArrayList<>();
                    List<String> remoteCardIds = new ArrayList<>(remoteCards.size());
                    for (Card remoteCard : remoteCards) {
                        String cardId = remoteCard.getId();
                        if (cardId == null || cardId.isEmpty()) {
                            continue;
                        }
                        remoteCardIds.add(cardId);
                        if (!pendingCardIds.contains(cardId) && validNoteIds.contains(remoteCard.getNoteId())) {
                            cardsToUpsert.add(DictionaryEntityMapper.toEntity(remoteCard, SyncStatus.SYNCED));
                        }
                    }
                    if (!cardsToUpsert.isEmpty()) {
                        cardDao.upsertAll(cardsToUpsert);
                    }
                    if (!remoteDeckIds.isEmpty()) {
                        if (remoteCardIds.isEmpty()) {
                            cardDao.deleteAllSyncedCardsForDecks(remoteDeckIds);
                        } else {
                            cardDao.deleteSyncedCardsNotInForDecks(remoteDeckIds, remoteCardIds);
                        }
                    }
                    clearDeferredCards();
                });
                notifySuccess(callback);
            } catch (Exception e) {
                notifyError(callback, e);
            }
        });
    }

    // ==================== Offline Pending Queue Flush ====================

    @Override
    public void flushPendingOperations(@NonNull String userId, @Nullable SyncCallback callback) {
        String cleanUserId = trimToNull(userId);
        if (cleanUserId == null) {
            notifyError(callback, new IllegalArgumentException("userId must not be blank"));
            return;
        }

        executors.diskIO().execute(() -> {
            try {
                List<DeckEntity> pendingDecks = deckDao.getPendingSyncDecks(cleanUserId);
                List<NoteEntity> pendingNotes = noteDao.getPendingSyncNotes(cleanUserId);
                List<CardEntity> pendingCards = cardDao.getPendingSyncCards(cleanUserId);

                List<DeckEntity> decksToUpsert = new ArrayList<>();
                List<String> decksToDelete = new ArrayList<>();
                for (DeckEntity deck : pendingDecks) {
                    if (deck.getSyncStatus() == SyncStatus.PENDING_UPSERT) {
                        decksToUpsert.add(deck);
                    } else if (deck.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                        decksToDelete.add(deck.getId());
                    }
                }

                List<NoteEntity> notesToUpsert = new ArrayList<>();
                List<String> notesToDelete = new ArrayList<>();
                for (NoteEntity note : pendingNotes) {
                    if (note.getSyncStatus() == SyncStatus.PENDING_UPSERT) {
                        notesToUpsert.add(note);
                    } else if (note.getSyncStatus() == SyncStatus.PENDING_DELETE) {
                        notesToDelete.add(note.getId());
                    }
                }

                Set<String> deletingNoteSet = new HashSet<>(notesToDelete);
                List<CardEntity> cardsToUpsert = new ArrayList<>();
                List<String> standaloneCardsToDelete = new ArrayList<>();
                for (CardEntity card : pendingCards) {
                    int st = card.getSyncStatus();
                    if ((st == SyncStatus.PENDING_UPSERT || st == SyncStatus.PENDING_SRS_REVIEW)
                            && !deletingNoteSet.contains(card.getNoteId())) {
                        cardsToUpsert.add(card);
                    } else if (st == SyncStatus.PENDING_DELETE
                            && !deletingNoteSet.contains(card.getNoteId())) {
                        standaloneCardsToDelete.add(card.getId());
                    }
                }

                if (decksToUpsert.isEmpty()
                        && notesToUpsert.isEmpty()
                        && cardsToUpsert.isEmpty()
                        && notesToDelete.isEmpty()
                        && standaloneCardsToDelete.isEmpty()
                        && decksToDelete.isEmpty()) {
                    notifySuccess(callback);
                    return;
                }

                Task<Void> chain = Tasks.forResult(null);

                // Bước 1: Đẩy Decks PENDING_UPSERT
                for (DeckEntity deckEntity : decksToUpsert) {
                    Deck deckModel = DictionaryEntityMapper.toModel(deckEntity);
                    chain = chain.continueWithTask(executors.networkIO(), prev -> {
                        if (!prev.isSuccessful()) {
                            return propagateFailure(prev);
                        }
                        return decksCollection().document(deckEntity.getId()).set(deckModel.toMap())
                                .continueWithTask(executors.diskIO(), writeTask -> {
                                    if (!writeTask.isSuccessful()) {
                                        return propagateFailure(writeTask);
                                    }
                                    deckDao.markSynced(deckEntity.getId());
                                    return Tasks.forResult(null);
                                });
                    });
                }

                // Bước 2: Đẩy Notes PENDING_UPSERT (update có chọn lọc, fallback set nếu chưa tồn tại trên server)
                for (NoteEntity noteEntity : notesToUpsert) {
                    Note noteModel = DictionaryEntityMapper.toModel(noteEntity);
                    chain = chain.continueWithTask(executors.networkIO(), prev -> {
                        if (!prev.isSuccessful()) {
                            return propagateFailure(prev);
                        }
                        return pushPendingNoteUpsertTask(noteModel)
                                .continueWithTask(executors.diskIO(), writeTask -> {
                                    if (!writeTask.isSuccessful()) {
                                        return propagateFailure(writeTask);
                                    }
                                    noteDao.markSynced(noteEntity.getId());
                                    return Tasks.forResult(null);
                                });
                    });
                }

                // Bước 3: Đẩy Cards PENDING_UPSERT / PENDING_SRS_REVIEW
                for (CardEntity cardEntity : cardsToUpsert) {
                    Card cardModel = DictionaryEntityMapper.toModel(cardEntity);
                    final boolean includeSrsFields = cardEntity.getSyncStatus() == SyncStatus.PENDING_SRS_REVIEW;
                    chain = chain.continueWithTask(executors.networkIO(), prev -> {
                        if (!prev.isSuccessful()) {
                            return propagateFailure(prev);
                        }
                        return pushPendingCardUpsertSrsSafeTask(cardModel, includeSrsFields)
                                .continueWithTask(executors.diskIO(), writeTask -> {
                                    if (!writeTask.isSuccessful()) {
                                        return propagateFailure(writeTask);
                                    }
                                    cardDao.markSynced(cardEntity.getId());
                                    return Tasks.forResult(null);
                                });
                    });
                }

                // Bước 4: Xóa cascade Notes PENDING_DELETE (cùng toàn bộ Card con trên Firestore & Room)
                if (!notesToDelete.isEmpty()) {
                    chain = chain.continueWithTask(executors.networkIO(), prev -> {
                        if (!prev.isSuccessful()) {
                            return propagateFailure(prev);
                        }
                        return deleteNotesCascadeTask(notesToDelete);
                    });
                }

                // Bước 5: Xóa các Card PENDING_DELETE độc lập (không thuộc Note đang xóa cascade)
                if (!standaloneCardsToDelete.isEmpty()) {
                    chain = chain.continueWithTask(executors.networkIO(), prev -> {
                        if (!prev.isSuccessful()) {
                            return propagateFailure(prev);
                        }
                        List<BatchOp> ops = new ArrayList<>(standaloneCardsToDelete.size());
                        for (String cardId : standaloneCardsToDelete) {
                            ops.add(batch -> batch.delete(cardsCollection().document(cardId)));
                        }
                        return commitBatchOpsTask(ops).continueWithTask(executors.diskIO(), deleteTask -> {
                            if (!deleteTask.isSuccessful()) {
                                return propagateFailure(deleteTask);
                            }
                            cardDao.deleteByIds(standaloneCardsToDelete);
                            return Tasks.forResult(null);
                        });
                    });
                }

                // Bước 6: Xóa Decks PENDING_DELETE
                if (!decksToDelete.isEmpty()) {
                    chain = chain.continueWithTask(executors.networkIO(), prev -> {
                        if (!prev.isSuccessful()) {
                            return propagateFailure(prev);
                        }
                        List<BatchOp> ops = new ArrayList<>(decksToDelete.size());
                        for (String deckId : decksToDelete) {
                            ops.add(batch -> batch.delete(decksCollection().document(deckId)));
                        }
                        return commitBatchOpsTask(ops).continueWithTask(executors.diskIO(), deleteTask -> {
                            if (!deleteTask.isSuccessful()) {
                                return propagateFailure(deleteTask);
                            }
                            for (String deckId : decksToDelete) {
                                deckDao.deleteHardById(deckId);
                            }
                            return Tasks.forResult(null);
                        });
                    });
                }

                chain.addOnSuccessListener(executors.networkIO(), unused -> notifySuccess(callback))
                        .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
            } catch (Exception e) {
                notifyError(callback, e);
            }
        });
    }

    /**
     * Đẩy Note PENDING_UPSERT lên Firestore: ưu tiên {@code update} (gồm cả {@code deck_id} và metadata),
     * chỉ fallback {@code set(toMap())} khi document chưa tồn tại trên server ({@code NOT_FOUND}).
     */
    @NonNull
    private Task<Void> pushPendingNoteUpsertTask(@NonNull Note note) {
        DocumentReference docRef = notesCollection().document(note.getId());
        Map<String, Object> updates = buildNoteMetadataUpdateMap(note);
        updates.put(Note.FIELD_DECK_ID, note.getDeckId() != null ? note.getDeckId() : "");
        return docRef.update(updates).continueWithTask(executors.networkIO(), task -> {
            if (task.isSuccessful()) {
                return Tasks.forResult(null);
            }
            if (isNotFoundException(task.getException())) {
                return docRef.set(note.toMap());
            }
            return propagateFailure(task);
        });
    }

    /**
     * Đẩy Card chờ đồng bộ lên Firestore:
     * - Nếu {@code includeSrsFields == false} ({@link SyncStatus#PENDING_UPSERT} từ chỉnh sửa Từ điển):
     *   chỉ cập nhật {@code deck_id, flag_id, is_suspended} để không đè tiến độ SRS trên đám mây.
     * - Nếu {@code includeSrsFields == true} ({@link SyncStatus#PENDING_SRS_REVIEW} từ phiên ôn thẻ Offline):
     *   đẩy đầy đủ cả 5 trường SRS ({@code status, difficulty, interval, last_reviewed_at, due_date}).
     */
    @NonNull
    private Task<Void> pushPendingCardUpsertSrsSafeTask(@NonNull Card card, boolean includeSrsFields) {
        DocumentReference docRef = cardsCollection().document(card.getId());
        Map<String, Object> safeUpdates = new HashMap<>();
        safeUpdates.put(Card.FIELD_DECK_ID, card.getDeckId() != null ? card.getDeckId() : "");
        safeUpdates.put(Card.FIELD_FLAG_ID, card.getFlagId());
        safeUpdates.put(Card.FIELD_IS_SUSPENDED, card.isSuspended());
        safeUpdates.put(Card.FIELD_IS_FLEXIBLE, card.isFlexible());
        safeUpdates.put(Card.FIELD_FLEXIBLE_INTERVAL_VALUE, card.getFlexibleIntervalValue());
        safeUpdates.put(Card.FIELD_FLEXIBLE_INTERVAL_UNIT, card.getFlexibleIntervalUnit());
        if (includeSrsFields) {
            Map<String, Object> fullMap = card.toMap();
            safeUpdates.put(Card.FIELD_STATUS, fullMap.get(Card.FIELD_STATUS));
            safeUpdates.put(Card.FIELD_DIFFICULTY, fullMap.get(Card.FIELD_DIFFICULTY));
            safeUpdates.put(Card.FIELD_INTERVAL, fullMap.get(Card.FIELD_INTERVAL));
            safeUpdates.put(Card.FIELD_LAST_REVIEWED_AT, fullMap.get(Card.FIELD_LAST_REVIEWED_AT));
            safeUpdates.put(Card.FIELD_DUE_DATE, fullMap.get(Card.FIELD_DUE_DATE));
        }

        return docRef.update(safeUpdates).continueWithTask(executors.networkIO(), task -> {
            if (task.isSuccessful()) {
                return Tasks.forResult(null);
            }
            if (isNotFoundException(task.getException())) {
                return docRef.set(card.toMap());
            }
            return propagateFailure(task);
        });
    }

    // ==================== Realtime Listeners ====================

    @Override
    public void startRealtimeSync(@NonNull String userId) {
        String cleanUserId = trimToNull(userId);
        if (cleanUserId == null) {
            return;
        }
        synchronized (listenerLock) {
            if (cleanUserId.equals(activeRealtimeUserId) && decksListenerRegistration != null) {
                return;
            }
            stopRealtimeSyncLocked();
            activeRealtimeUserId = cleanUserId;
            decksListenerRegistration = decksCollection()
                    .whereEqualTo(Deck.FIELD_USER_ID, cleanUserId)
                    .addSnapshotListener(executors.networkIO(), (snapshot, error) -> {
                        if (error != null) {
                            Log.w(TAG, "Realtime decks listener error for user " + cleanUserId, error);
                            return;
                        }
                        if (snapshot == null) {
                            return;
                        }
                        synchronized (listenerLock) {
                            if (!cleanUserId.equals(activeRealtimeUserId)) {
                                return;
                            }
                        }

                        List<Deck> remoteDecks = extractDecks(snapshot);
                        List<String> remoteDeckIds = extractDeckIds(remoteDecks);
                        reconcileRealtimeDecks(cleanUserId, remoteDecks, remoteDeckIds);
                        refreshChildRealtimeListeners(cleanUserId, remoteDeckIds);
                    });
        }
    }

    @Override
    public void stopRealtimeSync() {
        synchronized (listenerLock) {
            stopRealtimeSyncLocked();
        }
    }

    private void stopRealtimeSyncLocked() {
        realtimeGeneration++;
        activeRealtimeUserId = null;
        if (decksListenerRegistration != null) {
            decksListenerRegistration.remove();
            decksListenerRegistration = null;
        }
        clearChildListenersLocked();
        subscribedSortedDeckIds = Collections.emptyList();
    }

    private void clearChildListenersLocked() {
        realtimeGeneration++;
        for (ListenerRegistration registration : childListenerRegistrations) {
            if (registration != null) {
                registration.remove();
            }
        }
        childListenerRegistrations.clear();
        clearDeferredCards();
    }

    private void refreshChildRealtimeListeners(@NonNull String userId, @NonNull List<String> remoteDeckIds) {
        List<String> sortedDeckIds = new ArrayList<>(remoteDeckIds);
        Collections.sort(sortedDeckIds);

        synchronized (listenerLock) {
            if (!userId.equals(activeRealtimeUserId)) {
                return;
            }
            if (sortedDeckIds.equals(subscribedSortedDeckIds)) {
                return;
            }
            clearChildListenersLocked();
            subscribedSortedDeckIds = Collections.unmodifiableList(sortedDeckIds);
            if (sortedDeckIds.isEmpty()) {
                return;
            }

            final long generation = realtimeGeneration;
            List<List<String>> chunks = chunkList(sortedDeckIds, FIRESTORE_WHERE_IN_LIMIT);
            for (List<String> chunk : chunks) {
                List<String> chunkCopy = Collections.unmodifiableList(new ArrayList<>(chunk));

                ListenerRegistration notesReg = notesCollection()
                        .whereIn(Note.FIELD_DECK_ID, chunkCopy)
                        .addSnapshotListener(executors.networkIO(), (snapshot, error) -> {
                            if (error != null || snapshot == null) {
                                if (error != null) {
                                    Log.w(TAG, "Realtime notes listener error", error);
                                }
                                return;
                            }
                            if (!isRealtimeGenerationCurrent(userId, generation)) {
                                return;
                            }
                            List<Note> notes = extractNotes(Collections.singletonList(snapshot));
                            reconcileRealtimeNotesChunk(userId, chunkCopy, notes, generation);
                        });
                childListenerRegistrations.add(notesReg);

                ListenerRegistration cardsReg = cardsCollection()
                        .whereIn(Card.FIELD_DECK_ID, chunkCopy)
                        .addSnapshotListener(executors.networkIO(), (snapshot, error) -> {
                            if (error != null || snapshot == null) {
                                if (error != null) {
                                    Log.w(TAG, "Realtime cards listener error", error);
                                }
                                return;
                            }
                            if (!isRealtimeGenerationCurrent(userId, generation)) {
                                return;
                            }
                            List<Card> cards = extractCards(Collections.singletonList(snapshot));
                            reconcileRealtimeCardsChunk(userId, chunkCopy, cards, generation);
                        });
                childListenerRegistrations.add(cardsReg);
            }
        }
    }

    private boolean isRealtimeGenerationCurrent(@NonNull String userId, long expectedGeneration) {
        synchronized (listenerLock) {
            return userId.equals(activeRealtimeUserId) && realtimeGeneration == expectedGeneration;
        }
    }

    private void clearDeferredCards() {
        synchronized (deferredCardsLock) {
            deferredRealtimeCardsByNoteId.clear();
        }
    }

    private void replaceDeferredCardsForDecks(@NonNull Set<String> chunkDeckIds,
                                              @NonNull List<Card> newlyDeferredCards) {
        synchronized (deferredCardsLock) {
            // Loại bỏ mọi thẻ đệm cũ thuộc các deck trong chunk này để không giữ lại thẻ đã bị xóa trên server
            Iterator<Map.Entry<String, Map<String, Card>>> noteIter = deferredRealtimeCardsByNoteId.entrySet().iterator();
            while (noteIter.hasNext()) {
                Map<String, Card> cardsById = noteIter.next().getValue();
                Iterator<Map.Entry<String, Card>> cardIter = cardsById.entrySet().iterator();
                while (cardIter.hasNext()) {
                    Card buffered = cardIter.next().getValue();
                    if (buffered == null || chunkDeckIds.contains(buffered.getDeckId())) {
                        cardIter.remove();
                    }
                }
                if (cardsById.isEmpty()) {
                    noteIter.remove();
                }
            }
            // Thêm các thẻ chưa có Note cha ở snapshot mới nhất
            for (Card card : newlyDeferredCards) {
                String noteId = card.getNoteId();
                String cardId = card.getId();
                if (noteId != null && !noteId.isEmpty() && cardId != null && !cardId.isEmpty()) {
                    Map<String, Card> byCardId = deferredRealtimeCardsByNoteId.get(noteId);
                    if (byCardId == null) {
                        byCardId = new LinkedHashMap<>();
                        deferredRealtimeCardsByNoteId.put(noteId, byCardId);
                    }
                    byCardId.put(cardId, card);
                }
            }
        }
    }

    @NonNull
    private List<Card> drainDeferredCardsForNotes(@NonNull List<String> noteIds) {
        if (noteIds.isEmpty()) {
            return Collections.emptyList();
        }
        synchronized (deferredCardsLock) {
            if (deferredRealtimeCardsByNoteId.isEmpty()) {
                return Collections.emptyList();
            }
            List<Card> drained = new ArrayList<>();
            for (String noteId : noteIds) {
                Map<String, Card> buffered = deferredRealtimeCardsByNoteId.remove(noteId);
                if (buffered != null && !buffered.isEmpty()) {
                    drained.addAll(buffered.values());
                }
            }
            return drained;
        }
    }

    private void reconcileRealtimeDecks(@NonNull String userId,
                                        @NonNull List<Deck> remoteDecks,
                                        @NonNull List<String> remoteDeckIds) {
        executors.diskIO().execute(() -> {
            try {
                transactionRunner.runInTransaction(() -> {
                    Set<String> pendingDeckIds = new HashSet<>(deckDao.getPendingSyncDeckIds(userId));
                    List<DeckEntity> toUpsert = new ArrayList<>();
                    for (Deck deck : remoteDecks) {
                        String id = deck.getId();
                        if (id != null && !id.isEmpty() && !pendingDeckIds.contains(id)) {
                            toUpsert.add(DictionaryEntityMapper.toEntity(deck, SyncStatus.SYNCED));
                        }
                    }
                    if (!toUpsert.isEmpty()) {
                        deckDao.upsertAll(toUpsert);
                    }
                    if (remoteDeckIds.isEmpty()) {
                        deckDao.deleteAllSyncedDecksForUser(userId);
                    } else {
                        deckDao.deleteSyncedDecksNotIn(userId, remoteDeckIds);
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "Failed to reconcile realtime decks", e);
            }
        });
    }

    private void reconcileRealtimeNotesChunk(@NonNull String userId,
                                             @NonNull List<String> chunkDeckIds,
                                             @NonNull List<Note> remoteNotes,
                                             long expectedGeneration) {
        executors.diskIO().execute(() -> {
            if (!isRealtimeGenerationCurrent(userId, expectedGeneration)) {
                return;
            }
            try {
                transactionRunner.runInTransaction(() -> {
                    if (!isRealtimeGenerationCurrent(userId, expectedGeneration)) {
                        return;
                    }
                    Set<String> pendingNoteIds = new HashSet<>(noteDao.getPendingSyncNoteIds(userId));
                    Set<String> existingDeckIds = new HashSet<>();
                    for (DeckEntity deck : deckDao.getDecksByUserSync(userId)) {
                        existingDeckIds.add(deck.getId());
                    }

                    List<NoteEntity> toUpsert = new ArrayList<>();
                    List<String> remoteNoteIds = new ArrayList<>(remoteNotes.size());
                    List<String> presentNoteIds = new ArrayList<>(remoteNotes.size());
                    for (Note note : remoteNotes) {
                        String id = note.getId();
                        if (id == null || id.isEmpty()) {
                            continue;
                        }
                        remoteNoteIds.add(id);
                        if (!pendingNoteIds.contains(id) && existingDeckIds.contains(note.getDeckId())) {
                            toUpsert.add(DictionaryEntityMapper.toEntity(note, SyncStatus.SYNCED));
                            presentNoteIds.add(id);
                        } else if (noteDao.getByIdSync(id) != null) {
                            presentNoteIds.add(id);
                        }
                    }
                    if (!toUpsert.isEmpty()) {
                        noteDao.upsertAll(toUpsert);
                    }
                    if (remoteNoteIds.isEmpty()) {
                        noteDao.deleteAllSyncedNotesForDecks(chunkDeckIds);
                    } else {
                        noteDao.deleteSyncedNotesNotInForDecks(chunkDeckIds, remoteNoteIds);
                    }

                    // Phát lại ngay các Card realtime đã đến trước Note cha
                    List<Card> deferredCards = drainDeferredCardsForNotes(presentNoteIds);
                    if (!deferredCards.isEmpty()) {
                        Set<String> pendingCardIds = new HashSet<>(cardDao.getPendingSyncCardIds(userId));
                        List<CardEntity> deferredToUpsert = new ArrayList<>(deferredCards.size());
                        for (Card card : deferredCards) {
                            String cardId = card.getId();
                            if (cardId != null
                                    && !cardId.isEmpty()
                                    && !pendingCardIds.contains(cardId)
                                    && card.getNoteId() != null
                                    && noteDao.getByIdSync(card.getNoteId()) != null) {
                                deferredToUpsert.add(DictionaryEntityMapper.toEntity(card, SyncStatus.SYNCED));
                            }
                        }
                        if (!deferredToUpsert.isEmpty()) {
                            cardDao.upsertAll(deferredToUpsert);
                        }
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "Failed to reconcile realtime notes chunk", e);
            }
        });
    }

    private void reconcileRealtimeCardsChunk(@NonNull String userId,
                                             @NonNull List<String> chunkDeckIds,
                                             @NonNull List<Card> remoteCards,
                                             long expectedGeneration) {
        executors.diskIO().execute(() -> {
            if (!isRealtimeGenerationCurrent(userId, expectedGeneration)) {
                return;
            }
            try {
                transactionRunner.runInTransaction(() -> {
                    if (!isRealtimeGenerationCurrent(userId, expectedGeneration)) {
                        return;
                    }
                    Set<String> pendingCardIds = new HashSet<>(cardDao.getPendingSyncCardIds(userId));
                    Set<String> chunkDeckSet = new HashSet<>(chunkDeckIds);
                    List<CardEntity> toUpsert = new ArrayList<>();
                    List<Card> deferredForMissingParentNote = new ArrayList<>();
                    List<String> remoteCardIds = new ArrayList<>(remoteCards.size());
                    for (Card card : remoteCards) {
                        String id = card.getId();
                        if (id == null || id.isEmpty()) {
                            continue;
                        }
                        remoteCardIds.add(id);
                        if (!pendingCardIds.contains(id) && card.getNoteId() != null && !card.getNoteId().isEmpty()) {
                            if (noteDao.getByIdSync(card.getNoteId()) != null) {
                                toUpsert.add(DictionaryEntityMapper.toEntity(card, SyncStatus.SYNCED));
                            } else {
                                // Note cha chưa kịp về Room -> đệm lại để replay ngay khi notes snapshot về
                                deferredForMissingParentNote.add(card);
                            }
                        }
                    }
                    replaceDeferredCardsForDecks(chunkDeckSet, deferredForMissingParentNote);
                    if (!toUpsert.isEmpty()) {
                        cardDao.upsertAll(toUpsert);
                    }
                    if (remoteCardIds.isEmpty()) {
                        cardDao.deleteAllSyncedCardsForDecks(chunkDeckIds);
                    } else {
                        cardDao.deleteSyncedCardsNotInForDecks(chunkDeckIds, remoteCardIds);
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "Failed to reconcile realtime cards chunk", e);
            }
        });
    }

    // ==================== Atomic & SRS-Safe Push APIs ====================

    @Override
    public void pushCreateDeck(@NonNull Deck deck, @Nullable SyncCallback callback) {
        String deckId = trimToNull(deck.getId());
        if (deckId == null) {
            notifyError(callback, new IllegalArgumentException("Deck id must not be blank"));
            return;
        }
        decksCollection()
                .document(deckId)
                .set(deck.toMap())
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    deckDao.markSynced(deckId);
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushCreateNoteWithCards(@NonNull Note note,
                                        @NonNull List<Card> cards,
                                        @Nullable SyncCallback callback) {
        String noteId = trimToNull(note.getId());
        if (noteId == null) {
            notifyError(callback, new IllegalArgumentException("Note id must not be blank"));
            return;
        }

        List<BatchOp> ops = new ArrayList<>(1 + cards.size());
        ops.add(batch -> batch.set(notesCollection().document(noteId), note.toMap()));

        List<String> cardIds = new ArrayList<>(cards.size());
        for (Card card : cards) {
            if (card == null) {
                continue;
            }
            String cardId = trimToNull(card.getId());
            if (cardId != null) {
                cardIds.add(cardId);
                ops.add(batch -> batch.set(cardsCollection().document(cardId), card.toMap()));
            }
        }

        commitBatchOpsTask(ops)
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    transactionRunner.runInTransaction(() -> {
                        noteDao.markSynced(noteId);
                        if (!cardIds.isEmpty()) {
                            cardDao.markSyncedBatch(cardIds);
                        }
                    });
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushUpdateNoteMetadata(@NonNull Note note, @Nullable SyncCallback callback) {
        String noteId = trimToNull(note.getId());
        if (noteId == null) {
            notifyError(callback, new IllegalArgumentException("Note id must not be blank"));
            return;
        }

        // Chỉ cập nhật các trường metadata của Note, tuyệt đối không chạm vào Collection "cards"
        DocumentReference docRef = notesCollection().document(noteId);
        Map<String, Object> updates = buildNoteMetadataUpdateMap(note);
        docRef.update(updates)
                .continueWithTask(executors.networkIO(), task -> {
                    if (task.isSuccessful()) {
                        return Tasks.forResult(null);
                    }
                    if (isNotFoundException(task.getException())) {
                        return docRef.set(note.toMap());
                    }
                    return propagateFailure(task);
                })
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    noteDao.markSynced(noteId);
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushMoveNoteToDeck(@NonNull String noteId,
                                   @NonNull String newDeckId,
                                   @NonNull List<String> cardIds,
                                   long updatedAtMillis,
                                   @Nullable SyncCallback callback) {
        pushMoveNotesBatchToDeck(
                Collections.singletonList(noteId),
                newDeckId,
                cardIds,
                updatedAtMillis,
                callback
        );
    }

    @Override
    public void pushMoveNotesBatchToDeck(@NonNull List<String> noteIds,
                                         @NonNull String newDeckId,
                                         @NonNull List<String> cardIds,
                                         long updatedAtMillis,
                                         @Nullable SyncCallback callback) {
        String cleanDeckId = trimToNull(newDeckId);
        if (cleanDeckId == null) {
            notifyError(callback, new IllegalArgumentException("newDeckId must not be blank"));
            return;
        }
        List<String> cleanNoteIds = sanitizeUniqueIds(noteIds);
        List<String> cleanCardIds = sanitizeUniqueIds(cardIds);
        if (cleanNoteIds.isEmpty() && cleanCardIds.isEmpty()) {
            notifySuccess(callback);
            return;
        }

        Timestamp updatedAt = DictionaryEntityMapper.toTimestamp(updatedAtMillis);
        List<BatchOp> ops = new ArrayList<>(cleanNoteIds.size() + cleanCardIds.size());
        for (String noteId : cleanNoteIds) {
            ops.add(batch -> batch.update(
                    notesCollection().document(noteId),
                    Note.FIELD_DECK_ID, cleanDeckId,
                    Note.FIELD_UPDATED_AT, updatedAt
            ));
        }
        // SRS-SAFE: chỉ partial update field deck_id trên từng Card, giữ nguyên status/difficulty/interval/due_date
        for (String cardId : cleanCardIds) {
            ops.add(batch -> batch.update(
                    cardsCollection().document(cardId),
                    Card.FIELD_DECK_ID, cleanDeckId
            ));
        }

        commitBatchOpsTask(ops)
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    transactionRunner.runInTransaction(() -> {
                        if (!cleanNoteIds.isEmpty()) {
                            noteDao.markSyncedBatch(cleanNoteIds);
                        }
                        if (!cleanCardIds.isEmpty()) {
                            cardDao.markSyncedBatch(cleanCardIds);
                        }
                    });
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushCreateCard(@NonNull Card card, @Nullable SyncCallback callback) {
        String cardId = trimToNull(card.getId());
        if (cardId == null) {
            notifyError(callback, new IllegalArgumentException("Card id must not be blank"));
            return;
        }
        cardsCollection()
                .document(cardId)
                .set(card.toMap())
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    cardDao.markSynced(cardId);
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushDeleteCard(@NonNull String cardId, @Nullable SyncCallback callback) {
        String cleanCardId = trimToNull(cardId);
        if (cleanCardId == null) {
            notifyError(callback, new IllegalArgumentException("cardId must not be blank"));
            return;
        }
        cardsCollection()
                .document(cleanCardId)
                .delete()
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    cardDao.deleteById(cleanCardId);
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushUpdateCardsFlag(@NonNull List<String> cardIds,
                                    @Nullable String flagId,
                                    @Nullable SyncCallback callback) {
        List<String> cleanCardIds = sanitizeUniqueIds(cardIds);
        if (cleanCardIds.isEmpty()) {
            notifySuccess(callback);
            return;
        }

        // SRS-SAFE: chỉ partial update field flag_id
        List<BatchOp> ops = new ArrayList<>(cleanCardIds.size());
        for (String cardId : cleanCardIds) {
            ops.add(batch -> batch.update(
                    cardsCollection().document(cardId),
                    Card.FIELD_FLAG_ID, flagId
            ));
        }

        commitBatchOpsTask(ops)
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    cardDao.markSyncedBatch(cleanCardIds);
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushUpdateCardsSuspended(@NonNull List<String> cardIds,
                                         boolean suspended,
                                         @Nullable SyncCallback callback) {
        List<String> cleanCardIds = sanitizeUniqueIds(cardIds);
        if (cleanCardIds.isEmpty()) {
            notifySuccess(callback);
            return;
        }

        // SRS-SAFE: chỉ partial update field is_suspended
        List<BatchOp> ops = new ArrayList<>(cleanCardIds.size());
        for (String cardId : cleanCardIds) {
            ops.add(batch -> batch.update(
                    cardsCollection().document(cardId),
                    Card.FIELD_IS_SUSPENDED, suspended
            ));
        }

        commitBatchOpsTask(ops)
                .addOnSuccessListener(executors.diskIO(), unused -> {
                    cardDao.markSyncedBatch(cleanCardIds);
                    notifySuccess(callback);
                })
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @Override
    public void pushDeleteNoteCascade(@NonNull String noteId, @Nullable SyncCallback callback) {
        pushDeleteNotesCascade(Collections.singletonList(noteId), callback);
    }

    @Override
    public void pushDeleteNotesCascade(@NonNull List<String> noteIds, @Nullable SyncCallback callback) {
        List<String> cleanNoteIds = sanitizeUniqueIds(noteIds);
        if (cleanNoteIds.isEmpty()) {
            notifySuccess(callback);
            return;
        }

        deleteNotesCascadeTask(cleanNoteIds)
                .addOnSuccessListener(executors.networkIO(), unused -> notifySuccess(callback))
                .addOnFailureListener(executors.networkIO(), e -> notifyError(callback, e));
    }

    @NonNull
    private Task<Void> deleteNotesCascadeTask(@NonNull List<String> cleanNoteIds) {
        List<Task<QuerySnapshot>> cardQueryTasks = new ArrayList<>();
        if (cleanNoteIds.size() == 1) {
            cardQueryTasks.add(cardsCollection().whereEqualTo(Card.FIELD_NOTE_ID, cleanNoteIds.get(0)).get());
        } else {
            for (List<String> chunk : chunkList(cleanNoteIds, FIRESTORE_WHERE_IN_LIMIT)) {
                cardQueryTasks.add(cardsCollection().whereIn(Card.FIELD_NOTE_ID, chunk).get());
            }
        }

        Task<List<QuerySnapshot>> fetchCardsTask = Tasks.whenAllSuccess(cardQueryTasks);
        return fetchCardsTask.continueWithTask(executors.networkIO(), task -> {
            if (!task.isSuccessful()) {
                return propagateFailure(task);
            }

            Set<String> cardIdsToDelete = new LinkedHashSet<>();
            List<QuerySnapshot> snapshots = task.getResult();
            if (snapshots != null) {
                for (QuerySnapshot snapshot : snapshots) {
                    if (snapshot == null) {
                        continue;
                    }
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        String cardId = trimToNull(doc.getId());
                        if (cardId != null) {
                            cardIdsToDelete.add(cardId);
                        }
                    }
                }
            }

            List<BatchOp> ops = new ArrayList<>(cardIdsToDelete.size() + cleanNoteIds.size());
            for (String cardId : cardIdsToDelete) {
                ops.add(batch -> batch.delete(cardsCollection().document(cardId)));
            }
            for (String noteId : cleanNoteIds) {
                ops.add(batch -> batch.delete(notesCollection().document(noteId)));
            }

            return commitBatchOpsTask(ops).continueWithTask(executors.diskIO(), batchTask -> {
                if (!batchTask.isSuccessful()) {
                    return propagateFailure(batchTask);
                }
                transactionRunner.runInTransaction(() -> {
                    for (String noteId : cleanNoteIds) {
                        cardDao.deleteByNoteId(noteId);
                    }
                    noteDao.deleteHardByIds(cleanNoteIds);
                });
                return Tasks.forResult(null);
            });
        });
    }

    // ==================== Shared Batch & Utility Helpers ====================

    @NonNull
    private Task<Void> commitBatchOpsTask(@NonNull List<BatchOp> ops) {
        if (ops.isEmpty()) {
            return Tasks.forResult(null);
        }
        List<List<BatchOp>> chunks = chunkList(ops, FIRESTORE_WRITE_BATCH_LIMIT);
        Task<Void> chain = Tasks.forResult(null);
        for (List<BatchOp> chunk : chunks) {
            chain = chain.continueWithTask(executors.networkIO(), prev -> {
                if (!prev.isSuccessful()) {
                    return propagateFailure(prev);
                }
                WriteBatch batch = firestore.batch();
                for (BatchOp op : chunk) {
                    op.apply(batch);
                }
                return batch.commit();
            });
        }
        return chain;
    }

    @NonNull
    public static <T> List<List<T>> chunkList(@NonNull List<T> items, int maxChunkSize) {
        if (maxChunkSize <= 0) {
            throw new IllegalArgumentException("maxChunkSize must be > 0");
        }
        if (items.isEmpty()) {
            return Collections.emptyList();
        }
        List<List<T>> chunks = new ArrayList<>((items.size() + maxChunkSize - 1) / maxChunkSize);
        for (int i = 0; i < items.size(); i += maxChunkSize) {
            int end = Math.min(i + maxChunkSize, items.size());
            chunks.add(new ArrayList<>(items.subList(i, end)));
        }
        return chunks;
    }

    @NonNull
    private static Map<String, Object> buildNoteMetadataUpdateMap(@NonNull Note note) {
        Map<String, Object> updates = new HashMap<>();
        updates.put(Note.FIELD_WORD, note.getWord() != null ? note.getWord() : "");
        updates.put(Note.FIELD_PHONETIC, note.getPhonetic());
        updates.put(Note.FIELD_PART_OF_SPEECH, note.getPartOfSpeech());
        updates.put(Note.FIELD_MEANING, note.getMeaning() != null ? note.getMeaning() : "");
        updates.put(Note.FIELD_EXAMPLE_SENTENCE, note.getExampleSentence());
        updates.put(Note.FIELD_EXAMPLE_MEANING, note.getExampleMeaning());
        updates.put(Note.FIELD_AUDIO_URL, note.getAudioUrl());
        updates.put(Note.FIELD_IMAGE_URL, note.getImageUrl());
        updates.put(Note.FIELD_UPDATED_AT, note.getUpdatedAt() != null ? note.getUpdatedAt() : Timestamp.now());
        return updates;
    }

    @NonNull
    private static List<Deck> extractDecks(@Nullable QuerySnapshot snapshot) {
        if (snapshot == null || snapshot.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Deck> unique = new LinkedHashMap<>();
        for (DocumentSnapshot doc : snapshot.getDocuments()) {
            Deck deck = Deck.fromDocument(doc);
            if (deck != null && deck.getId() != null && !deck.getId().isEmpty()) {
                unique.put(deck.getId(), deck);
            }
        }
        return new ArrayList<>(unique.values());
    }

    @NonNull
    private static List<String> extractDeckIds(@NonNull List<Deck> decks) {
        if (decks.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>(decks.size());
        for (Deck deck : decks) {
            if (deck.getId() != null && !deck.getId().isEmpty()) {
                ids.add(deck.getId());
            }
        }
        return ids;
    }

    @NonNull
    private static List<Note> extractNotes(@Nullable List<QuerySnapshot> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Note> unique = new LinkedHashMap<>();
        for (QuerySnapshot snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                Note note = Note.fromDocument(doc);
                if (note != null && note.getId() != null && !note.getId().isEmpty()) {
                    unique.put(note.getId(), note);
                }
            }
        }
        return new ArrayList<>(unique.values());
    }

    @NonNull
    private static List<Card> extractCards(@Nullable List<QuerySnapshot> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, Card> unique = new LinkedHashMap<>();
        for (QuerySnapshot snapshot : snapshots) {
            if (snapshot == null) {
                continue;
            }
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                Card card = Card.fromDocument(doc);
                if (card != null && card.getId() != null && !card.getId().isEmpty()) {
                    unique.put(card.getId(), card);
                }
            }
        }
        return new ArrayList<>(unique.values());
    }

    @NonNull
    private static List<String> sanitizeUniqueIds(@Nullable List<String> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String id : rawIds) {
            String clean = trimToNull(id);
            if (clean != null) {
                unique.add(clean);
            }
        }
        return new ArrayList<>(unique);
    }

    static boolean isNotFoundException(@Nullable Throwable throwable) {
        Throwable current = throwable;
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        while (current != null && visited.add(current)) {
            if (current instanceof FirebaseFirestoreException
                    && ((FirebaseFirestoreException) current).getCode() == FirebaseFirestoreException.Code.NOT_FOUND) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    @NonNull
    private static <T> Task<T> propagateFailure(@NonNull Task<?> failedTask) {
        Exception ex = failedTask.getException();
        return Tasks.forException(ex != null ? ex : new IllegalStateException("Firestore sync task failed"));
    }

    private static void notifySuccess(@Nullable SyncCallback callback) {
        if (callback != null) {
            callback.onSuccess();
        }
    }

    private static void notifyError(@Nullable SyncCallback callback, @NonNull Exception e) {
        if (callback != null) {
            callback.onError(e);
        }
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
    private CollectionReference decksCollection() {
        return firestore.collection(FirestoreCollections.DECKS);
    }

    @NonNull
    private CollectionReference notesCollection() {
        return firestore.collection(FirestoreCollections.NOTES);
    }

    @NonNull
    private CollectionReference cardsCollection() {
        return firestore.collection(FirestoreCollections.CARDS);
    }
}
