package com.dack.screentranslate.feature_overlay.view;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;

/**
 * Điều khiển nút nổi (Floating Bubble) kéo thả trên mọi ứng dụng bằng {@link WindowManager} (TV1).
 * Chạm vào nút nổi để mở/đóng menu thao tác: Dịch cả màn hình, Chọn vùng, Phụ đề live, Auto-Translate, Ẩn dịch, Tắt.
 */
public class FloatingBubbleController {

    private static final int CLICK_DRAG_THRESHOLD_PX = 14;

    public interface BubbleActionListener {
        void onCaptureFullScreen();

        void onStartRegionSelect();

        void onToggleSubtitleMode();

        void onToggleAutoTranslate();

        void onClearTranslationOverlay();

        void onStopService();
    }

    private final Context themedContext;
    private final WindowManager windowManager;
    private final BubbleActionListener listener;
    private final int[] screenLocation = new int[2];

    @Nullable
    private View rootView;
    @Nullable
    private View menuLayout;
    @Nullable
    private Button btnSubtitle;
    @Nullable
    private Button btnAuto;
    @Nullable
    private WindowManager.LayoutParams layoutParams;
    private boolean isShowing = false;
    private boolean isMenuExpanded = false;

    public FloatingBubbleController(@NonNull Context serviceContext,
                                    @NonNull BubbleActionListener listener) {
        this.themedContext = new ContextThemeWrapper(
                serviceContext,
                R.style.Theme_ScreenTranslate
        );
        this.windowManager = (WindowManager) serviceContext.getSystemService(Context.WINDOW_SERVICE);
        this.listener = listener;
    }

    public void show() {
        if (isShowing || windowManager == null) {
            return;
        }

        rootView = LayoutInflater.from(themedContext).inflate(R.layout.overlay_floating_bubble, null);
        View bubbleMain = rootView.findViewById(R.id.btnBubbleMain);
        menuLayout = rootView.findViewById(R.id.layoutBubbleMenu);
        btnSubtitle = rootView.findViewById(R.id.btnOverlaySubtitle);
        btnAuto = rootView.findViewById(R.id.btnOverlayAuto);

        rootView.findViewById(R.id.btnOverlayFull).setOnClickListener(v -> {
            collapseMenu();
            listener.onCaptureFullScreen();
        });
        rootView.findViewById(R.id.btnOverlayRegion).setOnClickListener(v -> {
            collapseMenu();
            listener.onStartRegionSelect();
        });
        btnSubtitle.setOnClickListener(v -> {
            collapseMenu();
            listener.onToggleSubtitleMode();
        });
        btnAuto.setOnClickListener(v -> {
            collapseMenu();
            listener.onToggleAutoTranslate();
        });
        rootView.findViewById(R.id.btnOverlayClear).setOnClickListener(v -> {
            collapseMenu();
            listener.onClearTranslationOverlay();
        });
        rootView.findViewById(R.id.btnOverlayStop).setOnClickListener(v -> {
            collapseMenu();
            listener.onStopService();
        });

        int marginPx = dpToPx(12);
        int topPx = dpToPx(140);
        layoutParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        layoutParams.x = marginPx;
        layoutParams.y = topPx;

        attachDragHandler(bubbleMain);

        windowManager.addView(rootView, layoutParams);
        isShowing = true;
    }

    public void updateAutoState(boolean autoTranslating) {
        if (btnAuto != null) {
            btnAuto.setText(autoTranslating
                    ? R.string.overlay_action_auto_off
                    : R.string.overlay_action_auto_on);
            btnAuto.setTextColor(autoTranslating ? 0xFF4ADE80 : 0xFFF8FAFC);
        }
    }

    public void updateSubtitleState(boolean subtitleActive) {
        if (btnSubtitle != null) {
            btnSubtitle.setText(subtitleActive
                    ? R.string.overlay_action_subtitle_off
                    : R.string.overlay_action_subtitle_on);
            btnSubtitle.setTextColor(subtitleActive ? 0xFF4ADE80 : 0xFFF8FAFC);
        }
    }

    public boolean intersectsRegion(@NonNull Rect targetRect) {
        if (!isShowing || rootView == null || rootView.getWidth() <= 0 || rootView.getHeight() <= 0) {
            return false;
        }
        rootView.getLocationOnScreen(screenLocation);
        Rect bubbleRect = new Rect(
                screenLocation[0],
                screenLocation[1],
                screenLocation[0] + rootView.getWidth(),
                screenLocation[1] + rootView.getHeight()
        );
        return Rect.intersects(bubbleRect, targetRect);
    }

    /**
     * Tạm ẩn nút nổi ngay trước khi chụp màn hình để ảnh OCR không bị dính giao diện nút nổi.
     */
    public void setTemporarilyHidden(boolean hidden) {
        if (rootView != null) {
            rootView.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
        }
    }

    public void collapseMenu() {
        isMenuExpanded = false;
        if (menuLayout != null) {
            menuLayout.setVisibility(View.GONE);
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
        menuLayout = null;
        btnSubtitle = null;
        btnAuto = null;
        isShowing = false;
        isMenuExpanded = false;
    }

    private void toggleMenu() {
        isMenuExpanded = !isMenuExpanded;
        if (menuLayout != null) {
            menuLayout.setVisibility(isMenuExpanded ? View.VISIBLE : View.GONE);
            if (isMenuExpanded && layoutParams != null && rootView != null && windowManager != null) {
                int screenWidth = themedContext.getResources().getDisplayMetrics().widthPixels;
                int maxAllowedX = Math.max(0, screenWidth - dpToPx(236));
                if (layoutParams.x > maxAllowedX) {
                    layoutParams.x = maxAllowedX;
                    windowManager.updateViewLayout(rootView, layoutParams);
                }
            }
        }
    }

    private int dpToPx(int dp) {
        float density = themedContext.getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private void attachDragHandler(@NonNull View dragView) {
        dragView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;
            private boolean dragged;
            private int activePointerId = MotionEvent.INVALID_POINTER_ID;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (layoutParams == null || rootView == null || windowManager == null) {
                    return false;
                }
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        activePointerId = event.getPointerId(0);
                        initialX = layoutParams.x;
                        initialY = layoutParams.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        dragged = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                            return false;
                        }
                        int dx = Math.round(event.getRawX() - initialTouchX);
                        int dy = Math.round(event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > CLICK_DRAG_THRESHOLD_PX || Math.abs(dy) > CLICK_DRAG_THRESHOLD_PX) {
                            dragged = true;
                        }
                        int screenW = themedContext.getResources().getDisplayMetrics().widthPixels;
                        int screenH = themedContext.getResources().getDisplayMetrics().heightPixels;
                        int maxX = Math.max(0, screenW - Math.max(dpToPx(56), rootView.getWidth()));
                        int maxY = Math.max(0, screenH - dpToPx(88));
                        layoutParams.x = Math.max(0, Math.min(maxX, initialX + dx));
                        layoutParams.y = Math.max(dpToPx(24), Math.min(maxY, initialY + dy));
                        windowManager.updateViewLayout(rootView, layoutParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        activePointerId = MotionEvent.INVALID_POINTER_ID;
                        if (!dragged) {
                            toggleMenu();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        activePointerId = MotionEvent.INVALID_POINTER_ID;
                        dragged = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }
}
