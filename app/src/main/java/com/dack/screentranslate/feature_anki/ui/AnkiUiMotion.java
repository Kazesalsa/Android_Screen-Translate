package com.dack.screentranslate.feature_anki.ui;

import android.animation.LayoutTransition;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class AnkiUiMotion {

    private static final DecelerateInterpolator DECELERATE = new DecelerateInterpolator(1.6f);
    private static final OvershootInterpolator OVERSHOOT = new OvershootInterpolator(1.8f);

    private AnkiUiMotion() {
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachPressBounce(@Nullable View... views) {
        if (views == null) {
            return;
        }
        for (View view : views) {
            if (view == null) {
                continue;
            }
            view.setOnTouchListener((v, event) -> {
                if (!v.isEnabled()) {
                    return false;
                }
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    v.animate()
                            .scaleX(0.965f)
                            .scaleY(0.965f)
                            .setDuration(90L)
                            .setInterpolator(DECELERATE)
                            .start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(180L)
                            .setInterpolator(OVERSHOOT)
                            .start();
                }
                return false;
            });
        }
    }

    public static void animateStaggeredEntrance(@Nullable View... views) {
        if (views == null) {
            return;
        }
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            if (v == null) {
                continue;
            }
            float density = v.getResources().getDisplayMetrics().density;
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(16f * density);
            v.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(i * 42L)
                    .setDuration(300L)
                    .setInterpolator(DECELERATE)
                    .start();
        }
    }

    public static void animateNumberCount(@Nullable TextView tv, int targetValue) {
        if (tv == null) {
            return;
        }
        int current = 0;
        try {
            current = Integer.parseInt(tv.getText().toString().trim());
        } catch (Exception ignored) {
        }
        if (current == targetValue) {
            tv.setText(String.valueOf(targetValue));
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(current, targetValue);
        animator.setDuration(360L);
        animator.setInterpolator(DECELERATE);
        animator.addUpdateListener(a -> tv.setText(String.valueOf(a.getAnimatedValue())));
        animator.start();
    }

    public static void animatePulse(@Nullable View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.animate()
                .scaleX(1.16f)
                .scaleY(1.16f)
                .setDuration(110L)
                .setInterpolator(DECELERATE)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(220L)
                        .setInterpolator(OVERSHOOT)
                        .start())
                .start();
    }

    public static void animateRefreshSpin(@Nullable View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setRotation(0f);
        view.animate()
                .rotation(360f)
                .setDuration(480L)
                .setInterpolator(DECELERATE)
                .withEndAction(() -> view.setRotation(0f))
                .start();
    }

    public static void animateCardEntrance(@Nullable View card) {
        if (card == null) {
            return;
        }
        float density = card.getResources().getDisplayMetrics().density;
        card.animate().cancel();
        card.setAlpha(0f);
        card.setScaleX(0.95f);
        card.setScaleY(0.95f);
        card.setTranslationX(22f * density);
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .setDuration(260L)
                .setInterpolator(DECELERATE)
                .start();
    }

    public static void animateSlideUpControls(@Nullable View controls) {
        if (controls == null) {
            return;
        }
        float density = controls.getResources().getDisplayMetrics().density;
        controls.animate().cancel();
        controls.setVisibility(View.VISIBLE);
        controls.setAlpha(0f);
        controls.setTranslationY(14f * density);
        controls.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(210L)
                .setInterpolator(DECELERATE)
                .start();
    }

    public static void animateSmoothProgress(@Nullable ProgressBar bar, int targetProgress) {
        if (bar == null) {
            return;
        }
        ObjectAnimator animator = ObjectAnimator.ofInt(bar, "progress", bar.getProgress(), targetProgress);
        animator.setDuration(300L);
        animator.setInterpolator(DECELERATE);
        animator.start();
    }

    public static void animateCelebration(@Nullable View icon,
                                          @Nullable View title,
                                          @Nullable View desc,
                                          @Nullable View button) {
        if (icon != null) {
            icon.animate().cancel();
            icon.setScaleX(0.5f);
            icon.setScaleY(0.5f);
            icon.setAlpha(0f);
            icon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(420L)
                    .setInterpolator(OVERSHOOT)
                    .start();
        }
        animateStaggeredEntrance(title, desc, button);
    }

    public static void enableSmoothLayoutTransition(@NonNull ViewGroup container) {
        LayoutTransition transition = new LayoutTransition();
        transition.setDuration(180L);
        transition.enableTransitionType(LayoutTransition.CHANGING);
        container.setLayoutTransition(transition);
    }
}
