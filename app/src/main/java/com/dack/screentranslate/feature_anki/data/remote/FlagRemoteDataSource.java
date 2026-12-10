package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Card;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class FlagRemoteDataSource {

    private static final int MAX_BATCH_OPERATIONS = 450;

    private final FirebaseFirestore firestore;

    public FlagRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public FlagRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    public void getFlagsByUser(String userId, DataCallback<List<Flag>> callback) {
        firestore.collection(FirestoreCollections.FLAGS)
                .whereEqualTo(Flag.FIELD_USER_ID, userId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<Flag> flags = new ArrayList<>();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Flag flag = Flag.fromDocument(doc);
                        if (flag != null) {
                            flags.add(flag);
                        }
                    }
                    callback.onSuccess(flags);
                })
                .addOnFailureListener(callback::onError);
    }

    public void createFlag(Flag flag, DataCallback<Flag> callback) {
        DocumentReference docRef = firestore.collection(FirestoreCollections.FLAGS).document();
        flag.setId(docRef.getId());
        docRef.set(flag.toMap())
                .addOnSuccessListener(unused -> callback.onSuccess(flag))
                .addOnFailureListener(callback::onError);
    }

    public void updateFlag(Flag flag, DataCallback<Void> callback) {
        Map<String, Object> updates = new HashMap<>();
        updates.put(Flag.FIELD_NAME, flag.getName());
        updates.put(Flag.FIELD_COLOR_CODE, flag.getColorCode());
        updates.put(Flag.FIELD_DESCRIPTION, flag.getDescription());

        firestore.collection(FirestoreCollections.FLAGS)
                .document(flag.getId())
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void deleteFlag(String flagId, DataCallback<Void> callback) {
        firestore.collection(FirestoreCollections.CARDS)
                .whereEqualTo(Card.FIELD_FLAG_ID, flagId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    List<DocumentSnapshot> cardDocs = querySnapshot.getDocuments();
                    DocumentReference flagRef = firestore.collection(FirestoreCollections.FLAGS).document(flagId);

                    if (cardDocs.size() <= MAX_BATCH_OPERATIONS) {
                        WriteBatch batch = firestore.batch();
                        for (DocumentSnapshot cardDoc : cardDocs) {
                            batch.update(cardDoc.getReference(), Card.FIELD_FLAG_ID, null);
                        }
                        batch.delete(flagRef);
                        batch.commit()
                                .addOnSuccessListener(unused -> callback.onSuccess(null))
                                .addOnFailureListener(callback::onError);
                    } else {
                        commitCardUnlinkChunks(cardDocs, 0, flagRef, callback);
                    }
                })
                .addOnFailureListener(callback::onError);
    }

    private void commitCardUnlinkChunks(List<DocumentSnapshot> cardDocs,
                                        int startIndex,
                                        DocumentReference flagRef,
                                        DataCallback<Void> callback) {
        int endIndex = Math.min(startIndex + MAX_BATCH_OPERATIONS, cardDocs.size());
        WriteBatch batch = firestore.batch();
        for (int i = startIndex; i < endIndex; i++) {
            batch.update(cardDocs.get(i).getReference(), Card.FIELD_FLAG_ID, null);
        }
        boolean isLastChunk = endIndex >= cardDocs.size();
        if (isLastChunk) {
            batch.delete(flagRef);
        }
        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isLastChunk) {
                        callback.onSuccess(null);
                    } else {
                        commitCardUnlinkChunks(cardDocs, endIndex, flagRef, callback);
                    }
                })
                .addOnFailureListener(callback::onError);
    }
}
