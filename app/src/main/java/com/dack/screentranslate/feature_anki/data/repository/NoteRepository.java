package com.dack.screentranslate.feature_anki.data.repository;

import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.model.enums.CardStatus;
import com.dack.screentranslate.common.model.enums.CardType;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.ValidationUtils;
import com.dack.screentranslate.feature_anki.data.remote.NoteRemoteDataSource;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class NoteRepository {

    private final NoteRemoteDataSource remoteDataSource;

    public NoteRepository() {
        this(new NoteRemoteDataSource());
    }

    public NoteRepository(NoteRemoteDataSource remoteDataSource) {
        this.remoteDataSource = remoteDataSource;
    }

    public void createNoteWithCards(Note note, List<CardType> cardTypes, DataCallback<Note> callback) {
        if (note == null) {
            callback.onError(new IllegalArgumentException("Note must not be null"));
            return;
        }
        if (ValidationUtils.isBlank(note.getDeckId())) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(note.getWord())) {
            callback.onError(new IllegalArgumentException("Word must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(note.getMeaning())) {
            callback.onError(new IllegalArgumentException("Meaning must not be empty"));
            return;
        }
        if (cardTypes == null || cardTypes.isEmpty()) {
            callback.onError(new IllegalArgumentException("At least one CardType is required"));
            return;
        }

        Set<CardType> uniqueTypes = new LinkedHashSet<>();
        for (CardType type : cardTypes) {
            if (type != null) {
                uniqueTypes.add(type);
            }
        }
        if (uniqueTypes.isEmpty()) {
            callback.onError(new IllegalArgumentException("At least one valid CardType is required"));
            return;
        }

        note.setDeckId(note.getDeckId().trim());
        note.setWord(note.getWord().trim());
        note.setMeaning(note.getMeaning().trim());

        Timestamp now = Timestamp.now();
        if (note.getCreatedAt() == null) {
            note.setCreatedAt(now);
        }
        note.setUpdatedAt(now);

        List<Card> generatedCards = new ArrayList<>();
        for (CardType type : uniqueTypes) {
            Card card = new Card(
                    null,
                    "",
                    note.getDeckId(),
                    null,
                    type,
                    CardStatus.NEW,
                    null,
                    false,
                    0,
                    null,
                    now
            );
            generatedCards.add(card);
        }

        remoteDataSource.saveNoteWithCardsBatch(note, generatedCards, callback);
    }

    public void getNotesByDeck(String deckId, DataCallback<List<Note>> callback) {
        if (ValidationUtils.isBlank(deckId)) {
            callback.onError(new IllegalArgumentException("Deck ID must not be empty"));
            return;
        }
        remoteDataSource.getNotesByDeck(deckId.trim(), callback);
    }

    public void getNotesByDecks(List<String> deckIds, DataCallback<List<Note>> callback) {
        if (deckIds == null || deckIds.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String id : deckIds) {
            if (!ValidationUtils.isBlank(id)) {
                cleaned.add(id.trim());
            }
        }
        if (cleaned.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        remoteDataSource.getNotesByDecks(new ArrayList<>(cleaned), callback);
    }

    public void updateNote(Note note, DataCallback<Void> callback) {
        if (note == null || ValidationUtils.isBlank(note.getId())) {
            callback.onError(new IllegalArgumentException("Note ID must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(note.getWord())) {
            callback.onError(new IllegalArgumentException("Word must not be empty"));
            return;
        }
        if (ValidationUtils.isBlank(note.getMeaning())) {
            callback.onError(new IllegalArgumentException("Meaning must not be empty"));
            return;
        }
        note.setId(note.getId().trim());
        note.setWord(note.getWord().trim());
        note.setMeaning(note.getMeaning().trim());
        note.setUpdatedAt(Timestamp.now());
        remoteDataSource.updateNote(note, callback);
    }

    public void deleteNoteCascade(String noteId, DataCallback<Void> callback) {
        if (ValidationUtils.isBlank(noteId)) {
            callback.onError(new IllegalArgumentException("Note ID must not be empty"));
            return;
        }
        remoteDataSource.deleteNoteCascade(noteId.trim(), callback);
    }
}
