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
                .addOnSuccessListener(querySnapshot -> {
                    List<Card> cards = new ArrayList<>();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Card card = Card.fromDocument(doc);
                        if (card != null) {
                            cards.add(card);
                        }
                    }
                    callback.onSuccess(cards);
                })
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
                .addOnSuccessListener(querySnapshot -> {
                    List<Card> cards = new ArrayList<>();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Card card = Card.fromDocument(doc);
                        if (card != null) {
                            cards.add(card);
                        }
                    }
                    callback.onSuccess(cards);
                })
                .addOnFailureListener(callback::onError);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_NOTE_ID, noteId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<Card> cards = new ArrayList<>();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Card card = Card.fromDocument(doc);
                        if (card != null) {
                            cards.add(card);
                        }
                    }
                    callback.onSuccess(cards);
                })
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

    public void updateCardReviewState(Card card, DataCallback<Card> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put(Card.FIELD_STATUS, card.getStatusValue());
        updates.put(Card.FIELD_DIFFICULTY, card.getDifficultyValue());
        updates.put(Card.FIELD_INTERVAL, card.getInterval());
        updates.put(Card.FIELD_LAST_REVIEWED_AT, card.getLastReviewedAt());
        updates.put(Card.FIELD_DUE_DATE, card.getDueDate());

        db.collection(FirestoreCollections.CARDS)
                .document(card.getId())
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(card))
                .addOnFailureListener(callback::onError);
    }
}
