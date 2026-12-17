package com.dack.screentranslate.feature_overlay.view;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;

import java.util.List;

/**
 * Lớp phủ hiển thị các hộp bản dịch đúng tọa độ {@code boundingBox} từ OCR + Translate (TV1).
 * <ul>
 *     <li>Chế độ chụp thủ công: chạm khoảng trống, nhấn phím Back hoặc bấm thanh <b>Giữ xem gốc | ✕ Đóng</b>
 *         để tắt ngay; chạm vào hộp chữ để tra &amp; lưu từ vào Anki.</li>
 *     <li>Chế độ Tự động dịch (Auto-Translate): cửa sổ xuyên chạm ({@code FLAG_NOT_TOUCHABLE}) cho phép
 *         cuộn đọc truyện/báo mượt mà trong khi hộp dịch tự cập nhật; chạm nút nổi <b>✕ đỏ</b> để dừng.</li>
 * </ul>
 */
public class TranslationOverlayView extends FrameLayout {

    private static final int SCRIM_COLOR = 0x290F172A;

    public interface OnBlockClickedListener {
        void onBlockClicked(@NonNull ScreenTranslateService.TranslatedBlock block);

        void onOverlayDismissed();
    }

    private final WindowManager windowManager;
    private final OnBlockClickedListener listener;
    private final int[] windowScreenOffset = new int[2];
    private boolean isAttached = false;
    private boolean currentPassThroughMode = false;
    @Nullable
    private FrameLayout blocksContainer;

    public TranslationOverlayView(@NonNull Context context,
                                  @NonNull OnBlockClickedListener listener) {
        super(context);
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.listener = listener;
        setBackgroundColor(SCRIM_COLOR);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setOnClickListener(v -> {
            if (!currentPassThroughMode) {
                dismissByUser();
            }
        });
    }

    public boolean isOverlayShowing() {
        return isAttached && getVisibility() == View.VISIBLE;
    }

    public boolean renderBlocks(@NonNull List<ScreenTranslateService.TranslatedBlock> blocks) {
        return renderBlocks(blocks, false);
    }

