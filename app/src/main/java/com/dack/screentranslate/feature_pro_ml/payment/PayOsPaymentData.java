package com.dack.screentranslate.feature_pro_ml.payment;

import androidx.annotation.NonNull;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * DTO lưu thông tin giao dịch thanh toán VietQR trả về từ PayOS API v2.
 */
public class PayOsPaymentData {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    private final long orderCode;
    private final int amount;
    private final int amountPaid;
    private final String description;
    private final String checkoutUrl;
    private final String qrCode;
    private final String bin;
    private final String accountNumber;
    private final String accountName;
    private final String status;

    public PayOsPaymentData(long orderCode,
                            int amount,
                            int amountPaid,
                            @NonNull String description,
                            @NonNull String checkoutUrl,
                            @NonNull String qrCode,
                            @NonNull String bin,
                            @NonNull String accountNumber,
                            @NonNull String accountName,
                            @NonNull String status) {
        this.orderCode = orderCode;
        this.amount = amount;
        this.amountPaid = amountPaid;
        this.description = description;
        this.checkoutUrl = checkoutUrl;
        this.qrCode = qrCode;
        this.bin = bin;
        this.accountNumber = accountNumber;
        this.accountName = accountName;
        this.status = status;
    }

    public long getOrderCode() {
        return orderCode;
    }

    public int getAmount() {
        return amount;
    }

    public int getAmountPaid() {
        return amountPaid;
    }

    @NonNull
    public String getDescription() {
        return description;
    }

    @NonNull
    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    @NonNull
    public String getQrCode() {
        return qrCode;
    }

    @NonNull
    public String getBin() {
        return bin;
    }

    @NonNull
    public String getAccountNumber() {
        return accountNumber;
    }

    @NonNull
    public String getAccountName() {
        return accountName;
    }

    @NonNull
    public String getStatus() {
        return status;
    }

    public boolean isPaid() {
        return STATUS_PAID.equalsIgnoreCase(status);
    }

    public boolean isCancelledOrExpired() {
        return STATUS_CANCELLED.equalsIgnoreCase(status)
                || STATUS_EXPIRED.equalsIgnoreCase(status);
    }

    /**
     * Tạo URL ảnh mã VietQR động chuẩn NAPAS (img.vietqr.io) để hiển thị trực tiếp lên ImageView.
     */
    @NonNull
    public String buildVietQrImageUrl() {
        if (qrCode.startsWith("http://") || qrCode.startsWith("https://")) {
            return qrCode;
        }
        if (bin.isEmpty() || accountNumber.isEmpty()) {
            return "";
        }
        return "https://img.vietqr.io/image/"
                + bin + "-" + accountNumber + "-compact2.png"
                + "?amount=" + amount
                + "&addInfo=" + urlEncode(description)
                + "&accountName=" + urlEncode(accountName);
    }

    @NonNull
    private static String urlEncode(@NonNull String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }
}
