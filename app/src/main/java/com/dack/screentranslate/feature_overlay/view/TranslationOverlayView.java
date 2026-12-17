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

        float density = getResources().getDisplayMetrics().density;
        int padBannerH = Math.round(14f * density);
        int padBannerV = Math.round(8f * density);
        int padBoxH = Math.round(10f * density);
        int padBoxV = Math.round(6f * density);

        // Thanh nhỏ phía trên nhắc người dùng chạm từ để lưu hoặc bấm để ẩn
        TextView dismissBanner = new TextView(getContext());
        dismissBanner.setText(R.string.overlay_tap_to_save_hint);
        dismissBanner.setTextColor(Color.WHITE);
        dismissBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        dismissBanner.setBackgroundResource(R.drawable.overlay_box_bg);
        dismissBanner.setPadding(padBannerH, padBannerV, padBannerH, padBannerV);
        dismissBanner.setOnClickListener(v -> {
            dismiss();
            listener.onOverlayDismissed();
        });
        LayoutParams bannerParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        bannerParams.topMargin = Math.round(48f * density);
        addView(dismissBanner, bannerParams);

        int fallbackTop = Math.round(96f * density);
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int minBoxWidth = Math.round(88f * density);
        int edgeMargin = Math.round(8f * density);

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
                int clampedWidth = Math.min(minWidth, Math.max(minBoxWidth, screenWidth - Math.max(0, box.left) - edgeMargin * 2));
                params = new LayoutParams(clampedWidth, LayoutParams.WRAP_CONTENT);
                params.leftMargin = Math.max(edgeMargin, box.left);
                params.topMargin = Math.max(edgeMargin, box.top);
            } else {
                params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                params.leftMargin = edgeMargin * 2;
                params.topMargin = fallbackTop;
                fallbackTop += Math.round(56f * density);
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