    /**
     * Hiển thị danh sách khối văn bản đã dịch đúng vị trí trên màn hình.
     *
     * @return {@code true} nếu cửa sổ vừa mới được gắn lên {@link WindowManager} (cần đưa nút nổi lên trên).
     */
    public boolean renderBlocks(@NonNull List<ScreenTranslateService.TranslatedBlock> blocks,
                                boolean fromAutoTranslate) {
        removeAllViews();
        if (blocks.isEmpty()) {
            dismiss();
            return false;
        }

        boolean newlyAttached = ensureAttached(fromAutoTranslate);
        setVisibility(View.VISIBLE);

        windowScreenOffset[0] = 0;
        windowScreenOffset[1] = 0;
        if (isAttachedToWindow()) {
            getLocationOnScreen(windowScreenOffset);
        }

        float density = getResources().getDisplayMetrics().density;
        int padBoxH = Math.round(10f * density);
        int padBoxV = Math.round(6f * density);
        int fallbackTop = Math.round(84f * density);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int minBoxWidth = Math.round(84f * density);
        int edgeMargin = Math.round(8f * density);

        FrameLayout container = new FrameLayout(getContext());
        container.setClickable(false);
        container.setFocusable(false);
        this.blocksContainer = container;

        for (ScreenTranslateService.TranslatedBlock block : blocks) {
            TextView boxView = new TextView(getContext());
            boxView.setText(block.getTranslatedText());
            boxView.setTextColor(Color.WHITE);
            boxView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            boxView.setLineSpacing(2f * density, 1f);
            boxView.setBackgroundResource(R.drawable.overlay_box_bg);
            boxView.setPadding(padBoxH, padBoxV, padBoxH, padBoxV);
            if (!fromAutoTranslate) {
                boxView.setOnClickListener(v -> listener.onBlockClicked(block));
            } else {
                boxView.setClickable(false);
            }

            Rect box = block.getBoundingBox();
            LayoutParams params;
            if (box != null && box.width() > 0 && box.height() > 0) {
                int localLeft = box.left - windowScreenOffset[0];
                int localTop = box.top - windowScreenOffset[1];
                int minWidth = Math.max(box.width(), minBoxWidth);
                int clampedWidth = Math.min(
                        minWidth,
                        Math.max(minBoxWidth, screenWidth - Math.max(0, localLeft) - edgeMargin * 2)
                );
                params = new LayoutParams(clampedWidth, LayoutParams.WRAP_CONTENT);
                params.leftMargin = Math.max(edgeMargin, localLeft);
                params.topMargin = Math.max(edgeMargin, localTop);
            } else {
                params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                params.leftMargin = edgeMargin * 2;
                params.topMargin = fallbackTop;
                fallbackTop += Math.round(54f * density);
            }
            container.addView(boxView, params);
        }

        addView(container, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        if (fromAutoTranslate) {
            setBackgroundColor(Color.TRANSPARENT);
            setClickable(false);
            setFocusable(false);
        } else {
            setBackgroundColor(SCRIM_COLOR);
            setClickable(true);
            setFocusable(true);
            setFocusableInTouchMode(true);

            View controlPill = buildFloatingControlPill(density);
            LayoutParams pillParams = new LayoutParams(
                    LayoutParams.WRAP_CONTENT,
                    LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
            );
            pillParams.bottomMargin = Math.round(48f * density);
            addView(controlPill, pillParams);
            requestFocus();
        }
        return newlyAttached;
    }

    @NonNull
    private View buildFloatingControlPill(float density) {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundResource(R.drawable.overlay_close_pill_bg);
        bar.setElevation(24f * density);
        int padH = Math.round(6f * density);
        int padV = Math.round(4f * density);
        bar.setPadding(padH, padV, padH, padV);
        bar.setClickable(true);

        TextView btnPeekOriginal = new TextView(getContext());
        btnPeekOriginal.setText("Giữ xem gốc");
        btnPeekOriginal.setTextColor(0xFFE2E8F0);
        btnPeekOriginal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btnPeekOriginal.setTypeface(Typeface.DEFAULT_BOLD);
        btnPeekOriginal.setPadding(
                Math.round(12f * density),
                Math.round(8f * density),
                Math.round(12f * density),
                Math.round(8f * density)
        );
        btnPeekOriginal.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (blocksContainer != null) {
                    blocksContainer.animate().alpha(0.04f).setDuration(90L).start();
                }
                setBackgroundColor(Color.TRANSPARENT);
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (blocksContainer != null) {
                    blocksContainer.animate().alpha(1f).setDuration(110L).start();
                }
                setBackgroundColor(SCRIM_COLOR);
                return true;
            }
            return false;
        });
        bar.addView(btnPeekOriginal);

        View divider = new View(getContext());
        divider.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                Math.max(1, Math.round(1f * density)),
                Math.round(18f * density)
        );
        bar.addView(divider, divParams);

        LinearLayout btnClose = new LinearLayout(getContext());
        btnClose.setOrientation(LinearLayout.HORIZONTAL);
        btnClose.setGravity(Gravity.CENTER_VERTICAL);
        btnClose.setPadding(
                Math.round(12f * density),
                Math.round(8f * density),
                Math.round(14f * density),
                Math.round(8f * density)
        );

        ImageView closeIcon = new ImageView(getContext());
        closeIcon.setImageResource(R.drawable.ic_close);
        closeIcon.setColorFilter(0xFFFCA5A5);
        int iconSize = Math.round(15f * density);
        btnClose.addView(closeIcon, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView tvClose = new TextView(getContext());
        tvClose.setText("Đóng");
        tvClose.setTextColor(0xFFFCA5A5);
        tvClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tvClose.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams closeTextLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        closeTextLp.leftMargin = Math.round(6f * density);
        btnClose.addView(tvClose, closeTextLp);

        btnClose.setOnClickListener(v -> dismissByUser());
        bar.addView(btnClose);

        return bar;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (!currentPassThroughMode && event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                dismissByUser();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void dismissByUser() {
        dismiss();
        listener.onOverlayDismissed();
    }

    public void setTemporarilyHidden(boolean hidden) {
        if (isAttached) {
            setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
        }
    }

    public void dismiss() {
        removeAllViews();
        blocksContainer = null;
        if (isAttached && windowManager != null) {
            try {
                windowManager.removeView(this);
            } catch (IllegalArgumentException ignored) {
            }
            isAttached = false;
        }
    }

    private boolean ensureAttached(boolean passThroughAutoMode) {
        if (windowManager == null) {
            return false;
        }
        WindowManager.LayoutParams params = buildLayoutParams(passThroughAutoMode);
        if (!isAttached) {
            try {
                windowManager.addView(this, params);
                isAttached = true;
                currentPassThroughMode = passThroughAutoMode;
                return true;
            } catch (RuntimeException ignored) {
                return false;
            }
        } else if (currentPassThroughMode != passThroughAutoMode) {
            try {
                windowManager.updateViewLayout(this, params);
                currentPassThroughMode = passThroughAutoMode;
            } catch (RuntimeException ignored) {
            }
        }
        return false;
    }

    @NonNull
    private static WindowManager.LayoutParams buildLayoutParams(boolean passThroughAutoMode) {
        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (passThroughAutoMode) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        return params;
    }
}
