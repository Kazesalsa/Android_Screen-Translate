package com.dack.screentranslate.common.utils;

import android.view.View;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Tiện ích chuẩn hóa hiển thị tràn viền (Edge-to-Edge) và khoảng đệm System Bars / Cutout / IME
 * cho toàn bộ Activity và Fragment trên Android 8.0 – Android 15 (API 26–35), cả màn dọc lẫn xoay ngang.
 */
public final class WindowInsetsHelper {

    private WindowInsetsHelper() {
    }

    public static void setupActivityEdgeToEdge(@NonNull ComponentActivity activity,
                                               @Nullable View topBar,
                                               @Nullable View bottomTarget) {
        EdgeToEdge.enable(activity);
        if (topBar != null && topBar == bottomTarget) {
            applyCombinedInsets(topBar, true);
            return;
        }
        if (topBar != null) {
            applyTopInset(topBar);
        }
        if (bottomTarget != null) {
            applyBottomInset(bottomTarget, true);
        }
    }

    public static void applyCombinedInsets(@NonNull View target, boolean includeIme) {
        final int initialLeft = target.getPaddingLeft();
        final int initialTop = target.getPaddingTop();
        final int initialRight = target.getPaddingRight();
        final int initialBottom = target.getPaddingBottom();

        final int bottomMask = includeIme
                ? (WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.ime())
                : WindowInsetsCompat.Type.navigationBars();

        ViewCompat.setOnApplyWindowInsetsListener(target, (v, windowInsets) -> {
            Insets sysBars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            Insets bottomBars = windowInsets.getInsets(bottomMask);
            v.setPadding(
                    initialLeft + sysBars.left,
                    initialTop + sysBars.top,
                    initialRight + sysBars.right,
                    initialBottom + bottomBars.bottom
            );
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(target);
    }

    public static void applyTopInset(@NonNull View topBar) {
        final int initialLeft = topBar.getPaddingLeft();
        final int initialTop = topBar.getPaddingTop();
        final int initialRight = topBar.getPaddingRight();
        final int initialBottom = topBar.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(topBar, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            v.setPadding(
                    initialLeft + bars.left,
                    initialTop + bars.top,
                    initialRight + bars.right,
                    initialBottom
            );
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(topBar);
    }

    public static void applyBottomInset(@NonNull View bottomTarget, boolean includeIme) {
        final int initialLeft = bottomTarget.getPaddingLeft();
        final int initialTop = bottomTarget.getPaddingTop();
        final int initialRight = bottomTarget.getPaddingRight();
        final int initialBottom = bottomTarget.getPaddingBottom();

        final int mask = includeIme
                ? (WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.ime())
                : WindowInsetsCompat.Type.navigationBars();

        ViewCompat.setOnApplyWindowInsetsListener(bottomTarget, (v, windowInsets) -> {
            Insets sideBars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            Insets bottomInsets = windowInsets.getInsets(mask);
            v.setPadding(
                    initialLeft + sideBars.left,
                    initialTop,
                    initialRight + sideBars.right,
                    initialBottom + bottomInsets.bottom
            );
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(bottomTarget);
    }
}
