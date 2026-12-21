package com.dack.screentranslate.feature_overlay.service;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import android.view.WindowMetrics;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;

/**
 * Quản lý chụp màn hình bằng {@link MediaProjection} + {@link VirtualDisplay} + {@link ImageReader}
 * cho phân hệ Overlay ({@code feature_overlay} - TV1).
 * <p>
 * Thiết kế tối ưu cho Android 8.0–15 ({@code minSdk = 26}, {@code targetSdk = 35}):
 * <ul>
 *     <li>Đăng ký {@link MediaProjection.Callback} trước khi tạo {@link VirtualDisplay} (bắt buộc từ Android 14+).</li>
 *     <li>Giữ phiên {@link VirtualDisplay} hoạt động liên tục và chỉ giải mã sang {@link Bitmap}
 *         khi có yêu cầu chụp (tiết kiệm CPU/pin và tránh lỗi token dùng 1 lần trên Android 14+).</li>
 *     <li>Hỗ trợ chụp toàn màn hình và cắt theo vùng {@link Rect} có chuẩn hóa biên an toàn.</li>
 *     <li>Xử lý trọn vẹn phần đệm {@code rowStride} trên mọi thiết bị Android.</li>
 * </ul>
 */
public class ScreenCaptureManager {

    private static final String VIRTUAL_DISPLAY_NAME = "ScreenTranslateVirtualDisplay";
    private static final String CAPTURE_THREAD_NAME = "ScreenCaptureThread";
    private static final int MAX_IMAGES = 3;
    private static final long FIRST_FRAME_TIMEOUT_MS = 2_500L;

    /**
     * Callback trả ảnh {@link Bitmap} sau khi chụp màn hình (luôn được gọi trên Main Thread).
     */
    public interface CaptureCallback {
        /**
         * @param bitmap       Ảnh chụp màn hình (toàn màn hình hoặc đã cắt theo {@code appliedRect}).
         *                     Caller chịu trách nhiệm gọi {@link Bitmap#recycle()} sau khi dùng xong.
         * @param appliedRect  Vùng tọa độ thực tế trên màn hình gốc tương ứng với ảnh trả về
         *                     (dùng để dịch lại {@code boundingBox} của OCR về tọa độ màn hình thật).
         */
        void onCaptured(@NonNull Bitmap bitmap, @NonNull Rect appliedRect);

        void onError(@NonNull Exception e);
    }

    /**
     * Lắng nghe sự kiện hệ thống dừng phiên chia sẻ màn hình (vd: người dùng bấm Stop trên thanh trạng thái).
     */
    public interface ProjectionStateListener {
        void onProjectionStopped();
    }

    private static final class PendingCaptureRequest {
        @Nullable
        final Rect cropRect;
        @NonNull
        final CaptureCallback callback;
        @Nullable
        Runnable timeoutRunnable;

        PendingCaptureRequest(@Nullable Rect cropRect, @NonNull CaptureCallback callback) {
            this.cropRect = cropRect != null ? new Rect(cropRect) : null;
            this.callback = callback;
        }
    }

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object frameLock = new Object();

    @Nullable
    private HandlerThread captureThread;
    @Nullable
    private Handler captureHandler;
    @Nullable
    private MediaProjection mediaProjection;
    @Nullable
    private VirtualDisplay virtualDisplay;
    @Nullable
    private ImageReader imageReader;
    @Nullable
    private Image latestImage;
    @Nullable
    private PendingCaptureRequest pendingRequest;
    @Nullable
    private ProjectionStateListener stateListener;

