package com.dack.screentranslate.feature_pro_ml.ml;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.utils.AppExecutors;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Quản lý nhận diện văn bản trên ảnh chụp màn hình bằng Google ML Kit OCR (chạy offline on-device).
 * <p>
 * Hỗ trợ đa ngôn ngữ:
 * <ul>
 *     <li>Mặc định (Free): chữ Latin (Tiếng Anh, Tiếng Việt, Tiếng Pháp...).</li>
 *     <li>Mở rộng (Pro): Tiếng Nhật ({@code "ja"}), Tiếng Hàn ({@code "ko"}), Tiếng Trung ({@code "zh"}).</li>
 * </ul>
 */
public class MlKitOcrManager {

    private static final String SCRIPT_LATIN = "latin";
    private static final String SCRIPT_JAPANESE = "ja";
    private static final String SCRIPT_KOREAN = "ko";
    private static final String SCRIPT_CHINESE = "zh";

    /**
     * Lưu cache các TextRecognizer đã tạo để tái sử dụng giữa nhiều khung hình (tối ưu cho Auto-Translate).
     */
    private final Map<String, TextRecognizer> recognizerCache = new HashMap<>();

    /**
     * Đại diện cho 1 khối văn bản nhận diện được cùng vị trí hình chữ nhật trên ảnh.
     * TV1 (Overlay) dùng {@code boundingBox} để vẽ đè bản dịch đúng vị trí.
     */
    public static class OcrBlock {
        private final String text;
        private final Rect boundingBox;

        public OcrBlock(@NonNull String text, @Nullable Rect boundingBox) {
            this.text = text;
            this.boundingBox = boundingBox;
        }

        @NonNull
        public String getText() {
            return text;
        }

        @Nullable
        public Rect getBoundingBox() {
            return boundingBox;
        }
    }

    /**
     * Callback trả kết quả OCR bất đồng bộ để không chặn luồng giao diện (UI Thread).
     */
    public interface OcrCallback {
        void onSuccess(@NonNull List<OcrBlock> blocks, @NonNull String fullText);

        void onError(@NonNull Exception e);
    }

    /**
     * Nhận diện văn bản với bộ chữ Latin mặc định (gói Free).
     */
    public void recognizeText(@NonNull Bitmap bitmap, @NonNull OcrCallback callback) {
        recognizeText(bitmap, "en", callback);
    }

