package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.List;

public class UserRemoteDataSource {

    private final FirebaseFirestore firestore;

    public UserRemoteDataSource() {
        this(FirebaseConfig.getInstance().getFirestore());
    }

    public UserRemoteDataSource(FirebaseFirestore firestore) {
        this.firestore = firestore;
    }

    public void saveUserWithFlagsBatch(User user, List<Flag> defaultFlags, DataCallback<User> callback) {
        DocumentReference userRef;
        if (user.getId() != null && !user.getId().trim().isEmpty()) {
            userRef = firestore.collection(FirestoreCollections.USERS).document(user.getId().trim());
        } else {
            userRef = firestore.collection(FirestoreCollections.USERS).document();
        }
        String resolvedUserId = userRef.getId();
        user.setId(resolvedUserId);

        WriteBatch batch = firestore.batch();
        batch.set(userRef, user.toMap());

        if (defaultFlags != null) {
            for (Flag flag : defaultFlags) {
                flag.setUserId(resolvedUserId);
                DocumentReference flagRef;
                if (flag.getId() != null && !flag.getId().trim().isEmpty()) {
                    flagRef = firestore.collection(FirestoreCollections.FLAGS).document(flag.getId().trim());
                } else {
                    flagRef = firestore.collection(FirestoreCollections.FLAGS).document();
                }
                flag.setId(flagRef.getId());
                batch.set(flagRef, flag.toMap());
            }
        }

        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess(user))
                .addOnFailureListener(callback::onError);
    }

    public void getUserById(String userId, DataCallback<User> callback) {
        firestore.collection(FirestoreCollections.USERS)
                .document(userId)
                .get()
                .addOnSuccessListener(doc -> callback.onSuccess(User.fromDocument(doc)))
                .addOnFailureListener(callback::onError);
    }
}
