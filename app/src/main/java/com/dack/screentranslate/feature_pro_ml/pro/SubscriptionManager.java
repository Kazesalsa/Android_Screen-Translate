package com.dack.screentranslate.feature_pro_ml.pro;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Quản lý trạng thái gói Free / Pro của người dùng.
 * <p>
 * Lưu cache cục bộ bằng {@link SharedPreferences} để kiểm tra tức thì (kể cả khi offline),
 * đồng thời đồng bộ lên Cloud Firestore (collection {@code users} và lịch sử {@code payments})
 * sau khi thanh toán thành công qua PayOS.
 */
public class SubscriptionManager implements SubscriptionContract {

    private static final String TAG = "SubscriptionManager";

    private static final String PREFS_NAME = "screen_translate_subscription";
    private static final String KEY_IS_PRO = "is_pro";
    private static final String KEY_PLAN_CODE = "pro_plan";
    private static final String KEY_EXPIRES_AT = "pro_expires_at";
    private static final String KEY_LAST_ORDER_CODE = "last_order_code";
    private static final String KEY_PENDING_SYNC = "pro_pending_sync";
    private static final String KEY_PENDING_SYNC_AMOUNT = "pro_pending_sync_amount";

    public static final String COLLECTION_PAYMENTS = "payments";
    public static final String FIELD_IS_PRO = "is_pro";
    public static final String FIELD_PRO_PLAN = "pro_plan";
    public static final String FIELD_PRO_EXPIRES_AT = "pro_expires_at";
    public static final String FIELD_LAST_ORDER_CODE = "last_order_code";

