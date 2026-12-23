package org.offlinecaptions.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.provider.Settings;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/** Shared Material 3 (Material You) motion tokens and helpers respecting reduced-motion settings. */
final class UiMotion {
    static final Interpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);
    static final Interpolator EMPHASIZED_ACCELERATE = new PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f);
    static final Interpolator STANDARD = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);

    static final long PAGE_ENTER_MS = 280L;
    private static final long ENTER_MS = 260L;
    private static final long EXIT_MS = 160L;
    private static final long EXPAND_MS = 220L;

    private UiMotion() {}

    static boolean animationsEnabled(Context context) {
        try {
            return Settings.Global.getFloat(context.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (RuntimeException ignored) {
            return true;
        }
    }

    /** Smoothly animate conditional/transient cards and layout changes inside a container. */
    static void beginTransition(ViewGroup container) {
        if (container == null || !container.isLaidOut() || !animationsEnabled(container.getContext())) {
            return;
        }
        TransitionSet set = new TransitionSet()
                .setOrdering(TransitionSet.ORDERING_TOGETHER)
                .addTransition(new ChangeBounds().setInterpolator(STANDARD))
                .addTransition(new Fade(Fade.IN).setStartDelay(50L).setDuration(ENTER_MS)
                        .setInterpolator(EMPHASIZED_DECELERATE))
                .addTransition(new Fade(Fade.OUT).setDuration(EXIT_MS)
                        .setInterpolator(EMPHASIZED_ACCELERATE))
                .setDuration(ENTER_MS);
        TransitionManager.beginDelayedTransition(container, set);
    }

    /** Crisp expand/collapse transition for inline detail rows and long file paths. */
    static void beginExpand(ViewGroup container) {
        if (container == null || !container.isLaidOut() || !animationsEnabled(container.getContext())) {
            return;
        }
        TransitionSet set = new TransitionSet()
                .setOrdering(TransitionSet.ORDERING_TOGETHER)
                .addTransition(new ChangeBounds())
                .addTransition(new Fade())
                .setDuration(EXPAND_MS)
                .setInterpolator(EMPHASIZED_DECELERATE);
        TransitionManager.beginDelayedTransition(container, set);
    }

    /** Subtle Material 3 press scale feedback on interactive cards without interfering with clicks. */
    @SuppressLint("ClickableViewAccessibility")
    static void attachPressFeedback(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (!animationsEnabled(v.getContext())) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().cancel();
                v.animate().scaleX(0.985f).scaleY(0.985f)
                        .setDuration(100L)
                        .setInterpolator(STANDARD)
                        .start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().cancel();
                v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(180L)
                        .setInterpolator(EMPHASIZED_DECELERATE)
                        .start();
            }
            return false;
        });
    }
}
