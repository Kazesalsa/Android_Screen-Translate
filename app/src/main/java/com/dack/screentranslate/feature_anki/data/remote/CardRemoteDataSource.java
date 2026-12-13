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

    private final FirebaseFirestore firestore;

    public CardRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public CardRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    public void getCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        firestore.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_DECK_ID, deckId)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void getCardsByDecks(List<String> deckIds, DataCallback<List<Card>> callback) {
        if (deckIds == null || deckIds.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        List<Card> accumulated = new ArrayList<>();
        fetchCardsByDeckChunk(deckIds, 0, accumulated, callback);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        firestore.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_NOTE_ID, noteId)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void getCardsByFlag(String flagId, DataCallback<List<Card>> callback) {
        firestore.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_FLAG_ID, flagId)
                .get()
                .addOnSuccessListener(querySnapshot -> callback.onSuccess(parseCards(querySnapshot.getDocuments())))
                .addOnFailureListener(callback::onError);
    }

    public void assignFlagToCard(String cardId, String flagId, DataCallback<Void> callback) {
        firestore.collection(FirestoreCollections.CARDS)
                .document(cardId)
                .update(Card.FIELD_FLAG_ID, flagId)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void toggleSuspendCard(String cardId, boolean isSuspended, DataCallback<Void> callback) {
        firestore.collection(FirestoreCollections.CARDS)
                .document(cardId)
                .update(Card.FIELD_IS_SUSPENDED, isSuspended)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void updateCardReviewState(Card card, DataCallback<Card> callback) {
        Map<String, Object> updates = new HashMap<>();
        updates.put(Card.FIELD_STATUS, card.getStatusValue());
        updates.put(Card.FIELD_DIFFICULTY, card.getDifficultyValue());
        updates.put(Card.FIELD_INTERVAL, card.getInterval());
        updates.put(Card.FIELD_LAST_REVIEWED_AT, card.getLastReviewedAt());
        updates.put(Card.FIELD_DUE_DATE, card.getDueDate());

        firestore.collection(FirestoreCollections.CARDS)
                .document(card.getId())
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(card))
                .addOnFailureListener(callback::onError);
    }

    private void fetchCardsByDeckChunk(List<String> deckIds,
                                       int startIndex,
                                       List<Card> accumulated,
                                       DataCallback<List<Card>> callback) {
        if (startIndex >= deckIds.size()) {
            callback.onSuccess(accumulated);
            return;
        }
        int endIndex = Math.min(startIndex + WHERE_IN_LIMIT, deckIds.size());
        List<String> chunk = deckIds.subList(startIndex, endIndex);

        firestore.collection(FirestoreCollections.CARDS)
                .whereIn(Card.FIELD_DECK_ID, chunk)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    accumulated.addAll(parseCards(querySnapshot.getDocuments()));
                    fetchCardsByDeckChunk(deckIds, endIndex, accumulated, callback);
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
