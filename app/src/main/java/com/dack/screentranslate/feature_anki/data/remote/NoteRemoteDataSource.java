package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Note;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NoteRemoteDataSource {

    private static final int WHERE_IN_LIMIT = 10;
    private static final int MAX_BATCH_OPERATIONS = 450;

    private FirebaseFirestore firestore;

    public NoteRemoteDataSource() {
        this(resolveFirestoreOrNull());
    }

    public NoteRemoteDataSource(FirebaseFirestore firestore) {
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

    public void saveNoteWithCardsBatch(Note note, List<Card> cards, DataCallback<Note> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        DocumentReference noteRef = db.collection(FirestoreCollections.NOTES).document();
        String noteId = noteRef.getId();
        note.setId(noteId);

        WriteBatch batch = db.batch();
        batch.set(noteRef, note.toMap());

        if (cards != null) {
            for (Card card : cards) {
                DocumentReference cardRef = db.collection(FirestoreCollections.CARDS).document();
                card.setId(cardRef.getId());
                card.setNoteId(noteId);
                card.setDeckId(note.getDeckId());
                batch.set(cardRef, card.toMap());
            }
        }

        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess(note))
                .addOnFailureListener(callback::onError);
    }

    public void getNotesByDeck(String deckId, DataCallback<List<Note>> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.NOTES)
                .whereEqualTo(Note.FIELD_DECK_ID, deckId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<Note> notes = new ArrayList<>();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Note note = Note.fromDocument(doc);
                        if (note != null) {
                            notes.add(note);
                        }
                    }
                    callback.onSuccess(notes);
                })
                .addOnFailureListener(callback::onError);
    }

    public void getNotesByDecks(List<String> deckIds, DataCallback<List<Note>> callback) {
        if (deckIds == null || deckIds.isEmpty()) {
            callback.onSuccess(new ArrayList<>());
            return;
        }
        if (requireFirestore(callback) == null) {
            return;
        }
        List<Note> accumulated = new ArrayList<>();
        fetchNotesByDeckChunk(deckIds, 0, accumulated, callback);
    }

    public void updateNote(Note note, DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put(Note.FIELD_WORD, note.getWord());
        updates.put(Note.FIELD_PHONETIC, note.getPhonetic());
        updates.put(Note.FIELD_PART_OF_SPEECH, note.getPartOfSpeech());
        updates.put(Note.FIELD_MEANING, note.getMeaning());
        updates.put(Note.FIELD_EXAMPLE_SENTENCE, note.getExampleSentence());
        updates.put(Note.FIELD_EXAMPLE_MEANING, note.getExampleMeaning());
        updates.put(Note.FIELD_AUDIO_URL, note.getAudioUrl());
        updates.put(Note.FIELD_IMAGE_URL, note.getImageUrl());
        updates.put(Note.FIELD_UPDATED_AT, note.getUpdatedAt());

        db.collection(FirestoreCollections.NOTES)
                .document(note.getId())
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void deleteNoteCascade(String noteId, DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_NOTE_ID, noteId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<DocumentSnapshot> cardDocs = querySnapshot.getDocuments();
                    DocumentReference noteRef = db.collection(FirestoreCollections.NOTES).document(noteId);

                    if (cardDocs.size() <= MAX_BATCH_OPERATIONS) {
                        WriteBatch batch = db.batch();
                        for (DocumentSnapshot cardDoc : cardDocs) {
                            batch.delete(cardDoc.getReference());
                        }
                        batch.delete(noteRef);
                        batch.commit()
                                .addOnSuccessListener(unused -> callback.onSuccess(null))
                                .addOnFailureListener(callback::onError);
                    } else {
                        commitCascadeDeleteChunks(cardDocs, 0, noteRef, callback);
                    }
                })
                .addOnFailureListener(callback::onError);
    }

    private void fetchNotesByDeckChunk(List<String> deckIds,
                                       int startIndex,
                                       List<Note> accumulated,
                                       DataCallback<List<Note>> callback) {
        if (startIndex >= deckIds.size()) {
            callback.onSuccess(accumulated);
            return;
        }
        int endIndex = Math.min(startIndex + WHERE_IN_LIMIT, deckIds.size());
        List<String> chunk = deckIds.subList(startIndex, endIndex);

        firestore.collection(FirestoreCollections.NOTES)
                .whereIn(Note.FIELD_DECK_ID, chunk)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Note note = Note.fromDocument(doc);
                        if (note != null) {
                            accumulated.add(note);
                        }
                    }
                    fetchNotesByDeckChunk(deckIds, endIndex, accumulated, callback);
                })
                .addOnFailureListener(callback::onError);
    }

    private void commitCascadeDeleteChunks(List<DocumentSnapshot> cardDocs,
                                           int startIndex,
                                           DocumentReference noteRef,
                                           DataCallback<Void> callback) {
        int endIndex = Math.min(startIndex + MAX_BATCH_OPERATIONS, cardDocs.size());
        WriteBatch batch = firestore.batch();
        for (int i = startIndex; i < endIndex; i++) {
            batch.delete(cardDocs.get(i).getReference());
        }
        boolean isLastChunk = endIndex >= cardDocs.size();
        if (isLastChunk) {
            batch.delete(noteRef);
        }
        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isLastChunk) {
                        callback.onSuccess(null);
                    } else {
                        commitCascadeDeleteChunks(cardDocs, endIndex, noteRef, callback);
                    }
                })
                .addOnFailureListener(callback::onError);
    }
}
