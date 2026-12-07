package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.data.remote.CardRemoteDataSource;

import java.util.List;

public class CardRepository {

    private final CardRemoteDataSource remoteDataSource;

    public CardRepository() {
        this(new CardRemoteDataSource());
    }

    public CardRepository(CardRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }

    public void getCardsByDeck(String deckId, DataCallback<List<Card>> callback) {
        if (isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByDeck(deckId.trim(), callback);
    }

    public void getCardsByNote(String noteId, DataCallback<List<Card>> callback) {
        if (isBlank(noteId)) {
            callback.onError(new IllegalArgumentException("Note ID must not be empty"));
            return;
        }
        remoteDataSource.getCardsByNote(noteId.trim(), callback);
    }

    public void assignFlagToCard(String cardId, String flagId, DataCallback<Void> callback) {
        if (isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        String normalizedFlagId = normalizeNullable(flagId);
        remoteDataSource.assignFlagToCard(cardId.trim(), normalizedFlagId, callback);
    }

    public void toggleSuspendCard(String cardId, boolean isSuspended, DataCallback<Void> callback) {
        if (isBlank(cardId)) {
            callback.onError(new IllegalArgumentException("Card ID must not be empty"));
            return;
        }
        remoteDataSource.toggleSuspendCard(cardId.trim(), isSuspended, callback);
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
