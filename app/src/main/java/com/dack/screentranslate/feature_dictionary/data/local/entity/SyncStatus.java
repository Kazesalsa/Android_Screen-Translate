package com.dack.screentranslate.feature_dictionary.data.local.entity;

/**
 * Trạng thái đồng bộ cục bộ giữa Room DB và Cloud Firestore.
 */
public final class SyncStatus {

    /** Bản ghi đã đồng bộ khớp với Cloud Firestore. */
    public static final int SYNCED = 0;

    /** Bản ghi mới tạo hoặc chỉnh sửa cục bộ, đang chờ đẩy lên Cloud Firestore. */
    public static final int PENDING_UPSERT = 1;

    /** Bản ghi đã đánh dấu xóa cục bộ, đang chờ xóa trên Cloud Firestore. */
    public static final int PENDING_DELETE = 2;

    /** Thẻ Anki vừa được ôn tập SRS khi Offline, cần đẩy đầy đủ các trường SRS lên Cloud Firestore. */
    public static final int PENDING_SRS_REVIEW = 3;

    private SyncStatus() {
        // Ngăn khởi tạo instance
    }
}
