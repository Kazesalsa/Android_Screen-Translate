package com.dack.screentranslate.common.config;

/**
 * Hằng số lưu tên các Collection trên Cloud Firestore để tránh hardcode chuỗi.
 */
public final class FirestoreCollections {

    private FirestoreCollections() {
        // Ngăn khởi tạo instance
    }

    public static final String USERS = "users";
    public static final String FLAGS = "flags";
    public static final String DECKS = "decks";
    public static final String NOTES = "notes";
    public static final String CARDS = "cards";
}
