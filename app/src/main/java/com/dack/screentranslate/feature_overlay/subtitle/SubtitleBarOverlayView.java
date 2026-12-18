package com.dack.screentranslate.feature_overlay.subtitle;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;

import java.util.Locale;

/**
 * Thanh phụ đề song ngữ nổi cố định (Draggable Floating Bilingual Subtitle Bar) dùng cho
 * chế độ dịch phụ đề trực tiếp trên video / game:
 * <ul>
 *     <li>Tự đặt vị trí ngay bên dưới (hoặc bên trên) vùng ghim {@code pinnedRect} để không che chữ gốc
 *         và không cần ẩn/hiện khi chụp màn hình (<b>0 nhấp nháy</b>).</li>
 *     <li>Hỗ trợ kéo thả tự do ở cả màn hình dọc lẫn màn hình ngang khi xem video toàn màn hình.</li>
 *     <li>Bật/tắt hiển thị song ngữ (câu gốc + câu dịch), tạm dừng/tiếp tục, chọn lại vùng ghim,
 *         mở màn hình Bản ghi (Transcript) hoặc chạm thẳng vào câu phụ đề để tra &amp; lưu từ vào Anki.</li>
 * </ul>
 */
public class SubtitleBarOverlayView {

    private static final int DRAG_THRESHOLD_PX = 12;

    public interface ActionListener {
        void onTogglePauseResume();

        void onRequestRepinRegion();

        void onOpenTranscript();

        void onSubtitleClicked(@NonNull String originalText);

        void onCloseSubtitleMode();
    }

    private final Context themedContext;
    @Nullable
    private final WindowManager windowManager;
    private final ActionListener listener;
    private final int[] screenLocation = new int[2];

    @Nullable
    private View rootView;
    @Nullable
    private View viewStatusDot;
    @Nullable
    private TextView tvLangLabel;
    @Nullable
    private TextView btnToggleDual;
    @Nullable
    private TextView btnPauseResume;
    @Nullable
    private TextView btnTranscript;
    @Nullable
    private TextView tvOriginal;
    @Nullable
    private TextView tvTranslated;
    @Nullable
    private TextView tvTapHint;
    @Nullable
    private WindowManager.LayoutParams layoutParams;

    private boolean isShowing = false;
    private boolean showDualSubtitle = true;
    private boolean isPaused = false;
    @NonNull
    private String latestOriginalText = "";

    public SubtitleBarOverlayView(@NonNull Context serviceContext,
                                  @NonNull ActionListener listener) {
        this.themedContext = new ContextThemeWrapper(
                serviceContext,
                R.style.Theme_ScreenTranslate
        );
        this.windowManager = (WindowManager) serviceContext.getSystemService(Context.WINDOW_SERVICE);
        this.listener = listener;
    }

    public void showNearRegion(@NonNull Rect pinnedRect,
                               @NonNull String sourceLang,
                               @NonNull String targetLang,
                               int transcriptCount) {
        if (windowManager == null) {
            return;
        }
        if (!isShowing || rootView == null || layoutParams == null) {
            inflateAndAttach(pinnedRect);
        } else {
            positionOutsidePinnedRect(pinnedRect);
            windowManager.updateViewLayout(rootView, layoutParams);
        }
        updateLanguagePair(sourceLang, targetLang);
        updateTranscriptCount(transcriptCount);
        updatePausedState(false);
    }

    public void updateLanguagePair(@NonNull String sourceLang, @NonNull String targetLang) {
        if (tvLangLabel != null) {
            tvLangLabel.setText(sourceLang.toUpperCase(Locale.ROOT)
                    + " → " + targetLang.toUpperCase(Locale.ROOT));
        }
    }

    public void updateTranscriptCount(int count) {
        if (btnTranscript != null) {
            btnTranscript.setText(themedContext.getString(R.string.overlay_sub_transcript_fmt, count));
        }
    }

    public void updatePausedState(boolean paused) {
        this.isPaused = paused;
        if (viewStatusDot != null) {
            viewStatusDot.setBackgroundResource(paused
                    ? R.drawable.pro_status_dot_idle
                    : R.drawable.pro_status_dot_active);
        }
        if (btnPauseResume != null) {
            btnPauseResume.setText(paused
                    ? R.string.overlay_sub_resume
                    : R.string.overlay_sub_pause);
        }
        if (paused && latestOriginalText.isEmpty() && tvTranslated != null) {
            tvTranslated.setText(R.string.overlay_sub_paused_status);
        } else if (!paused && latestOriginalText.isEmpty() && tvTranslated != null) {
            tvTranslated.setText(R.string.overlay_sub_waiting);
        }
    }

