package com.dack.screentranslate.common.config;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.PersistentCacheSettings;

/**
 * Lớp cấu hình kết nối Firebase (Singleton).
 * Cung cấp instance của FirebaseFirestore (đã bật offline persistence / local cache)
 * và FirebaseAuth, cùng các phương thức kiểm tra khả dụng an toàn khi build Offline không có google-services.json.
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
     * Kiểm tra nhanh Firebase đã được cấu hình (có google-services.json) hay chưa mà không ném ngoại lệ.
     */
    public static boolean isAvailable(@Nullable Context context) {
        try {
            if (context != null) {
                return !FirebaseApp.getApps(context.getApplicationContext()).isEmpty();
            }
            FirebaseApp.getInstance();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    public static FirebaseConfig getInstanceOrNull(@Nullable Context context) {
        if (!isAvailable(context)) {
            return null;
        }
        try {
            return getInstance();
        } catch (RuntimeException e) {
            return null;
        }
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
