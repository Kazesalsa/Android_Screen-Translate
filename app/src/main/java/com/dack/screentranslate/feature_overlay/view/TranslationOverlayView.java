package com.dack.screentranslate.feature_overlay.view;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.R;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;

import java.util.List;

/**
 * Lớp phủ vẽ đè các hộp bản dịch đúng theo tọa độ {@code boundingBox} trả về từ OCR + Translate (TV1).
 * Chạm vào bất kỳ hộp bản dịch nào để mở popup tách &amp; lưu từ mới (TV3),
 * hoặc chạm thanh tiêu đề góc trên để ẩn lớp bản dịch.
 */
public class TranslationOverlayView extends FrameLayout {

    public interface OnBlockClickedListener {
        void onBlockClicked(@NonNull ScreenTranslateService.TranslatedBlock block);

        void onOverlayDismissed();
    }

    private final WindowManager windowManager;
    private final OnBlockClickedListener listener;
    private boolean isAttached = false;

    public TranslationOverlayView(@NonNull Context context,
                                  @NonNull OnBlockClickedListener listener) {
        super(context);
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        this.listener = listener;
        setBackgroundColor(Color.TRANSPARENT);
    }

    /**
     * Hiển thị danh sách khối văn bản đã dịch đúng vị trí trên màn hình.
     */
    public void renderBlocks(@NonNull List<ScreenTranslateService.TranslatedBlock> blocks) {
        removeAllViews();
        if (blocks.isEmpty()) {
            dismiss();
            return;
        }

        // Thanh nhỏ phía trên nhắc người dùng chạm từ để lưu hoặc bấm để ẩn
        TextView dismissBanner = new TextView(getContext());
        dismissBanner.setText(R.string.overlay_tap_to_save_hint);
        dismissBanner.setTextColor(Color.WHITE);
        dismissBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        dismissBanner.setBackgroundResource(R.drawable.overlay_box_bg);
        dismissBanner.setPadding(24, 12, 24, 12);
        dismissBanner.setOnClickListener(v -> {
            dismiss();
            listener.onOverlayDismissed();
        });
        LayoutParams bannerParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        bannerParams.topMargin = 36;
        addView(dismissBanner, bannerParams);

        int fallbackTop = 120;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;

        for (ScreenTranslateService.TranslatedBlock block : blocks) {
            TextView boxView = new TextView(getContext());
            boxView.setText(block.getTranslatedText());
            boxView.setTextColor(Color.WHITE);
            boxView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            boxView.setBackgroundResource(R.drawable.overlay_box_bg);
            boxView.setPadding(14, 8, 14, 8);
            boxView.setOnClickListener(v -> listener.onBlockClicked(block));

            Rect box = block.getBoundingBox();
            LayoutParams params;
            if (box != null && box.width() > 0 && box.height() > 0) {
                int minWidth = Math.max(box.width(), 120);
                int clampedWidth = Math.min(minWidth, Math.max(120, screenWidth - Math.max(0, box.left) - 16));
                params = new LayoutParams(clampedWidth, LayoutParams.WRAP_CONTENT);
                params.leftMargin = Math.max(8, box.left);
                params.topMargin = Math.max(8, box.top);
            } else {
                params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                params.leftMargin = 24;
                params.topMargin = fallbackTop;
                fallbackTop += 84;
            }
            addView(boxView, params);
        }

        ensureAttached();
        setVisibility(View.VISIBLE);
    }

    public void setTemporarilyHidden(boolean hidden) {
        if (isAttached) {
            setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
        }
    }

    public void dismiss() {
        removeAllViews();
        if (isAttached && windowManager != null) {
            try {
                windowManager.removeView(this);
            } catch (IllegalArgumentException ignored) {
                // Đã gỡ trước đó
            }
            isAttached = false;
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
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        windowManager.addView(this, params);
        isAttached = true;
    }
}
