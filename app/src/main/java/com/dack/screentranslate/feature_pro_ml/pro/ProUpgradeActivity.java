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

    private int selectedPlanIndex = PLAN_INDEX_MONTHLY;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isPolling = false;
    private boolean isCheckingStatus = false;
    private int remainingSeconds = ORDER_EXPIRE_SECONDS;

    @Nullable
    private PayOsPaymentData activePayment;
    @Nullable
    private PlanOption activePlan;

    private final Runnable pollingRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPolling || activePayment == null) {
                return;
            }
            checkCurrentOrderStatus(false);
            handler.postDelayed(this, POLLING_INTERVAL_MS);
        }
    };

    private final Runnable countdownRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPolling || activePayment == null) {
                return;
            }
            if (remainingSeconds > 0) {
                remainingSeconds--;
                updatePollingHintText();
                handler.postDelayed(this, COUNTDOWN_TICK_MS);
            } else {
                stopPolling();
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

        subscriptionManager.refreshStatus(new SubscriptionContract.StatusCallback() {
            @Override
            public void onResult(boolean isPro) {
                if (!isFinishing()) {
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
            checkCurrentOrderStatus(false);
            startPolling();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPolling();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPolling();
        paymentService.shutdown();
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
        PlanOption selectedPlan = getSelectedPlan();
        activePlan = selectedPlan;

        stopPolling();
        setLoading(true, getString(R.string.pro_msg_creating_order));

        paymentService.createPaymentLink(
                selectedPlan.amountVnd,
                selectedPlan.description,
                new PayOsPaymentService.PaymentCallback() {
                    @Override
                    public void onSuccess(@NonNull PayOsPaymentData data) {
                        if (isFinishing()) {
                            return;
                        }
                        setLoading(false, null);
                        activePayment = data;
                        remainingSeconds = ORDER_EXPIRE_SECONDS;
                        showPaymentQrSection(data);
                        startPolling();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (isFinishing()) {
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
                    if (!isFinishing()) {
                        progressQrImage.setVisibility(View.GONE);
                        ivVietQr.setImageBitmap(bitmap);
                    }
                }

                @Override
                public void onError(@NonNull Exception e) {
                    if (!isFinishing()) {
                        progressQrImage.setVisibility(View.GONE);
                    }
                }
            });
        }

        scrollView.post(() -> scrollView.smoothScrollTo(0, cardQrPayment.getTop()));
    }

    private void checkCurrentOrderStatus(boolean showFeedbackIfPending) {
        if (activePayment == null || isCheckingStatus) {
            return;
        }
        isCheckingStatus = true;
        if (showFeedbackIfPending) {
            setLoading(true, getString(R.string.pro_msg_checking_status));
        }

        final long orderCode = activePayment.getOrderCode();
        paymentService.checkPaymentStatus(orderCode, new PayOsPaymentService.PaymentCallback() {
            @Override
            public void onSuccess(@NonNull PayOsPaymentData statusData) {
                isCheckingStatus = false;
                if (isFinishing()) {
                    return;
                }
                if (showFeedbackIfPending) {
                    setLoading(false, null);
                }

                if (statusData.isPaid()) {
                    onPaymentConfirmed(statusData);
                } else if (statusData.isCancelledOrExpired()) {
                    stopPolling();
                    activePayment = null;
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
                if (isFinishing()) {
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

    private void onPaymentConfirmed(@NonNull PayOsPaymentData paidData) {
        stopPolling();
        PlanOption plan = activePlan != null ? activePlan : getSelectedPlan();
        int paidAmount = paidData.getAmountPaid() > 0 ? paidData.getAmountPaid() : plan.amountVnd;

        activePayment = null;
        cardQrPayment.setVisibility(View.GONE);

        subscriptionManager.activatePro(
                plan.code,
                paidData.getOrderCode(),
                paidAmount,
                plan.durationDays,
                new SubscriptionContract.StatusCallback() {
                    @Override
                    public void onResult(boolean isPro) {
                        if (isFinishing()) {
                            return;
                        }
                        updateCurrentPlanUi();
                        showSuccessDialog(plan, paidData.getOrderCode(), paidAmount);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isFinishing()) {
                            updateCurrentPlanUi();
                            showSuccessDialog(plan, paidData.getOrderCode(), paidAmount);
                        }
                    }
                }
        );
    }

    private void showSuccessDialog(@NonNull PlanOption plan, long orderCode, int paidAmount) {
        long expiresAt = subscriptionManager.getExpiresAtMillis();
        String expiryText = expiresAt > 0L
                ? new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(expiresAt))
                : "Vĩnh viễn";

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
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
        if (activePayment != null) {
            long orderCode = activePayment.getOrderCode();
            activePayment = null;
            paymentService.cancelPaymentLink(orderCode, "Nguoi dung huy thanh toan", null);
        }
        cardQrPayment.setVisibility(View.GONE);
        Toast.makeText(this, R.string.pro_msg_order_cancelled, Toast.LENGTH_SHORT).show();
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
