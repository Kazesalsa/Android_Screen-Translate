package com.dack.screentranslate.feature_dictionary.data.auth;

import androidx.annotation.NonNull;

import com.dack.screentranslate.common.config.FirebaseConfig;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Objects;

/**
 * Cung cấp thông tin phiên người dùng hiện tại cho phân hệ Từ điển ({@code feature_dictionary}).
 * <p>
 * Cho phép thay thế dễ dàng bằng fake implementation trong Unit Test hoặc khi phát triển độc lập
 * với phân hệ đăng nhập ({@code feature_pro_ml}).
 */
public interface UserSessionProvider {

    /**
     * User ID mặc định khớp với {@code FirestoreSeeder} khi người dùng chưa đăng nhập FirebaseAuth.
     */
    String DEFAULT_DEMO_USER_ID = "demo_user_001";

    /**
     * Trả về {@code user_id} đang hoạt động (không bao giờ null hoặc rỗng).
     */
    @NonNull
    String getCurrentUserId();

    /**
     * Cho biết hiện có tài khoản Firebase thực sự đang đăng nhập hay không.
     */
    boolean isAuthenticated();

    /**
     * Tạo provider mặc định sử dụng {@link FirebaseUserSessionProvider}.
     */
    @NonNull
    static UserSessionProvider createDefault() {
        return new FirebaseUserSessionProvider();
    }

    /**
     * Triển khai mặc định đọc người dùng từ {@link FirebaseConfig#getAuth()},
     * tự động fallback về {@link #DEFAULT_DEMO_USER_ID} nếu chưa đăng nhập hoặc
     * Firebase chưa được khởi tạo (ví dụ khi thiếu {@code google-services.json} hoặc chạy Unit Test).
     */
    final class FirebaseUserSessionProvider implements UserSessionProvider {

        @NonNull
        private final String fallbackUserId;

        public FirebaseUserSessionProvider() {
            this(DEFAULT_DEMO_USER_ID);
        }

        public FirebaseUserSessionProvider(@NonNull String fallbackUserId) {
            String trimmed = Objects.requireNonNull(fallbackUserId, "fallbackUserId must not be null").trim();
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("fallbackUserId must not be blank");
            }
            this.fallbackUserId = trimmed;
        }

        @NonNull
        @Override
        public String getCurrentUserId() {
            String uid = resolveAuthenticatedUid();
            return uid != null ? uid : fallbackUserId;
        }

        @Override
        public boolean isAuthenticated() {
            return resolveAuthenticatedUid() != null;
        }

        private String resolveAuthenticatedUid() {
            try {
                FirebaseAuth auth = FirebaseConfig.getInstance().getAuth();
                FirebaseUser currentUser = auth.getCurrentUser();
                if (currentUser != null) {
                    String uid = currentUser.getUid();
                    if (uid != null && !uid.trim().isEmpty()) {
                        return uid.trim();
                    }
                }
            } catch (RuntimeException | LinkageError ignored) {
                // Firebase chưa khởi tạo hoặc chạy trong môi trường JVM Unit Test -> fallback an toàn.
            }
            return null;
        }
    }
}
