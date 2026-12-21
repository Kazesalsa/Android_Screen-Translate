package com.dack.screentranslate.feature_pro_ml.pro;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.feature_pro_ml.payment.PayOsPaymentData;
import com.dack.screentranslate.feature_pro_ml.payment.PayOsPaymentService;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Màn hình Nâng cấp gói Pro tích hợp thanh toán VietQR động qua PayOS.
 * <p>
 * Giao diện chi tiết gồm:
 * <ul>
 *     <li>Banner vàng trạng thái gói hiện tại &amp; bảng so sánh quyền lợi Free vs PRO.</li>
 *     <li>3 thẻ gói chọn trực quan (Demo 2.000đ / 1 Tháng 29.000đ / 1 Năm 199.000đ).</li>
 *     <li>Khung mã VietQR kèm bộ đếm ngược 15 phút, sao chép STK/Nội dung, mở cổng Web PayOS.</li>
 *     <li>Polling tự động mỗi 3 giây + hộp thoại chúc mừng khi PayOS xác nhận {@code PAID}.</li>
 * </ul>
 */
public class ProUpgradeActivity extends AppCompatActivity {

    private static final long POLLING_INTERVAL_MS = 3_000L;
    private static final long COUNTDOWN_TICK_MS = 1_000L;
    private static final int ORDER_EXPIRE_SECONDS = 15 * 60;

    private static final int PLAN_INDEX_DEMO = 0;
    private static final int PLAN_INDEX_MONTHLY = 1;
    private static final int PLAN_INDEX_YEARLY = 2;

    private static final class PlanOption {
        final String code;
        final String title;
        final String description;
        final int amountVnd;
        final int durationDays;

        PlanOption(String code, String title, String description, int amountVnd, int durationDays) {
            this.code = code;
            this.title = title;
            this.description = description;
            this.amountVnd = amountVnd;
            this.durationDays = durationDays;
        }
    }

    private static final PlanOption[] PLAN_OPTIONS = {
            new PlanOption("PRO_DEMO_7D", "Gói Dùng thử 7 ngày", "ST Pro Demo 7 ngay", 2_000, 7),
            new PlanOption("PRO_MONTHLY", "Gói Pro 1 Tháng", "ST Pro 1 thang", 29_000, 30),
            new PlanOption("PRO_YEARLY", "Gói Pro 1 Năm", "ST Pro 1 nam", 199_000, 365)
    };

    private SubscriptionManager subscriptionManager;
    private PayOsPaymentService paymentService;

    private ScrollView scrollView;
    private TextView tvCurrentPlanStatus;

    private View cardPlanDemo;
    private View cardPlanMonthly;
    private View cardPlanYearly;
    private ImageView ivCheckPlanDemo;
    private ImageView ivCheckPlanMonthly;
    private ImageView ivCheckPlanYearly;

    private Button btnCreatePayment;
    private ProgressBar progressPayment;
    private TextView tvPaymentMessage;

    private View cardQrPayment;
    private TextView tvQrPollingHint;
    private ImageView ivVietQr;
    private ProgressBar progressQrImage;
    private TextView tvOrderCode;
    private TextView tvPaymentAmount;
    private TextView tvAccountName;
    private TextView tvAccountNumber;
    private TextView tvTransferContent;
    private Button btnCopyAccount;
    private Button btnCopyContent;
    private Button btnOpenCheckoutUrl;
    private Button btnCheckNow;
    private Button btnCancelPayment;

    private static final String PENDING_PREFS = "screen_translate_payos_pending";
    private static final String KEY_PENDING_ORDER_CODE = "order_code";
    private static final String KEY_PENDING_PLAN_CODE = "plan_code";
    private static final String KEY_PENDING_AMOUNT = "amount";
    private static final String KEY_PENDING_DESC = "description";
    private static final String KEY_PENDING_CHECKOUT_URL = "checkout_url";
    private static final String KEY_PENDING_QR_CODE = "qr_code";
    private static final String KEY_PENDING_BIN = "bin";
    private static final String KEY_PENDING_ACCOUNT_NUM = "account_number";
    private static final String KEY_PENDING_ACCOUNT_NAME = "account_name";
    private static final String KEY_PENDING_EXPIRE_AT_MS = "expire_at_ms";

