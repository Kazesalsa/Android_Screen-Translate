package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Deck;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.data.remote.DeckRemoteDataSource;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DeckRepository {

    private final DeckRemoteDataSource remoteDataSource;

    public DeckRepository() {
        this(new DeckRemoteDataSource());
    }

    public DeckRepository(DeckRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }

    public void createDeck(Deck deck, DataCallback<Deck> callback) {
        if (deck == null) {
            callback.onError(new IllegalArgumentException("Deck must not be null"));
            return;
        }
        if (isBlank(deck.getUserId())) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        if (isBlank(deck.getName())) {
            callback.onError(new IllegalArgumentException("Deck name must not be empty"));
            return;
        }
        deck.setUserId(deck.getUserId().trim());
        deck.setName(deck.getName().trim());
        String normalizedParentId = normalizeNullable(deck.getParentDeckId());
        deck.setParentDeckId(normalizedParentId);
        if (deck.getCreatedAt() == null) {
            deck.setCreatedAt(Timestamp.now());
        }

        if (normalizedParentId == null) {
            remoteDataSource.createDeck(deck, callback);
            return;
        }

        remoteDataSource.getDeckById(normalizedParentId, new DataCallback<Deck>() {
            @Override
            public void onSuccess(Deck parentDeck) {
                if (parentDeck == null) {
                    callback.onError(new IllegalArgumentException("Parent deck not found: " + normalizedParentId));
                    return;
                }
                if (!deck.getUserId().equals(parentDeck.getUserId())) {
                    callback.onError(new IllegalArgumentException("Parent deck belongs to another user"));
                    return;
                }
                remoteDataSource.createDeck(deck, callback);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    public void getDecksByUser(String userId, DataCallback<List<Deck>> callback) {
        if (isBlank(userId)) {
            callback.onError(new IllegalArgumentException("User ID must not be empty"));
            return;
        }
        remoteDataSource.getDecksByUser(userId.trim(), callback);
    }

    public void updateDeck(Deck deck, DataCallback<Void> callback) {
        if (deck == null || isBlank(deck.getId())) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        if (isBlank(deck.getName())) {
            callback.onError(new IllegalArgumentException("Deck name must not be empty"));
            return;
        }
        String deckId = deck.getId().trim();
        deck.setId(deckId);
        deck.setName(deck.getName().trim());
        String normalizedParentId = normalizeNullable(deck.getParentDeckId());
        deck.setParentDeckId(normalizedParentId);

        if (normalizedParentId == null) {
            remoteDataSource.updateDeck(deck, callback);
            return;
        }

        if (deckId.equals(normalizedParentId)) {
            callback.onError(new IllegalArgumentException("Deck cannot be its own parent"));
            return;
        }

        verifyNoCycle(deckId, normalizedParentId, new HashSet<>(), new DataCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                remoteDataSource.updateDeck(deck, callback);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    public void deleteDeck(String deckId, DataCallback<Void> callback) {
        if (isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        String trimmedId = deckId.trim();
        Set<String> visited = new HashSet<>();
        List<String> allDeckIds = new ArrayList<>();
        visited.add(trimmedId);
        allDeckIds.add(trimmedId);

        collectDescendantsAndDelete(Collections.singletonList(trimmedId), visited, allDeckIds, callback);
    }

    private void verifyNoCycle(String targetDeckId,
                               String currentAncestorId,
                               Set<String> visited,
                               DataCallback<Void> callback) {
        if (currentAncestorId == null) {
            callback.onSuccess(null);
            return;
        }
        if (targetDeckId.equals(currentAncestorId)) {
            callback.onError(new IllegalArgumentException("Cyclic deck hierarchy is not allowed"));
            return;
        }
        if (!visited.add(currentAncestorId)) {
            callback.onError(new IllegalStateException("Existing cycle detected in deck hierarchy"));
            return;
        }
        remoteDataSource.getDeckById(currentAncestorId, new DataCallback<Deck>() {
            @Override
            public void onSuccess(Deck ancestor) {
                if (ancestor == null) {
                    callback.onError(new IllegalArgumentException("Parent deck not found: " + currentAncestorId));
                    return;
                }
                verifyNoCycle(targetDeckId, normalizeNullable(ancestor.getParentDeckId()), visited, callback);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    private void collectDescendantsAndDelete(List<String> currentLevelIds,
                                             Set<String> visited,
                                             List<String> allDeckIds,
                                             DataCallback<Void> callback) {
        remoteDataSource.getChildDecks(currentLevelIds, new DataCallback<List<Deck>>() {
            @Override
            public void onSuccess(List<Deck> children) {
                List<String> nextLevelIds = new ArrayList<>();
                for (Deck child : children) {
                    String childId = child.getId();
                    if (childId != null && visited.add(childId)) {
                        allDeckIds.add(childId);
                        nextLevelIds.add(childId);
                    }
                }
                if (nextLevelIds.isEmpty()) {
                    remoteDataSource.deleteDecksBatch(allDeckIds, callback);
                } else {
                    collectDescendantsAndDelete(nextLevelIds, visited, allDeckIds, callback);
                }
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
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
