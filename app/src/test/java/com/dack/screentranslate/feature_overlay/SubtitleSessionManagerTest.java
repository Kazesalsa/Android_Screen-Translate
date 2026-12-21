package com.dack.screentranslate.feature_overlay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import com.dack.screentranslate.feature_overlay.subtitle.SubtitleSessionManager;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitOcrManager;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class SubtitleSessionManagerTest {

    private static Rect makeRect(int left, int top, int right, int bottom) {
        Rect r = new Rect();
        r.left = left;
        r.top = top;
        r.right = right;
        r.bottom = bottom;
        return r;
    }

    @Test
    public void mergeBlocksIntoSubtitleSentence_sortsReadingOrderAndJoinsWrappedLines() {
        // Khối dòng 2 truyền vào trước khối dòng 1 để kiểm tra sắp xếp theo tọa độ Y -> X
        MlKitOcrManager.OcrBlock bottomLine = new MlKitOcrManager.OcrBlock(
                "national systems.",
                makeRect(80, 150, 420, 185)
        );
        MlKitOcrManager.OcrBlock topLineLeft = new MlKitOcrManager.OcrBlock(
                "We must build",
                makeRect(60, 100, 260, 136)
        );
        MlKitOcrManager.OcrBlock topLineRight = new MlKitOcrManager.OcrBlock(
                "inter-",
                makeRect(270, 102, 360, 136)
        );

        String merged = SubtitleSessionManager.mergeBlocksIntoSubtitleSentence(
                Arrays.asList(bottomLine, topLineRight, topLineLeft),
                "en"
        );
        assertEquals("We must build international systems.", merged);
    }

    @Test
    public void mergeBlocksIntoSubtitleSentence_joinsJapaneseWithoutExtraSpaces() {
        MlKitOcrManager.OcrBlock line1 = new MlKitOcrManager.OcrBlock(
                "明日は雨が",
                makeRect(100, 50, 300, 84)
        );
        MlKitOcrManager.OcrBlock line2 = new MlKitOcrManager.OcrBlock(
                "降るでしょう",
                makeRect(100, 92, 320, 126)
        );

        String merged = SubtitleSessionManager.mergeBlocksIntoSubtitleSentence(
                Arrays.asList(line2, line1),
                "ja"
        );
        assertEquals("明日は雨が降るでしょう", merged);
    }

    @Test
    public void areSubtitlesEquivalent_absorbsMinorOcrJitterFromMovingVideoBackground() {
        String frame1 = "We have to protect the northern gate!";
        String frame2 = "We have to pr0tect the northern gate";
        String frame3 = "Open the eastern bridge immediately!";

        assertTrue(SubtitleSessionManager.areSubtitlesEquivalent(frame1, frame2));
        assertFalse(SubtitleSessionManager.areSubtitlesEquivalent(frame1, frame3));
    }

    @Test
    public void isNoiseOnly_filtersBackgroundArtifactsButKeepsSingleCjkDialogue() {
        assertTrue(SubtitleSessionManager.isNoiseOnly(""));
        assertTrue(SubtitleSessionManager.isNoiseOnly(" | - . "));
        assertTrue(SubtitleSessionManager.isNoiseOnly("I"));

        assertFalse(SubtitleSessionManager.isNoiseOnly("No"));
        assertFalse(SubtitleSessionManager.isNoiseOnly("何"));
        assertFalse(SubtitleSessionManager.isNoiseOnly("네"));
    }

    @Test
    public void recordSubtitle_deduplicatesConsecutiveEquivalentLinesAndFormatsExport() {
        SubtitleSessionManager manager = new SubtitleSessionManager();
        long t0 = 1_700_000_000_000L;
        manager.beginOrResumeLiveSession(t0);

        assertTrue(manager.shouldTranslateCandidate("Welcome to the distributed systems course."));
        assertTrue(manager.recordSubtitle(
                "Welcome to the distributed systems course.",
                "Chào mừng đến với khóa học hệ phân tán.",
                "en",
                "vi",
                t0
        ));

        // Khung hình kế tiếp bị nhiễu 1 ký tự do nền video chuyển động -> phải tự bỏ qua
        assertFalse(manager.shouldTranslateCandidate("Welcome to the distributed systerns course"));
        assertFalse(manager.recordSubtitle(
                "Welcome to the distributed systerns course",
                "Chào mừng đến với khóa học hệ phân tán.",
                "en",
                "vi",
                t0 + 800L
        ));

        // Câu mới xuất hiện ở giây thứ 5
        assertTrue(manager.shouldTranslateCandidate("Today we will study consensus algorithms."));
        assertTrue(manager.recordSubtitle(
                "Today we will study consensus algorithms.",
                "Hôm nay chúng ta sẽ học các thuật toán đồng thuận.",
                "en",
                "vi",
                t0 + 5_000L
        ));

        List<SubtitleSessionManager.SubtitleEntry> entries = manager.getEntriesSnapshot();
        assertEquals(2, entries.size());
        assertEquals("00:00", entries.get(0).getFormattedTimestamp());
        assertEquals("00:05", entries.get(1).getFormattedTimestamp());

        String exported = manager.exportFormattedTranscript();
        assertTrue(exported.contains("[00:00] Welcome to the distributed systems course."));
        assertTrue(exported.contains("→ Hôm nay chúng ta sẽ học các thuật toán đồng thuận."));
    }

    @Test
    public void translationCache_hitsNormalizedEquivalentKey() {
        SubtitleSessionManager manager = new SubtitleSessionManager();
        manager.putCachedTranslation("en", "vi", "Watch out!", "Cẩn thận đấy!");

        String hit = manager.getCachedTranslation("EN", "VI", "watch out");
        assertNotNull(hit);
        assertEquals("Cẩn thận đấy!", hit);
    }
}
