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

    private FirebaseFirestore firestore;

    public UserRemoteDataSource() {
        this(resolveFirestoreOrNull());
    }

    public UserRemoteDataSource(FirebaseFirestore firestore) {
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

    public void saveUserWithFlagsBatch(User user, List<Flag> defaultFlags, DataCallback<User> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        DocumentReference userRef;
        if (user.getId() != null && !user.getId().trim().isEmpty()) {
            userRef = db.collection(FirestoreCollections.USERS).document(user.getId().trim());
        } else {
            userRef = db.collection(FirestoreCollections.USERS).document();
        }
        String resolvedUserId = userRef.getId();
        user.setId(resolvedUserId);

        WriteBatch batch = db.batch();
        batch.set(userRef, user.toMap());

        if (defaultFlags != null) {
            for (Flag flag : defaultFlags) {
                flag.setUserId(resolvedUserId);
                DocumentReference flagRef;
                if (flag.getId() != null && !flag.getId().trim().isEmpty()) {
                    flagRef = db.collection(FirestoreCollections.FLAGS).document(flag.getId().trim());
                } else {
                    flagRef = db.collection(FirestoreCollections.FLAGS).document();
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
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        db.collection(FirestoreCollections.USERS)
                .document(userId)
                .get()
                .addOnSuccessListener(doc -> callback.onSuccess(User.fromDocument(doc)))
                .addOnFailureListener(callback::onError);
    }
}