    /**
     * Ngôn ngữ miễn phí mặc định (Tiếng Anh và Tiếng Việt).
     */
    private static final Set<String> FREE_LANGUAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("en", "vi"))
    );

    private static volatile SubscriptionManager instance;

    private final SharedPreferences prefs;

    private SubscriptionManager(@NonNull Context appContext) {
        this.prefs = appContext.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    @NonNull
    public static SubscriptionManager getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (SubscriptionManager.class) {
                if (instance == null) {
                    instance = new SubscriptionManager(context);
                }
            }
        }
        return instance;
    }

    /**
     * Kiểm tra gói Pro có đang hoạt động và chưa hết hạn tại thời điểm {@code nowMillis} hay không.
     * Quy ước: {@code expiresAtMillis <= 0} là gói vĩnh viễn (không hết hạn).
     */
    public static boolean isSubscriptionActive(boolean isProFlag, long expiresAtMillis, long nowMillis) {
        if (!isProFlag) {
            return false;
        }
        return expiresAtMillis <= 0L || expiresAtMillis > nowMillis;
    }

    /**
     * Tính thời điểm hết hạn mới khi kích hoạt hoặc gia hạn gói Pro.
     * Nếu người dùng đang sở hữu gói vĩnh viễn ({@code currentlyActivePro && currentExpiresAtMillis <= 0}),
     * luôn giữ nguyên trạng thái vĩnh viễn ({@code 0L}) thay vì hạ xuống gói có thời hạn.
     */
    public static long computeNextExpiresAtMillis(boolean currentlyActivePro,
                                                  long currentExpiresAtMillis,
                                                  long nowMillis,
                                                  int durationDays) {
        if (durationDays <= 0) {
            return 0L;
        }
        if (currentlyActivePro && currentExpiresAtMillis <= 0L) {
            return 0L;
        }
        long baseTime = currentlyActivePro
                ? Math.max(nowMillis, currentExpiresAtMillis)
                : nowMillis;
        return baseTime + TimeUnit.DAYS.toMillis(durationDays);
    }

    /**
     * Kiểm tra quyền sử dụng ngôn ngữ theo hạng tài khoản (hàm thuần để dễ viết Unit Test).
     */
    public static boolean isLanguageAllowedForTier(boolean isPro, @Nullable String langCode) {
        if (langCode == null || langCode.trim().isEmpty()) {
            return false;
        }
        if (isPro) {
            return true;
        }
        String normalized = langCode.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        int dashIndex = normalized.indexOf('-');
        String baseCode = dashIndex > 0 ? normalized.substring(0, dashIndex) : normalized;
        return FREE_LANGUAGES.contains(baseCode);
    }

    @Override
    public boolean isPro() {
        boolean flag = prefs.getBoolean(KEY_IS_PRO, false);
        long expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L);
        return isSubscriptionActive(flag, expiresAt, System.currentTimeMillis());
    }

    @Override
    public boolean isLanguageAllowed(@NonNull String langCode) {
        return isLanguageAllowedForTier(isPro(), langCode);
    }

    @NonNull
    public String getPlanCode() {
        return prefs.getString(KEY_PLAN_CODE, "FREE");
    }

    public long getExpiresAtMillis() {
        return prefs.getLong(KEY_EXPIRES_AT, 0L);
    }

    public long getLastOrderCode() {
        return prefs.getLong(KEY_LAST_ORDER_CODE, 0L);
    }

    /**
     * Kích hoạt gói Pro ngay sau khi PayOS xác nhận thanh toán {@code PAID}.
     * Lưu ngay vào SharedPreferences và đồng bộ lên Firestore ({@code users} + {@code payments}).
     */
    public void activatePro(@NonNull String planCode,
                            long orderCode,
                            int amountVnd,
                            int durationDays,
                            @Nullable StatusCallback callback) {
        long now = System.currentTimeMillis();
        long newExpiresAt = computeNextExpiresAtMillis(
                isPro(),
                getExpiresAtMillis(),
                now,
                durationDays
        );

        saveLocalWithPendingSync(true, planCode, newExpiresAt, orderCode, true, amountVnd);
        syncUpgradeToFirestore(planCode, orderCode, amountVnd, newExpiresAt, callback);
    }

    @Override
    public void refreshStatus(@Nullable StatusCallback callback) {
        try {
            FirebaseConfig config = FirebaseConfig.getInstance();
            FirebaseUser currentUser = config.getAuth().getCurrentUser();
            if (currentUser == null) {
                if (callback != null) {
                    callback.onResult(isPro());
                }
                return;
            }

            // Nếu có đơn thanh toán Pro cục bộ chưa kịp đẩy lên Firestore (ví dụ mua khi chưa đăng nhập
            // hoặc khi rớt mạng Firestore), ưu tiên đồng bộ ngược lên tài khoản thay vì bị ghi đè về FREE.
            if (prefs.getBoolean(KEY_PENDING_SYNC, false) && isPro()) {
                syncUpgradeToFirestore(
                        getPlanCode(),
                        getLastOrderCode(),
                        prefs.getInt(KEY_PENDING_SYNC_AMOUNT, 0),
                        getExpiresAtMillis(),
                        callback
                );
                return;
            }

            config.getUsersCollection()
                    .document(currentUser.getUid())
                    .get()
                    .addOnSuccessListener(snapshot -> {
                        if (snapshot.exists()) {
                            Boolean isProRemote = snapshot.getBoolean(FIELD_IS_PRO);
                            String planRemote = snapshot.getString(FIELD_PRO_PLAN);
                            Long expiresRemote = snapshot.getLong(FIELD_PRO_EXPIRES_AT);
                            Long orderRemote = snapshot.getLong(FIELD_LAST_ORDER_CODE);

                            boolean flag = Boolean.TRUE.equals(isProRemote);
                            long expiresAt = expiresRemote != null ? expiresRemote : 0L;
                            long lastOrder = orderRemote != null ? orderRemote : 0L;
                            String plan = planRemote != null ? planRemote : (flag ? "PRO" : "FREE");

                            saveLocalWithPendingSync(flag, plan, expiresAt, lastOrder, false, 0);
                        }
                        if (callback != null) {
                            callback.onResult(isPro());
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Không thể đồng bộ trạng thái Pro từ Firestore", e);
                        if (callback != null) {
                            callback.onError(e);
                        }
                    });
        } catch (Exception e) {
            Log.w(TAG, "Firebase chưa khởi tạo, dùng trạng thái cache cục bộ.", e);
            if (callback != null) {
                callback.onResult(isPro());
            }
        }
    }

    /**
     * Xóa trạng thái cache cục bộ khi người dùng đăng xuất tài khoản.
     */
    public void clearLocalCache() {
        prefs.edit().clear().apply();
    }

    private void saveLocalWithPendingSync(boolean isPro,
                                          @NonNull String planCode,
                                          long expiresAtMillis,
                                          long orderCode,
                                          boolean pendingSync,
                                          int pendingAmountVnd) {
        prefs.edit()
                .putBoolean(KEY_IS_PRO, isPro)
                .putString(KEY_PLAN_CODE, planCode)
                .putLong(KEY_EXPIRES_AT, expiresAtMillis)
                .putLong(KEY_LAST_ORDER_CODE, orderCode)
                .putBoolean(KEY_PENDING_SYNC, pendingSync)
                .putInt(KEY_PENDING_SYNC_AMOUNT, pendingAmountVnd)
                .apply();
    }

    private void syncUpgradeToFirestore(@NonNull String planCode,
                                        long orderCode,
                                        int amountVnd,
                                        long expiresAtMillis,
                                        @Nullable StatusCallback callback) {
        try {
            FirebaseConfig config = FirebaseConfig.getInstance();
            FirebaseUser currentUser = config.getAuth().getCurrentUser();
            if (currentUser == null) {
                // Chưa đăng nhập Firebase Auth -> giữ cờ KEY_PENDING_SYNC = true để đẩy lên khi đăng nhập
                if (callback != null) {
                    callback.onResult(true);
                }
                return;
            }

            FirebaseFirestore db = config.getFirestore();
            String uid = currentUser.getUid();
            Timestamp now = Timestamp.now();

            // 1. Lưu lịch sử giao dịch vào collection "payments"
            if (orderCode > 0L) {
                Map<String, Object> paymentDoc = new HashMap<>();
                paymentDoc.put("order_code", orderCode);
                paymentDoc.put("user_id", uid);
                paymentDoc.put("plan_code", planCode);
                paymentDoc.put("amount", amountVnd);
                paymentDoc.put("provider", "PAYOS");
                paymentDoc.put("status", "PAID");
                paymentDoc.put("paid_at", now);

                db.collection(COLLECTION_PAYMENTS)
                        .document(String.valueOf(orderCode))
                        .set(paymentDoc, SetOptions.merge());
            }

            // 2. Cập nhật trường Pro trên document người dùng (merge để không ghi đè dữ liệu khác)
            Map<String, Object> userUpdate = new HashMap<>();
            userUpdate.put(FIELD_IS_PRO, true);
            userUpdate.put(FIELD_PRO_PLAN, planCode);
            userUpdate.put(FIELD_PRO_EXPIRES_AT, expiresAtMillis);
            userUpdate.put(FIELD_LAST_ORDER_CODE, orderCode);
            userUpdate.put("updated_at", now);

            config.getUsersCollection()
                    .document(uid)
                    .set(userUpdate, SetOptions.merge())
                    .addOnSuccessListener(unused -> {
                        prefs.edit()
                                .putBoolean(KEY_PENDING_SYNC, false)
                                .putInt(KEY_PENDING_SYNC_AMOUNT, 0)
                                .apply();
                        if (callback != null) {
                            callback.onResult(true);
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Lưu Pro lên Firestore thất bại (giữ cờ pending sync cục bộ).", e);
                        if (callback != null) {
                            callback.onResult(true);
                        }
                    });
        } catch (Exception e) {
            Log.w(TAG, "Firebase chưa khởi tạo khi lưu giao dịch Pro.", e);
            if (callback != null) {
                callback.onResult(true);
            }
        }
    }
}
