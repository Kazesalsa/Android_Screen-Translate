package com.dack.screentranslate.feature_pro_ml.payment;

import androidx.annotation.NonNull;

import com.dack.screentranslate.BuildConfig;

/**
 * Cấu hình kết nối cổng thanh toán VietQR động PayOS (API v2).
 * <p>
 * 3 khóa bí mật được đọc từ {@code local.properties} thông qua {@link BuildConfig}
 * (file {@code local.properties} nằm trong {@code .gitignore}, không bị đẩy lên GitHub).
 */
public final class PayOsConfig {

    public static final String API_BASE_URL = "https://api-merchant.payos.vn/v2/payment-requests";

    /**
     * PayOS bắt buộc returnUrl và cancelUrl phải là URL http/https hợp lệ.
     */
    public static final String RETURN_URL = "https://github.com/Kazesalsa/Android_Screen-Translate?payment=success";
    public static final String CANCEL_URL = "https://github.com/Kazesalsa/Android_Screen-Translate?payment=cancel";

    private PayOsConfig() {
        // Ngăn khởi tạo instance
    }

    @NonNull
    public static String getClientId() {
        return BuildConfig.PAYOS_CLIENT_ID != null ? BuildConfig.PAYOS_CLIENT_ID.trim() : "";
    }

    @NonNull
    public static String getApiKey() {
        return BuildConfig.PAYOS_API_KEY != null ? BuildConfig.PAYOS_API_KEY.trim() : "";
    }

    @NonNull
    public static String getChecksumKey() {
        return BuildConfig.PAYOS_CHECKSUM_KEY != null ? BuildConfig.PAYOS_CHECKSUM_KEY.trim() : "";
    }

    /**
     * Kiểm tra đã cấu hình đủ 3 khóa PayOS trong {@code local.properties} hay chưa.
     */
    public static boolean isConfigured() {
        return !getClientId().isEmpty()
                && !getApiKey().isEmpty()
                && !getChecksumKey().isEmpty();
    }
}
