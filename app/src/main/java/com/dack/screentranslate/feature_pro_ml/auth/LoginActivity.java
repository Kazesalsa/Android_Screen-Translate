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
import com.dack.screentranslate.common.contract.SubscriptionContract;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_pro_ml.pro.SubscriptionManager;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Màn hình Đăng nhập bằng Email / Mật khẩu qua Firebase Authentication.
 */
public class LoginActivity extends AppCompatActivity {

    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private TextView tvError;
    private ProgressBar progressBar;
    private Button btnSubmit;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.auth_activity_login);

        etEmail = findViewById(R.id.etLoginEmail);
        etPassword = findViewById(R.id.etLoginPassword);
        tvError = findViewById(R.id.tvLoginError);
        progressBar = findViewById(R.id.progressLogin);
        btnSubmit = findViewById(R.id.btnLoginSubmit);

        findViewById(R.id.btnLoginBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnGoRegister).setOnClickListener(v -> {
            startActivity(new Intent(this, RegisterActivity.class));
            finish();
        });
        btnSubmit.setOnClickListener(v -> attemptLogin());
    }

    private void attemptLogin() {
        String email = getTextTrimmed(etEmail);
        String password = getTextTrimmed(etPassword);

        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError("Vui lòng nhập địa chỉ email hợp lệ.");
            return;
        }
        if (password.length() < 6) {
            showError("Mật khẩu phải có ít nhất 6 ký tự.");
            return;
        }

        setLoading(true);
        try {
            FirebaseAuth auth = FirebaseConfig.getInstance().getAuth();
            auth.signInWithEmailAndPassword(email, password)
                    .addOnSuccessListener(result -> onLoginSuccess())
                    .addOnFailureListener(e -> {
                        setLoading(false);
                        showError("Đăng nhập thất bại: " + e.getMessage());
                    });
        } catch (Exception e) {
            setLoading(false);
            showError("Chưa cấu hình Firebase (google-services.json): " + e.getMessage());
        }
    }

    private void onLoginSuccess() {
        // Đồng bộ trạng thái gói Pro và dữ liệu Từ điển sau khi đăng nhập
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
        DictionaryModule.getInstance(this).getVocabRepository().syncNow(null);
        setLoading(false);
        Toast.makeText(this, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show();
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
