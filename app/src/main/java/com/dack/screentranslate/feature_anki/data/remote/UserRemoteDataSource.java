package com.dack.screentranslate.feature_anki.data.remote;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.config.FirestoreCollections;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
                DocumentReference flagRef = resolveFlagRef(resolvedUserId, flag);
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

    public void updateDailyLimits(String userId,
                                  int dailyNewLimit,
                                  int dailyReviewLimit,
                                  DataCallback<Void> callback) {
        Map<String, Object> updates = new HashMap<>();
        updates.put(User.FIELD_DAILY_NEW_LIMIT, dailyNewLimit);
        updates.put(User.FIELD_DAILY_REVIEW_LIMIT, dailyReviewLimit);
        updates.put(User.FIELD_UPDATED_AT, Timestamp.now());

        firestore.collection(FirestoreCollections.USERS)
                .document(userId)
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    private DocumentReference resolveFlagRef(String userId, Flag flag) {
        if (flag.getId() != null && !flag.getId().trim().isEmpty()) {
            return firestore.collection(FirestoreCollections.FLAGS).document(flag.getId().trim());
        }
        if (flag.isSystemDefault() && flag.getName() != null && !flag.getName().trim().isEmpty()) {
            String key = flag.getName().trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            String deterministicId = userId + "_default_" + key;
            return firestore.collection(FirestoreCollections.FLAGS).document(deterministicId);
        }
        return firestore.collection(FirestoreCollections.FLAGS).document();
    }
}
