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
                DocumentReference flagRef = resolveFlagRef(db, resolvedUserId, flag);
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

    public void updateDailyLimits(String userId,
                                  int dailyNewLimit,
                                  int dailyReviewLimit,
                                  DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        Map<String, Object> updates = new HashMap<>();
        updates.put(User.FIELD_DAILY_NEW_LIMIT, dailyNewLimit);
        updates.put(User.FIELD_DAILY_REVIEW_LIMIT, dailyReviewLimit);
        updates.put(User.FIELD_UPDATED_AT, Timestamp.now());

        db.collection(FirestoreCollections.USERS)
                .document(userId)
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    public void updateSrsConfig(String userId,
                                com.dack.screentranslate.feature_anki.srs.SrsConfig config,
                                DataCallback<Void> callback) {
        FirebaseFirestore db = requireFirestore(callback);
        if (db == null) {
            return;
        }
        com.dack.screentranslate.feature_anki.srs.SrsConfig resolved =
                config != null ? config : com.dack.screentranslate.feature_anki.srs.SrsConfig.standard();
        Map<String, Object> updates = new HashMap<>();
        updates.put(User.FIELD_SRS_PACE_PRESET, resolved.getPreset().getKey());
        updates.put(User.FIELD_SRS_HARD_DAYS, resolved.getHardDays());
        updates.put(User.FIELD_SRS_MEDIUM_DAYS, resolved.getMediumDays());
        updates.put(User.FIELD_SRS_EASY_DAYS, resolved.getEasyDays());
        updates.put(User.FIELD_SRS_INTERVAL_MODIFIER, resolved.getIntervalModifier());
        updates.put(User.FIELD_SRS_MAX_INTERVAL_DAYS, resolved.getMaxIntervalDays());
        updates.put(User.FIELD_UPDATED_AT, Timestamp.now());

        db.collection(FirestoreCollections.USERS)
                .document(userId)
                .update(updates)
                .addOnSuccessListener(unused -> callback.onSuccess(null))
                .addOnFailureListener(callback::onError);
    }

    private DocumentReference resolveFlagRef(FirebaseFirestore db, String userId, Flag flag) {
        if (flag.getId() != null && !flag.getId().trim().isEmpty()) {
            return db.collection(FirestoreCollections.FLAGS).document(flag.getId().trim());
        }
        if (flag.isSystemDefault() && flag.getName() != null && !flag.getName().trim().isEmpty()) {
            String key = flag.getName().trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            String deterministicId = userId + "_default_" + key;
            return db.collection(FirestoreCollections.FLAGS).document(deterministicId);
        }
        return db.collection(FirestoreCollections.FLAGS).document();
    }
}
