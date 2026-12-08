package com.dack.screentranslate.feature_pro_ml.pro;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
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
 * Luồng hoạt động:
 * <ol>
 *     <li>Người dùng chọn gói (Demo 7 ngày / 1 Tháng / 1 Năm) và bấm tạo mã VietQR.</li>
 *     <li>App gọi {@link PayOsPaymentService#createPaymentLink} và hiển thị mã QR + thông tin chuyển khoản.</li>
 *     <li>App tự động polling kiểm tra trạng thái mỗi 3 giây (và kiểm tra ngay khi quay lại từ app ngân hàng).</li>
 *     <li>Khi PayOS trả về {@code PAID}, app gọi {@link SubscriptionManager#activatePro} để mở khóa Pro ngay.</li>
 * </ol>
 */
public class ProUpgradeActivity extends AppCompatActivity {

    private static final long POLLING_INTERVAL_MS = 3_000L;

    private static final class PlanOption {
        final String code;
        final String description;
        final int amountVnd;
        final int durationDays;

        PlanOption(String code, String description, int amountVnd, int durationDays) {
            this.code = code;
            this.description = description;
            this.amountVnd = amountVnd;
            this.durationDays = durationDays;
        }
    }

    private SubscriptionManager subscriptionManager;
    private PayOsPaymentService paymentService;

    private TextView tvCurrentPlanStatus;
    private RadioGroup rgProPlans;
    private Button btnCreatePayment;
    private ProgressBar progressPayment;
    private TextView tvPaymentMessage;

    private View cardQrPayment;
    private ImageView ivVietQr;
    private TextView tvPaymentAmount;
    private TextView tvAccountName;
    private TextView tvAccountNumber;
    private TextView tvTransferContent;
    private Button btnCopyAccount;
    private Button btnCopyContent;
    private Button btnOpenCheckoutUrl;
    private Button btnCheckNow;
    private Button btnCancelPayment;

    private final Handler pollingHandler = new Handler(Looper.getMainLooper());
    private boolean isPolling = false;
    private boolean isCheckingStatus = false;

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
            pollingHandler.postDelayed(this, POLLING_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.pro_activity_upgrade);

        subscriptionManager = SubscriptionManager.getInstance(this);
        paymentService = new PayOsPaymentService();

        bindViews();
        bindEvents();
        updateCurrentPlanUi();

        // Đồng bộ lại trạng thái Pro từ Firestore khi mở màn hình
        subscriptionManager.refreshStatus(new SubscriptionContract.StatusCallback() {
            @Override
            public void onResult(boolean isPro) {
                if (!isFinishing()) {
                    updateCurrentPlanUi();
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                // Giữ nguyên trạng thái cache cục bộ nếu mạng yếu
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Nếu người dùng vừa chuyển khoản ở app ngân hàng/trình duyệt quay lại -> kiểm tra ngay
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
        tvCurrentPlanStatus = findViewById(R.id.tvCurrentPlanStatus);
        rgProPlans = findViewById(R.id.rgProPlans);
        btnCreatePayment = findViewById(R.id.btnCreatePayment);
        progressPayment = findViewById(R.id.progressPayment);
        tvPaymentMessage = findViewById(R.id.tvPaymentMessage);

        cardQrPayment = findViewById(R.id.cardQrPayment);
        ivVietQr = findViewById(R.id.ivVietQr);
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

    @NonNull
    private PlanOption getSelectedPlan() {
        int checkedId = rgProPlans.getCheckedRadioButtonId();
        if (checkedId == R.id.rbPlanDemo) {
            return new PlanOption("PRO_DEMO_7D", "ST Pro Demo 7 ngay", 2_000, 7);
        }
        if (checkedId == R.id.rbPlanYearly) {
            return new PlanOption("PRO_YEARLY", "ST Pro 1 nam", 199_000, 365);
        }
        return new PlanOption("PRO_MONTHLY", "ST Pro 1 thang", 29_000, 30);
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
        tvPaymentAmount.setText(getString(R.string.pro_label_amount) + " " + formatVnd(data.getAmount()));
        tvAccountName.setText(getString(R.string.pro_label_account_name) + " " + data.getAccountName());
        tvAccountNumber.setText(getString(R.string.pro_label_account_number) + " " + data.getAccountNumber());
        tvTransferContent.setText(getString(R.string.pro_label_transfer_content) + " " + data.getDescription());

        btnOpenCheckoutUrl.setVisibility(data.getCheckoutUrl().isEmpty() ? View.GONE : View.VISIBLE);

        // Tải ảnh mã VietQR động về hiển thị lên ImageView
        String qrImageUrl = data.buildVietQrImageUrl();
        if (!qrImageUrl.isEmpty()) {
            paymentService.loadQrBitmap(qrImageUrl, new PayOsPaymentService.QrBitmapCallback() {
                @Override
                public void onSuccess(@NonNull Bitmap bitmap) {
                    if (!isFinishing()) {
                        ivVietQr.setImageBitmap(bitmap);
                    }
                }

                @Override
                public void onError(@NonNull Exception e) {
                    // Người dùng vẫn có thể dùng STK/Nội dung hoặc bấm Mở trang thanh toán PayOS
                }
            });
        }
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
                        Toast.makeText(ProUpgradeActivity.this,
                                R.string.pro_msg_paid_success,
                                Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        if (!isFinishing()) {
                            updateCurrentPlanUi();
                        }
                    }
                }
        );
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
        pollingHandler.postDelayed(pollingRunnable, POLLING_INTERVAL_MS);
    }

    private void stopPolling() {
        isPolling = false;
        pollingHandler.removeCallbacks(pollingRunnable);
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
