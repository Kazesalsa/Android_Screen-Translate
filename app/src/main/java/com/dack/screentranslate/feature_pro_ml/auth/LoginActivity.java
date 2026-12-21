package com.dack.screentranslate.feature_pro_ml.auth;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Màn hình Đăng nhập bằng Email / Mật khẩu qua Firebase Authentication,
 * hỗ trợ kiểm tra lỗi trực tiếp theo từng ô nhập liệu, quên mật khẩu và đồng bộ gói Pro.
 */
public class LoginActivity extends AppCompatActivity {

    private TextInputLayout tilEmail;
    private TextInputLayout tilPassword;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private TextView tvError;
    private ProgressBar progressBar;
    private Button btnSubmit;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.auth_activity_login);
        View body = findViewById(R.id.layoutLoginBody);
        View scroll = findViewById(R.id.scrollLogin);
        com.dack.screentranslate.common.utils.WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                body,
                scroll != null ? scroll : body
        );

        tilEmail = findViewById(R.id.tilLoginEmail);
        tilPassword = findViewById(R.id.tilLoginPassword);
        etEmail = findViewById(R.id.etLoginEmail);
        etPassword = findViewById(R.id.etLoginPassword);
        tvError = findViewById(R.id.tvLoginError);
        progressBar = findViewById(R.id.progressLogin);
        btnSubmit = findViewById(R.id.btnLoginSubmit);

        findViewById(R.id.btnLoginBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnContinueGuest).setOnClickListener(v -> finish());
        findViewById(R.id.btnForgotPassword).setOnClickListener(v -> showForgotPasswordDialog());
        findViewById(R.id.btnGoRegister).setOnClickListener(v -> {
            startActivity(new Intent(this, RegisterActivity.class));
            finish();
        });
        btnSubmit.setOnClickListener(v -> attemptLogin());

        attachErrorClearWatcher(etEmail, tilEmail);
        attachErrorClearWatcher(etPassword, tilPassword);
    }

    private void attemptLogin() {
        clearFieldErrors();
        String email = getTextTrimmed(etEmail);
        String password = getTextTrimmed(etPassword);

        boolean valid = true;
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError("Địa chỉ email không hợp lệ");
            valid = false;
        }
        if (password.length() < 6) {
            tilPassword.setError("Mật khẩu cần tối thiểu 6 ký tự");
            valid = false;
        }
        if (!valid) {
            return;
        }

        setLoading(true);
        try {
            FirebaseAuth auth = FirebaseConfig.getInstance().getAuth();
            auth.signInWithEmailAndPassword(email, password)
                    .addOnSuccessListener(result -> {
                        if (!isFinishing() && !isDestroyed()) {
                            onLoginSuccess();
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (!isFinishing() && !isDestroyed()) {
                            setLoading(false);
                            showBannerError(formatAuthError(e));
                        }
                    });
        } catch (Exception e) {
            setLoading(false);
            showBannerError("Chưa cấu hình Firebase (google-services.json): " + e.getMessage());
        }
    }

    private void showForgotPasswordDialog() {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20f * density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, Math.round(12f * density), padH, Math.round(4f * density));

        TextInputLayout tilReset = new TextInputLayout(
                this,
                null,
                com.google.android.material.R.attr.textInputOutlinedStyle
        );
        tilReset.setHint("Email tài khoản của bạn");
        float radius = 12f * density;
        tilReset.setBoxCornerRadii(radius, radius, radius, radius);
        TextInputEditText etResetEmail = new TextInputEditText(tilReset.getContext());
        etResetEmail.setSingleLine(true);
        etResetEmail.setText(getTextTrimmed(etEmail));
        tilReset.addView(etResetEmail);
        container.addView(tilReset);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Khôi phục mật khẩu")
                .setMessage("Liên kết đặt lại mật khẩu sẽ được gửi về hộp thư của bạn.")
                .setView(container)
                .setPositiveButton("Gửi email", (d, w) -> {
                    String resetEmail = getTextTrimmed(etResetEmail);
                    if (resetEmail.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(resetEmail).matches()) {
                        Toast.makeText(this, "Vui lòng nhập email hợp lệ.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        FirebaseConfig.getInstance().getAuth()
                                .sendPasswordResetEmail(resetEmail)
                                .addOnSuccessListener(u -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        Toast.makeText(
                                                this,
                                                "Đã gửi email khôi phục mật khẩu tới " + resetEmail,
                                                Toast.LENGTH_LONG).show();
                                    }
                                })
                                .addOnFailureListener(e -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        Toast.makeText(
                                                this,
                                                "Không gửi được email: " + e.getMessage(),
                                                Toast.LENGTH_LONG).show();
                                    }
                                });
                    } catch (Exception e) {
                        Toast.makeText(this, "Chưa cấu hình Firebase.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void onLoginSuccess() {
        SubscriptionManager.getInstance(this).refreshStatus(new SubscriptionContract.StatusCallback() {
            @Override
            public void onResult(boolean isPro) {
                finishLoginFlow();
            }

            @Override
            public void onError(@NonNull Exception e) {
                finishLoginFlow();
            }
        });
    }

    private void finishLoginFlow() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        DictionaryModule.getInstance(this).getVocabRepository().syncNow(null);
        setLoading(false);
        Toast.makeText(this, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void setLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnSubmit.setEnabled(!loading);
        btnSubmit.setText(loading ? R.string.auth_btn_logging_in : R.string.auth_btn_login);
        if (loading) {
            tvError.setVisibility(View.GONE);
        }
    }

    private void clearFieldErrors() {
        tilEmail.setError(null);
        tilPassword.setError(null);
        tvError.setVisibility(View.GONE);
    }

    private void showBannerError(@NonNull String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    @NonNull
    private String formatAuthError(@Nullable Exception e) {
        if (e == null || e.getMessage() == null) {
            return "Đăng nhập thất bại. Vui lòng kiểm tra lại email và mật khẩu.";
        }
        String msg = e.getMessage();
        if (msg.contains("INVALID_LOGIN_CREDENTIALS") || msg.contains("password is invalid")) {
            return "Email hoặc mật khẩu không chính xác.";
        }
        if (msg.contains("network")) {
            return "Không có kết nối mạng. Vui lòng kiểm tra Wi-Fi hoặc 4G.";
        }
        return "Đăng nhập thất bại: " + msg;
    }

    private void attachErrorClearWatcher(@NonNull TextInputEditText editText,
                                         @NonNull TextInputLayout layout) {
        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // No-op
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                layout.setError(null);
                tvError.setVisibility(View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) {
                // No-op
            }
        });
    }

    @NonNull
    private String getTextTrimmed(@Nullable TextInputEditText editText) {
        if (editText == null || editText.getText() == null) {
            return "";
        }
        return editText.getText().toString().trim();
    }
}