    /**
     * Nhận diện văn bản từ ảnh Bitmap theo ngôn ngữ nguồn được chọn.
     *
     * @param bitmap     Ảnh chụp màn hình hoặc ảnh vùng chọn từ TV1 (ScreenCaptureManager).
     * @param sourceLang Mã ngôn ngữ ISO-639-1 (vd: {@code "en"}, {@code "ja"}, {@code "ko"}, {@code "zh"}).
     * @param callback   Callback nhận danh sách khối chữ kèm tọa độ hoặc lỗi.
     */
    public void recognizeText(@Nullable Bitmap bitmap,
                              @Nullable String sourceLang,
                              @NonNull OcrCallback callback) {
        if (bitmap == null || bitmap.isRecycled()) {
            callback.onError(new IllegalArgumentException("Ảnh đầu vào không hợp lệ hoặc đã bị giải phóng."));
            return;
        }

        // Bước 1: Chuyển Bitmap sang InputImage chuẩn của ML Kit (góc xoay 0 độ vì là ảnh màn hình)
        InputImage image = InputImage.fromBitmap(bitmap, 0);

        // Bước 2: Lấy TextRecognizer phù hợp với ngôn ngữ nguồn từ cache
        TextRecognizer recognizer = getOrCreateRecognizer(sourceLang);

        // Bước 3: Chạy nhận diện bất đồng bộ và gom danh sách TextBlock + tọa độ Rect
        recognizer.process(image)
                .addOnSuccessListener(visionText -> {
                    List<OcrBlock> blocks = extractBlocks(visionText);
                    String fullText = visionText.getText().trim();
                    callback.onSuccess(blocks, fullText);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Nhận diện văn bản từ ảnh {@link Uri} (camera hoặc thư viện), tự xử lý xoay EXIF qua {@link InputImage#fromFilePath}.
     */
    public void recognizeFromUri(@NonNull Context context,
                                 @Nullable Uri imageUri,
                                 @Nullable String sourceLang,
                                 @NonNull OcrCallback callback) {
        if (imageUri == null) {
            callback.onError(new IllegalArgumentException("Đường dẫn ảnh không hợp lệ."));
            return;
        }
        final Context appContext = context.getApplicationContext();
        final AppExecutors executors = AppExecutors.getInstance();
        executors.diskIO().execute(() -> {
            final InputImage image;
            try {
                image = InputImage.fromFilePath(appContext, imageUri);
            } catch (Exception | OutOfMemoryError e) {
                Exception wrapped = e instanceof Exception
                        ? (Exception) e
                        : new RuntimeException("Ảnh quá lớn để xử lý OCR.", e);
                executors.mainThread().execute(() -> callback.onError(wrapped));
                return;
            }

            final TextRecognizer recognizer = getOrCreateRecognizer(sourceLang);
            recognizer.process(image)
                    .addOnSuccessListener(visionText -> {
                        List<OcrBlock> blocks = extractBlocks(visionText);
                        String fullText = visionText.getText().trim();
                        executors.mainThread().execute(() -> callback.onSuccess(blocks, fullText));
                    })
                    .addOnFailureListener(e -> executors.mainThread().execute(() -> callback.onError(e)));
        });
    }

    /**
     * Trích xuất các khối văn bản không rỗng từ kết quả {@link Text} của ML Kit.
     */
    @NonNull
    private List<OcrBlock> extractBlocks(@NonNull Text visionText) {
        List<OcrBlock> result = new ArrayList<>();
        for (Text.TextBlock block : visionText.getTextBlocks()) {
            String blockText = block.getText().trim();
            if (!blockText.isEmpty()) {
                result.add(new OcrBlock(blockText, block.getBoundingBox()));
            }
        }
        return result;
    }

    /**
     * Ánh xạ mã ngôn ngữ (vd: "ja-JP", "zh-CN", "ko", "en") sang loại bộ chữ của ML Kit.
     */
    @NonNull
    public static String resolveScriptKey(@Nullable String sourceLang) {
        if (sourceLang == null || sourceLang.trim().isEmpty()) {
            return SCRIPT_LATIN;
        }
        String normalized = sourceLang.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("ja")) {
            return SCRIPT_JAPANESE;
        }
        if (normalized.startsWith("ko")) {
            return SCRIPT_KOREAN;
        }
        if (normalized.startsWith("zh")) {
            return SCRIPT_CHINESE;
        }
        return SCRIPT_LATIN;
    }

    /**
     * Lấy bộ nhận diện trong cache hoặc khởi tạo mới nếu chưa có.
     */
    @NonNull
    private synchronized TextRecognizer getOrCreateRecognizer(@Nullable String sourceLang) {
        String scriptKey = resolveScriptKey(sourceLang);
        TextRecognizer cached = recognizerCache.get(scriptKey);
        if (cached != null) {
            return cached;
        }

        TextRecognizer created;
        switch (scriptKey) {
            case SCRIPT_JAPANESE:
                created = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
                break;
            case SCRIPT_KOREAN:
                created = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
                break;
            case SCRIPT_CHINESE:
                created = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                break;
            default:
                created = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                break;
        }

        recognizerCache.put(scriptKey, created);
        return created;
    }

    /**
     * Giải phóng toàn bộ TextRecognizer khi tắt Service/Activity để tránh rò rỉ bộ nhớ (memory leak).
     */
    public synchronized void close() {
        for (TextRecognizer recognizer : recognizerCache.values()) {
            recognizer.close();
        }
        recognizerCache.clear();
    }
}