    private int selectedPlanIndex = PLAN_INDEX_MONTHLY;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isPolling = false;
    private boolean isCheckingStatus = false;
    private int remainingSeconds = ORDER_EXPIRE_SECONDS;
    private long activeOrderExpireAtMs = 0L;

    @Nullable
    private PayOsPaymentData activePayment;
    @Nullable
    private PlanOption activePlan;
    @Nullable
    private androidx.appcompat.app.AlertDialog successDialog;

    private final Runnable pollingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPolling || activePayment == null || !isActivityAlive()) {
                return;
            }
            checkCurrentOrderStatus(false);
            handler.postDelayed(this, POLLING_INTERVAL_MS);
        }
    };

    private final Runnable countdownRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPolling || activePayment == null || !isActivityAlive()) {
                return;
            }
            syncRemainingSecondsFromDeadline();
            if (remainingSeconds > 0) {
                updatePollingHintText();
                handler.postDelayed(this, COUNTDOWN_TICK_MS);
            } else {
                stopPolling();
                clearPersistedPendingSession();
                activePayment = null;
                activePlan = null;
                tvQrPollingHint.setText("Mã QR đã hết thời gian chờ. Hãy tạo đơn mới.");
            }
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.pro_activity_upgrade);
        com.dack.screentranslate.common.utils.WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarProUpgrade),
                findViewById(R.id.scrollProUpgrade)
        );

        subscriptionManager = SubscriptionManager.getInstance(this);
        paymentService = new PayOsPaymentService();

        bindViews();
        bindEvents();
        selectPlan(PLAN_INDEX_MONTHLY);
        updateCurrentPlanUi();
        restorePendingSessionIfActive();

        subscriptionManager.refreshStatus(new SubscriptionContract.StatusCallback() {
            @Override
            public void onResult(boolean isPro) {
                if (isActivityAlive()) {
                    updateCurrentPlanUi();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ cache cục bộ
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (activePayment != null) {
            syncRemainingSecondsFromDeadline();
            if (remainingSeconds <= 0) {
                stopPolling();
                clearPersistedPendingSession();
                activePayment = null;
                activePlan = null;
                cardQrPayment.setVisibility(View.GONE);
            } else {
                updatePollingHintText();
                checkCurrentOrderStatus(false);
                startPolling();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPolling();
    }

    @Override
    protected void onDestroy() {
        stopPolling();
        if (successDialog != null && successDialog.isShowing()) {
            successDialog.dismiss();
        }
        successDialog = null;
        paymentService.shutdown();
        super.onDestroy();
    }

    private boolean isActivityAlive() {
        return !isFinishing() && !isDestroyed();
    }

    private void bindViews() {
        scrollView = findViewById(R.id.scrollProUpgrade);
        tvCurrentPlanStatus = findViewById(R.id.tvCurrentPlanStatus);

        cardPlanDemo = findViewById(R.id.cardPlanDemo);
        cardPlanMonthly = findViewById(R.id.cardPlanMonthly);
        cardPlanYearly = findViewById(R.id.cardPlanYearly);
        ivCheckPlanDemo = findViewById(R.id.ivCheckPlanDemo);
        ivCheckPlanMonthly = findViewById(R.id.ivCheckPlanMonthly);
        ivCheckPlanYearly = findViewById(R.id.ivCheckPlanYearly);

        btnCreatePayment = findViewById(R.id.btnCreatePayment);
        progressPayment = findViewById(R.id.progressPayment);
        tvPaymentMessage = findViewById(R.id.tvPaymentMessage);

        cardQrPayment = findViewById(R.id.cardQrPayment);
        tvQrPollingHint = findViewById(R.id.tvQrPollingHint);
        ivVietQr = findViewById(R.id.ivVietQr);
        progressQrImage = findViewById(R.id.progressQrImage);
        tvOrderCode = findViewById(R.id.tvOrderCode);
        tvPaymentAmount = findViewById(R.id.tvPaymentAmount);
        tvAccountName = findViewById(R.id.tvAccountName);
        tvAccountNumber = findViewById(R.id.tvAccountNumber);
        tvTransferContent = findViewById(R.id.tvTransferContent);
        btnCopyAccount = findViewById(R.id.btnCopyAccount);
        btnCopyContent = findViewById(R.id.btnCopyContent);
        btnOpenCheckoutUrl = findViewById(R.id.btnOpenCheckoutUrl);
        btnCheckNow = findViewById(R.id.btnCheckNow);
        btnCancelPayment = findViewById(R.id.btnCancelPayment);

        findViewById(R.id.btnProBack).setOnClickListener(v -> finish());
    }

    private void bindEvents() {
        cardPlanDemo.setOnClickListener(v -> selectPlan(PLAN_INDEX_DEMO));
        cardPlanMonthly.setOnClickListener(v -> selectPlan(PLAN_INDEX_MONTHLY));
        cardPlanYearly.setOnClickListener(v -> selectPlan(PLAN_INDEX_YEARLY));

        btnCreatePayment.setOnClickListener(v -> startCreatePayment());

        btnCopyAccount.setOnClickListener(v -> {
            if (activePayment != null) {
                copyToClipboard("Số tài khoản", activePayment.getAccountNumber());
            }
        });

        btnCopyContent.setOnClickListener(v -> {
            if (activePayment != null) {
                copyToClipboard("Nội dung chuyển khoản", activePayment.getDescription());
            }
        });

        btnOpenCheckoutUrl.setOnClickListener(v -> {
            if (activePayment != null && !activePayment.getCheckoutUrl().isEmpty()) {
                Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(activePayment.getCheckoutUrl()));
                startActivity(browserIntent);
            }
        });

        btnCheckNow.setOnClickListener(v -> checkCurrentOrderStatus(true));
        btnCancelPayment.setOnClickListener(v -> cancelActivePayment());
    }

    private void selectPlan(int index) {
        selectedPlanIndex = index;
        updatePlanCardStyle(cardPlanDemo, ivCheckPlanDemo, index == PLAN_INDEX_DEMO);
        updatePlanCardStyle(cardPlanMonthly, ivCheckPlanMonthly, index == PLAN_INDEX_MONTHLY);
        updatePlanCardStyle(cardPlanYearly, ivCheckPlanYearly, index == PLAN_INDEX_YEARLY);

        PlanOption chosen = PLAN_OPTIONS[index];
        btnCreatePayment.setText(getString(R.string.pro_btn_create_qr_amount, formatVnd(chosen.amountVnd)));
    }

    private void updatePlanCardStyle(@NonNull View card, @NonNull ImageView checkIcon, boolean selected) {
        card.setBackgroundResource(selected
                ? R.drawable.pro_plan_card_selected
                : R.drawable.pro_plan_card_normal);
        int tintColor = getColor(selected ? R.color.brand_primary : R.color.border_subtle);
        checkIcon.setImageTintList(ColorStateList.valueOf(tintColor));
    }

    @NonNull
    private PlanOption getSelectedPlan() {
        return PLAN_OPTIONS[selectedPlanIndex];
    }

    private void startCreatePayment() {
        final PlanOption orderPlan = getSelectedPlan();

        stopPolling();
        setLoading(true, getString(R.string.pro_msg_creating_order));

        paymentService.createPaymentLink(
                orderPlan.amountVnd,
                orderPlan.description,
                new PayOsPaymentService.PaymentCallback() {
                    @Override
                    public void onSuccess(@NonNull PayOsPaymentData data) {
                        if (!isActivityAlive()) {
                            return;
                        }
                        setLoading(false, null);
                        activePlan = orderPlan;
                        activePayment = data;
                        activeOrderExpireAtMs = System.currentTimeMillis() + (ORDER_EXPIRE_SECONDS * 1000L);
                        remainingSeconds = ORDER_EXPIRE_SECONDS;
                        persistPendingSession(orderPlan, data, activeOrderExpireAtMs);
                        showPaymentQrSection(data);
                        startPolling();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isActivityAlive()) {
                            return;
                        }
                        setLoading(false, e.getMessage());
                        Toast.makeText(ProUpgradeActivity.this,
                                "Lỗi tạo thanh toán: " + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private void showPaymentQrSection(@NonNull PayOsPaymentData data) {
        cardQrPayment.setVisibility(View.VISIBLE);
        tvOrderCode.setText("#" + data.getOrderCode());
        tvPaymentAmount.setText(formatVnd(data.getAmount()));
        tvAccountName.setText(data.getAccountName());
        tvAccountNumber.setText(data.getAccountNumber());
        tvTransferContent.setText(data.getDescription());
        updatePollingHintText();

        btnOpenCheckoutUrl.setVisibility(data.getCheckoutUrl().isEmpty() ? View.GONE : View.VISIBLE);

        ivVietQr.setImageDrawable(null);
        String qrImageUrl = data.buildVietQrImageUrl();
        if (!qrImageUrl.isEmpty()) {
            progressQrImage.setVisibility(View.VISIBLE);
            paymentService.loadQrBitmap(qrImageUrl, new PayOsPaymentService.QrBitmapCallback() {
                @Override
                public void onSuccess(@NonNull Bitmap bitmap) {
                    if (isActivityAlive()) {
                        progressQrImage.setVisibility(View.GONE);
                        ivVietQr.setImageBitmap(bitmap);
                    }
                }

                @Override
                public void onError(@NonNull Exception e) {
                    if (isActivityAlive()) {
                        progressQrImage.setVisibility(View.GONE);
                    }
                }
            });
        }

        scrollView.post(() -> {
            if (isActivityAlive()) {
                scrollView.smoothScrollTo(0, cardQrPayment.getTop());
            }
        });
    }

    private void checkCurrentOrderStatus(boolean showFeedbackIfPending) {
        if (activePayment == null || isCheckingStatus) {
            return;
        }
        isCheckingStatus = true;
        if (showFeedbackIfPending) {
            setLoading(true, getString(R.string.pro_msg_checking_status));
        }

        final long expectedOrderCode = activePayment.getOrderCode();
        final PlanOption expectedPlan = activePlan != null ? activePlan : findPlanByAmount(activePayment.getAmount());
        paymentService.checkPaymentStatus(expectedOrderCode, new PayOsPaymentService.PaymentCallback() {
            @Override
            public void onSuccess(@NonNull PayOsPaymentData statusData) {
                isCheckingStatus = false;
                if (!isActivityAlive()) {
                    return;
                }
                if (showFeedbackIfPending) {
                    setLoading(false, null);
                }
                if (activePayment == null || activePayment.getOrderCode() != expectedOrderCode
                        || statusData.getOrderCode() != expectedOrderCode) {
                    return;
                }

                if (statusData.isPaid()) {
                    int verifiedPaid = statusData.getAmountPaid() > 0
                            ? statusData.getAmountPaid()
                            : statusData.getAmount();
                    if (verifiedPaid > 0 && verifiedPaid < expectedPlan.amountVnd) {
                        Toast.makeText(ProUpgradeActivity.this,
                                "Số tiền thanh toán chưa đủ theo gói đã chọn.",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    onPaymentConfirmed(statusData, expectedPlan);
                } else if (statusData.isCancelledOrExpired()) {
                    stopPolling();
                    clearPersistedPendingSession();
                    activePayment = null;
                    activePlan = null;
                    cardQrPayment.setVisibility(View.GONE);
                    Toast.makeText(ProUpgradeActivity.this,
                            R.string.pro_msg_order_cancelled,
                            Toast.LENGTH_SHORT).show();
                } else if (showFeedbackIfPending) {
                    Toast.makeText(ProUpgradeActivity.this,
                            R.string.pro_msg_not_paid_yet,
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                isCheckingStatus = false;
                if (!isActivityAlive()) {
                    return;
                }
                if (showFeedbackIfPending) {
                    setLoading(false, e.getMessage());
                    Toast.makeText(ProUpgradeActivity.this,
                            "Không kiểm tra được giao dịch: " + e.getMessage(),
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void onPaymentConfirmed(@NonNull PayOsPaymentData paidData, @NonNull PlanOption plan) {
        stopPolling();
        clearPersistedPendingSession();
        int paidAmount = paidData.getAmountPaid() > 0 ? paidData.getAmountPaid() : plan.amountVnd;

        activePayment = null;
        activePlan = null;
        cardQrPayment.setVisibility(View.GONE);

        subscriptionManager.activatePro(
                plan.code,
                paidData.getOrderCode(),
                paidAmount,
                plan.durationDays,
                new SubscriptionContract.StatusCallback() {
                    @Override
                    public void onResult(boolean isPro) {
                        if (!isActivityAlive()) {
                            return;
                        }
                        updateCurrentPlanUi();
                        showSuccessDialog(plan, paidData.getOrderCode(), paidAmount);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (isActivityAlive()) {
                            updateCurrentPlanUi();
                            showSuccessDialog(plan, paidData.getOrderCode(), paidAmount);
                        }
                    }
                }
        );
    }

    private void showSuccessDialog(@NonNull PlanOption plan, long orderCode, int paidAmount) {
        if (!isActivityAlive()) {
            return;
        }
        if (successDialog != null && successDialog.isShowing()) {
            successDialog.dismiss();
        }
        long expiresAt = subscriptionManager.getExpiresAtMillis();
        String expiryText = expiresAt > 0L
                ? new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(expiresAt))
                : "Vĩnh viễn";

        successDialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Nâng cấp PRO thành công")
                .setMessage("Gói: " + plan.title
                        + "\nMã đơn: #" + orderCode
                        + "\nSố tiền: " + formatVnd(paidAmount)
                        + "\nHết hạn: " + expiryText)
                .setPositiveButton("Đóng", (d, w) -> finish())
                .show();
    }

    private void cancelActivePayment() {
        stopPolling();
        clearPersistedPendingSession();
        if (activePayment != null) {
            long orderCode = activePayment.getOrderCode();
            activePayment = null;
            activePlan = null;
            paymentService.cancelPaymentLink(orderCode, "Nguoi dung huy thanh toan", null);
        }
        cardQrPayment.setVisibility(View.GONE);
        Toast.makeText(this, R.string.pro_msg_order_cancelled, Toast.LENGTH_SHORT).show();
    }

    private void persistPendingSession(@NonNull PlanOption plan,
                                       @NonNull PayOsPaymentData data,
                                       long expireAtMs) {
        getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_PENDING_ORDER_CODE, data.getOrderCode())
                .putString(KEY_PENDING_PLAN_CODE, plan.code)
                .putInt(KEY_PENDING_AMOUNT, data.getAmount())
                .putString(KEY_PENDING_DESC, data.getDescription())
                .putString(KEY_PENDING_CHECKOUT_URL, data.getCheckoutUrl())
                .putString(KEY_PENDING_QR_CODE, data.getQrCode())
                .putString(KEY_PENDING_BIN, data.getBin())
                .putString(KEY_PENDING_ACCOUNT_NUM, data.getAccountNumber())
                .putString(KEY_PENDING_ACCOUNT_NAME, data.getAccountName())
                .putLong(KEY_PENDING_EXPIRE_AT_MS, expireAtMs)
                .apply();
    }

    private void restorePendingSessionIfActive() {
        android.content.SharedPreferences sp = getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE);
        long orderCode = sp.getLong(KEY_PENDING_ORDER_CODE, 0L);
        long expireAtMs = sp.getLong(KEY_PENDING_EXPIRE_AT_MS, 0L);
        if (orderCode <= 0L || expireAtMs <= System.currentTimeMillis()) {
            if (orderCode > 0L) {
                clearPersistedPendingSession();
            }
            return;
        }
        String planCode = sp.getString(KEY_PENDING_PLAN_CODE, PLAN_OPTIONS[PLAN_INDEX_MONTHLY].code);
        int planIdx = findPlanIndexByCode(planCode);
        selectPlan(planIdx);
        PlanOption restoredPlan = PLAN_OPTIONS[planIdx];
        int amount = sp.getInt(KEY_PENDING_AMOUNT, restoredPlan.amountVnd);

        PayOsPaymentData restoredData = new PayOsPaymentData(
                orderCode,
                amount,
                0,
                sp.getString(KEY_PENDING_DESC, restoredPlan.description),
                sp.getString(KEY_PENDING_CHECKOUT_URL, ""),
                sp.getString(KEY_PENDING_QR_CODE, ""),
                sp.getString(KEY_PENDING_BIN, ""),
                sp.getString(KEY_PENDING_ACCOUNT_NUM, ""),
                sp.getString(KEY_PENDING_ACCOUNT_NAME, ""),
                PayOsPaymentData.STATUS_PENDING
        );
        activePlan = restoredPlan;
        activePayment = restoredData;
        activeOrderExpireAtMs = expireAtMs;
        syncRemainingSecondsFromDeadline();
        showPaymentQrSection(restoredData);
    }

    private void clearPersistedPendingSession() {
        activeOrderExpireAtMs = 0L;
        getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    private void syncRemainingSecondsFromDeadline() {
        if (activeOrderExpireAtMs <= 0L) {
            return;
        }
        long diffMs = activeOrderExpireAtMs - System.currentTimeMillis();
        remainingSeconds = diffMs > 0L ? (int) Math.ceil(diffMs / 1000.0) : 0;
    }

    private int findPlanIndexByCode(@Nullable String code) {
        if (code != null) {
            for (int i = 0; i < PLAN_OPTIONS.length; i++) {
                if (PLAN_OPTIONS[i].code.equals(code)) {
                    return i;
                }
            }
        }
        return PLAN_INDEX_MONTHLY;
    }

    @NonNull
    private PlanOption findPlanByAmount(int amountVnd) {
        for (PlanOption option : PLAN_OPTIONS) {
            if (option.amountVnd == amountVnd) {
                return option;
            }
        }
        return PLAN_OPTIONS[PLAN_INDEX_MONTHLY];
    }

    private void startPolling() {
        if (isPolling) {
            return;
        }
        isPolling = true;
        handler.postDelayed(pollingRunnable, POLLING_INTERVAL_MS);
        handler.postDelayed(countdownRunnable, COUNTDOWN_TICK_MS);
    }

    private void stopPolling() {
        isPolling = false;
        handler.removeCallbacks(pollingRunnable);
        handler.removeCallbacks(countdownRunnable);
    }

    private void updatePollingHintText() {
        int mins = remainingSeconds / 60;
        int secs = remainingSeconds % 60;
        tvQrPollingHint.setText(String.format(Locale.ROOT,
                "Đang chờ chuyển khoản… (%02d:%02d)", mins, secs));
    }

    private void updateCurrentPlanUi() {
        if (subscriptionManager.isPro()) {
            long expiresAt = subscriptionManager.getExpiresAtMillis();
            if (expiresAt > 0L) {
                String dateStr = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                        .format(new Date(expiresAt));
                tvCurrentPlanStatus.setText(getString(
                        R.string.pro_status_active, subscriptionManager.getPlanCode(), dateStr));
            } else {
                tvCurrentPlanStatus.setText(getString(
                        R.string.pro_status_active_lifetime, subscriptionManager.getPlanCode()));
            }
        } else {
            tvCurrentPlanStatus.setText(R.string.pro_status_free);
        }
    }

    private void setLoading(boolean loading, @Nullable String message) {
        progressPayment.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnCreatePayment.setEnabled(!loading);
        if (message != null && !message.isEmpty()) {
            tvPaymentMessage.setVisibility(View.VISIBLE);
            tvPaymentMessage.setText(message);
        } else {
            tvPaymentMessage.setVisibility(View.GONE);
        }
    }

    private void copyToClipboard(@NonNull String label, @NonNull String value) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
            Toast.makeText(this, getString(R.string.pro_msg_copied, label), Toast.LENGTH_SHORT).show();
        }
    }

    @NonNull
    private String formatVnd(int amount) {
        NumberFormat formatter = NumberFormat.getInstance(new Locale("vi", "VN"));
        return formatter.format(amount) + " đ";
    }
}
