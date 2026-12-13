package com.dack.screentranslate.feature_overlay.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;

/**
 * Lớp phủ toàn màn hình cho phép người dùng kéo tay khoanh 1 khung chữ nhật để dịch vùng chọn (TV1).
 */
public class RegionSelectOverlayView extends View {

    private static final int MIN_SELECTION_SIZE_PX = 40;

    public interface OnRegionSelectedListener {
        void onRegionSelected(@NonNull Rect screenRect);

        void onCancelled();
    }

    private final Paint scrimPaint = new Paint();
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Rect selectionRect = new Rect();
    private float startX;
    private float startY;
    private boolean isDragging = false;
    private final int[] viewOffsetOnScreen = new int[2];

    @Nullable
    private OnRegionSelectedListener listener;
    private int hintStringResId = R.string.overlay_region_hint;

    public RegionSelectOverlayView(@NonNull Context context) {
        super(context);
        scrimPaint.setColor(Color.parseColor("#88000000"));
        scrimPaint.setStyle(Paint.Style.FILL);

        borderPaint.setColor(Color.parseColor("#4F46E5"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(6f);

        hintBgPaint.setColor(Color.parseColor("#DD0F172A"));
        hintBgPaint.setStyle(Paint.Style.FILL);

        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(34f);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    /**
     * Gắn lớp phủ chọn vùng lên {@link WindowManager} và tự gỡ sau khi người dùng chọn hoặc hủy.
     */
    @NonNull
    public static RegionSelectOverlayView show(@NonNull Context context,
                                               @NonNull OnRegionSelectedListener listener) {
        return show(context, R.string.overlay_region_hint, listener);
    }

    @NonNull
    public static RegionSelectOverlayView show(@NonNull Context context,
                                               int customHintResId,
                                               @NonNull OnRegionSelectedListener listener) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        RegionSelectOverlayView view = new RegionSelectOverlayView(context);
        view.hintStringResId = customHintResId;

        view.listener = new OnRegionSelectedListener() {
            @Override
            public void onRegionSelected(@NonNull Rect screenRect) {
                detachSafely(wm, view);
                listener.onRegionSelected(screenRect);
            }

            @Override
            public void onCancelled() {
                detachSafely(wm, view);
                listener.onCancelled();
            }
        };

        if (wm != null) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.TOP | Gravity.START;
            wm.addView(view, params);
        }

        return view;
    }

    public static void detachSafely(@Nullable WindowManager wm, @Nullable View view) {
        if (wm != null && view != null) {
            try {
                wm.removeView(view);
            } catch (IllegalArgumentException ignored) {
                // Đã gỡ trước đó
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();

        if (!isDragging || selectionRect.isEmpty()) {
            canvas.drawRect(0, 0, width, height, scrimPaint);
            drawHintBanner(canvas, width);
            return;
        }

        // Vẽ 4 dải tối bao quanh khung chọn để giữ nguyên phần trong khung sáng rõ
        canvas.drawRect(0, 0, width, selectionRect.top, scrimPaint);
        canvas.drawRect(0, selectionRect.bottom, width, height, scrimPaint);
        canvas.drawRect(0, selectionRect.top, selectionRect.left, selectionRect.bottom, scrimPaint);
        canvas.drawRect(selectionRect.right, selectionRect.top, width, selectionRect.bottom, scrimPaint);

        canvas.drawRect(selectionRect, borderPaint);
    }

    private void drawHintBanner(@NonNull Canvas canvas, int width) {
        String hint = getContext().getString(hintStringResId);
        float bannerTop = 96f;
        float bannerBottom = 176f;
        canvas.drawRoundRect(32f, bannerTop, width - 32f, bannerBottom, 20f, 20f, hintBgPaint);
        canvas.drawText(hint, width / 2f, bannerTop + 52f, textPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                selectionRect.set((int) startX, (int) startY, (int) startX, (int) startY);
                isDragging = true;
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                int left = (int) Math.min(startX, event.getX());
                int top = (int) Math.min(startY, event.getY());
                int right = (int) Math.max(startX, event.getX());
                int bottom = (int) Math.max(startY, event.getY());
                selectionRect.set(left, top, right, bottom);
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                if (listener != null) {
                    if (selectionRect.width() >= MIN_SELECTION_SIZE_PX
                            && selectionRect.height() >= MIN_SELECTION_SIZE_PX) {
                        getLocationOnScreen(viewOffsetOnScreen);
                        Rect screenRect = new Rect(selectionRect);
                        screenRect.offset(viewOffsetOnScreen[0], viewOffsetOnScreen[1]);
                        listener.onRegionSelected(screenRect);
                    } else {
                        listener.onCancelled();
                    }
                }
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }
}
