package com.dack.screentranslate.feature_overlay.view;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;

/**
 * Điều khiển nút nổi (Floating Bubble) kéo thả trên mọi ứng dụng bằng {@link WindowManager} (TV1).
 * <ul>
 *     <li>Khi đang hiển thị lớp bản dịch trên màn hình: nút nổi tự chuyển thành nút <b>✕ đỏ</b>
 *         và luôn nổi trên cùng — chạm 1 lần để đóng ngay bản dịch!</li>
 *     <li>Khi đang rảnh: chạm để mở/đóng menu thao tác nhanh.</li>
 * </ul>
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
    private View bubbleMainView;
    @Nullable
    private ImageView ivBubbleIcon;
    @Nullable
    private View menuLayout;
    @Nullable
    private Button btnSubtitle;
    @Nullable
    private Button btnAuto;
    @Nullable
    private WindowManager.LayoutParams layoutParams;
    @Nullable
    private ObjectAnimator pulseAnimator;

    private boolean isShowing = false;
    private boolean isMenuExpanded = false;
    private boolean isTranslationOverlayActive = false;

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
        bubbleMainView = rootView.findViewById(R.id.btnBubbleMain);
        ivBubbleIcon = rootView.findViewById(R.id.ivBubbleMainIcon);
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

        attachDragHandler(bubbleMainView);
        applyOverlayActiveVisuals();

        try {
            windowManager.addView(rootView, layoutParams);
            isShowing = true;
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Đảm bảo nút nổi luôn có Z-order cao hơn lớp bản dịch vừa gắn mới lên WindowManager.
     */
    public void bringToFront() {
        if (!isShowing || rootView == null || layoutParams == null || windowManager == null) {
            return;
        }
        try {
            windowManager.removeView(rootView);
            windowManager.addView(rootView, layoutParams);
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Cập nhật lại tọa độ nút nổi nằm gọn trong màn hình sau khi xoay ngang/dọc.
     */
    public void clampToCurrentDisplay() {
        if (!isShowing || rootView == null || layoutParams == null || windowManager == null) {
            return;
        }
        int screenW = themedContext.getResources().getDisplayMetrics().widthPixels;
        int screenH = themedContext.getResources().getDisplayMetrics().heightPixels;
        int maxX = Math.max(0, screenW - Math.max(dpToPx(56), rootView.getWidth()));
        int maxY = Math.max(dpToPx(24), screenH - dpToPx(88));
        layoutParams.x = Math.max(0, Math.min(maxX, layoutParams.x));
        layoutParams.y = Math.max(dpToPx(24), Math.min(maxY, layoutParams.y));
        if (rootView.isAttachedToWindow()) {
            try {
                windowManager.updateViewLayout(rootView, layoutParams);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * Đồng bộ trạng thái khi lớp bản dịch toàn màn hình / vùng đang hiển thị:
     * nút nổi biến thành nút ✕ đóng nhanh chỉ với 1 chạm.
     * Chỉ gọi {@link #bringToFront()} khi cửa sổ bản dịch vừa được gắn mới để không hủy sự kiện chạm!
     */
    public void setTranslationOverlayActive(boolean active) {
        setTranslationOverlayActive(active, false);
    }

    public void setTranslationOverlayActive(boolean active, boolean overlayJustAttached) {
        if (this.isTranslationOverlayActive == active) {
            if (active && overlayJustAttached) {
                bringToFront();
            }
            return;
        }
        this.isTranslationOverlayActive = active;
        if (active) {
            collapseMenu();
        }
        applyOverlayActiveVisuals();
        if (active && overlayJustAttached) {
            bringToFront();
        }
    }

    private void applyOverlayActiveVisuals() {
        if (bubbleMainView == null || ivBubbleIcon == null) {
            return;
        }
        if (isTranslationOverlayActive) {
            bubbleMainView.setBackgroundResource(R.drawable.overlay_bubble_close_bg);
            ivBubbleIcon.setImageResource(R.drawable.ic_close);
            ivBubbleIcon.setColorFilter(Color.WHITE);
        } else {
            bubbleMainView.setBackgroundResource(R.drawable.overlay_bubble_bg);
            ivBubbleIcon.setImageResource(R.drawable.ic_translate);
            ivBubbleIcon.clearColorFilter();
        }
    }

    public void setProcessing(boolean processing) {
        if (bubbleMainView == null) {
            return;
        }
        if (processing) {
            if (pulseAnimator == null) {
                pulseAnimator = ObjectAnimator.ofFloat(bubbleMainView, View.ALPHA, 1f, 0.45f);
                pulseAnimator.setDuration(420L);
                pulseAnimator.setRepeatMode(ValueAnimator.REVERSE);
                pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
            }
            if (!pulseAnimator.isRunning()) {
                pulseAnimator.start();
            }
        } else {
            if (pulseAnimator != null) {
                pulseAnimator.cancel();
            }
            bubbleMainView.setAlpha(1f);
        }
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
        setProcessing(false);
        if (!isShowing || rootView == null || windowManager == null) {
            return;
        }
        try {
            windowManager.removeView(rootView);
        } catch (IllegalArgumentException ignored) {
        }
        rootView = null;
        bubbleMainView = null;
        ivBubbleIcon = null;
        menuLayout = null;
        btnSubtitle = null;
        btnAuto = null;
        isShowing = false;
        isMenuExpanded = false;
        isTranslationOverlayActive = false;
    }

    private void onBubbleTapped() {
        if (isTranslationOverlayActive) {
            listener.onClearTranslationOverlay();
            return;
        }
        toggleMenu();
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
                    if (rootView.isAttachedToWindow()) {
                        try {
                            windowManager.updateViewLayout(rootView, layoutParams);
                        } catch (RuntimeException ignored) {
                        }
                    }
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
                        if (rootView.isAttachedToWindow()) {
                            try {
                                windowManager.updateViewLayout(rootView, layoutParams);
                            } catch (RuntimeException ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        activePointerId = MotionEvent.INVALID_POINTER_ID;
                        if (!dragged) {
                            onBubbleTapped();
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
