package com.dack.screentranslate.feature_overlay.service;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Bộ phát hiện thay đổi giữa 2 khung hình liên tiếp cho chế độ <b>Auto-Translate</b>
 * ({@code feature_overlay} - TV1).
 * <p>
 * Cơ chế hoạt động:
 * <ol>
 *     <li>Thu nhỏ ảnh về lưới mẫu nhẹ (mặc định {@code 64x64} = 4.096 pixel) để tính toán &lt; 1ms.</li>
 *     <li>Quy đổi ARGB sang độ sáng xám (luminance 0..255) bằng số học nguyên nhanh.</li>
 *     <li>So sánh với <b>khung hình tham chiếu đã dịch gần nhất</b>; chỉ kích hoạt OCR + dịch lại
 *         khi tỷ lệ điểm ảnh thay đổi vượt ngưỡng {@code diffRatioThreshold}, giúp tiết kiệm pin,
 *         tránh lag và không bỏ sót trường hợp màn hình thay đổi từ từ.</li>
 * </ol>
 * Các hàm cốt lõi thao tác trên mảng {@code int[]} thuần Java để chạy Unit Test trực tiếp trên JVM.
 */
public class FrameDiffDetector {

    public static final int DEFAULT_SAMPLE_WIDTH = 64;
    public static final int DEFAULT_SAMPLE_HEIGHT = 64;
    public static final int DEFAULT_PIXEL_DELTA_THRESHOLD = 20;
    public static final float DEFAULT_DIFF_RATIO_THRESHOLD = 0.03f;

    private final int sampleWidth;
    private final int sampleHeight;
    private final int pixelDeltaThreshold;
    private final float diffRatioThreshold;

    @Nullable
    private int[] baselineLuminance;
    private int baselineWidth;
    private int baselineHeight;
    private float lastDiffRatio;

    /**
     * Khởi tạo bộ so sánh khung hình với thông số mặc định tối ưu cho dịch màn hình.
     */
    public FrameDiffDetector() {
        this(
                DEFAULT_SAMPLE_WIDTH,
                DEFAULT_SAMPLE_HEIGHT,
                DEFAULT_PIXEL_DELTA_THRESHOLD,
                DEFAULT_DIFF_RATIO_THRESHOLD
        );
    }

    /**
     * Khởi tạo bộ so sánh khung hình với thông số tùy chỉnh.
     *
     * @param sampleWidth         Chiều rộng lưới lấy mẫu (&gt; 0).
     * @param sampleHeight        Chiều cao lưới lấy mẫu (&gt; 0).
     * @param pixelDeltaThreshold Độ chênh lệch độ sáng tối thiểu (0..255) để xem 1 pixel đã đổi.
     * @param diffRatioThreshold  Tỷ lệ pixel thay đổi tối thiểu (0.0..1.0) để kết luận khung hình đổi.
     */
    public FrameDiffDetector(int sampleWidth,
                             int sampleHeight,
                             int pixelDeltaThreshold,
                             float diffRatioThreshold) {
        if (sampleWidth <= 0 || sampleHeight <= 0) {
            throw new IllegalArgumentException("Kích thước lấy mẫu phải lớn hơn 0.");
        }
        if (pixelDeltaThreshold < 0 || pixelDeltaThreshold > 255) {
            throw new IllegalArgumentException("pixelDeltaThreshold phải nằm trong [0, 255].");
        }
        if (Float.isNaN(diffRatioThreshold) || diffRatioThreshold < 0.0f || diffRatioThreshold > 1.0f) {
            throw new IllegalArgumentException("diffRatioThreshold phải nằm trong [0.0, 1.0].");
        }

        this.sampleWidth = sampleWidth;
        this.sampleHeight = sampleHeight;
        this.pixelDeltaThreshold = pixelDeltaThreshold;
        this.diffRatioThreshold = diffRatioThreshold;
    }

    public int getSampleWidth() {
        return sampleWidth;
    }

    public int getSampleHeight() {
        return sampleHeight;
    }

    public int getPixelDeltaThreshold() {
        return pixelDeltaThreshold;
    }

    public float getDiffRatioThreshold() {
        return diffRatioThreshold;
    }

    /**
     * Trả về tỷ lệ khác biệt của lần so sánh gần nhất (0.0f đến 1.0f).
     */
    public synchronized float getLastDiffRatio() {
        return lastDiffRatio;
    }

    /**
     * Kiểm tra đã có khung hình tham chiếu trong bộ nhớ đệm hay chưa.
     */
    public synchronized boolean hasBaselineFrame() {
        return baselineLuminance != null;
    }

    /**
     * Xóa khung hình tham chiếu cũ (gọi khi tắt/bật lại Auto-Translate hoặc đổi vùng cắt {@code Rect}).
     */
    public synchronized void reset() {
        baselineLuminance = null;
        baselineWidth = 0;
        baselineHeight = 0;
        lastDiffRatio = 0.0f;
    }

