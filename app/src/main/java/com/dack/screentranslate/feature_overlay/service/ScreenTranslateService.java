package com.dack.screentranslate.feature_overlay.service;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;

import android.view.WindowManager;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.contract.VocabSaveContract;
import com.dack.screentranslate.common.contract.WordTranslateContract;
import com.dack.screentranslate.common.main.MainActivity;
import com.dack.screentranslate.common.utils.PermissionHelper;
import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_dictionary.quicksave.QuickSaveWordDialogView;
import com.dack.screentranslate.feature_overlay.subtitle.PinnedRegionFrameOverlayView;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleBarOverlayView;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleSessionManager;
import com.dack.screentranslate.feature_overlay.subtitle.SubtitleTranscriptActivity;
import com.dack.screentranslate.feature_overlay.view.FloatingBubbleController;
import com.dack.screentranslate.feature_overlay.view.RegionSelectOverlayView;
import com.dack.screentranslate.feature_overlay.view.TranslationOverlayView;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitOcrManager;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;

import android.content.res.Configuration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * {@link Service} chạy nền ({@code foregroundServiceType="mediaProjection"}) điều phối trọn vẹn
 * luồng dịch màn hình của phân hệ Overlay ({@code feature_overlay} - TV1):
 * <p>
 * {@link ScreenCaptureManager} (chụp {@link Bitmap} toàn màn hình hoặc vùng {@link Rect})
 * &rarr; {@link FrameDiffDetector} (lọc khung hình trùng ở chế độ Auto-Translate)
 * &rarr; {@link MlKitOcrManager#recognizeText} (nhận diện văn bản kèm tọa độ)
 * &rarr; {@link MlKitTranslateManager#translateBatch} (dịch hàng loạt giữ đúng thứ tự).
 * <p>
 * Tuân thủ nghiêm quy định {@code targetSdk = 35}: luôn gọi
 * {@link ServiceCompat#startForeground} với {@link ServiceInfo#FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION}
 * <b>trước</b> khi gọi {@link MediaProjectionManager#getMediaProjection(int, Intent)}.
 */
public class ScreenTranslateService extends Service {

    public static final String ACTION_START = "com.dack.screentranslate.overlay.ACTION_START";
    public static final String ACTION_STOP = "com.dack.screentranslate.overlay.ACTION_STOP";
    public static final String ACTION_CAPTURE_ONCE = "com.dack.screentranslate.overlay.ACTION_CAPTURE_ONCE";
    public static final String ACTION_CLEAR_OVERLAY = "com.dack.screentranslate.overlay.ACTION_CLEAR_OVERLAY";
    public static final String ACTION_APP_VISIBILITY = "com.dack.screentranslate.overlay.ACTION_APP_VISIBILITY";
    public static final String ACTION_START_AUTO_TRANSLATE =
            "com.dack.screentranslate.overlay.ACTION_START_AUTO_TRANSLATE";
    public static final String ACTION_STOP_AUTO_TRANSLATE =
            "com.dack.screentranslate.overlay.ACTION_STOP_AUTO_TRANSLATE";
    public static final String ACTION_OPEN_SUBTITLE_SELECTOR =
            "com.dack.screentranslate.overlay.ACTION_OPEN_SUBTITLE_SELECTOR";
    public static final String ACTION_START_SUBTITLE_MODE =
            "com.dack.screentranslate.overlay.ACTION_START_SUBTITLE_MODE";
    public static final String ACTION_STOP_SUBTITLE_MODE =
            "com.dack.screentranslate.overlay.ACTION_STOP_SUBTITLE_MODE";
    public static final String ACTION_UPDATE_LANGUAGES =
            "com.dack.screentranslate.overlay.ACTION_UPDATE_LANGUAGES";

    public static final String EXTRA_RESULT_CODE = "extra_result_code";
    public static final String EXTRA_RESULT_DATA = "extra_result_data";
    public static final String EXTRA_SOURCE_LANG = "extra_source_lang";
    public static final String EXTRA_TARGET_LANG = "extra_target_lang";
    public static final String EXTRA_CROP_RECT = "extra_crop_rect";
    public static final String EXTRA_AUTO_INTERVAL_MS = "extra_auto_interval_ms";
    public static final String EXTRA_OPEN_SUBTITLE_ON_START = "extra_open_subtitle_on_start";
    public static final String EXTRA_APP_IN_FOREGROUND = "extra_app_in_foreground";

    public static final String DEFAULT_SOURCE_LANG = "en";
    public static final String DEFAULT_TARGET_LANG = "vi";
    public static final long DEFAULT_AUTO_INTERVAL_MS = 1_500L;
    public static final long MIN_AUTO_INTERVAL_MS = 500L;
    public static final long SUBTITLE_POLL_INTERVAL_MS = 750L;

    // Dùng ID riêng biệt với TV4 (anki_study_reminder_channel / 4001) để không đụng thông báo
    private static final String CHANNEL_ID = "overlay_screen_translate_channel";
    private static final String CHANNEL_NAME = "Dịch màn hình trực tiếp";
    private static final int NOTIFICATION_ID = 1001;
    private static final int STOP_ACTION_REQUEST_CODE = 1002;
    private static final int CLEAR_ACTION_REQUEST_CODE = 1003;

    private static volatile boolean serviceInstanceAlive = false;
    private static volatile boolean ownAppInForeground = false;

    /**
     * Khối văn bản đã OCR và dịch xong, có tọa độ {@code boundingBox} đã quy đổi về tọa độ màn hình thật
     * để lớp giao diện GĐ 2 ({@code TranslationOverlayView}) vẽ đè trực tiếp.
     */
    public static final class TranslatedBlock {
        @NonNull
        private final String originalText;
        @NonNull
        private final String translatedText;
        @Nullable
        private final Rect boundingBox;

        public TranslatedBlock(@NonNull String originalText,
                               @NonNull String translatedText,
                               @Nullable Rect boundingBox) {
            this.originalText = originalText;
            this.translatedText = translatedText;
            this.boundingBox = boundingBox != null ? new Rect(boundingBox) : null;
        }

        @NonNull
        public String getOriginalText() {
            return originalText;
        }

        @NonNull
        public String getTranslatedText() {
            return translatedText;
        }

        @Nullable
        public Rect getBoundingBox() {
            return boundingBox != null ? new Rect(boundingBox) : null;
        }
    }

    /**
     * Kết quả đầy đủ của 1 lượt chụp &rarr; OCR &rarr; dịch.
     */
    public static final class TranslationResult {
        @NonNull
        private final List<TranslatedBlock> blocks;
        @NonNull
        private final String sourceLang;
        @NonNull
        private final String targetLang;
        @NonNull
        private final Rect capturedRect;
        private final boolean fromAutoTranslate;
        private final long elapsedMs;

        public TranslationResult(@NonNull List<TranslatedBlock> blocks,
                                 @NonNull String sourceLang,
                                 @NonNull String targetLang,
                                 @NonNull Rect capturedRect,
                                 boolean fromAutoTranslate,
                                 long elapsedMs) {
            this.blocks = Collections.unmodifiableList(new ArrayList<>(blocks));
            this.sourceLang = sourceLang;
            this.targetLang = targetLang;
            this.capturedRect = new Rect(capturedRect);
            this.fromAutoTranslate = fromAutoTranslate;
            this.elapsedMs = elapsedMs;
        }

        @NonNull
        public List<TranslatedBlock> getBlocks() {
            return blocks;
        }

        @NonNull
        public String getSourceLang() {
            return sourceLang;
        }

        @NonNull
        public String getTargetLang() {
            return targetLang;
        }

        @NonNull
        public Rect getCapturedRect() {
            return new Rect(capturedRect);
        }

        public boolean isFromAutoTranslate() {
            return fromAutoTranslate;
        }

        public long getElapsedMs() {
            return elapsedMs;
        }
    }

    /**
     * Listener giao tiếp giữa {@link ScreenTranslateService} và lớp UI nổi (GĐ 2) hoặc màn hình Demo.
     * Tất cả callback đều được gọi trên Main Thread.
     */
    public interface ServiceListener {
        void onServiceStateChanged(boolean projectionActive, boolean autoTranslating);

        default void onSubtitleModeStateChanged(boolean subtitleActive, boolean subtitlePaused) {
        }

        void onTranslationResult(@NonNull TranslationResult result);

        void onFrameSkippedUnchanged(float diffRatio);

        void onError(@NonNull Exception e);
    }

    /**
     * Binder nội bộ cho phép Activity / Overlay View kết nối trực tiếp tới Service đang chạy.
     */
    public class LocalBinder extends Binder {
        @NonNull
        public ScreenTranslateService getService() {
            return ScreenTranslateService.this;
        }
    }

    private final IBinder localBinder = new LocalBinder();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Set<ServiceListener> listeners = new CopyOnWriteArraySet<>();
    private final AtomicBoolean isProcessing = new AtomicBoolean(false);

    private ExecutorService diffExecutor;
    private ScreenCaptureManager screenCaptureManager;
    private FrameDiffDetector frameDiffDetector;
    private FrameDiffDetector subtitleFrameDiffDetector;
    private SubtitleSessionManager subtitleSessionManager;
    private MlKitOcrManager ocrManager;
    private MlKitTranslateManager translateManager;

    @Nullable
    private FloatingBubbleController floatingBubbleController;
    @Nullable
    private TranslationOverlayView translationOverlayView;
    @Nullable
    private PinnedRegionFrameOverlayView pinnedRegionFrameView;
    @Nullable
    private SubtitleBarOverlayView subtitleBarOverlayView;
    @Nullable
    private RegionSelectOverlayView activeRegionOverlay;
    @Nullable
    private QuickSaveWordDialogView activeQuickSaveDialog;
    @Nullable
    private TranslationResult lastTranslationResult;

    private volatile String currentSourceLang = DEFAULT_SOURCE_LANG;
    private volatile String currentTargetLang = DEFAULT_TARGET_LANG;
    private final AtomicInteger languageEpoch = new AtomicInteger(0);
    private final AtomicReference<Bitmap> inFlightBitmapRef = new AtomicReference<>();
    private long autoIntervalMs = DEFAULT_AUTO_INTERVAL_MS;

    @Nullable
    private Rect autoCropRect;
    @Nullable
    private Rect pinnedSubtitleRect;
    private volatile boolean isAutoTranslating = false;
    private volatile boolean isSubtitleModeActive = false;
    private volatile boolean isSubtitlePaused = false;
    private volatile boolean pausedForQuickSave = false;
    private int consecutiveEmptySubtitleFrames = 0;
    private volatile boolean isDestroyed = false;

    private volatile boolean systemReceiverRegistered = false;
    private final BroadcastReceiver systemNavigationReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) {
                return;
            }
            String act = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(act) || Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(act)) {
                // Người dùng khóa máy hoặc bấm Home / Đa nhiệm để thoát trang -> tự gỡ lớp phủ tạm thời
                dismissTransientOverlaysOnLeaveScreen();
            }
        }
    };

    private final Runnable autoTranslateRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAutoTranslating || isDestroyed || !isProjectionActive()) {
                return;
            }
            // Không tự quét khi đang ở trong chính app hoặc đang mở khung chọn vùng / popup lưu từ
            if (!ownAppInForeground
                    && activeRegionOverlay == null
                    && activeQuickSaveDialog == null
                    && !pausedForQuickSave) {
                captureAndTranslateInternal(autoCropRect, true);
            }
            mainHandler.postDelayed(this, autoIntervalMs);
        }
    };

    private final Runnable subtitlePollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isSubtitleModeActive || isDestroyed || !isProjectionActive()) {
                return;
            }
            if (!isSubtitlePaused && !pausedForQuickSave && !ownAppInForeground && pinnedSubtitleRect != null) {
                captureAndTranslateSubtitleTick();
            }
            mainHandler.postDelayed(this, SUBTITLE_POLL_INTERVAL_MS);
        }
    };

    // --- Các hàm tiện ích tạo Intent khởi chạy / điều khiển Service ---

    public static void notifyAppVisibility(@NonNull Context context, boolean inForeground) {
        ownAppInForeground = inForeground;
        if (!serviceInstanceAlive) {
            return;
        }
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_APP_VISIBILITY);
        intent.putExtra(EXTRA_APP_IN_FOREGROUND, inForeground);
        try {
            context.startService(intent);
        } catch (IllegalStateException ignored) {
        }
    }

    @NonNull
    public static Intent createClearOverlayIntent(@NonNull Context context) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_CLEAR_OVERLAY);
        return intent;
    }

    @NonNull
    public static Intent createStartIntent(@NonNull Context context,
                                           int resultCode,
                                           @NonNull Intent resultData,
                                           @Nullable String sourceLang,
                                           @Nullable String targetLang) {
        return createStartIntent(context, resultCode, resultData, sourceLang, targetLang, false);
    }

    @NonNull
    public static Intent createStartIntent(@NonNull Context context,
                                           int resultCode,
                                           @NonNull Intent resultData,
                                           @Nullable String sourceLang,
                                           @Nullable String targetLang,
                                           boolean openSubtitleSelectorOnStart) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_START);
        intent.putExtra(EXTRA_RESULT_CODE, resultCode);
        intent.putExtra(EXTRA_RESULT_DATA, resultData);
        intent.putExtra(EXTRA_OPEN_SUBTITLE_ON_START, openSubtitleSelectorOnStart);
        if (sourceLang != null) {
            intent.putExtra(EXTRA_SOURCE_LANG, sourceLang);
        }
        if (targetLang != null) {
            intent.putExtra(EXTRA_TARGET_LANG, targetLang);
        }
        return intent;
    }

    @NonNull
    public static Intent createStopIntent(@NonNull Context context) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_STOP);
        return intent;
    }

    @NonNull
    public static Intent createCaptureOnceIntent(@NonNull Context context, @Nullable Rect cropRect) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_CAPTURE_ONCE);
        if (cropRect != null) {
            intent.putExtra(EXTRA_CROP_RECT, new Rect(cropRect));
        }
        return intent;
    }

    @NonNull
    public static Intent createStartAutoTranslateIntent(@NonNull Context context,
                                                        @Nullable Rect cropRect,
                                                        long intervalMs) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_START_AUTO_TRANSLATE);
        intent.putExtra(EXTRA_AUTO_INTERVAL_MS, intervalMs);
        if (cropRect != null) {
            intent.putExtra(EXTRA_CROP_RECT, new Rect(cropRect));
        }
        return intent;
    }

    @NonNull
    public static Intent createStopAutoTranslateIntent(@NonNull Context context) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_STOP_AUTO_TRANSLATE);
        return intent;
    }

    @NonNull
    public static Intent createOpenSubtitleSelectorIntent(@NonNull Context context) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_OPEN_SUBTITLE_SELECTOR);
        return intent;
    }

    @NonNull
    public static Intent createStartSubtitleModeIntent(@NonNull Context context, @NonNull Rect pinnedRect) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_START_SUBTITLE_MODE);
        intent.putExtra(EXTRA_CROP_RECT, new Rect(pinnedRect));
        return intent;
    }

    @NonNull
    public static Intent createStopSubtitleModeIntent(@NonNull Context context) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_STOP_SUBTITLE_MODE);
        return intent;
    }

    @NonNull
    public static Intent createUpdateLanguagesIntent(@NonNull Context context,
                                                     @NonNull String sourceLang,
                                                     @NonNull String targetLang) {
        Intent intent = new Intent(context, ScreenTranslateService.class);
        intent.setAction(ACTION_UPDATE_LANGUAGES);
        intent.putExtra(EXTRA_SOURCE_LANG, sourceLang);
        intent.putExtra(EXTRA_TARGET_LANG, targetLang);
        return intent;
    }

    /**
     * Khởi chạy {@link ScreenTranslateService} dưới dạng ForegroundService an toàn trên Android 8–15.
     * Chỉ dùng cho {@link #ACTION_START}; các action điều khiển khác dùng {@link Context#startService}.
     */
    public static void startProjectionService(@NonNull Context context,
                                              int resultCode,
                                              @NonNull Intent resultData,
                                              @Nullable String sourceLang,
                                              @Nullable String targetLang) {
        startProjectionService(context, resultCode, resultData, sourceLang, targetLang, false);
    }

    public static void startProjectionService(@NonNull Context context,
                                              int resultCode,
                                              @NonNull Intent resultData,
                                              @Nullable String sourceLang,
                                              @Nullable String targetLang,
                                              boolean openSubtitleSelectorOnStart) {
        Intent intent = createStartIntent(
                context, resultCode, resultData, sourceLang, targetLang, openSubtitleSelectorOnStart);
        ContextCompat.startForegroundService(context, intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        isDestroyed = false;
        serviceInstanceAlive = true;

        ensureNotificationChannel();
        registerSystemNavigationReceiver();

        diffExecutor = Executors.newSingleThreadExecutor();
        frameDiffDetector = new FrameDiffDetector();
        // Lưới rộng 64x32 + độ nhạy 1.6% tối ưu riêng cho dải phụ đề nằm ngang trên video/game
        subtitleFrameDiffDetector = new FrameDiffDetector(64, 32, 18, 0.016f);
        subtitleSessionManager = SubtitleSessionManager.getInstance();
        ocrManager = new MlKitOcrManager();
        translateManager = new MlKitTranslateManager();

        screenCaptureManager = new ScreenCaptureManager(this);
        screenCaptureManager.setProjectionStateListener(this::stopServiceGracefully);
    }

    private void registerSystemNavigationReceiver() {
        if (systemReceiverRegistered) {
            return;
        }
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
            ContextCompat.registerReceiver(
                    this,
                    systemNavigationReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
            );
            systemReceiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return localBinder;
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            return START_NOT_STICKY;
        }

        String action = intent.getAction();
        switch (action) {
            case ACTION_START:
                handleActionStart(intent);
                break;
            case ACTION_STOP:
                stopServiceGracefully();
                break;
            case ACTION_CAPTURE_ONCE:
                Rect cropOnce = IntentCompat.getParcelableExtra(intent, EXTRA_CROP_RECT, Rect.class);
                captureAndTranslate(cropOnce);
                break;
            case ACTION_CLEAR_OVERLAY:
                handleUserDismissedTranslationOverlay();
                break;
            case ACTION_APP_VISIBILITY:
                boolean inFg = intent.getBooleanExtra(EXTRA_APP_IN_FOREGROUND, false);
                ownAppInForeground = inFg;
                if (inFg) {
                    dismissTransientOverlaysOnLeaveScreen();
                } else if (frameDiffDetector != null) {
                    frameDiffDetector.reset();
                }
                break;
            case ACTION_START_AUTO_TRANSLATE:
                Rect autoRect = IntentCompat.getParcelableExtra(intent, EXTRA_CROP_RECT, Rect.class);
                long interval = intent.getLongExtra(EXTRA_AUTO_INTERVAL_MS, DEFAULT_AUTO_INTERVAL_MS);
                startAutoTranslate(autoRect, interval);
                break;
            case ACTION_STOP_AUTO_TRANSLATE:
                stopAutoTranslate();
                break;
            case ACTION_OPEN_SUBTITLE_SELECTOR:
                openSubtitleRegionSelector();
                break;
            case ACTION_START_SUBTITLE_MODE:
                Rect subRect = IntentCompat.getParcelableExtra(intent, EXTRA_CROP_RECT, Rect.class);
                if (subRect != null) {
                    startSubtitleMode(subRect);
                } else {
                    openSubtitleRegionSelector();
                }
                break;
            case ACTION_STOP_SUBTITLE_MODE:
                stopSubtitleMode();
                break;
            case ACTION_UPDATE_LANGUAGES:
                updateLanguages(
                        intent.getStringExtra(EXTRA_SOURCE_LANG),
                        intent.getStringExtra(EXTRA_TARGET_LANG)
                );
                break;
            default:
                break;
        }

        return START_NOT_STICKY;
    }

    private void handleActionStart(@NonNull Intent intent) {
        updateLanguages(
                intent.getStringExtra(EXTRA_SOURCE_LANG),
                intent.getStringExtra(EXTRA_TARGET_LANG)
        );

        // Bước 1 (BẮT BUỘC trên targetSdk = 35): Gọi startForeground với FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        // TRƯỚC KHI gọi mediaProjectionManager.getMediaProjection(...)
        try {
            startForegroundMediaProjection(buildStatusText());
        } catch (Exception e) {
            notifyError(e);
            stopSelf();
            return;
        }

        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        Intent resultData = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent.class);
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            notifyError(new IllegalArgumentException(
                    "Thiếu kết quả cấp quyền MediaProjection hợp lệ (RESULT_OK + Intent data)."));
            stopServiceGracefully();
            return;
        }

        boolean openSubtitleSelector = intent.getBooleanExtra(EXTRA_OPEN_SUBTITLE_ON_START, false);

        // Bước 2: Khởi tạo MediaProjection và bắt đầu phiên chụp màn hình
        try {
            MediaProjectionManager projectionManager =
                    (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (projectionManager == null) {
                throw new IllegalStateException("Thiết bị không hỗ trợ MediaProjectionManager.");
            }

            MediaProjection projection = projectionManager.getMediaProjection(resultCode, resultData);
            if (projection == null) {
                throw new IllegalStateException("Không thể khởi tạo MediaProjection từ kết quả đã cấp.");
            }

            frameDiffDetector.reset();
            subtitleFrameDiffDetector.reset();
            screenCaptureManager.start(projection);
            ensureOverlayViewsVisible();
            updateForegroundNotification(buildStatusText());
            notifyStateChanged();

            if (openSubtitleSelector) {
                mainHandler.postDelayed(() -> {
                    if (!isDestroyed && isProjectionActive()) {
                        openSubtitleRegionSelector();
                    }
                }, 260L);
            }
        } catch (Exception e) {
            notifyError(e);
            stopServiceGracefully();
        }
    }

    // --- API công khai cho GĐ 2 UI & màn Demo tương tác trực tiếp qua LocalBinder ---

    public void addListener(@NonNull ServiceListener listener) {
        listeners.add(listener);
        mainHandler.post(() -> {
            listener.onServiceStateChanged(isProjectionActive(), isAutoTranslating);
            listener.onSubtitleModeStateChanged(isSubtitleModeActive, isSubtitlePaused);
        });
    }

    public void removeListener(@NonNull ServiceListener listener) {
        listeners.remove(listener);
    }

    public boolean isProjectionActive() {
        return screenCaptureManager != null && screenCaptureManager.isRunning();
    }

    public boolean isAutoTranslating() {
        return isAutoTranslating;
    }

    public boolean isSubtitleModeActive() {
        return isSubtitleModeActive;
    }

    public boolean isSubtitlePaused() {
        return isSubtitlePaused;
    }

    @NonNull
    public String getSourceLang() {
        return currentSourceLang;
    }

    @NonNull
    public String getTargetLang() {
        return currentTargetLang;
    }

    /**
     * Cập nhật cặp ngôn ngữ nguồn &rarr; đích (ISO-639-1, vd {@code "en"} &rarr; {@code "vi"}).
     */
    public void updateLanguages(@Nullable String sourceLang, @Nullable String targetLang) {
        boolean changed = false;
        if (sourceLang != null && !sourceLang.trim().isEmpty()) {
            String normalizedSource = sourceLang.trim();
            if (!normalizedSource.equals(currentSourceLang)) {
                currentSourceLang = normalizedSource;
                changed = true;
            }
        }
        if (targetLang != null && !targetLang.trim().isEmpty()) {
            String normalizedTarget = targetLang.trim();
            if (!normalizedTarget.equals(currentTargetLang)) {
                currentTargetLang = normalizedTarget;
                changed = true;
            }
        }
        if (changed) {
            languageEpoch.incrementAndGet();
            // Reset khung hình tham chiếu để Auto-Translate / Phụ đề trực tiếp dịch lại ngay với ngôn ngữ mới
            if (frameDiffDetector != null) {
                frameDiffDetector.reset();
            }
            if (subtitleFrameDiffDetector != null) {
                subtitleFrameDiffDetector.reset();
            }
            if (subtitleSessionManager != null) {
                subtitleSessionManager.resetCurrentLiveLine();
            }
            runOnMainThreadNowOrPost(() -> {
                if (subtitleBarOverlayView != null) {
                    subtitleBarOverlayView.updateLanguagePair(currentSourceLang, currentTargetLang);
                }
            });
            if (isProjectionActive()) {
                updateForegroundNotification(buildStatusText());
            }
        }
    }

    /**
     * Chụp và dịch 1 lần (toàn màn hình nếu {@code cropRect == null}, hoặc theo vùng chọn {@code Rect}).
     *
     * @return {@code true} nếu yêu cầu đã được tiếp nhận, {@code false} nếu đang bận xử lý lượt trước
     *         hoặc Service chưa sẵn sàng.
     */
    public boolean captureAndTranslate(@Nullable Rect cropRect) {
        return captureAndTranslateInternal(cropRect, false);
    }

    /**
     * Bật chế độ tự động dịch định kỳ kết hợp {@link FrameDiffDetector}.
     *
     * @param cropRect   Vùng cần theo dõi (hoặc {@code null} cho toàn màn hình).
     * @param intervalMs Chu kỳ kiểm tra khung hình (tối thiểu {@link #MIN_AUTO_INTERVAL_MS}).
     */
    public void startAutoTranslate(@Nullable Rect cropRect, long intervalMs) {
        if (!isProjectionActive()) {
            notifyError(new IllegalStateException(
                    "Chưa có phiên MediaProjection đang chạy để bật Auto-Translate."));
            return;
        }
        if (isSubtitleModeActive) {
            stopSubtitleMode();
        }

        this.autoCropRect = cropRect != null ? new Rect(cropRect) : null;
        this.autoIntervalMs = Math.max(MIN_AUTO_INTERVAL_MS, intervalMs);
        this.isAutoTranslating = true;

        frameDiffDetector.reset();
        mainHandler.removeCallbacks(autoTranslateRunnable);
        mainHandler.post(autoTranslateRunnable);

        updateForegroundNotification(buildStatusText());
        notifyStateChanged();
    }

    /**
     * Tắt chế độ tự động dịch nhưng vẫn giữ phiên {@link MediaProjection} sẵn sàng cho lần dịch thủ công.
     */
    public void stopAutoTranslate() {
        boolean wasAuto = isAutoTranslating;
        isAutoTranslating = false;
        autoCropRect = null;
        mainHandler.removeCallbacks(autoTranslateRunnable);
        if (frameDiffDetector != null) {
            frameDiffDetector.reset();
        }
        if (wasAuto) {
            if (isProjectionActive()) {
                updateForegroundNotification(buildStatusText());
            }
            notifyStateChanged();
        }
    }

    /**
     * Bật chế độ dịch Phụ đề trực tiếp (Live Pinned Subtitle) trên vùng {@code pinnedRect} đã khoanh.
     */
    public void startSubtitleMode(@NonNull Rect pinnedRect) {
        if (!isProjectionActive()) {
            notifyError(new IllegalStateException(
                    "Chưa có phiên MediaProjection đang chạy để bật Phụ đề trực tiếp."));
            return;
        }
        if (isAutoTranslating) {
            stopAutoTranslate();
            PrefsManager.getInstance(this).setAutoTranslateEnabled(false);
        }

        this.pinnedSubtitleRect = new Rect(pinnedRect);
        this.isSubtitleModeActive = true;
        this.isSubtitlePaused = false;
        this.pausedForQuickSave = false;
        this.consecutiveEmptySubtitleFrames = 0;

        subtitleFrameDiffDetector.reset();
        subtitleSessionManager.beginOrResumeLiveSession(System.currentTimeMillis());

        runOnMainThreadNowOrPost(() -> {
            if (isDestroyed) {
                return;
            }
            dismissTranslationOverlayAndSyncBubble();
            ensureSubtitleOverlaysAttached(new Rect(pinnedRect));
        });

        mainHandler.removeCallbacks(subtitlePollRunnable);
        mainHandler.post(subtitlePollRunnable);

        updateForegroundNotification(buildStatusText());
        notifyStateChanged();
    }

    /**
     * Tạm dừng hoặc tiếp tục quét vùng phụ đề đang ghim mà không mất khung đã chọn.
     */
    public void toggleSubtitlePauseResume() {
        if (!isSubtitleModeActive) {
            return;
        }
        isSubtitlePaused = !isSubtitlePaused;
        if (!isSubtitlePaused) {
            subtitleFrameDiffDetector.reset();
            subtitleSessionManager.resetCurrentLiveLine();
        }
        runOnMainThreadNowOrPost(() -> {
            if (subtitleBarOverlayView != null) {
                subtitleBarOverlayView.updatePausedState(isSubtitlePaused);
            }
            if (pinnedRegionFrameView != null) {
                pinnedRegionFrameView.setPaused(isSubtitlePaused);
            }
        });
        updateForegroundNotification(buildStatusText());
        notifyStateChanged();
    }

    /**
     * Dừng chế độ Phụ đề trực tiếp, gỡ khung ghim và thanh phụ đề nhưng vẫn giữ bản ghi Transcript của phiên.
     */
    public void stopSubtitleMode() {
        boolean wasActive = isSubtitleModeActive;
        isSubtitleModeActive = false;
        isSubtitlePaused = false;
        pausedForQuickSave = false;
        pinnedSubtitleRect = null;
        consecutiveEmptySubtitleFrames = 0;
        mainHandler.removeCallbacks(subtitlePollRunnable);
        if (subtitleFrameDiffDetector != null) {
            subtitleFrameDiffDetector.reset();
        }
        runOnMainThreadNowOrPost(this::dismissSubtitleOverlays);
        if (wasActive) {
            if (isProjectionActive()) {
                updateForegroundNotification(buildStatusText());
            }
            notifyStateChanged();
        }
    }

    /**
     * Dừng hoàn toàn dịch vụ và thu hồi {@link MediaProjection}.
     */
    public void stopServiceGracefully() {
        stopAutoTranslate();
        stopSubtitleMode();
        dismissAllOverlayViews();
        if (screenCaptureManager != null) {
            screenCaptureManager.release();
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        notifyStateChanged();
        stopSelf();
    }

    // --- Luồng xử lý cốt lõi: Chụp -> FrameDiff (nếu Auto) -> OCR -> TranslateBatch ---

    private boolean captureAndTranslateInternal(@Nullable Rect cropRect, boolean isAutoMode) {
        if (isDestroyed || !isProjectionActive()) {
            if (!isAutoMode) {
                notifyError(new IllegalStateException(
                        "ScreenTranslateService chưa sẵn sàng chụp màn hình."));
            }
            return false;
        }

        // Chống chồng lấn nhiều lượt OCR/Translate chạy song song gây lag
        if (!isProcessing.compareAndSet(false, true)) {
            return false;
        }

        final long startElapsedMs = SystemClock.elapsedRealtime();
        final String sourceLangSnapshot = currentSourceLang;
        final String targetLangSnapshot = currentTargetLang;
        final int epochSnapshot = languageEpoch.get();

        // Tạm ẩn nút nổi & hộp dịch cũ ~80ms để ảnh chụp màn hình sạch, không bị OCR đọc nhầm chữ đã dịch
        setOverlaysTemporarilyHidden(true);
        mainHandler.postDelayed(() -> {
            if (isDestroyed || !isProjectionActive()) {
                setOverlaysTemporarilyHidden(false);
                isProcessing.set(false);
                return;
            }
            screenCaptureManager.captureRegion(cropRect, new ScreenCaptureManager.CaptureCallback() {
                @Override
                public void onCaptured(@NonNull Bitmap bitmap, @NonNull Rect appliedRect) {
                    inFlightBitmapRef.set(bitmap);
                    restoreBubbleVisibility();
                    if (!isAutoMode) {
                        setBubbleProcessingState(true);
                    }
                    if (isDestroyed || epochSnapshot != languageEpoch.get()) {
                        setBubbleProcessingState(false);
                        setOverlaysTemporarilyHidden(false);
                        releaseInFlightBitmap(bitmap);
                        isProcessing.set(false);
                        return;
                    }

                    if (isAutoMode) {
                        runDiffCheckThenOcr(
                                bitmap,
                                appliedRect,
                                sourceLangSnapshot,
                                targetLangSnapshot,
                                epochSnapshot,
                                startElapsedMs
                        );
                    } else {
                        runOcrAndTranslate(
                                bitmap,
                                appliedRect,
                                sourceLangSnapshot,
                                targetLangSnapshot,
                                epochSnapshot,
                                false,
                                startElapsedMs
                        );
                    }
                }

                @Override
                public void onError(@NonNull Exception e) {
                    setOverlaysTemporarilyHidden(false);
                    setBubbleProcessingState(false);
                    isProcessing.set(false);
                    notifyError(e);
                }
            });
        }, 80L);
        return true;
    }

    private void runDiffCheckThenOcr(@NonNull Bitmap bitmap,
                                     @NonNull Rect appliedRect,
                                     @NonNull String sourceLang,
                                     @NonNull String targetLang,
                                     int epochSnapshot,
                                     long startElapsedMs) {
        if (diffExecutor == null || diffExecutor.isShutdown()) {
            releaseInFlightBitmap(bitmap);
            setOverlaysTemporarilyHidden(false);
            isProcessing.set(false);
            return;
        }

        diffExecutor.execute(() -> {
            if (isDestroyed || epochSnapshot != languageEpoch.get()) {
                releaseInFlightBitmap(bitmap);
                setOverlaysTemporarilyHidden(false);
                isProcessing.set(false);
                return;
            }

            boolean changed = frameDiffDetector.hasFrameChanged(bitmap);
            float diffRatio = frameDiffDetector.getLastDiffRatio();

            if (!changed) {
                // Màn hình không đổi -> bỏ qua OCR + dịch để tiết kiệm pin
                releaseInFlightBitmap(bitmap);
                isProcessing.set(false);
                notifyFrameSkipped(diffRatio);
                return;
            }

            mainHandler.post(() -> {
                if (isDestroyed || epochSnapshot != languageEpoch.get()) {
                    releaseInFlightBitmap(bitmap);
                    setOverlaysTemporarilyHidden(false);
                    isProcessing.set(false);
                    return;
                }
                runOcrAndTranslate(
                        bitmap,
                        appliedRect,
                        sourceLang,
                        targetLang,
                        epochSnapshot,
                        true,
                        startElapsedMs
                );
            });
        });
    }

    private void runOcrAndTranslate(@NonNull Bitmap bitmap,
                                    @NonNull Rect appliedRect,
                                    @NonNull String sourceLang,
                                    @NonNull String targetLang,
                                    int epochSnapshot,
                                    boolean fromAutoMode,
                                    long startElapsedMs) {
        // Bước 1: Gọi MlKitOcrManager của TV2 để tách các khối văn bản + boundingBox
        ocrManager.recognizeText(bitmap, sourceLang, new MlKitOcrManager.OcrCallback() {
            @Override
            public void onSuccess(@NonNull List<MlKitOcrManager.OcrBlock> ocrBlocks,
                                  @NonNull String fullText) {
                // Giải phóng Bitmap ngay sau khi ML Kit OCR xử lý xong
                releaseInFlightBitmap(bitmap);

                if (isDestroyed || epochSnapshot != languageEpoch.get()) {
                    setBubbleProcessingState(false);
                    setOverlaysTemporarilyHidden(false);
                    isProcessing.set(false);
                    return;
                }

                if (ocrBlocks.isEmpty()) {
                    long elapsed = SystemClock.elapsedRealtime() - startElapsedMs;
                    TranslationResult emptyResult = new TranslationResult(
                            Collections.emptyList(),
                            sourceLang,
                            targetLang,
                            appliedRect,
                            fromAutoMode,
                            elapsed
                    );
                    setBubbleProcessingState(false);
                    isProcessing.set(false);
                    notifyTranslationResult(emptyResult);
                    return;
                }

                List<String> textsToTranslate = new ArrayList<>(ocrBlocks.size());
                for (MlKitOcrManager.OcrBlock block : ocrBlocks) {
                    textsToTranslate.add(block.getText());
                }

                // Bước 2: Gọi MlKitTranslateManager.translateBatch của TV2 dịch giữ nguyên thứ tự khối
                translateManager.translateBatch(
                        textsToTranslate,
                        sourceLang,
                        targetLang,
                        new MlKitTranslateManager.BatchTranslateCallback() {
                            @Override
                            public void onSuccess(@NonNull List<String> translatedTexts) {
                                setBubbleProcessingState(false);
                                if (isDestroyed || epochSnapshot != languageEpoch.get()) {
                                    setOverlaysTemporarilyHidden(false);
                                    isProcessing.set(false);
                                    return;
                                }

                                List<TranslatedBlock> mergedBlocks = mergeBlocksWithScreenOffset(
                                        ocrBlocks,
                                        translatedTexts,
                                        appliedRect
                                );
                                long elapsed = SystemClock.elapsedRealtime() - startElapsedMs;
                                TranslationResult result = new TranslationResult(
                                        mergedBlocks,
                                        sourceLang,
                                        targetLang,
                                        appliedRect,
                                        fromAutoMode,
                                        elapsed
                                );
                                isProcessing.set(false);
                                notifyTranslationResult(result);
                            }

                            @Override
                            public void onError(@NonNull Exception e) {
                                setBubbleProcessingState(false);
                                isProcessing.set(false);
                                notifyError(e);
                            }
                        }
                );
            }

            @Override
            public void onError(@NonNull Exception e) {
                setBubbleProcessingState(false);
                releaseInFlightBitmap(bitmap);
                isProcessing.set(false);
                notifyError(e);
            }
        });
    }

    /**
     * Ghép kết quả OCR và bản dịch theo đúng chỉ số, đồng thời cộng bù độ lệch {@code appliedRect}
     * để tọa độ {@code boundingBox} luôn tương ứng chính xác với màn hình gốc.
     */
    @NonNull
    public static List<TranslatedBlock> mergeBlocksWithScreenOffset(
            @NonNull List<MlKitOcrManager.OcrBlock> ocrBlocks,
            @NonNull List<String> translatedTexts,
            @NonNull Rect appliedRect) {
        int count = Math.min(ocrBlocks.size(), translatedTexts.size());
        List<TranslatedBlock> result = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            MlKitOcrManager.OcrBlock ocrBlock = ocrBlocks.get(i);
            String translated = translatedTexts.get(i);
            if (translated == null) {
                translated = "";
            }

            Rect screenBox = null;
            Rect localBox = ocrBlock.getBoundingBox();
            if (localBox != null) {
                screenBox = new Rect(localBox);
                screenBox.offset(appliedRect.left, appliedRect.top);
            }

            result.add(new TranslatedBlock(ocrBlock.getText(), translated, screenBox));
        }
        return result;
    }

    // --- Foreground Notification chuẩn Android 8–15 (targetSdk = 35) ---

    private void startForegroundMediaProjection(@NonNull String contentText) {
        Notification notification = buildForegroundNotification(contentText);
        int foregroundServiceType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                : 0;
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundServiceType);
    }

    private void updateForegroundNotification(@NonNull String contentText) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildForegroundNotification(contentText));
        }
    }

    @NonNull
    private Notification buildForegroundNotification(@NonNull String contentText) {
        Intent openAppIntent = new Intent(this, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPendingIntent = PendingIntent.getActivity(
                this,
                NOTIFICATION_ID,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        PendingIntent clearPendingIntent = PendingIntent.getService(
                this,
                CLEAR_ACTION_REQUEST_CODE,
                createClearOverlayIntent(this),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        PendingIntent stopPendingIntent = PendingIntent.getService(
                this,
                STOP_ACTION_REQUEST_CODE,
                createStopIntent(this),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_translate)
                .setContentTitle("Screen Translate")
                .setContentText(contentText)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentPendingIntent)
                .addAction(0, "Ẩn dịch", clearPendingIntent)
                .addAction(0, "Tắt nút nổi", stopPendingIntent)
                .build();
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Thông báo trạng thái dịch màn hình và chụp MediaProjection");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    @NonNull
    private String buildStatusText() {
        String langPair = currentSourceLang + " -> " + currentTargetLang;
        if (isSubtitleModeActive) {
            return (isSubtitlePaused ? "Tạm dừng phụ đề (" : "Đang dịch phụ đề trực tiếp (")
                    + langPair + ")";
        }
        if (isAutoTranslating) {
            return "Đang tự động dịch (" + langPair + ")";
        }
        return "Sẵn sàng dịch màn hình (" + langPair + ")";
    }

    // --- Luồng xử lý Phụ đề trực tiếp (0 nhấp nháy + Gộp dòng đọc + Khử nhiễu/trùng lặp + Cache LRU) ---

    private void captureAndTranslateSubtitleTick() {
        Rect rectSnapshot = pinnedSubtitleRect != null ? new Rect(pinnedSubtitleRect) : null;
        if (isDestroyed || !isSubtitleModeActive || rectSnapshot == null || !isProjectionActive()) {
            return;
        }
        if (!isProcessing.compareAndSet(false, true)) {
            return;
        }

        final String srcLang = currentSourceLang;
        final String tgtLang = currentTargetLang;
        final int epochSnapshot = languageEpoch.get();

        boolean hideBubble = floatingBubbleController != null
                && floatingBubbleController.intersectsRegion(rectSnapshot);
        boolean hideSubBar = subtitleBarOverlayView != null
                && subtitleBarOverlayView.intersectsRegion(rectSnapshot);

        if (!hideBubble && !hideSubBar) {
            // Nhánh 0 nhấp nháy: cả nút nổi lẫn thanh phụ đề đều nằm ngoài vùng ghim -> chụp tức thì 0ms!
            executeSubtitleCapture(rectSnapshot, srcLang, tgtLang, epochSnapshot, false, false);
        } else {
            if (hideBubble && floatingBubbleController != null) {
                floatingBubbleController.setTemporarilyHidden(true);
            }
            if (hideSubBar && subtitleBarOverlayView != null) {
                subtitleBarOverlayView.setTemporarilyHidden(true);
            }
            mainHandler.postDelayed(() -> {
                if (isDestroyed || !isSubtitleModeActive || !isProjectionActive()) {
                    restoreOverlappingSubtitleViews(hideBubble, hideSubBar);
                    isProcessing.set(false);
                    return;
                }
                executeSubtitleCapture(rectSnapshot, srcLang, tgtLang, epochSnapshot, hideBubble, hideSubBar);
            }, 60L);
        }
    }

    private void executeSubtitleCapture(@NonNull Rect rectSnapshot,
                                        @NonNull String srcLang,
                                        @NonNull String tgtLang,
                                        int epochSnapshot,
                                        boolean hiddenBubble,
                                        boolean hiddenSubBar) {
        screenCaptureManager.captureRegion(rectSnapshot, new ScreenCaptureManager.CaptureCallback() {
            @Override
            public void onCaptured(@NonNull Bitmap bitmap, @NonNull Rect appliedRect) {
                inFlightBitmapRef.set(bitmap);
                restoreOverlappingSubtitleViews(hiddenBubble, hiddenSubBar);
                if (isDestroyed || !isSubtitleModeActive || epochSnapshot != languageEpoch.get()) {
                    releaseInFlightBitmap(bitmap);
                    isProcessing.set(false);
                    return;
                }
                if (diffExecutor == null || diffExecutor.isShutdown()) {
                    releaseInFlightBitmap(bitmap);
                    isProcessing.set(false);
                    return;
                }
                diffExecutor.execute(() -> {
                    if (isDestroyed || !isSubtitleModeActive || epochSnapshot != languageEpoch.get()) {
                        releaseInFlightBitmap(bitmap);
                        isProcessing.set(false);
                        return;
                    }
                    if (!subtitleFrameDiffDetector.hasFrameChanged(bitmap)) {
                        releaseInFlightBitmap(bitmap);
                        isProcessing.set(false);
                        return;
                    }
                    mainHandler.post(() -> {
                        if (isDestroyed || !isSubtitleModeActive || epochSnapshot != languageEpoch.get()) {
                            releaseInFlightBitmap(bitmap);
                            isProcessing.set(false);
                            return;
                        }
                        processSubtitleBitmapWithOcr(bitmap, srcLang, tgtLang, epochSnapshot);
                    });
                });
            }

            @Override
            public void onError(@NonNull Exception e) {
                restoreOverlappingSubtitleViews(hiddenBubble, hiddenSubBar);
                isProcessing.set(false);
            }
        });
    }

    private void restoreOverlappingSubtitleViews(boolean hiddenBubble, boolean hiddenSubBar) {
        if (!hiddenBubble && !hiddenSubBar) {
            return;
        }
        runOnMainThreadNowOrPost(() -> {
            if (hiddenBubble && floatingBubbleController != null) {
                floatingBubbleController.setTemporarilyHidden(false);
            }
            if (hiddenSubBar && subtitleBarOverlayView != null) {
                subtitleBarOverlayView.setTemporarilyHidden(false);
            }
        });
    }

    private void processSubtitleBitmapWithOcr(@NonNull Bitmap bitmap,
                                              @NonNull String srcLang,
                                              @NonNull String tgtLang,
                                              int epochSnapshot) {
        ocrManager.recognizeText(bitmap, srcLang, new MlKitOcrManager.OcrCallback() {
            @Override
            public void onSuccess(@NonNull List<MlKitOcrManager.OcrBlock> blocks,
                                  @NonNull String fullText) {
                releaseInFlightBitmap(bitmap);
                if (isDestroyed || !isSubtitleModeActive || epochSnapshot != languageEpoch.get()) {
                    isProcessing.set(false);
                    return;
                }

                String mergedSentence = SubtitleSessionManager.mergeBlocksIntoSubtitleSentence(blocks, srcLang);
                if (SubtitleSessionManager.isNoiseOnly(mergedSentence)) {
                    consecutiveEmptySubtitleFrames++;
                    if (consecutiveEmptySubtitleFrames >= 2) {
                        subtitleSessionManager.resetCurrentLiveLine();
                    }
                    isProcessing.set(false);
                    return;
                }

                consecutiveEmptySubtitleFrames = 0;
                if (!subtitleSessionManager.shouldTranslateCandidate(mergedSentence)) {
                    // Hình nền video chuyển động nhưng câu phụ đề chưa đổi -> bỏ qua không dịch lặp
                    isProcessing.set(false);
                    return;
                }

                subtitleSessionManager.markLiveOriginal(mergedSentence);

                String cachedTranslation = subtitleSessionManager.getCachedTranslation(
                        srcLang, tgtLang, mergedSentence);
                if (cachedTranslation != null) {
                    isProcessing.set(false);
                    deliverLiveSubtitleLine(mergedSentence, cachedTranslation, srcLang, tgtLang);
                    return;
                }

                translateManager.translateText(
                        mergedSentence,
                        srcLang,
                        tgtLang,
                        new WordTranslateContract.TranslateCallback() {
                            @Override
                            public void onSuccess(@NonNull String translatedText) {
                                isProcessing.set(false);
                                if (isDestroyed || !isSubtitleModeActive || epochSnapshot != languageEpoch.get()) {
                                    return;
                                }
                                subtitleSessionManager.putCachedTranslation(
                                        srcLang, tgtLang, mergedSentence, translatedText);
                                deliverLiveSubtitleLine(mergedSentence, translatedText, srcLang, tgtLang);
                            }

                            @Override
                            public void onError(@NonNull Exception e) {
                                isProcessing.set(false);
                                notifyError(e);
                            }
                        }
                );
            }

            @Override
            public void onError(@NonNull Exception e) {
                releaseInFlightBitmap(bitmap);
                isProcessing.set(false);
            }
        });
    }

    private void deliverLiveSubtitleLine(@NonNull String originalText,
                                         @NonNull String translatedText,
                                         @NonNull String srcLang,
                                         @NonNull String tgtLang) {
        boolean isNewTranscriptRow = subtitleSessionManager.recordSubtitle(
                originalText,
                translatedText,
                srcLang,
                tgtLang,
                System.currentTimeMillis()
        );
        int totalEntries = subtitleSessionManager.getEntryCount();

        if (isNewTranscriptRow) {
            logSingleSentenceToHistory(originalText, translatedText, srcLang, tgtLang);
        }

        mainHandler.post(() -> {
            if (isDestroyed || !isSubtitleModeActive) {
                return;
            }
            if (subtitleBarOverlayView != null) {
                subtitleBarOverlayView.updateSubtitle(originalText, translatedText);
                subtitleBarOverlayView.updateTranscriptCount(totalEntries);
            }
        });
    }

    // --- Điều phối giao diện Overlay (FloatingBubble, RegionSelect, TranslationOverlay, SubtitleBar, QuickSave) ---

    private void runOnMainThreadNowOrPost(@NonNull Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            mainHandler.post(action);
        }
    }

    private void ensureOverlayViewsVisible() {
        if (!PermissionHelper.hasOverlayPermission(this)) {
            return;
        }
        runOnMainThreadNowOrPost(() -> {
            if (isDestroyed) {
                return;
            }
            if (translationOverlayView == null) {
                translationOverlayView = new TranslationOverlayView(
                        this,
                        new TranslationOverlayView.OnBlockClickedListener() {
                            @Override
                            public void onBlockClicked(@NonNull TranslatedBlock block) {
                                openQuickSaveForBlock(block);
                            }

                            @Override
                            public void onOverlayDismissed() {
                                handleUserDismissedTranslationOverlay();
                            }
                        }
                );
            }
            if (floatingBubbleController == null) {
                floatingBubbleController = new FloatingBubbleController(
                        this,
                        new FloatingBubbleController.BubbleActionListener() {
                            @Override
                            public void onCaptureFullScreen() {
                                if (isSubtitleModeActive) {
                                    stopSubtitleMode();
                                }
                                captureAndTranslate(null);
                            }

                            @Override
                            public void onStartRegionSelect() {
                                if (isSubtitleModeActive) {
                                    stopSubtitleMode();
                                }
                                openRegionSelector();
                            }

                            @Override
                            public void onToggleSubtitleMode() {
                                if (isSubtitleModeActive) {
                                    stopSubtitleMode();
                                } else {
                                    openSubtitleRegionSelector();
                                }
                            }

                            @Override
                            public void onToggleAutoTranslate() {
                                if (isAutoTranslating) {
                                    stopAutoTranslate();
                                    PrefsManager.getInstance(ScreenTranslateService.this)
                                            .setAutoTranslateEnabled(false);
                                } else {
                                    PrefsManager.getInstance(ScreenTranslateService.this)
                                            .setAutoTranslateEnabled(true);
                                    startAutoTranslate(null, autoIntervalMs);
                                }
                            }

                            @Override
                            public void onClearTranslationOverlay() {
                                handleUserDismissedTranslationOverlay();
                            }

                            @Override
                            public void onStopService() {
                                stopServiceGracefully();
                            }
                        }
                );
            }
            floatingBubbleController.show();
            floatingBubbleController.updateAutoState(isAutoTranslating);
            floatingBubbleController.updateSubtitleState(isSubtitleModeActive);
        });
    }

    private void dismissTranslationOverlayAndSyncBubble() {
        if (translationOverlayView != null) {
            translationOverlayView.dismiss();
        }
        if (floatingBubbleController != null) {
            floatingBubbleController.setTranslationOverlayActive(false);
        }
    }

    /**
     * Chỉ gỡ lớp hộp bản dịch trên màn hình (dùng khi người dùng chủ động xóa bản dịch).
     */
    private void clearTranslationOverlayOnly() {
        runOnMainThreadNowOrPost(this::dismissTranslationOverlayAndSyncBubble);
    }

    /**
     * Gỡ toàn bộ lớp phủ tạm thời (khung khoanh vùng, popup lưu từ, hộp dịch màn hình)
     * khi người dùng khóa máy, bấm Home/Đa nhiệm hoặc quay lại ứng dụng chính.
     */
    private void dismissTransientOverlaysOnLeaveScreen() {
        runOnMainThreadNowOrPost(() -> {
            if (activeRegionOverlay != null) {
                RegionSelectOverlayView region = activeRegionOverlay;
                activeRegionOverlay = null;
                region.cancel();
            }
            if (activeQuickSaveDialog != null) {
                QuickSaveWordDialogView dialog = activeQuickSaveDialog;
                activeQuickSaveDialog = null;
                pausedForQuickSave = false;
                dialog.dismiss();
            }
            dismissTranslationOverlayAndSyncBubble();
        });
    }

    /**
     * Khi người dùng chủ động đóng lớp bản dịch (chạm nền trống, bấm ✕ Đóng, bấm Back, hoặc bấm nút nổi ✕):
     * đóng ngay lớp bản dịch VÀ dừng chế độ Tự động quét nếu đang chạy để không tự bật đè lại sau 1.5s.
     */
    private void handleUserDismissedTranslationOverlay() {
        if (isAutoTranslating) {
            stopAutoTranslate();
            PrefsManager.getInstance(this).setAutoTranslateEnabled(false);
        }
        clearTranslationOverlayOnly();
    }

    private void setBubbleProcessingState(boolean processing) {
        runOnMainThreadNowOrPost(() -> {
            if (floatingBubbleController != null) {
                floatingBubbleController.setProcessing(processing);
            }
        });
    }

    public void openSubtitleRegionSelector() {
        if (!PermissionHelper.hasOverlayPermission(this) || !isProjectionActive()) {
            return;
        }
        runOnMainThreadNowOrPost(() -> {
            if (isDestroyed || activeRegionOverlay != null) {
                return;
            }
            // Tạm dừng vòng lặp phụ đề cũ (nếu đang chọn lại vùng mới)
            boolean wasSubtitleRunning = isSubtitleModeActive;
            if (wasSubtitleRunning) {
                pausedForQuickSave = true;
            }
            dismissTranslationOverlayAndSyncBubble();
            if (floatingBubbleController != null) {
                floatingBubbleController.setTemporarilyHidden(true);
            }
            if (subtitleBarOverlayView != null) {
                subtitleBarOverlayView.setTemporarilyHidden(true);
            }
            if (pinnedRegionFrameView != null) {
                pinnedRegionFrameView.dismiss();
            }

            activeRegionOverlay = RegionSelectOverlayView.show(
                    this,
                    R.string.overlay_subtitle_region_hint,
                    new RegionSelectOverlayView.OnRegionSelectedListener() {
                        @Override
                        public void onRegionSelected(@NonNull Rect screenRect) {
                            activeRegionOverlay = null;
                            pausedForQuickSave = false;
                            restoreBubbleVisibility();
                            if (subtitleBarOverlayView != null) {
                                subtitleBarOverlayView.setTemporarilyHidden(false);
                            }
                            startSubtitleMode(screenRect);
                        }

                        @Override
                        public void onCancelled() {
                            activeRegionOverlay = null;
                            pausedForQuickSave = false;
                            restoreBubbleVisibility();
                            if (wasSubtitleRunning && pinnedSubtitleRect != null) {
                                if (pinnedRegionFrameView != null) {
                                    pinnedRegionFrameView.showOrUpdate(pinnedSubtitleRect, isSubtitlePaused);
                                }
                                if (subtitleBarOverlayView != null) {
                                    subtitleBarOverlayView.setTemporarilyHidden(false);
                                }
                            }
                        }
                    }
            );
        });
    }

    private void ensureSubtitleOverlaysAttached(@NonNull Rect pinnedRect) {
        if (!PermissionHelper.hasOverlayPermission(this)) {
            return;
        }
        if (pinnedRegionFrameView == null) {
            pinnedRegionFrameView = new PinnedRegionFrameOverlayView(this);
        }
        pinnedRegionFrameView.showOrUpdate(pinnedRect, isSubtitlePaused);

        if (subtitleBarOverlayView == null) {
            subtitleBarOverlayView = new SubtitleBarOverlayView(
                    this,
                    new SubtitleBarOverlayView.ActionListener() {
                        @Override
                        public void onTogglePauseResume() {
                            toggleSubtitlePauseResume();
                        }

                        @Override
                        public void onRequestRepinRegion() {
                            openSubtitleRegionSelector();
                        }

                        @Override
                        public void onOpenTranscript() {
                            openTranscriptScreenFromOverlay();
                        }

                        @Override
                        public void onSubtitleClicked(@NonNull String originalText) {
                            openQuickSaveForLiveSubtitle(originalText);
                        }

                        @Override
                        public void onCloseSubtitleMode() {
                            stopSubtitleMode();
                        }
                    }
            );
        }
        subtitleBarOverlayView.showNearRegion(
                pinnedRect,
                currentSourceLang,
                currentTargetLang,
                subtitleSessionManager.getEntryCount()
        );
    }

    private void dismissSubtitleOverlays() {
        if (pinnedRegionFrameView != null) {
            pinnedRegionFrameView.dismiss();
            pinnedRegionFrameView = null;
        }
        if (subtitleBarOverlayView != null) {
            subtitleBarOverlayView.dismiss();
            subtitleBarOverlayView = null;
        }
    }

    private void openTranscriptScreenFromOverlay() {
        // Tự tạm dừng quét khi người dùng chuyển sang đọc bảng Transcript để không quét nhầm chính màn hình app
        if (isSubtitleModeActive && !isSubtitlePaused) {
            toggleSubtitlePauseResume();
        }
        Intent intent = new Intent(this, SubtitleTranscriptActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }

    private void openQuickSaveForLiveSubtitle(@NonNull String originalSentence) {
        if (!PermissionHelper.hasOverlayPermission(this)) {
            return;
        }
        if (activeQuickSaveDialog != null) {
            activeQuickSaveDialog.dismiss();
            activeQuickSaveDialog = null;
        }
        pausedForQuickSave = true;
        activeQuickSaveDialog = QuickSaveWordDialogView.showAsOverlay(
                this,
                originalSentence,
                currentSourceLang,
                currentTargetLang,
                () -> {
                    activeQuickSaveDialog = null;
                    pausedForQuickSave = false;
                }
        );
    }

    private void openRegionSelector() {
        if (!PermissionHelper.hasOverlayPermission(this) || activeRegionOverlay != null) {
            return;
        }
        dismissTranslationOverlayAndSyncBubble();
        if (floatingBubbleController != null) {
            floatingBubbleController.setTemporarilyHidden(true);
        }
        activeRegionOverlay = RegionSelectOverlayView.show(
                this,
                new RegionSelectOverlayView.OnRegionSelectedListener() {
                    @Override
                    public void onRegionSelected(@NonNull Rect screenRect) {
                        activeRegionOverlay = null;
                        restoreBubbleVisibility();
                        captureAndTranslate(screenRect);
                    }

                    @Override
                    public void onCancelled() {
                        activeRegionOverlay = null;
                        restoreBubbleVisibility();
                    }
                }
        );
    }

    private void openQuickSaveForBlock(@NonNull TranslatedBlock block) {
        if (!PermissionHelper.hasOverlayPermission(this)) {
            return;
        }
        if (activeQuickSaveDialog != null) {
            activeQuickSaveDialog.dismiss();
            activeQuickSaveDialog = null;
        }
        String srcLang = lastTranslationResult != null ? lastTranslationResult.getSourceLang() : currentSourceLang;
        String tgtLang = lastTranslationResult != null ? lastTranslationResult.getTargetLang() : currentTargetLang;
        activeQuickSaveDialog = QuickSaveWordDialogView.showAsOverlay(
                this,
                block.getOriginalText(),
                srcLang,
                tgtLang,
                () -> activeQuickSaveDialog = null
        );
    }

    private void setOverlaysTemporarilyHidden(boolean hidden) {
        runOnMainThreadNowOrPost(() -> {
            if (floatingBubbleController != null) {
                floatingBubbleController.setTemporarilyHidden(hidden);
            }
            if (translationOverlayView != null) {
                translationOverlayView.setTemporarilyHidden(hidden);
            }
        });
    }

    private void restoreBubbleVisibility() {
        runOnMainThreadNowOrPost(() -> {
            if (floatingBubbleController != null) {
                floatingBubbleController.setTemporarilyHidden(false);
            }
        });
    }

    private void dismissAllOverlayViews() {
        runOnMainThreadNowOrPost(() -> {
            if (activeQuickSaveDialog != null) {
                QuickSaveWordDialogView dialog = activeQuickSaveDialog;
                activeQuickSaveDialog = null;
                dialog.dismiss();
            }
            if (activeRegionOverlay != null) {
                RegionSelectOverlayView region = activeRegionOverlay;
                activeRegionOverlay = null;
                WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
                RegionSelectOverlayView.detachSafely(wm, region);
            }
            dismissSubtitleOverlays();
            if (translationOverlayView != null) {
                translationOverlayView.dismiss();
                translationOverlayView = null;
            }
            if (floatingBubbleController != null) {
                floatingBubbleController.dismiss();
                floatingBubbleController = null;
            }
        });
    }

    private void logTranslationToHistory(@NonNull TranslationResult result) {
        List<TranslatedBlock> blocks = result.getBlocks();
        if (blocks.isEmpty()) {
            return;
        }
        StringBuilder srcBuilder = new StringBuilder();
        StringBuilder dstBuilder = new StringBuilder();
        for (TranslatedBlock block : blocks) {
            if (srcBuilder.length() > 0) {
                srcBuilder.append('\n');
                dstBuilder.append('\n');
            }
            srcBuilder.append(block.getOriginalText());
            dstBuilder.append(block.getTranslatedText());
        }
        logSingleSentenceToHistory(
                srcBuilder.toString(),
                dstBuilder.toString(),
                result.getSourceLang(),
                result.getTargetLang()
        );
    }

    private void logSingleSentenceToHistory(@NonNull String sourceText,
                                            @NonNull String translatedText,
                                            @NonNull String sourceLang,
                                            @NonNull String targetLang) {
        try {
            VocabSaveContract contract = DictionaryModule.getInstance(this).getVocabSaveContract();
            contract.logTranslationHistory(new VocabSaveContract.TranslationLogRequest(
                    sourceText,
                    translatedText,
                    sourceLang,
                    targetLang
            ));
        } catch (Exception ignored) {
            // Không làm gián đoạn luồng hiển thị bản dịch nếu ghi lịch sử gặp lỗi
        }
    }

    private void notifyStateChanged() {
        boolean projectionActive = isProjectionActive();
        boolean autoActive = isAutoTranslating;
        boolean subActive = isSubtitleModeActive;
        boolean subPaused = isSubtitlePaused;
        runOnMainThreadNowOrPost(() -> {
            if (floatingBubbleController != null) {
                floatingBubbleController.updateAutoState(autoActive);
                floatingBubbleController.updateSubtitleState(subActive);
            }
            for (ServiceListener listener : listeners) {
                listener.onServiceStateChanged(projectionActive, autoActive);
                listener.onSubtitleModeStateChanged(subActive, subPaused);
            }
        });
    }

    private void notifyTranslationResult(@NonNull TranslationResult result) {
        lastTranslationResult = result;
        logTranslationToHistory(result);
        mainHandler.post(() -> {
            boolean hasBlocks = !result.getBlocks().isEmpty();
            boolean newlyAttached = false;
            if (!isDestroyed && translationOverlayView != null && PermissionHelper.hasOverlayPermission(this)) {
                if (result.isFromAutoTranslate() && ownAppInForeground) {
                    translationOverlayView.dismiss();
                    hasBlocks = false;
                } else {
                    newlyAttached = translationOverlayView.renderBlocks(
                            result.getBlocks(), result.isFromAutoTranslate());
                }
            } else {
                hasBlocks = false;
            }
            if (!isDestroyed && floatingBubbleController != null) {
                floatingBubbleController.setTranslationOverlayActive(hasBlocks, newlyAttached);
            }
            for (ServiceListener listener : listeners) {
                listener.onTranslationResult(result);
            }
        });
    }

    private void notifyFrameSkipped(float diffRatio) {
        mainHandler.post(() -> {
            if (!isDestroyed && translationOverlayView != null) {
                translationOverlayView.setTemporarilyHidden(false);
            }
            for (ServiceListener listener : listeners) {
                listener.onFrameSkippedUnchanged(diffRatio);
            }
        });
    }

    private void notifyError(@NonNull Exception e) {
        mainHandler.post(() -> {
            if (!isDestroyed && translationOverlayView != null) {
                translationOverlayView.setTemporarilyHidden(false);
            }
            for (ServiceListener listener : listeners) {
                listener.onError(e);
            }
        });
    }

    private void releaseInFlightBitmap(@Nullable Bitmap bitmap) {
        if (bitmap != null) {
            inFlightBitmapRef.compareAndSet(bitmap, null);
            recycleSafely(bitmap);
        }
    }

    private static void recycleSafely(@Nullable Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (isDestroyed) {
            return;
        }
        if (screenCaptureManager != null && screenCaptureManager.isRunning()) {
            screenCaptureManager.onDisplayChanged();
        }
        if (frameDiffDetector != null) {
            frameDiffDetector.reset();
        }
        if (subtitleFrameDiffDetector != null) {
            subtitleFrameDiffDetector.reset();
        }
        runOnMainThreadNowOrPost(() -> {
            if (isDestroyed) {
                return;
            }
            if (activeRegionOverlay != null) {
                RegionSelectOverlayView region = activeRegionOverlay;
                activeRegionOverlay = null;
                region.cancel();
            }
            // Hộp dịch của hướng màn hình cũ không còn khớp tọa độ -> dọn ngay
            dismissTranslationOverlayAndSyncBubble();

            if (floatingBubbleController != null) {
                floatingBubbleController.clampToCurrentDisplay();
            }
            if (subtitleBarOverlayView != null) {
                subtitleBarOverlayView.clampToCurrentDisplay();
            }
            if (isSubtitleModeActive && pinnedSubtitleRect != null && screenCaptureManager != null) {
                int capW = screenCaptureManager.getCaptureWidth();
                int capH = screenCaptureManager.getCaptureHeight();
                Rect clamped = ScreenCaptureManager.clampCropRect(pinnedSubtitleRect, capW, capH);
                int origArea = Math.max(1, pinnedSubtitleRect.width() * pinnedSubtitleRect.height());
                int clampedArea = clamped != null ? clamped.width() * clamped.height() : 0;
                if (clamped == null || clampedArea < origArea / 3) {
                    if (!isSubtitlePaused) {
                        toggleSubtitlePauseResume();
                    }
                } else if (!clamped.equals(pinnedSubtitleRect)) {
                    pinnedSubtitleRect = clamped;
                    if (pinnedRegionFrameView != null) {
                        pinnedRegionFrameView.showOrUpdate(clamped, isSubtitlePaused);
                    }
                }
            }
        });
    }

    @Override
    public void onDestroy() {
        isDestroyed = true;
        serviceInstanceAlive = false;
        isAutoTranslating = false;
        isSubtitleModeActive = false;
        if (systemReceiverRegistered) {
            try {
                unregisterReceiver(systemNavigationReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            systemReceiverRegistered = false;
        }

        // Hủy các Runnable đang chờ TRƯỚC, sau đó mới gỡ đồng bộ toàn bộ View trên WindowManager!
        mainHandler.removeCallbacksAndMessages(null);
        dismissAllOverlayViews();

        if (diffExecutor != null) {
            diffExecutor.shutdownNow();
        }
        recycleSafely(inFlightBitmapRef.getAndSet(null));

        if (screenCaptureManager != null) {
            screenCaptureManager.release();
        }
        if (frameDiffDetector != null) {
            frameDiffDetector.reset();
        }
        if (subtitleFrameDiffDetector != null) {
            subtitleFrameDiffDetector.reset();
        }
        if (ocrManager != null) {
            ocrManager.close();
        }
        if (translateManager != null) {
            translateManager.close();
        }

        listeners.clear();
        super.onDestroy();
    }
}
