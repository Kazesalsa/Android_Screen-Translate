package com.dack.screentranslate.feature_pro_ml.payment;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Dịch vụ giao tiếp trực tiếp với cổng thanh toán PayOS API v2 (HTTPS thuần bằng {@link HttpURLConnection}).
 * <p>
 * Quy trình gồm 3 bước chính:
 * <ol>
 *     <li>Tạo link/mã VietQR: ký HMAC-SHA256 và gọi {@code POST /v2/payment-requests}.</li>
 *     <li>Kiểm tra trạng thái thanh toán: gọi {@code GET /v2/payment-requests/{orderCode}} để polling
 *         tự động mỗi 3 giây (không cần dựng backend webhook riêng).</li>
 *     <li>Hủy link khi người dùng không muốn thanh toán nữa: {@code POST /v2/payment-requests/{orderCode}/cancel}.</li>
 * </ol>
 */
public class PayOsPaymentService {

    private static final int TIMEOUT_MS = 15_000;
    private static final int MAX_DESCRIPTION_LENGTH = 25;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface PaymentCallback {
        void onSuccess(@NonNull PayOsPaymentData data);

        void onError(@NonNull Exception e);
    }

    public interface CancelCallback {
        void onComplete(boolean success);
    }

    public interface QrBitmapCallback {
        void onSuccess(@NonNull Bitmap bitmap);

        void onError(@NonNull Exception e);
    }