    /**
     * So sánh {@link Bitmap} hiện tại với khung hình tham chiếu đã dịch gần nhất.
     * Ảnh đầu vào sẽ được thu nhỏ tạm thời về {@code sampleWidth x sampleHeight} rồi tự giải phóng bản thu nhỏ.
     *
     * @return {@code true} nếu đây là khung hình đầu tiên hoặc màn hình đã thay đổi đáng kể.
     */
    public synchronized boolean hasFrameChanged(@Nullable Bitmap currentBitmap) {
        if (currentBitmap == null || currentBitmap.isRecycled()) {
            return false;
        }
        int width = currentBitmap.getWidth();
        int height = currentBitmap.getHeight();
        if (width <= 0 || height <= 0) {
            return false;
        }

        Bitmap sampled = null;
        try {
            if (width == sampleWidth && height == sampleHeight) {
                sampled = currentBitmap;
            } else {
                sampled = Bitmap.createScaledBitmap(currentBitmap, sampleWidth, sampleHeight, false);
            }

            int[] pixels = new int[sampleWidth * sampleHeight];
            sampled.getPixels(pixels, 0, sampleWidth, 0, 0, sampleWidth, sampleHeight);
            return hasFrameChanged(pixels, sampleWidth, sampleHeight);
        } finally {
            if (sampled != null && sampled != currentBitmap && !sampled.isRecycled()) {
                sampled.recycle();
            }
        }
    }

    /**
     * So sánh mảng pixel ARGB (mặc định chiều cao = 1) với khung hình tham chiếu.
     */
    public synchronized boolean hasFrameChanged(@Nullable int[] argbPixels) {
        if (argbPixels == null || argbPixels.length == 0) {
            return false;
        }
        return hasFrameChanged(argbPixels, argbPixels.length, 1);
    }

    /**
     * So sánh mảng pixel ARGB kích thước {@code width x height} với khung hình tham chiếu.
     * <p>
     * Chỉ cập nhật {@code baselineLuminance} khi khung hình được xác nhận đã thay đổi,
     * giúp bắt chính xác cả các thay đổi tích lũy qua nhiều chu kỳ liên tiếp.
     */
    public synchronized boolean hasFrameChanged(@Nullable int[] argbPixels, int width, int height) {
        if (argbPixels == null || width <= 0 || height <= 0) {
            return false;
        }
        long expectedLength = (long) width * (long) height;
        if (expectedLength <= 0 || argbPixels.length < expectedLength) {
            return false;
        }

        int pixelCount = (int) expectedLength;
        int[] currentLuminance = toLuminanceArray(argbPixels, pixelCount);

        // Khung hình đầu tiên hoặc kích thước thay đổi (vd xoay màn hình / đổi vùng Rect)
        if (baselineLuminance == null || baselineWidth != width || baselineHeight != height) {
            baselineLuminance = currentLuminance;
            baselineWidth = width;
            baselineHeight = height;
            lastDiffRatio = 1.0f;
            return true;
        }

        float diffRatio = calculateDiffRatio(baselineLuminance, currentLuminance, pixelDeltaThreshold);
        lastDiffRatio = diffRatio;

        if (diffRatio >= diffRatioThreshold) {
            baselineLuminance = currentLuminance;
            return true;
        }
        return false;
    }

    /**
     * Chuyển 1 pixel ARGB sang giá trị độ sáng xám (0..255) theo hệ số gần chuẩn ITU-R BT.601:
     * {@code Y = (77*R + 150*G + 29*B) >> 8}.
     */
    public static int argbToLuminance(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return (77 * r + 150 * g + 29 * b) >> 8;
    }

    /**
     * Chuyển mảng pixel ARGB sang mảng độ sáng xám (0..255).
     */
    @NonNull
    public static int[] toLuminanceArray(@NonNull int[] argbPixels, int count) {
        int safeCount = Math.max(0, Math.min(count, argbPixels.length));
        int[] result = new int[safeCount];
        for (int i = 0; i < safeCount; i++) {
            result[i] = argbToLuminance(argbPixels[i]);
        }
        return result;
    }

    /**
     * Tính tỷ lệ điểm ảnh thay đổi giữa 2 mảng độ sáng xám (trả về trong đoạn {@code [0.0f, 1.0f]}).
     *
     * @param prevLuminance       Mảng độ sáng khung hình tham chiếu.
     * @param currLuminance       Mảng độ sáng khung hình mới.
     * @param pixelDeltaThreshold Ngưỡng chênh lệch độ sáng để coi 1 pixel đã thay đổi.
     */
    public static float calculateDiffRatio(@Nullable int[] prevLuminance,
                                           @Nullable int[] currLuminance,
                                           int pixelDeltaThreshold) {
        boolean prevEmpty = (prevLuminance == null || prevLuminance.length == 0);
        boolean currEmpty = (currLuminance == null || currLuminance.length == 0);
        if (prevEmpty && currEmpty) {
            return 0.0f;
        }
        if (prevEmpty || currEmpty) {
            return 1.0f;
        }
        if (prevLuminance.length != currLuminance.length) {
            return 1.0f;
        }

        int changedPixels = 0;
        int total = prevLuminance.length;
        for (int i = 0; i < total; i++) {
            if (Math.abs(prevLuminance[i] - currLuminance[i]) > pixelDeltaThreshold) {
                changedPixels++;
            }
        }
        return (float) changedPixels / (float) total;
    }
}
