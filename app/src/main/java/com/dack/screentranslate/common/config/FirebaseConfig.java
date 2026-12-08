package com.dack.screentranslate.common.config;

import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.PersistentCacheSettings;

/**
 * Lớp cấu hình kết nối Firebase (Singleton).
 * Cung cấp instance của FirebaseFirestore (đã bật offline persistence / local cache)
 * và FirebaseAuth, cùng các phương thức truy cập nhanh tới 5 Collection chính.
 */
public final class FirebaseConfig {

    private static final String TAG = "FirebaseConfig";

    private static volatile FirebaseConfig instance;

    private final FirebaseFirestore firestore;
    private final FirebaseAuth firebaseAuth;

    private FirebaseConfig() {
        this.firestore = FirebaseFirestore.getInstance();
        configureFirestoreOfflineCache(this.firestore);
        this.firebaseAuth = FirebaseAuth.getInstance();
    }

    /**
     * Lấy Singleton instance (thread-safe double-checked locking).
     */
    @NonNull
    public static FirebaseConfig getInstance() {
        if (instance == null) {
            synchronized (FirebaseConfig.class) {
                if (instance == null) {
                    instance = new FirebaseConfig();
                }
            }
        }
        return instance;
    }

    /**
     * Bật cơ chế lưu trữ offline (local persistent cache) cho Cloud Firestore.
     * Bắt IllegalStateException đề phòng trường hợp Firestore đã được sử dụng trước khi setSettings.
     */
    private void configureFirestoreOfflineCache(@NonNull FirebaseFirestore db) {
        try {
            PersistentCacheSettings cacheSettings = PersistentCacheSettings.newBuilder()
                    .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                    .build();

            FirebaseFirestoreSettings settings = new FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(cacheSettings)
                    .build();

            db.setFirestoreSettings(settings);
        } catch (IllegalStateException e) {
            Log.w(TAG, "Firestore settings were already applied before FirebaseConfig initialization.", e);
        }
    }

    @NonNull
    public FirebaseFirestore getFirestore() {
        return firestore;
    }

    @NonNull
    public FirebaseAuth getAuth() {
        return firebaseAuth;
    }

    @NonNull
    public CollectionReference getUsersCollection() {
        return firestore.collection(FirestoreCollections.USERS);
    }

    @NonNull
    public CollectionReference getFlagsCollection() {
        return firestore.collection(FirestoreCollections.FLAGS);
    }

    @NonNull
    public CollectionReference getDecksCollection() {
        return firestore.collection(FirestoreCollections.DECKS);
    }

    @NonNull
    public CollectionReference getNotesCollection() {
        return firestore.collection(FirestoreCollections.NOTES);
    }

    @NonNull
    public CollectionReference getCardsCollection() {
        return firestore.collection(FirestoreCollections.CARDS);
    }
}
