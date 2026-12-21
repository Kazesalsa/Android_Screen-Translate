package com.dack.screentranslate.feature_pro_ml.auth;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.config.FirebaseConfig;
import com.dack.screentranslate.common.model.User;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;

/**
 * Màn hình Đăng ký tài khoản mới bằng Firebase Auth kèm thanh đo độ mạnh mật khẩu,
 * kiểm tra lỗi từng ô nhập và tự động tạo hồ sơ Firestore + 4 cờ màu mặc định.
 */
public class RegisterActivity extends AppCompatActivity {

    private TextInputLayout tilFullName;
    private TextInputLayout tilEmail;
    private TextInputLayout tilPassword;
    private TextInputLayout tilConfirmPassword;
    private TextInputEditText etFullName;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private TextInputEditText etConfirmPassword;
    private View layoutPasswordStrength;
    private ProgressBar progressPasswordStrength;
    private TextView tvPasswordStrength;
    private TextView tvError;
    private ProgressBar progressBar;
    private Button btnSubmit;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.auth_activity_register);
        View body = findViewById(R.id.layoutRegisterBody);
        View scroll = findViewById(R.id.scrollRegister);
        com.dack.screentranslate.common.utils.WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                body,
                scroll != null ? scroll : body
        );

        tilFullName = findViewById(R.id.tilRegisterFullName);
        tilEmail = findViewById(R.id.tilRegisterEmail);
        tilPassword = findViewById(R.id.tilRegisterPassword);
        tilConfirmPassword = findViewById(R.id.tilRegisterConfirmPassword);
        etFullName = findViewById(R.id.etRegisterFullName);
        etEmail = findViewById(R.id.etRegisterEmail);
        etPassword = findViewById(R.id.etRegisterPassword);
        etConfirmPassword = findViewById(R.id.etRegisterConfirmPassword);
        layoutPasswordStrength = findViewById(R.id.layoutPasswordStrength);
        progressPasswordStrength = findViewById(R.id.progressPasswordStrength);
        tvPasswordStrength = findViewById(R.id.tvPasswordStrength);
        tvError = findViewById(R.id.tvRegisterError);
        progressBar = findViewById(R.id.progressRegister);
        btnSubmit = findViewById(R.id.btnRegisterSubmit);

        findViewById(R.id.btnRegisterBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnGoLogin).setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
        btnSubmit.setOnClickListener(v -> attemptRegister());

        attachErrorClearWatcher(etFullName, tilFullName);
        attachErrorClearWatcher(etEmail, tilEmail);
        attachErrorClearWatcher(etConfirmPassword, tilConfirmPassword);
        attachPasswordStrengthWatcher();
    }

    private void attachPasswordStrengthWatcher() {
        etPassword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // No-op
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilPassword.setError(null);
                tvError.setVisibility(View.GONE);
                updatePasswordStrengthUi(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {
                // No-op
            }
        });
    }

    private void updatePasswordStrengthUi(@NonNull String password) {
        if (password.isEmpty()) {
            layoutPasswordStrength.setVisibility(View.GONE);
            return;
        }
        layoutPasswordStrength.setVisibility(View.VISIBLE);

        int score = 0;
        if (password.length() >= 6) {
            score += 35;
        }
        if (password.length() >= 10) {
            score += 20;
        }
        if (password.matches(".*[A-Z].*")) {
            score += 15;
        }
        if (password.matches(".*[0-9].*")) {
            score += 15;
        }
        if (password.matches(".*[^A-Za-z0-9].*")) {
            score += 15;
        }

        progressPasswordStrength.setProgress(Math.min(100, score));
        int colorRes;
        String label;
        if (score < 45) {
            colorRes = R.color.status_danger;
            label = "Yếu";
        } else if (score < 75) {
            colorRes = R.color.status_warning;
            label = "Trung bình";
        } else {
            colorRes = R.color.status_success;
            label = "Mạnh";
        }
        int resolvedColor = getColor(colorRes);
        progressPasswordStrength.setProgressTintList(ColorStateList.valueOf(resolvedColor));
        tvPasswordStrength.setText(label);
        tvPasswordStrength.setTextColor(resolvedColor);
    }

    private void attemptRegister() {
        clearFieldErrors();
        String fullName = getTextTrimmed(etFullName);
        String email = getTextTrimmed(etEmail);
        String password = getTextTrimmed(etPassword);
        String confirm = getTextTrimmed(etConfirmPassword);

        boolean valid = true;
        if (fullName.isEmpty()) {
            tilFullName.setError("Vui lòng nhập họ và tên");
            valid = false;
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError("Địa chỉ email không hợp lệ");
            valid = false;
        }
        if (password.length() < 6) {
            tilPassword.setError("Mật khẩu phải có ít nhất 6 ký tự");
            valid = false;
        }
        if (!password.equals(confirm)) {
            tilConfirmPassword.setError("Mật khẩu nhập lại không khớp");
            valid = false;
        }
        if (!valid) {
            return;
        }

        setLoading(true);
        try {
            FirebaseAuth auth = FirebaseConfig.getInstance().getAuth();
            auth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener(authResult -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        FirebaseUser firebaseUser = authResult.getUser();
                        if (firebaseUser == null) {
                            finishRegisterFlow();
                            return;
                        }
                        UserProfileChangeRequest profileUpdate = new UserProfileChangeRequest.Builder()
                                .setDisplayName(fullName)
                                .build();
                        firebaseUser.updateProfile(profileUpdate)
                                .addOnCompleteListener(task -> {
                                    if (!isFinishing() && !isDestroyed()) {
                                        createFirestoreUserProfile(firebaseUser.getUid(), fullName, email);
                                    }
                                });
                    })
                    .addOnFailureListener(e -> {
                        if (!isFinishing() && !isDestroyed()) {
                            setLoading(false);
                            showBannerError("Đăng ký thất bại: " + e.getMessage());
                        }
                    });
        } catch (Exception e) {
            setLoading(false);
            showBannerError("Chưa cấu hình Firebase (google-services.json): " + e.getMessage());
        }
    }

    private void createFirestoreUserProfile(@NonNull String uid,
                                            @NonNull String fullName,
                                            @NonNull String email) {
        String username = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
        Timestamp now = Timestamp.now();
        User newUser = new User(
                uid,
                username,
                fullName,
                email,
                null,
                User.DEFAULT_DAILY_NEW_LIMIT,
                User.DEFAULT_DAILY_REVIEW_LIMIT,
                now,
                now
        );

        AnkiBackendFacade.getInstance().createUserWithDefaultFlags(newUser, new DataCallback<User>() {
            @Override
            public void onSuccess(User data) {
                finishRegisterFlow();
            }

            @Override
            public void onError(Exception e) {
                finishRegisterFlow();
            }
        });
    }

    private void finishRegisterFlow() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        setLoading(false);
        Toast.makeText(this, "Đăng ký tài khoản thành công!", Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void setLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnSubmit.setEnabled(!loading);
        btnSubmit.setText(loading ? R.string.auth_btn_registering : R.string.auth_btn_register);
        if (loading) {
            tvError.setVisibility(View.GONE);
        }
    }

    private void clearFieldErrors() {
        tilFullName.setError(null);
        tilEmail.setError(null);
        tilPassword.setError(null);
        tilConfirmPassword.setError(null);
        tvError.setVisibility(View.GONE);
    }

    private void showBannerError(@NonNull String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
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
