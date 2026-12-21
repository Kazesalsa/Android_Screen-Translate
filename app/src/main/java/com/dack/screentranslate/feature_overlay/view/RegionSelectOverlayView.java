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
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Rect selectionRect = new Rect();
    private final int minSelectionSizePx;
    private float startX;
    private float startY;
    private boolean isDragging = false;
    private final int[] viewOffsetOnScreen = new int[2];

    @Nullable
    private OnRegionSelectedListener listener;
    private int hintStringResId = R.string.overlay_region_hint;

    public RegionSelectOverlayView(@NonNull Context context) {
        super(context);
        float density = context.getResources().getDisplayMetrics().density;
        float scaledDensity = context.getResources().getDisplayMetrics().scaledDensity;
        minSelectionSizePx = Math.max(MIN_SELECTION_SIZE_PX, Math.round(28f * density));

        scrimPaint.setColor(Color.parseColor("#8C020617"));
        scrimPaint.setStyle(Paint.Style.FILL);

        borderPaint.setColor(Color.parseColor("#6366F1"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2f * density);

        cornerPaint.setColor(Color.WHITE);
        cornerPaint.setStyle(Paint.Style.STROKE);
        cornerPaint.setStrokeWidth(3.5f * density);
        cornerPaint.setStrokeCap(Paint.Cap.ROUND);

        hintBgPaint.setColor(Color.parseColor("#EB0F172A"));
        hintBgPaint.setStyle(Paint.Style.FILL);

        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(13.5f * scaledDensity);
        textPaint.setFakeBoldText(true);
        textPaint.setTextAlign(Paint.Align.CENTER);

        setFocusable(true);
        setFocusableInTouchMode(true);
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
            private boolean finished = false;

            @Override
            public void onRegionSelected(@NonNull Rect screenRect) {
                if (finished) {
                    return;
                }
                finished = true;
                detachSafely(wm, view);
                listener.onRegionSelected(screenRect);
            }

            @Override
            public void onCancelled() {
                if (finished) {
                    return;
                }
                finished = true;
                detachSafely(wm, view);
                listener.onCancelled();
            }
        };

        if (wm != null) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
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
                wm.addView(view, params);
                view.requestFocus();
            } catch (RuntimeException ignored) {
            }
        }

        return view;
    }

    /**
     * Chủ động hủy chọn vùng và kích hoạt callback {@link OnRegionSelectedListener#onCancelled()}
     * để khôi phục trạng thái nút nổi / thanh phụ đề.
     */
    public void cancel() {
        isDragging = false;
        if (listener != null) {
            listener.onCancelled();
        }
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                cancel();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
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
        drawCornerHandles(canvas, selectionRect);
    }

    private void drawCornerHandles(@NonNull Canvas canvas, @NonNull Rect r) {
        float density = getResources().getDisplayMetrics().density;
        float arm = Math.min(14f * density, Math.min(r.width(), r.height()) / 2f);
        if (arm <= 0f) {
            return;
        }
        // Góc trái trên
        canvas.drawLine(r.left, r.top, r.left + arm, r.top, cornerPaint);
        canvas.drawLine(r.left, r.top, r.left, r.top + arm, cornerPaint);
        // Góc phải trên
        canvas.drawLine(r.right - arm, r.top, r.right, r.top, cornerPaint);
        canvas.drawLine(r.right, r.top, r.right, r.top + arm, cornerPaint);
        // Góc trái dưới
        canvas.drawLine(r.left, r.bottom - arm, r.left, r.bottom, cornerPaint);
        canvas.drawLine(r.left, r.bottom, r.left + arm, r.bottom, cornerPaint);
        // Góc phải dưới
        canvas.drawLine(r.right - arm, r.bottom, r.right, r.bottom, cornerPaint);
        canvas.drawLine(r.right, r.bottom - arm, r.right, r.bottom, cornerPaint);
    }

    private void drawHintBanner(@NonNull Canvas canvas, int width) {
        float density = getResources().getDisplayMetrics().density;
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        String hint = getContext().getString(hintStringResId);
        float marginH = 14f * density;
        float bannerTop = 52f * density;
        float bannerHeight = 44f * density;
        float radius = 12f * density;
        float maxTextWidth = Math.max(80f * density, width - marginH * 2f - 20f * density);

        float textSizePx = 13.5f * scaledDensity;
        textPaint.setTextSize(textSizePx);
        while (textPaint.measureText(hint) > maxTextWidth && textSizePx > 10.5f * scaledDensity) {
            textSizePx -= 0.5f * scaledDensity;
            textPaint.setTextSize(textSizePx);
        }
        CharSequence fitted = android.text.TextUtils.ellipsize(
                hint,
                new android.text.TextPaint(textPaint),
                maxTextWidth,
                android.text.TextUtils.TruncateAt.END
        );

        canvas.drawRoundRect(marginH, bannerTop, width - marginH, bannerTop + bannerHeight, radius, radius, hintBgPaint);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textCenterY = bannerTop + bannerHeight / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(fitted.toString(), width / 2f, textCenterY, textPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                selectionRect.set((int) startX, (int) startY, (int) startX, (int) startY);
                isDragging = true;
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!isDragging) {
                    return false;
                }
                int left = (int) Math.max(0f, Math.min(startX, event.getX()));
                int top = (int) Math.max(0f, Math.min(startY, event.getY()));
                int right = (int) Math.min(getWidth(), Math.max(startX, event.getX()));
                int bottom = (int) Math.min(getHeight(), Math.max(startY, event.getY()));
                selectionRect.set(left, top, right, bottom);
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
                isDragging = false;
                if (listener != null) {
                    if (selectionRect.width() >= minSelectionSizePx
                            && selectionRect.height() >= minSelectionSizePx) {
                        getLocationOnScreen(viewOffsetOnScreen);
                        Rect screenRect = new Rect(selectionRect);
                        screenRect.offset(viewOffsetOnScreen[0], viewOffsetOnScreen[1]);
                        listener.onRegionSelected(screenRect);
                    } else {
                        listener.onCancelled();
                    }
                }
                return true;

            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                if (listener != null) {
                    listener.onCancelled();
                }
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }
}
