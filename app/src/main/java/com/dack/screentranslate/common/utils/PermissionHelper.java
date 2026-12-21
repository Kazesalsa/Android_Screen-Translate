package com.dack.screentranslate.common.utils;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/**
 * Tiện ích tập trung kiểm tra và xin các quyền hệ thống cần thiết cho phân hệ Overlay
 * ({@code feature_overlay} - TV1), tương thích từ Android 8.0 (API 26) đến Android 15 (API 35).
 * <p>
 * Bao gồm:
 * <ul>
 *     <li>{@link Manifest.permission#SYSTEM_ALERT_WINDOW} — vẽ nút nổi &amp; lớp đè bản dịch.</li>
 *     <li>{@link Manifest.permission#POST_NOTIFICATIONS} — hiển thị thông báo ForegroundService (Android 13+).</li>
 *     <li>{@link MediaProjectionManager} — xin cấp phép chụp màn hình runtime.</li>
 * </ul>
 */
public final class PermissionHelper {

    public static final int REQUEST_CODE_OVERLAY = 1001;
    public static final int REQUEST_CODE_NOTIFICATIONS = 1002;
    public static final int REQUEST_CODE_MEDIA_PROJECTION = 1003;

    private PermissionHelper() {
        // Lớp tiện ích tĩnh, không khởi tạo instance
    }

    /**
     * Kiểm tra ứng dụng đã được cấp quyền vẽ đè lên ứng dụng khác ({@code SYSTEM_ALERT_WINDOW}) chưa.
     */
    public static boolean hasOverlayPermission(@NonNull Context context) {
        return Settings.canDrawOverlays(context);
    }

    /**
     * Tạo {@link Intent} mở màn hình Cài đặt hệ thống để người dùng bật quyền vẽ đè cho ứng dụng.
     */
    @NonNull
    public static Intent createOverlayPermissionIntent(@NonNull Context context) {
        return new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + context.getPackageName())
        );
    }

    /**
     * Yêu cầu quyền vẽ đè với mã request mặc định {@link #REQUEST_CODE_OVERLAY}.
     */
    public static void requestOverlayPermission(@NonNull Activity activity) {
        requestOverlayPermission(activity, REQUEST_CODE_OVERLAY);
    }

    /**
     * Yêu cầu quyền vẽ đè với mã request tùy chỉnh (hoặc dùng {@link #createOverlayPermissionIntent}
     * nếu caller sử dụng {@code ActivityResultLauncher}).
     */
    public static void requestOverlayPermission(@NonNull Activity activity, int requestCode) {
        if (hasOverlayPermission(activity)) {
            return;
        }
        Intent intent = createOverlayPermissionIntent(activity);
        activity.startActivityForResult(intent, requestCode);
    }

    /**
     * Kiểm tra quyền hiển thị thông báo ({@code POST_NOTIFICATIONS}).
     * Trên Android 12 trở xuống (API &lt; 33) quyền này được cấp mặc định khi cài app.
     */
    public static boolean hasNotificationPermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Kiểm tra quyền sử dụng Camera ({@code CAMERA}) để chụp ảnh quét chữ OCR.
     */
    public static boolean hasCameraPermission(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Yêu cầu quyền thông báo trên Android 13+ với mã request mặc định {@link #REQUEST_CODE_NOTIFICATIONS}.
     */
    public static void requestNotificationPermission(@NonNull Activity activity) {
        requestNotificationPermission(activity, REQUEST_CODE_NOTIFICATIONS);
    }

    /**
     * Yêu cầu quyền thông báo trên Android 13+ với mã request tùy chỉnh.
     */
    public static void requestNotificationPermission(@NonNull Activity activity, int requestCode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasNotificationPermission(activity)) {
            return;
        }
        ActivityCompat.requestPermissions(
                activity,
                new String[]{Manifest.permission.POST_NOTIFICATIONS},
                requestCode
        );
    }

    /**
     * Đánh giá kết quả trả về trong {@code Activity.onRequestPermissionsResult} cho quyền thông báo.
     */
    public static boolean isNotificationPermissionGranted(int requestCode,
                                                          @NonNull String[] permissions,
                                                          @NonNull int[] grantResults) {
        if (requestCode != REQUEST_CODE_NOTIFICATIONS) {
            return false;
        }
        for (int i = 0; i < permissions.length && i < grantResults.length; i++) {
            if (Manifest.permission.POST_NOTIFICATIONS.equals(permissions[i])) {
                return grantResults[i] == PackageManager.PERMISSION_GRANTED;
            }
        }
        return false;
    }

    /**
     * Tạo {@link Intent} hệ thống xin quyền chụp màn hình ({@link MediaProjectionManager}).
     * Trả về {@code null} nếu thiết bị không cung cấp dịch vụ {@code MediaProjectionManager}.
     */
    @Nullable
    public static Intent createMediaProjectionIntent(@NonNull Context context) {
        MediaProjectionManager manager =
                (MediaProjectionManager) context.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
            return null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return manager.createScreenCaptureIntent(
                    android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay()
            );
        }
        return manager.createScreenCaptureIntent();
    }

    /**
     * Mở hộp thoại hệ thống xin quyền chụp màn hình với mã request mặc định {@link #REQUEST_CODE_MEDIA_PROJECTION}.
     */
    public static void requestMediaProjectionPermission(@NonNull Activity activity) {
        requestMediaProjectionPermission(activity, REQUEST_CODE_MEDIA_PROJECTION);
    }

    /**
     * Mở hộp thoại hệ thống xin quyền chụp màn hình với mã request tùy chỉnh.
     */
    public static void requestMediaProjectionPermission(@NonNull Activity activity, int requestCode) {
        Intent intent = createMediaProjectionIntent(activity);
        if (intent != null) {
            activity.startActivityForResult(intent, requestCode);
        }
    }

    /**
     * Kiểm tra các quyền nền tảng (Overlay + Notification) đã đủ trước khi khởi chạy dịch vụ dịch màn hình.
     */
    public static boolean hasAllOverlayBasePermissions(@NonNull Context context) {
        return hasOverlayPermission(context) && hasNotificationPermission(context);
    }
}
