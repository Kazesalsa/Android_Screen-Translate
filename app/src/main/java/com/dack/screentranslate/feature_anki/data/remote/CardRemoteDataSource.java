package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.List;

public class CardRemoteDataSource {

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
        firestore.collection(FirestoreCollections.CARDS)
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
}
