package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DeckRemoteDataSource {

    private static final int WHERE_IN_LIMIT = 10;
    private static final int MAX_BATCH_OPERATIONS = 450;

    private FirebaseFirestore firestore;

    public DeckRemoteDataSource() {
        this(resolveFirestoreOrNull());
    }

    public DeckRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    private static FirebaseFirestore resolveFirestoreOrNull() {
        try {
            return FirebaseConfig.getInstance().getFirestore();
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private <T> FirebaseFirestore requireFirestore(DataCallback<T> callback) {
        if (firestore == null) {
            firestore = resolveFirestoreOrNull();
        }
        if (firestore == null && callback != null) {
            callback.onError(new IllegalStateException("Chưa cấu hình Firebase (google-services.json)."));
        }
        return firestore;
    }

    public void createDeck(Deck deck, DataCallback<Deck> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        DocumentReference docRef = db.collection(FirestoreCollections.DECKS).document();
        deck.setId(docRef.getId());
        docRef.set(deck.toMap())
                .addOnSuccessListener(unused -> callback.onSuccess(deck))
                .addOnFailureListener(callback::onError);
    }

    public void getDeckById(String deckId, DataCallback<Deck> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.DECKS)
                .document(deckId)
                .get()
                .addOnSuccessListener(doc -> callback.onSuccess(Deck.fromDocument(doc)))
                .addOnFailureListener(callback::onError);
    }

    public void getDecksByUser(String userId, DataCallback<List<Deck>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.DECKS)
                .whereEqualTo(Deck.FIELD_USER_ID, userId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<Deck> decks = new ArrayList<>();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Deck deck = Deck.fromDocument(doc);
                        if (deck != null) {
                            decks.add(deck);
                        }
                    }
                    callback.onSuccess(decks);
                })
                .addOnFailureListener(callback::onError);
    }

    public void getChildDecks(List<String> parentDeckIds, DataCallback<List<Deck>> callback) {
        if (parentDeckIds == null || parentDeckIds.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        if (requireFirestore(callback) == null) {
            return;
        }
        List<Deck> accumulated = new ArrayList<>();
        fetchChildDecksByChunk(parentDeckIds, 0, accumulated, callback);
    }

    public void updateDeck(Deck deck, DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put(Deck.FIELD_NAME, deck.getName());
        updates.put(Deck.FIELD_DESCRIPTION, deck.getDescription());
        updates.put(Deck.FIELD_PARENT_DECK_ID, deck.getParentDeckId());

        db.collection(FirestoreCollections.DECKS)
                .document(deck.getId())
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void deleteDeck(String deckId, DataCallback<Void> callback) {
        deleteDecksBatch(Collections.singletonList(deckId), callback);
    }

    public void deleteDecksBatch(List<String> deckIds, DataCallback<Void> callback) {
        if (deckIds == null || deckIds.isEmpty()) {
            callback.onSuccess(null);
            return;
        }
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        List<DocumentReference> refsToDelete = new ArrayList<>();
        collectDocumentRefsByField(
                FirestoreCollections.CARDS,
                Card.FIELD_DECK_ID,
                deckIds,
                0,
                refsToDelete,
                new DataCallback<Void>() {
                    @Override
                    public void onSuccess(Void unused) {
                        collectDocumentRefsByField(
                                FirestoreCollections.NOTES,
                                Note.FIELD_DECK_ID,
                                deckIds,
                                0,
                                refsToDelete,
                                new DataCallback<Void>() {
                                    @Override
                                    public void onSuccess(Void ignored) {
                                        for (String deckId : deckIds) {
                                            refsToDelete.add(db.collection(FirestoreCollections.DECKS).document(deckId));
                                        }
                                        commitDeleteChunks(refsToDelete, 0, callback);
                                    }

                                    @Override
                                    public void onError(Exception e) {
                                        callback.onError(e);
                                    }
                                }
                        );
                    }

                    @Override
                    public void onError(Exception e) {
                        callback.onError(e);
                    }
                }
        );
    }

    private void fetchChildDecksByChunk(List<String> parentDeckIds,
                                        int startIndex,
                                        List<Deck> accumulated,
                                        DataCallback<List<Deck>> callback) {
        if (startIndex >= parentDeckIds.size()) {
            callback.onSuccess(accumulated);
            return;
        }
        int endIndex = Math.min(startIndex + WHERE_IN_LIMIT, parentDeckIds.size());
        List<String> chunk = parentDeckIds.subList(startIndex, endIndex);

        firestore.collection(FirestoreCollections.DECKS)
                .whereIn(Deck.FIELD_PARENT_DECK_ID, chunk)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Deck child = Deck.fromDocument(doc);
                        if (child != null) {
                            accumulated.add(child);
                        }
                    }
                    fetchChildDecksByChunk(parentDeckIds, endIndex, accumulated, callback);
                })
                .addOnFailureListener(callback::onError);
    }

    private void collectDocumentRefsByField(String collectionName,
                                            String fieldName,
                                            List<String> values,
                                            int startIndex,
                                            List<DocumentReference> refsToDelete,
                                            DataCallback<Void> callback) {
        if (startIndex >= values.size()) {
            callback.onSuccess(null);
            return;
        }
        int endIndex = Math.min(startIndex + WHERE_IN_LIMIT, values.size());
        List<String> chunk = values.subList(startIndex, endIndex);

        firestore.collection(collectionName)
                .whereIn(fieldName, chunk)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        refsToDelete.add(doc.getReference());
                    }
                    collectDocumentRefsByField(collectionName, fieldName, values, endIndex, refsToDelete, callback);
                })
                .addOnFailureListener(callback::onError);
    }

    private void commitDeleteChunks(List<DocumentReference> refsToDelete,
                                    int startIndex,
                                    DataCallback<Void> callback) {
        if (startIndex >= refsToDelete.size()) {
            callback.onSuccess(null);
            return;
        }
        int endIndex = Math.min(startIndex + MAX_BATCH_OPERATIONS, refsToDelete.size());
        WriteBatch batch = firestore.batch();
        for (int i = startIndex; i < endIndex; i++) {
            batch.delete(refsToDelete.get(i));
        }
        batch.commit()
                .addOnSuccessListener(unused -> commitDeleteChunks(refsToDelete, endIndex, callback))
                .addOnFailureListener(callback::onError);
    }
}
