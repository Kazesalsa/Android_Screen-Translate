package com.dack.screentranslate.feature_overlay.subtitle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Khung viền mảnh đánh dấu vùng phụ đề đang ghim trên màn hình ({@code FLAG_NOT_TOUCHABLE} —
 * cho phép mọi thao tác chạm xuyên qua xuống ứng dụng video/game bên dưới).
 * <p>
 * Đường viền được vẽ lùi ra <b>bên ngoài</b> {@code pinnedRect} 4px nên khi
 * {@code ScreenCaptureManager} cắt đúng {@code pinnedRect}, ảnh chụp hoàn toàn không dính viền —
 * không cần ẩn/hiện khung mỗi chu kỳ chụp và <b>không gây nhấp nháy màn hình</b>.
 */
public class PinnedRegionFrameOverlayView extends View {

    private static final int OUTER_PADDING_PX = 6;

    @Nullable
    private final WindowManager windowManager;
    private final Paint dashedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect pinnedScreenRect = new Rect();
    private final RectF drawBounds = new RectF();
    private final int[] locationOnScreen = new int[2];

    private boolean isAttached = false;
    private boolean isPaused = false;

    public PinnedRegionFrameOverlayView(@NonNull Context context) {
        super(context);
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

        dashedPaint.setStyle(Paint.Style.STROKE);
        dashedPaint.setStrokeWidth(3f);
        dashedPaint.setPathEffect(new DashPathEffect(new float[]{14f, 10f}, 0f));

        cornerPaint.setStyle(Paint.Style.STROKE);
        cornerPaint.setStrokeWidth(6f);
        cornerPaint.setStrokeCap(Paint.Cap.ROUND);

        applyColors();
    }

    public void showOrUpdate(@NonNull Rect screenRect, boolean paused) {
        pinnedScreenRect.set(screenRect);
        this.isPaused = paused;
        applyColors();
        ensureAttached();
        invalidate();
    }

    public void setPaused(boolean paused) {
        if (this.isPaused != paused) {
            this.isPaused = paused;
            applyColors();
            invalidate();
        }
    }

    public void dismiss() {
        if (isAttached && windowManager != null) {
            try {
                windowManager.removeView(this);
            } catch (IllegalArgumentException ignored) {
                // Đã gỡ trước đó
            }
            isAttached = false;
        }
    }

    private void applyColors() {
        if (isPaused) {
            dashedPaint.setColor(Color.parseColor("#6694A3B8"));
            cornerPaint.setColor(Color.parseColor("#AA94A3B8"));
        } else {
            dashedPaint.setColor(Color.parseColor("#774F46E5"));
            cornerPaint.setColor(Color.parseColor("#CC6366F1"));
        }
    }

    private void ensureAttached() {
        if (isAttached || windowManager == null) {
            return;
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            windowManager.addView(this, params);
            isAttached = true;
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (pinnedScreenRect.isEmpty()) {
            return;
        }

        getLocationOnScreen(locationOnScreen);
        float left = pinnedScreenRect.left - locationOnScreen[0] - OUTER_PADDING_PX;
        float top = pinnedScreenRect.top - locationOnScreen[1] - OUTER_PADDING_PX;
        float right = pinnedScreenRect.right - locationOnScreen[0] + OUTER_PADDING_PX;
        float bottom = pinnedScreenRect.bottom - locationOnScreen[1] + OUTER_PADDING_PX;

        drawBounds.set(left, top, right, bottom);
        canvas.drawRoundRect(drawBounds, 10f, 10f, dashedPaint);

        // Vẽ 4 góc định vị nhỏ gọn bên ngoài vùng chụp
        float tick = Math.min(22f, Math.min(drawBounds.width(), drawBounds.height()) / 3f);
        // Góc trên trái
        canvas.drawLine(left, top + tick, left, top, cornerPaint);
        canvas.drawLine(left, top, left + tick, top, cornerPaint);
        // Góc trên phải
        canvas.drawLine(right - tick, top, right, top, cornerPaint);
        canvas.drawLine(right, top, right, top + tick, cornerPaint);
        // Góc dưới trái
        canvas.drawLine(left, bottom - tick, left, bottom, cornerPaint);
        canvas.drawLine(left, bottom, left + tick, bottom, cornerPaint);
        // Góc dưới phải
        canvas.drawLine(right - tick, bottom, right, bottom, cornerPaint);
        canvas.drawLine(right, bottom - tick, right, bottom, cornerPaint);
    }
}
