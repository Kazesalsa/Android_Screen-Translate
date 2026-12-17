package com.dack.screentranslate.feature_overlay.view;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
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
 *     <li>Chạm bất kỳ vùng trống nào ngoài hộp chữ để đóng ngay lớp bản dịch.</li>
 *     <li>Nhấn phím / vuốt Back hệ thống để đóng ngay lớp bản dịch.</li>
 *     <li>Thanh điều khiển nổi luôn nằm trên cùng ({@code elevation = 24dp}, không bao giờ bị hộp chữ đè):
 *         <b>Giữ xem gốc</b> (nhấn giữ để nhìn xuyên màn hình gốc) và <b>✕ Đóng</b>.</li>
 *     <li>Chạm vào bất kỳ hộp bản dịch nào để tra &amp; lưu từ vào Anki.</li>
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
    private boolean isAttached = false;
    private boolean currentFocusableMode = true;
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
        // Chạm bất kỳ khoảng trống nào trên màn hình sẽ đóng ngay lớp dịch
        setOnClickListener(v -> dismissByUser());
    }

    public boolean isOverlayShowing() {
        return isAttached && getVisibility() == View.VISIBLE;
    }

    public void renderBlocks(@NonNull List<ScreenTranslateService.TranslatedBlock> blocks) {
        renderBlocks(blocks, false);
    }

    /**
     * Hiển thị danh sách khối văn bản đã dịch đúng vị trí trên màn hình.
     */
    public void renderBlocks(@NonNull List<ScreenTranslateService.TranslatedBlock> blocks,
                             boolean fromAutoTranslate) {
        removeAllViews();
        if (blocks.isEmpty()) {
            dismiss();
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int padBoxH = Math.round(10f * density);
        int padBoxV = Math.round(6f * density);
        int fallbackTop = Math.round(84f * density);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int minBoxWidth = Math.round(84f * density);
        int edgeMargin = Math.round(8f * density);

        // Lớp 1: Chứa toàn bộ hộp chữ dịch (không ăn sự kiện chạm ở vùng trống để chạm nền tắt ngay)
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
            boxView.setOnClickListener(v -> listener.onBlockClicked(block));

            Rect box = block.getBoundingBox();
            LayoutParams params;
            if (box != null && box.width() > 0 && box.height() > 0) {
                int minWidth = Math.max(box.width(), minBoxWidth);
                int clampedWidth = Math.min(
                        minWidth,
                        Math.max(minBoxWidth, screenWidth - Math.max(0, box.left) - edgeMargin * 2)
                );
                params = new LayoutParams(clampedWidth, LayoutParams.WRAP_CONTENT);
                params.leftMargin = Math.max(edgeMargin, box.left);
                params.topMargin = Math.max(edgeMargin, box.top);
            } else {
                params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                params.leftMargin = edgeMargin * 2;
                params.topMargin = fallbackTop;
                fallbackTop += Math.round(54f * density);
            }
            container.addView(boxView, params);
        }

        addView(container, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Lớp 2 (Thêm SAU CÙNG + Elevation cao nhất): Thanh điều khiển nổi "Giữ xem gốc | ✕ Đóng"
        View controlPill = buildFloatingControlPill(density);
        LayoutParams pillParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        );
        pillParams.bottomMargin = Math.round(48f * density);
        addView(controlPill, pillParams);

        setBackgroundColor(SCRIM_COLOR);
        ensureAttached(!fromAutoTranslate);
        setVisibility(View.VISIBLE);
        if (!fromAutoTranslate) {
            requestFocus();
        }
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

        // Nút 1: Nhấn giữ để xem màn hình gốc bên dưới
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

        // Vạch ngăn mảnh
        View divider = new View(getContext());
        divider.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams divParams = new LinearLayout.LayoutParams(
                Math.max(1, Math.round(1f * density)),
                Math.round(18f * density)
        );
        bar.addView(divider, divParams);

        // Nút 2: ✕ Đóng ngay bản dịch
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
        if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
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

    private void ensureAttached(boolean focusableForBackKey) {
        if (windowManager == null) {
            return;
        }
        WindowManager.LayoutParams params = buildLayoutParams(focusableForBackKey);
        if (!isAttached) {
            windowManager.addView(this, params);
            isAttached = true;
            currentFocusableMode = focusableForBackKey;
        } else if (currentFocusableMode != focusableForBackKey) {
            try {
                windowManager.updateViewLayout(this, params);
                currentFocusableMode = focusableForBackKey;
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    @NonNull
    private static WindowManager.LayoutParams buildLayoutParams(boolean focusableForBackKey) {
        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!focusableForBackKey) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        return params;
    }
}
