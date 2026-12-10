package com.dack.screentranslate.feature_overlay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.dack.screentranslate.feature_overlay.service.FrameDiffDetector;

import org.junit.Test;

import java.util.Arrays;

/**
 * Unit Test thuần JVM cho {@link FrameDiffDetector} (chế độ Auto-Translate - TV1).
 */
public class FrameDiffDetectorTest {

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static int[] solidFrame(int width, int height, int argbColor) {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, argbColor);
        return pixels;
    }

    @Test
    public void firstFrame_alwaysReportsChanged() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] frame = solidFrame(10, 10, rgb(120, 120, 120));

        assertFalse(detector.hasBaselineFrame());
        assertTrue(detector.hasFrameChanged(frame, 10, 10));
        assertTrue(detector.hasBaselineFrame());
        assertEquals(1.0f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void identicalFrames_reportsNotChanged() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] frame1 = solidFrame(10, 10, rgb(80, 100, 120));
        int[] frame2 = solidFrame(10, 10, rgb(80, 100, 120));

        assertTrue(detector.hasFrameChanged(frame1, 10, 10));
        assertFalse(detector.hasFrameChanged(frame2, 10, 10));
        assertEquals(0.0f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void minorNoiseBelowPixelDelta_reportsNotChanged() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] baseFrame = solidFrame(10, 10, rgb(100, 100, 100));
        // Độ sáng tăng ~10 đơn vị (nhỏ hơn ngưỡng pixelDeltaThreshold = 20)
        int[] noisyFrame = solidFrame(10, 10, rgb(110, 110, 110));

        assertTrue(detector.hasFrameChanged(baseFrame, 10, 10));
        assertFalse(detector.hasFrameChanged(noisyFrame, 10, 10));
        assertEquals(0.0f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void smallAreaBelowRatioThreshold_reportsNotChanged() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] baseFrame = solidFrame(10, 10, rgb(30, 30, 30));
        int[] minorChangeFrame = solidFrame(10, 10, rgb(30, 30, 30));

        // Chỉ 4/100 pixel đổi (4% < ngưỡng 5%) — giống icon đồng hồ / pin nhảy nhẹ
        for (int i = 0; i < 4; i++) {
            minorChangeFrame[i] = rgb(250, 250, 250);
        }

        assertTrue(detector.hasFrameChanged(baseFrame, 10, 10));
        assertFalse(detector.hasFrameChanged(minorChangeFrame, 10, 10));
        assertEquals(0.04f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void largeChangeMeetingThreshold_reportsChangedAndUpdatesBaseline() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] baseFrame = solidFrame(10, 10, rgb(20, 20, 20));
        int[] changedFrame = solidFrame(10, 10, rgb(20, 20, 20));

        // 6/100 pixel đổi (6% >= ngưỡng 5%) -> kích hoạt dịch lại
        for (int i = 0; i < 6; i++) {
            changedFrame[i] = rgb(240, 240, 240);
        }

        assertTrue(detector.hasFrameChanged(baseFrame, 10, 10));
        assertTrue(detector.hasFrameChanged(changedFrame, 10, 10));
        assertEquals(0.06f, detector.getLastDiffRatio(), 0.0001f);

        // Khung hình tiếp theo giống hệt changedFrame -> không dịch lại
        assertFalse(detector.hasFrameChanged(changedFrame.clone(), 10, 10));
        assertEquals(0.0f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void gradualCumulativeChanges_triggersWhenTotalDiffExceedsThreshold() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] frame0 = solidFrame(10, 10, rgb(10, 10, 10));
        assertTrue(detector.hasFrameChanged(frame0, 10, 10));

        // Lần 1: đổi 3 pixel (3% < 5%) -> bỏ qua, giữ nguyên baseline frame0
        int[] frame1 = frame0.clone();
        for (int i = 0; i < 3; i++) {
            frame1[i] = rgb(255, 255, 255);
        }
        assertFalse(detector.hasFrameChanged(frame1, 10, 10));

        // Lần 2: đổi thêm 3 pixel nữa (tổng 6% so với frame0 >= 5%) -> phải nhận diện thay đổi
        int[] frame2 = frame1.clone();
        for (int i = 3; i < 6; i++) {
            frame2[i] = rgb(255, 255, 255);
        }
        assertTrue(detector.hasFrameChanged(frame2, 10, 10));
        assertEquals(0.06f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void dimensionChange_reportsChanged() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] portrait = solidFrame(8, 12, rgb(100, 100, 100));
        int[] landscape = solidFrame(12, 8, rgb(100, 100, 100));

        assertTrue(detector.hasFrameChanged(portrait, 8, 12));
        // Cùng tổng 96 pixel và cùng màu nhưng đổi chiều ngang/dọc (xoay màn hình)
        assertTrue(detector.hasFrameChanged(landscape, 12, 8));
        assertEquals(1.0f, detector.getLastDiffRatio(), 0.0001f);
    }

    @Test
    public void reset_clearsBaselineSoSameFrameTriggersAgain() {
        FrameDiffDetector detector = new FrameDiffDetector(10, 10, 20, 0.05f);
        int[] frame = solidFrame(10, 10, rgb(60, 60, 60));

        assertTrue(detector.hasFrameChanged(frame, 10, 10));
        assertFalse(detector.hasFrameChanged(frame, 10, 10));

        detector.reset();
        assertFalse(detector.hasBaselineFrame());
        assertTrue(detector.hasFrameChanged(frame, 10, 10));
    }

    @Test
    public void invalidInputs_returnFalseWithoutCorruptingBaseline() {
        FrameDiffDetector detector = new FrameDiffDetector(4, 4, 20, 0.05f);
        int[] validFrame = solidFrame(4, 4, rgb(90, 90, 90));
        assertTrue(detector.hasFrameChanged(validFrame, 4, 4));

        assertFalse(detector.hasFrameChanged((int[]) null));
        assertFalse(detector.hasFrameChanged(new int[0]));
        assertFalse(detector.hasFrameChanged(validFrame, 0, 4));
        assertFalse(detector.hasFrameChanged(validFrame, 4, -1));
        assertFalse(detector.hasFrameChanged(new int[5], 4, 4));

        // Baseline cũ vẫn nguyên vẹn sau các đầu vào lỗi
        assertTrue(detector.hasBaselineFrame());
        assertFalse(detector.hasFrameChanged(validFrame, 4, 4));
    }

    @Test
    public void argbToLuminance_andCalculateDiffRatio_computeExpectedValues() {
        assertEquals(0, FrameDiffDetector.argbToLuminance(rgb(0, 0, 0)));
        assertEquals(255, FrameDiffDetector.argbToLuminance(rgb(255, 255, 255)));

        int[] prev = {10, 20, 30, 40};
        int[] curr = {10, 25, 80, 100};
        // Chỉ vị trí 2 (|30-80|=50 > 20) và 3 (|40-100|=60 > 20) thay đổi -> 2/4 = 0.5
        assertEquals(0.5f, FrameDiffDetector.calculateDiffRatio(prev, curr, 20), 0.0001f);
        assertEquals(0.0f, FrameDiffDetector.calculateDiffRatio(null, null, 20), 0.0001f);
        assertEquals(1.0f, FrameDiffDetector.calculateDiffRatio(prev, new int[]{10, 20}, 20), 0.0001f);
    }

    @Test(expected = IllegalArgumentException.class)
    public void constructor_rejectsInvalidDiffRatioThreshold() {
        new FrameDiffDetector(64, 64, 20, 1.5f);
    }

    @Test(expected = IllegalArgumentException.class)
    public void constructor_rejectsInvalidSampleSize() {
        new FrameDiffDetector(0, 64, 20, 0.05f);
    }
}