    /**
     * Tính chữ ký bảo mật HMAC-SHA256 đúng theo chuẩn PayOS v2.
     * Thứ tự tham số bắt buộc sắp xếp theo bảng chữ cái:
     * {@code amount=...&cancelUrl=...&description=...&orderCode=...&returnUrl=...}
     */
    @NonNull
    public static String createSignature(int amount,
                                         @NonNull String cancelUrl,
                                         @NonNull String description,
                                         long orderCode,
                                         @NonNull String returnUrl,
                                         @NonNull String checksumKey) throws Exception {
        String rawData = "amount=" + amount
                + "&cancelUrl=" + cancelUrl
                + "&description=" + description
                + "&orderCode=" + orderCode
                + "&returnUrl=" + returnUrl;

        Mac hmacSha256 = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKey = new SecretKeySpec(
                checksumKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        hmacSha256.init(secretKey);

        byte[] hashBytes = hmacSha256.doFinal(rawData.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexBuilder = new StringBuilder(hashBytes.length * 2);
        for (byte b : hashBytes) {
            hexBuilder.append(String.format(Locale.ROOT, "%02x", b));
        }
        return hexBuilder.toString();
    }

    /**
     * Chuẩn hóa nội dung chuyển khoản không dấu, tối đa 25 ký tự theo quy định của PayOS.
     */
    @NonNull
    public static String sanitizeDescription(@Nullable String rawDescription) {
        if (rawDescription == null || rawDescription.trim().isEmpty()) {
            return "Nang cap Pro";
        }
        String decomposed = Normalizer.normalize(rawDescription, Normalizer.Form.NFD);
        String noAccent = decomposed
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .replaceAll("[^A-Za-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .trim();

        if (noAccent.isEmpty()) {
            return "Nang cap Pro";
        }
        if (noAccent.length() > MAX_DESCRIPTION_LENGTH) {
            return noAccent.substring(0, MAX_DESCRIPTION_LENGTH).trim();
        }
        return noAccent;
    }

    /**
     * Sinh mã đơn hàng số nguyên dương duy nhất hợp lệ với PayOS (tối đa 12 chữ số).
     */
    public static long generateOrderCode() {
        long timePart = System.currentTimeMillis() % 1_000_000_000L;
        if (timePart <= 0) {
            timePart = 1L;
        }
        int randomPart = 100 + RANDOM.nextInt(900);
        return timePart * 1000L + randomPart;
    }

    /**
     * Gọi API tạo link thanh toán & mã VietQR động trên PayOS.
     */
    public void createPaymentLink(int amount,
                                  @NonNull String rawDescription,
                                  @NonNull PaymentCallback callback) {
        if (!PayOsConfig.isConfigured()) {
            postError(callback, new IllegalStateException(
                    "Chưa cấu hình PAYOS_CLIENT_ID / PAYOS_API_KEY / PAYOS_CHECKSUM_KEY trong local.properties"));
            return;
        }
        if (amount < 1000) {
            postError(callback, new IllegalArgumentException("Số tiền thanh toán tối thiểu là 1.000đ."));
            return;
        }

        executor.execute(() -> {
            try {
                long orderCode = generateOrderCode();
                String description = sanitizeDescription(rawDescription);
                String returnUrl = PayOsConfig.RETURN_URL;
                String cancelUrl = PayOsConfig.CANCEL_URL;

                String signature = createSignature(
                        amount, cancelUrl, description, orderCode, returnUrl, PayOsConfig.getChecksumKey());

                JSONObject payload = new JSONObject();
                payload.put("orderCode", orderCode);
                payload.put("amount", amount);
                payload.put("description", description);
                payload.put("returnUrl", returnUrl);
                payload.put("cancelUrl", cancelUrl);
                payload.put("signature", signature);

                JSONObject root = sendJsonRequest("POST", PayOsConfig.API_BASE_URL, payload.toString());
                String code = optStringSafe(root, "code");
                if (!"00".equals(code)) {
                    String desc = optStringSafe(root, "desc");
                    throw new IllegalStateException("PayOS từ chối yêu cầu (" + code + "): " + desc);
                }

                JSONObject data = root.optJSONObject("data");
                if (data == null) {
                    throw new IllegalStateException("Phản hồi PayOS không chứa trường data.");
                }

                PayOsPaymentData result = parsePaymentData(data, orderCode, amount, description);
                postSuccess(callback, result);
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    /**
     * Kiểm tra trạng thái thanh toán thực tế của đơn hàng từ PayOS ({@code PENDING}, {@code PAID}, {@code CANCELLED}...).
     */
    public void checkPaymentStatus(long orderCode, @NonNull PaymentCallback callback) {
        if (!PayOsConfig.isConfigured()) {
            postError(callback, new IllegalStateException("Chưa cấu hình khóa PayOS."));
            return;
        }

        executor.execute(() -> {
            try {
                String url = PayOsConfig.API_BASE_URL + "/" + orderCode;
                JSONObject root = sendJsonRequest("GET", url, null);
                String code = optStringSafe(root, "code");
                if (!"00".equals(code)) {
                    String desc = optStringSafe(root, "desc");
                    throw new IllegalStateException("Không thể kiểm tra đơn hàng (" + code + "): " + desc);
                }

                JSONObject data = root.optJSONObject("data");
                if (data == null) {
                    throw new IllegalStateException("Phản hồi PayOS không chứa thông tin đơn hàng.");
                }

                PayOsPaymentData result = parsePaymentData(data, orderCode, 0, "");
                postSuccess(callback, result);
            } catch (Exception e) {
                postError(callback, e);
            }
        });
    }

    /**
     * Hủy link thanh toán đang chờ trên PayOS khi người dùng bấm Hủy.
     */
    public void cancelPaymentLink(long orderCode,
                                  @NonNull String reason,
                                  @Nullable CancelCallback callback) {
        if (!PayOsConfig.isConfigured()) {
            if (callback != null) {
                mainHandler.post(() -> callback.onComplete(false));
            }
            return;
        }

        executor.execute(() -> {
            boolean ok = false;
            try {
                JSONObject payload = new JSONObject();
                payload.put("cancellationReason", reason);
                String url = PayOsConfig.API_BASE_URL + "/" + orderCode + "/cancel";
                JSONObject root = sendJsonRequest("POST", url, payload.toString());
                ok = "00".equals(optStringSafe(root, "code"));
            } catch (Exception ignored) {
                ok = false;
            }
            if (callback != null) {
                final boolean result = ok;
                mainHandler.post(() -> callback.onComplete(result));
            }
        });
    }

    /**
     * Tải ảnh mã VietQR PNG về dưới dạng {@link Bitmap} trên luồng nền (không cần thư viện ngoài).
     */
    public void loadQrBitmap(@NonNull String imageUrl, @NonNull QrBitmapCallback callback) {
        if (imageUrl.trim().isEmpty()) {
            mainHandler.post(() -> callback.onError(new IllegalArgumentException("URL ảnh VietQR rỗng.")));
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(imageUrl).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);

                int statusCode = conn.getResponseCode();
                if (statusCode < 200 || statusCode >= 300) {
                    throw new IllegalStateException("Tải ảnh QR thất bại (HTTP " + statusCode + ")");
                }

                try (InputStream is = conn.getInputStream()) {
                    Bitmap bitmap = BitmapFactory.decodeStream(is);
                    if (bitmap == null) {
                        throw new IllegalStateException("Không thể giải mã ảnh VietQR.");
                    }
                    mainHandler.post(() -> callback.onSuccess(bitmap));
                }
            } catch (Exception e) {
                mainHandler.post(() -> callback.onError(e));
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    /**
     * Giải phóng luồng nền khi đóng màn hình thanh toán.
     */
    public void shutdown() {
        executor.shutdownNow();
    }

    @NonNull
    private JSONObject sendJsonRequest(@NonNull String method,
                                       @NonNull String urlString,
                                       @Nullable String jsonBody) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlString).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("x-client-id", PayOsConfig.getClientId());
            conn.setRequestProperty("x-api-key", PayOsConfig.getApiKey());
            conn.setRequestProperty("Accept", "application/json");

            if (jsonBody != null) {
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setDoOutput(true);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                }
            }

            int responseCode = conn.getResponseCode();
            InputStream stream = (responseCode >= 400) ? conn.getErrorStream() : conn.getInputStream();
            if (stream == null) {
                throw new IllegalStateException("PayOS không trả dữ liệu (HTTP " + responseCode + ")");
            }

            StringBuilder responseText = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    responseText.append(line);
                }
            }

            return new JSONObject(responseText.toString());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @NonNull
    private PayOsPaymentData parsePaymentData(@NonNull JSONObject data,
                                              long fallbackOrderCode,
                                              int fallbackAmount,
                                              @NonNull String fallbackDescription) {
        long orderCode = data.optLong("orderCode", fallbackOrderCode);
        int amount = data.optInt("amount", fallbackAmount);
        int amountPaid = data.optInt("amountPaid", 0);
        String description = optStringSafe(data, "description");
        if (description.isEmpty()) {
            description = fallbackDescription;
        }
        String checkoutUrl = optStringSafe(data, "checkoutUrl");
        String qrCode = optStringSafe(data, "qrCode");
        String bin = optStringSafe(data, "bin");
        String accountNumber = optStringSafe(data, "accountNumber");
        String accountName = optStringSafe(data, "accountName");
        String status = optStringSafe(data, "status");
        if (status.isEmpty()) {
            status = PayOsPaymentData.STATUS_PENDING;
        }

        return new PayOsPaymentData(
                orderCode, amount, amountPaid, description,
                checkoutUrl, qrCode, bin, accountNumber, accountName, status
        );
    }

    @NonNull
    private static String optStringSafe(@NonNull JSONObject obj, @NonNull String key) {
        return obj.isNull(key) ? "" : obj.optString(key, "");
    }

    private void postSuccess(@NonNull PaymentCallback callback, @NonNull PayOsPaymentData data) {
        mainHandler.post(() -> callback.onSuccess(data));
    }

    private void postError(@NonNull PaymentCallback callback, @NonNull Exception e) {
        mainHandler.post(() -> callback.onError(e));
    }
}