    public void updateSubtitle(@NonNull String originalText, @NonNull String translatedText) {
        this.latestOriginalText = originalText.trim();
        if (tvOriginal != null) {
            tvOriginal.setText(this.latestOriginalText);
            tvOriginal.setVisibility(showDualSubtitle && !this.latestOriginalText.isEmpty()
                    ? View.VISIBLE
                    : View.GONE);
        }
        if (tvTranslated != null) {
            tvTranslated.setText(translatedText.trim());
        }
        if (tvTapHint != null) {
            tvTapHint.setVisibility(!this.latestOriginalText.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    public void showWaitingStatus() {
        if (latestOriginalText.isEmpty() && tvTranslated != null) {
            tvTranslated.setText(isPaused
                    ? R.string.overlay_sub_paused_status
                    : R.string.overlay_sub_waiting);
        }
    }

    /**
     * Kiểm tra thanh phụ đề hiện có đè vào vùng chụp {@code targetRect} hay không.
     * Nếu không giao nhau, Service sẽ chụp thẳng mà không cần tạm ẩn thanh phụ đề (0 nhấp nháy).
     */
    public boolean intersectsRegion(@NonNull Rect targetRect) {
        if (!isShowing || rootView == null || rootView.getWidth() <= 0 || rootView.getHeight() <= 0) {
            return false;
        }
        rootView.getLocationOnScreen(screenLocation);
        Rect barRect = new Rect(
                screenLocation[0],
                screenLocation[1],
                screenLocation[0] + rootView.getWidth(),
                screenLocation[1] + rootView.getHeight()
        );
        return Rect.intersects(barRect, targetRect);
    }

    public void setTemporarilyHidden(boolean hidden) {
        if (isShowing && rootView != null) {
            rootView.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
        }
    }

    public void dismiss() {
        if (!isShowing || rootView == null || windowManager == null) {
            return;
        }
        try {
            windowManager.removeView(rootView);
        } catch (IllegalArgumentException ignored) {
            // Đã gỡ trước đó
        }
        rootView = null;
        layoutParams = null;
        isShowing = false;
        latestOriginalText = "";
    }

    private void inflateAndAttach(@NonNull Rect pinnedRect) {
        rootView = LayoutInflater.from(themedContext).inflate(R.layout.overlay_subtitle_bar, null);
        viewStatusDot = rootView.findViewById(R.id.viewSubStatusDot);
        tvLangLabel = rootView.findViewById(R.id.tvSubLangLabel);
        btnToggleDual = rootView.findViewById(R.id.btnSubToggleDual);
        btnPauseResume = rootView.findViewById(R.id.btnSubPauseResume);
        btnTranscript = rootView.findViewById(R.id.btnSubTranscript);
        tvOriginal = rootView.findViewById(R.id.tvSubOriginal);
        tvTranslated = rootView.findViewById(R.id.tvSubTranslated);
        tvTapHint = rootView.findViewById(R.id.tvSubTapHint);

        btnToggleDual.setOnClickListener(v -> {
            showDualSubtitle = !showDualSubtitle;
            btnToggleDual.setText(showDualSubtitle
                    ? R.string.overlay_sub_dual_on
                    : R.string.overlay_sub_dual_off);
            if (tvOriginal != null) {
                tvOriginal.setVisibility(showDualSubtitle && !latestOriginalText.isEmpty()
                        ? View.VISIBLE
                        : View.GONE);
            }
        });

        btnPauseResume.setOnClickListener(v -> listener.onTogglePauseResume());
        rootView.findViewById(R.id.btnSubRepin).setOnClickListener(v -> listener.onRequestRepinRegion());
        btnTranscript.setOnClickListener(v -> listener.onOpenTranscript());
        rootView.findViewById(R.id.btnSubClose).setOnClickListener(v -> listener.onCloseSubtitleMode());

        rootView.findViewById(R.id.layoutSubTextBody).setOnClickListener(v -> {
            if (!latestOriginalText.isEmpty()) {
                listener.onSubtitleClicked(latestOriginalText);
            }
        });

        DisplayMetrics dm = themedContext.getResources().getDisplayMetrics();
        int horizontalMargin = dpToPx(dm, 14);
        int barWidth = Math.max(dpToPx(dm, 260), dm.widthPixels - horizontalMargin * 2);

        layoutParams = new WindowManager.LayoutParams(
                barWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        positionOutsidePinnedRect(pinnedRect);

        attachDragHandler(rootView.findViewById(R.id.layoutSubHeaderDrag));

        if (windowManager != null) {
            try {
                windowManager.addView(rootView, layoutParams);
                isShowing = true;
            } catch (RuntimeException ignored) {
            }
        }
    }

    public void clampToCurrentDisplay() {
        if (!isShowing || rootView == null || layoutParams == null || windowManager == null) {
            return;
        }
        DisplayMetrics dm = themedContext.getResources().getDisplayMetrics();
        int marginH = dpToPx(dm, 14);
        layoutParams.width = Math.min(dpToPx(dm, 560), Math.max(dpToPx(dm, 260), dm.widthPixels - marginH * 2));
        int maxX = Math.max(0, dm.widthPixels - layoutParams.width);
        int maxY = Math.max(dpToPx(dm, 24), dm.heightPixels - Math.max(dpToPx(dm, 96), rootView.getHeight()));
        layoutParams.x = Math.max(0, Math.min(maxX, layoutParams.x));
        layoutParams.y = Math.max(dpToPx(dm, 24), Math.min(maxY, layoutParams.y));
        if (rootView.isAttachedToWindow()) {
            try {
                windowManager.updateViewLayout(rootView, layoutParams);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void positionOutsidePinnedRect(@NonNull Rect pinnedRect) {
        if (layoutParams == null) {
            return;
        }
        DisplayMetrics dm = themedContext.getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;
        int marginH = dpToPx(dm, 14);
        int gapV = dpToPx(dm, 12);
        int estimatedBarHeight = dpToPx(dm, 108);

        layoutParams.width = Math.min(dpToPx(dm, 560), Math.max(dpToPx(dm, 260), screenW - marginH * 2));
        layoutParams.x = (screenW - layoutParams.width) / 2;

        // Ưu tiên đặt ngay bên dưới vùng phụ đề; nếu vùng phụ đề ở sát đáy video thì đặt lên phía trên
        int spaceBelow = screenH - pinnedRect.bottom;
        if (spaceBelow >= estimatedBarHeight + gapV + dpToPx(dm, 24)) {
            layoutParams.y = pinnedRect.bottom + gapV;
        } else {
            layoutParams.y = Math.max(dpToPx(dm, 36), pinnedRect.top - estimatedBarHeight - gapV);
        }
    }

    private void attachDragHandler(@NonNull View dragHandle) {
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private int startParamX;
            private int startParamY;
            private float startRawX;
            private float startRawY;
            private boolean moving;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (layoutParams == null || rootView == null || windowManager == null) {
                    return false;
                }
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startParamX = layoutParams.x;
                        startParamY = layoutParams.y;
                        startRawX = event.getRawX();
                        startRawY = event.getRawY();
                        moving = false;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - startRawX);
                        int dy = Math.round(event.getRawY() - startRawY);
                        if (Math.abs(dx) > DRAG_THRESHOLD_PX || Math.abs(dy) > DRAG_THRESHOLD_PX) {
                            moving = true;
                        }
                        if (moving) {
                            DisplayMetrics dm = themedContext.getResources().getDisplayMetrics();
                            int maxX = Math.max(0, dm.widthPixels - rootView.getWidth());
                            int maxY = Math.max(0, dm.heightPixels - rootView.getHeight());
                            layoutParams.x = Math.max(0, Math.min(maxX, startParamX + dx));
                            layoutParams.y = Math.max(0, Math.min(maxY, startParamY + dy));
                            windowManager.updateViewLayout(rootView, layoutParams);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        return moving;

                    default:
                        return false;
                }
            }
        });
    }

    private static int dpToPx(@NonNull DisplayMetrics dm, int dp) {
        return Math.round(dp * dm.density);
    }
}