    private int captureWidth;
    private int captureHeight;
    private int screenDensityDpi;
    private volatile boolean isRunning = false;

    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            releaseInternal(true);
        }

        @Override
        public void onCapturedContentResize(int width, int height) {
            if (width <= 0 || height <= 0) {
                return;
            }
            synchronized (frameLock) {
                if (!isRunning || (width == captureWidth && height == captureHeight)) {
                    return;
                }
                reconfigureCaptureSizeLocked(width, height);
            }
        }
    };

    private final ImageReader.OnImageAvailableListener imageAvailableListener = reader -> {
        PendingCaptureRequest requestToFulfill = null;
        Bitmap decodedBitmap = null;
        Rect appliedRect = null;
        Exception decodeError = null;

        synchronized (frameLock) {
            if (!isRunning || reader != imageReader) {
                return;
            }

            Image acquired;
            try {
                acquired = reader.acquireLatestImage();
            } catch (IllegalStateException e) {
                return;
            }

            if (acquired == null) {
                return;
            }

            closeLatestImageLocked();
            latestImage = acquired;

            if (pendingRequest != null) {
                requestToFulfill = pendingRequest;
                pendingRequest = null;
                if (requestToFulfill.timeoutRunnable != null && captureHandler != null) {
                    captureHandler.removeCallbacks(requestToFulfill.timeoutRunnable);
                }
                try {
                    DecodedFrame frame = decodeFrameLocked(latestImage, requestToFulfill.cropRect);
                    decodedBitmap = frame.bitmap;
                    appliedRect = frame.appliedRect;
                } catch (Exception e) {
                    decodeError = e;
                }
            }
        }

        if (requestToFulfill != null) {
            if (decodeError != null) {
                postError(requestToFulfill.callback, decodeError);
            } else if (decodedBitmap != null && appliedRect != null) {
                postSuccess(requestToFulfill.callback, decodedBitmap, appliedRect);
            }
        }
    };

    private static final class DecodedFrame {
        @NonNull
        final Bitmap bitmap;
        @NonNull
        final Rect appliedRect;

        DecodedFrame(@NonNull Bitmap bitmap, @NonNull Rect appliedRect) {
            this.bitmap = bitmap;
            this.appliedRect = appliedRect;
        }
    }

    public ScreenCaptureManager(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    /**
     * Thiết lập listener nhận thông báo khi hệ thống hoặc người dùng thu hồi quyền {@link MediaProjection}.
     */
    public void setProjectionStateListener(@Nullable ProjectionStateListener listener) {
        this.stateListener = listener;
    }

    /**
     * Khởi tạo phiên chụp màn hình từ {@link MediaProjection} đã được cấp.
     *
     * @throws IllegalStateException nếu không xác định được kích thước màn hình hợp lệ.
     */
    public void start(@NonNull MediaProjection projection) {
        // Giải phóng phiên cũ nếu đang tồn tại trước khi khởi tạo phiên mới
        if (isRunning) {
            release();
        }

        synchronized (frameLock) {
            resolveScreenMetrics();
            if (captureWidth <= 0 || captureHeight <= 0) {
                throw new IllegalStateException("Không thể xác định kích thước màn hình hợp lệ.");
            }

            captureThread = new HandlerThread(CAPTURE_THREAD_NAME);
            captureThread.start();
            captureHandler = new Handler(captureThread.getLooper());

            this.mediaProjection = projection;
            // Bước 1: Bắt buộc đăng ký Callback trước khi tạo VirtualDisplay (yêu cầu từ Android 14 / API 34+)
            this.mediaProjection.registerCallback(projectionCallback, captureHandler);

            // Bước 2: Tạo ImageReader nhận khung hình RGBA_8888 trên background thread
            this.imageReader = ImageReader.newInstance(
                    captureWidth,
                    captureHeight,
                    PixelFormat.RGBA_8888,
                    MAX_IMAGES
            );
            this.imageReader.setOnImageAvailableListener(imageAvailableListener, captureHandler);

            // Bước 3: Gắn Surface của ImageReader vào VirtualDisplay
            this.virtualDisplay = this.mediaProjection.createVirtualDisplay(
                    VIRTUAL_DISPLAY_NAME,
                    captureWidth,
                    captureHeight,
                    screenDensityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    this.imageReader.getSurface(),
                    null,
                    captureHandler
            );

            this.isRunning = true;
        }
    }

    /**
     * Kiểm tra phiên chụp màn hình hiện có đang sẵn sàng hoạt động hay không.
     */
    public boolean isRunning() {
        return isRunning;
    }

    public int getCaptureWidth() {
        return captureWidth;
    }

    public int getCaptureHeight() {
        return captureHeight;
    }

    /**
     * Đồng bộ lại kích thước {@link VirtualDisplay} và {@link ImageReader} khi thiết bị xoay màn hình
     * (đặc biệt cần thiết trên Android 8–13 nơi {@code onCapturedContentResize} chưa tự kích hoạt).
     */
    public void onDisplayChanged() {
        synchronized (frameLock) {
            if (!isRunning) {
                return;
            }
            int oldW = captureWidth;
            int oldH = captureHeight;
            resolveScreenMetrics();
            int newW = captureWidth;
            int newH = captureHeight;
            captureWidth = oldW;
            captureHeight = oldH;
            if (newW > 0 && newH > 0 && (newW != oldW || newH != oldH)) {
                reconfigureCaptureSizeLocked(newW, newH);
            }
        }
    }

    /**
     * Chụp toàn bộ khung hình màn hình hiện tại thành {@link Bitmap}.
     */
    public void captureFullScreen(@NonNull CaptureCallback callback) {
        captureRegion(null, callback);
    }

    /**
     * Chụp màn hình và cắt theo vùng {@code cropRect} (nếu {@code cropRect == null} sẽ chụp toàn màn hình).
     *
     * @param cropRect Vùng hình chữ nhật theo tọa độ pixel màn hình, hoặc {@code null} để chụp toàn màn hình.
     * @param callback Callback trả kết quả hoặc lỗi trên Main Thread.
     */
    public void captureRegion(@Nullable Rect cropRect, @NonNull CaptureCallback callback) {
        Handler handler = captureHandler;
        if (!isRunning || handler == null) {
            postError(callback, new IllegalStateException("ScreenCaptureManager chưa được khởi chạy."));
            return;
        }

        final Rect cropCopy = cropRect != null ? new Rect(cropRect) : null;
        boolean posted = handler.post(() -> handleCaptureRequestOnCaptureThread(cropCopy, callback));
        if (!posted) {
            postError(callback, new IllegalStateException("Luồng chụp màn hình đã dừng."));
        }
    }

    private void handleCaptureRequestOnCaptureThread(@Nullable Rect cropRect,
                                                     @NonNull CaptureCallback callback) {
        DecodedFrame decodedFrame = null;
        Exception immediateError = null;
        CaptureCallback replacedCallback = null;

        synchronized (frameLock) {
            if (!isRunning || imageReader == null) {
                immediateError = new IllegalStateException("Phiên chụp màn hình đã dừng.");
            } else {
                // Thử lấy khung hình mới nhất đang chờ trong hàng đợi của ImageReader (nếu có)
                try {
                    Image freshImage = imageReader.acquireLatestImage();
                    if (freshImage != null) {
                        closeLatestImageLocked();
                        latestImage = freshImage;
                    }
                } catch (IllegalStateException e) {
                    immediateError = e;
                }

                if (immediateError == null) {
                    if (latestImage != null) {
                        try {
                            decodedFrame = decodeFrameLocked(latestImage, cropRect);
                        } catch (Exception e) {
                            immediateError = e;
                        }
                    } else {
                        // Chưa có khung hình đầu tiên từ SurfaceFlinger -> chờ OnImageAvailableListener kèm timeout
                        if (pendingRequest != null) {
                            if (pendingRequest.timeoutRunnable != null && captureHandler != null) {
                                captureHandler.removeCallbacks(pendingRequest.timeoutRunnable);
                            }
                            replacedCallback = pendingRequest.callback;
                        }

                        PendingCaptureRequest request = new PendingCaptureRequest(cropRect, callback);
                        Runnable timeoutRunnable = () -> {
                            boolean timedOut = false;
                            synchronized (frameLock) {
                                if (pendingRequest == request) {
                                    pendingRequest = null;
                                    timedOut = true;
                                }
                            }
                            if (timedOut) {
                                postError(callback, new IllegalStateException(
                                        "Hết thời gian chờ khung hình từ VirtualDisplay."));
                            }
                        };
                        request.timeoutRunnable = timeoutRunnable;
                        pendingRequest = request;

                        if (captureHandler != null) {
                            captureHandler.postDelayed(timeoutRunnable, FIRST_FRAME_TIMEOUT_MS);
                        }
                    }
                }
            }
        }

        if (replacedCallback != null) {
            postError(replacedCallback,
                    new IllegalStateException("Yêu cầu chụp cũ đã bị thay thế bởi yêu cầu mới."));
        }
        if (immediateError != null) {
            postError(callback, immediateError);
        } else if (decodedFrame != null) {
            postSuccess(callback, decodedFrame.bitmap, decodedFrame.appliedRect);
        }
    }

    @NonNull
    private DecodedFrame decodeFrameLocked(@NonNull Image image,
                                           @Nullable Rect requestedCrop) {
        Bitmap fullBitmap = null;
        try {
            fullBitmap = imageToBitmap(image);
            int fullWidth = fullBitmap.getWidth();
            int fullHeight = fullBitmap.getHeight();

            if (requestedCrop == null) {
                Rect fullRect = new Rect(0, 0, fullWidth, fullHeight);
                return new DecodedFrame(fullBitmap, fullRect);
            }

            Rect clampedRect = clampCropRect(requestedCrop, fullWidth, fullHeight);
            if (clampedRect == null) {
                fullBitmap.recycle();
                throw new IllegalArgumentException(
                        "Vùng cắt Rect không hợp lệ hoặc nằm ngoài màn hình: " + requestedCrop);
            }

            Bitmap croppedBitmap = Bitmap.createBitmap(
                    fullBitmap,
                    clampedRect.left,
                    clampedRect.top,
                    clampedRect.width(),
                    clampedRect.height()
            );
            // Giải phóng ngay ảnh toàn màn hình để giảm bộ nhớ đỉnh
            if (croppedBitmap != fullBitmap) {
                fullBitmap.recycle();
            }
            return new DecodedFrame(croppedBitmap, clampedRect);
        } catch (RuntimeException e) {
            if (fullBitmap != null && !fullBitmap.isRecycled()) {
                fullBitmap.recycle();
            }
            throw e;
        }
    }

    /**
     * Chuyển đổi {@link Image} định dạng {@code RGBA_8888} sang {@link Bitmap},
     * xử lý an toàn cả phần đệm {@code rowStride} và trường hợp dòng cuối không có padding.
     */
    @NonNull
    private Bitmap imageToBitmap(@NonNull Image image) {
        int width = image.getWidth();
        int height = image.getHeight();
        Image.Plane[] planes = image.getPlanes();
        if (planes == null || planes.length == 0) {
            throw new IllegalStateException("Image không chứa dữ liệu pixel.");
        }

        Image.Plane plane = planes[0];
        ByteBuffer buffer = plane.getBuffer();
        // Đưa con trỏ buffer về 0 để hỗ trợ đọc lại khung hình tĩnh nhiều lần liên tiếp
        buffer.rewind();

        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int rowPadding = rowStride - pixelStride * width;

        // Nhánh tối ưu: không có padding ở cuối dòng
        if (rowPadding == 0) {
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(buffer);
            return bitmap;
        }

        int paddedWidth = width + rowPadding / pixelStride;
        int fullPaddedBytes = paddedWidth * height * pixelStride;

        if (rowPadding % pixelStride == 0 && buffer.remaining() >= fullPaddedBytes) {
            Bitmap paddedBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888);
            try {
                paddedBitmap.copyPixelsFromBuffer(buffer);
                return Bitmap.createBitmap(paddedBitmap, 0, 0, width, height);
            } finally {
                paddedBitmap.recycle();
            }
        }

        // Nhánh dự phòng an toàn cho thiết bị mà dòng cuối không bao gồm trailing padding
        int rowBytesLength = width * pixelStride;
        byte[] cleanBytes = new byte[rowBytesLength * height];
        for (int row = 0; row < height; row++) {
            int rowStartOffset = row * rowStride;
            buffer.position(rowStartOffset);
            buffer.get(cleanBytes, row * rowBytesLength, rowBytesLength);
        }

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(cleanBytes));
        return bitmap;
    }

    /**
     * Chuẩn hóa vùng cắt {@link Rect} vào trong phạm vi {@code [0, 0, maxWidth, maxHeight]}.
     * Tự động hoán đổi {@code left/right} hoặc {@code top/bottom} nếu người dùng kéo ngược hướng.
     *
     * @return {@link Rect} hợp lệ có diện tích &gt; 0, hoặc {@code null} nếu rỗng / nằm ngoài hoàn toàn.
     */
    @Nullable
    public static Rect clampCropRect(@Nullable Rect cropRect, int maxWidth, int maxHeight) {
        if (cropRect == null || maxWidth <= 0 || maxHeight <= 0) {
            return null;
        }

        int rawLeft = Math.min(cropRect.left, cropRect.right);
        int rawRight = Math.max(cropRect.left, cropRect.right);
        int rawTop = Math.min(cropRect.top, cropRect.bottom);
        int rawBottom = Math.max(cropRect.top, cropRect.bottom);

        int clampedLeft = Math.max(0, Math.min(rawLeft, maxWidth));
        int clampedRight = Math.max(0, Math.min(rawRight, maxWidth));
        int clampedTop = Math.max(0, Math.min(rawTop, maxHeight));
        int clampedBottom = Math.max(0, Math.min(rawBottom, maxHeight));

        if (clampedRight <= clampedLeft || clampedBottom <= clampedTop) {
            return null;
        }
        return new Rect(clampedLeft, clampedTop, clampedRight, clampedBottom);
    }

    /**
     * Cập nhật lại kích thước {@link ImageReader} và {@link VirtualDisplay} khi xoay màn hình
     * hoặc thay đổi kích thước cửa sổ trên Android 14+.
     */
    private void reconfigureCaptureSizeLocked(int newWidth, int newHeight) {
        if (!isRunning || virtualDisplay == null || captureHandler == null) {
            return;
        }

        closeLatestImageLocked();
        ImageReader oldReader = imageReader;

        captureWidth = newWidth;
        captureHeight = newHeight;

        ImageReader newReader = ImageReader.newInstance(
                captureWidth,
                captureHeight,
                PixelFormat.RGBA_8888,
                MAX_IMAGES
        );
        newReader.setOnImageAvailableListener(imageAvailableListener, captureHandler);
        imageReader = newReader;

        virtualDisplay.resize(captureWidth, captureHeight, screenDensityDpi);
        virtualDisplay.setSurface(newReader.getSurface());

        if (oldReader != null) {
            oldReader.setOnImageAvailableListener(null, null);
            oldReader.close();
        }
    }

    private void resolveScreenMetrics() {
        WindowManager windowManager =
                (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics resourceMetrics = appContext.getResources().getDisplayMetrics();
        screenDensityDpi = resourceMetrics.densityDpi;

        if (windowManager == null) {
            captureWidth = resourceMetrics.widthPixels;
            captureHeight = resourceMetrics.heightPixels;
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics windowMetrics = windowManager.getCurrentWindowMetrics();
            Rect bounds = windowMetrics.getBounds();
            captureWidth = bounds.width();
            captureHeight = bounds.height();
        } else {
            DisplayMetrics realMetrics = new DisplayMetrics();
            Display defaultDisplay = windowManager.getDefaultDisplay();
            if (defaultDisplay != null) {
                defaultDisplay.getRealMetrics(realMetrics);
                captureWidth = realMetrics.widthPixels;
                captureHeight = realMetrics.heightPixels;
                screenDensityDpi = realMetrics.densityDpi;
            } else {
                captureWidth = resourceMetrics.widthPixels;
                captureHeight = resourceMetrics.heightPixels;
            }
        }
    }

    /**
     * Dừng phiên chụp màn hình và giải phóng toàn bộ tài nguyên ({@link VirtualDisplay},
     * {@link ImageReader}, {@link MediaProjection}, {@link HandlerThread}).
     */
    public void release() {
        releaseInternal(false);
    }

    private void releaseInternal(boolean fromSystemStop) {
        boolean wasRunning;
        PendingCaptureRequest cancelledRequest;
        MediaProjection projectionToStop;
        Handler handlerToClear;
        HandlerThread threadToQuit;

        synchronized (frameLock) {
            wasRunning = isRunning;
            isRunning = false;

            cancelledRequest = pendingRequest;
            pendingRequest = null;
            if (cancelledRequest != null && cancelledRequest.timeoutRunnable != null && captureHandler != null) {
                captureHandler.removeCallbacks(cancelledRequest.timeoutRunnable);
            }

            // Phải đóng Image đang giữ trước khi đóng ImageReader
            closeLatestImageLocked();

            if (virtualDisplay != null) {
                try {
                    virtualDisplay.release();
                } catch (Exception ignored) {
                    // Bỏ qua lỗi khi giải phóng tài nguyên hệ thống
                }
                virtualDisplay = null;
            }

            if (imageReader != null) {
                try {
                    imageReader.setOnImageAvailableListener(null, null);
                    imageReader.close();
                } catch (Exception ignored) {
                    // Bỏ qua lỗi khi đóng ImageReader
                }
                imageReader = null;
            }

            projectionToStop = mediaProjection;
            mediaProjection = null;

            handlerToClear = captureHandler;
            captureHandler = null;

            threadToQuit = captureThread;
            captureThread = null;
        }

        if (cancelledRequest != null) {
            postError(cancelledRequest.callback,
                    new IllegalStateException("Phiên chụp màn hình đã bị dừng."));
        }

        if (projectionToStop != null) {
            try {
                projectionToStop.unregisterCallback(projectionCallback);
            } catch (Exception ignored) {
                // Bỏ qua nếu callback đã được hủy trước đó
            }
            if (!fromSystemStop) {
                try {
                    projectionToStop.stop();
                } catch (Exception ignored) {
                    // Bỏ qua nếu projection đã dừng trước đó
                }
            }
        }

        if (handlerToClear != null) {
            handlerToClear.removeCallbacksAndMessages(null);
        }

        if (threadToQuit != null) {
            threadToQuit.quitSafely();
        }

        if (fromSystemStop && wasRunning && stateListener != null) {
            ProjectionStateListener listener = stateListener;
            mainHandler.post(listener::onProjectionStopped);
        }
    }

    private void closeLatestImageLocked() {
        if (latestImage != null) {
            try {
                latestImage.close();
            } catch (Exception ignored) {
                // Bỏ qua nếu Image đã đóng
            }
            latestImage = null;
        }
    }

    private void postSuccess(@NonNull CaptureCallback callback,
                             @NonNull Bitmap bitmap,
                             @NonNull Rect appliedRect) {
        mainHandler.post(() -> callback.onCaptured(bitmap, appliedRect));
    }

    private void postError(@NonNull CaptureCallback callback, @NonNull Exception e) {
        mainHandler.post(() -> callback.onError(e));
    }
}
