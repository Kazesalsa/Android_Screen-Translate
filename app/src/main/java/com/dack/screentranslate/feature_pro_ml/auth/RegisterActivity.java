package com.dack.screentranslate.feature_pro_ml.auth;

import android.content.Intent;
import android.os.Bundle;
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
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;

/**
 * Màn hình Đăng ký tài khoản mới bằng Firebase Auth và tự động khởi tạo hồ sơ
 * cùng 4 cờ màu mặc định trên Cloud Firestore.
 */
public class RegisterActivity extends AppCompatActivity {

    private TextInputEditText etFullName;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private TextInputEditText etConfirmPassword;
    private TextView tvError;
    private ProgressBar progressBar;
    private Button btnSubmit;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.auth_activity_register);

        etFullName = findViewById(R.id.etRegisterFullName);
        etEmail = findViewById(R.id.etRegisterEmail);
        etPassword = findViewById(R.id.etRegisterPassword);
        etConfirmPassword = findViewById(R.id.etRegisterConfirmPassword);
        tvError = findViewById(R.id.tvRegisterError);
        progressBar = findViewById(R.id.progressRegister);
        btnSubmit = findViewById(R.id.btnRegisterSubmit);

        findViewById(R.id.btnRegisterBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnGoLogin).setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
        btnSubmit.setOnClickListener(v -> attemptRegister());
    }

    private void attemptRegister() {
        String fullName = getTextTrimmed(etFullName);
        String email = getTextTrimmed(etEmail);
        String password = getTextTrimmed(etPassword);
        String confirm = getTextTrimmed(etConfirmPassword);

        if (fullName.isEmpty()) {
            showError("Vui lòng nhập họ và tên.");
            return;
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError("Vui lòng nhập địa chỉ email hợp lệ.");
            return;
        }
        if (password.length() < 6) {
            showError("Mật khẩu phải có ít nhất 6 ký tự.");
            return;
        }
        if (!password.equals(confirm)) {
            showError("Mật khẩu nhập lại không khớp.");
            return;
        }

        setLoading(true);
        try {
            FirebaseAuth auth = FirebaseConfig.getInstance().getAuth();
            auth.createUserWithEmailAndPassword(email, password)
                    .addOnSuccessListener(authResult -> {
                        FirebaseUser firebaseUser = authResult.getUser();
                        if (firebaseUser == null) {
                            finishRegisterFlow();
                            return;
                        }
                        UserProfileChangeRequest profileUpdate = new UserProfileChangeRequest.Builder()
                                .setDisplayName(fullName)
                                .build();
                        firebaseUser.updateProfile(profileUpdate);

                        createFirestoreUserProfile(firebaseUser.getUid(), fullName, email);
                    })
                    .addOnFailureListener(e -> {
                        setLoading(false);
                        showError("Đăng ký thất bại: " + e.getMessage());
                    });
        } catch (Exception e) {
            setLoading(false);
            showError("Chưa cấu hình Firebase (google-services.json): " + e.getMessage());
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
                // Tài khoản Auth đã tạo thành công, vẫn cho người dùng vào app
                finishRegisterFlow();
            }
        });
    }

    private void finishRegisterFlow() {
        setLoading(false);
        Toast.makeText(this, "Đăng ký tài khoản thành công!", Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    private void setLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        btnSubmit.setEnabled(!loading);
        if (loading) {
            tvError.setVisibility(View.GONE);
        }
    }

    private void showError(@NonNull String message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    @NonNull
    private String getTextTrimmed(@Nullable TextInputEditText editText) {
        if (editText == null || editText.getText() == null) {
            return "";
        }
        return editText.getText().toString().trim();
    }
}
