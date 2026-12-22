package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CardRemoteDataSource {

    private static final int WHERE_IN_LIMIT = 10;

    private FirebaseFirestore firestore;

    public CardRemoteDataSource() {
        this(resolveFirestoreOrNull());
    }

    public CardRemoteDataSource(FirebaseFirestore firestore) {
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

    public void getCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_DECK_ID, deckId)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void getActiveCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_DECK_ID, deckId)
                .whereEqualTo(Card.FIELD_IS_SUSPENDED, false)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void getCardsByDecks(List<String> deckIds, DataCallback<List<Card>> callback) {
        if (deckIds == null || deckIds.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        List<Card> accumulated = new ArrayList<>();
        fetchCardsByDeckChunk(db, deckIds, 0, accumulated, callback);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_NOTE_ID, noteId)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void getCardsByFlag(String flagId, DataCallback<List<Card>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_FLAG_ID, flagId)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void assignFlagToCard(String cardId, String flagId, DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .document(cardId)
                .update(Card.FIELD_FLAG_ID, flagId)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void toggleSuspendCard(String cardId, boolean isSuspended, DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .document(cardId)
                .update(Card.FIELD_IS_SUSPENDED, isSuspended)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void updateCardFlexibleSchedule(String cardId,
                                           boolean isFlexible,
                                           int flexibleIntervalValue,
                                           String flexibleIntervalUnit,
                                           DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put(Card.FIELD_IS_FLEXIBLE, isFlexible);
        updates.put(Card.FIELD_FLEXIBLE_INTERVAL_VALUE, Math.max(1, flexibleIntervalValue));
        updates.put(Card.FIELD_FLEXIBLE_INTERVAL_UNIT, Card.normalizeFlexibleUnit(flexibleIntervalUnit));

        db.collection(FirestoreCollections.CARDS)
                .document(cardId)
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void updateCardReviewState(Card card, DataCallback<Card> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put(Card.FIELD_STATUS, card.getStatusValue());
        updates.put(Card.FIELD_DIFFICULTY, card.getDifficultyValue());
        updates.put(Card.FIELD_INTERVAL, card.getInterval());
        updates.put(Card.FIELD_IS_FLEXIBLE, card.isFlexible());
        updates.put(Card.FIELD_FLEXIBLE_INTERVAL_VALUE, card.getFlexibleIntervalValue());
        updates.put(Card.FIELD_FLEXIBLE_INTERVAL_UNIT, card.getFlexibleIntervalUnit());
        updates.put(Card.FIELD_LAST_REVIEWED_AT, card.getLastReviewedAt());
        updates.put(Card.FIELD_DUE_DATE, card.getDueDate());

        db.collection(FirestoreCollections.CARDS)
                .document(card.getId())
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(card))
                .addOnFailureListener(callback::onError);
    }

    private void fetchCardsByDeckChunk(FirebaseFirestore db,
                                       List<String> deckIds,
                                       int startIndex,
                                       List<Card> accumulated,
                                       DataCallback<List<Card>> callback) {
        if (startIndex >= deckIds.size()) {
            callback.onSuccess(accumulated);
            return;
        }
        int endIndex = Math.min(startIndex + WHERE_IN_LIMIT, deckIds.size());
        List<String> chunk = deckIds.subList(startIndex, endIndex);

        db.collection(FirestoreCollections.CARDS)
                .whereIn(Card.FIELD_DECK_ID, chunk)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    accumulated.addAll(parseCards(querySnapshot.getDocuments()));
                    fetchCardsByDeckChunk(db, deckIds, endIndex, accumulated, callback);
                })
                .addOnFailureListener(callback::onError);
    }

    private List<Card> parseCards(List<DocumentSnapshot> documents) {
        List<Card> cards = new ArrayList<>();
        for (DocumentSnapshot doc : documents) {
            Card card = Card.fromDocument(doc);
            if (card != null) {
                cards.add(card);
            }
        }
        return cards;
    }
}
