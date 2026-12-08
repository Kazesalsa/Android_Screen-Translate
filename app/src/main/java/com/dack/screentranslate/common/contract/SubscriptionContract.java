package com.dack.screentranslate.common.contract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Hợp đồng kiểm tra trạng thái gói Free/Pro dùng chung giữa các phân hệ
 * (TV1 Overlay, TV2 ML Kit / Trang chủ / Hồ sơ).
 */
public interface SubscriptionContract {

    /**
     * Callback trả kết quả khi đồng bộ trạng thái gói Pro từ Cloud Firestore.
     */
    interface StatusCallback {
        void onResult(boolean isPro);

        void onError(@NonNull Exception e);
    }

    /**
     * Kiểm tra người dùng hiện tại có đang sở hữu gói Pro còn hiệu lực hay không.
     */
    boolean isPro();

    /**
     * Kiểm tra một mã ngôn ngữ (ISO-639-1, ví dụ "en", "vi", "ja", "ko", "zh")
     * có được phép sử dụng với gói hiện tại hay không.
     * Gói Free mặc định chỉ dùng Tiếng Anh và Tiếng Việt; gói Pro mở khóa toàn bộ.
     */
    boolean isLanguageAllowed(@NonNull String langCode);

    /**
     * Đồng bộ lại trạng thái gói Pro mới nhất từ Cloud Firestore cho tài khoản đang đăng nhập.
     */
    void refreshStatus(@Nullable StatusCallback callback);
}
