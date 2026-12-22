package org.offlinecaptions.ui;

import android.content.Context;
import android.provider.Settings;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.ViewGroup;

import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

/** Shared Material 3 motion helpers that respect system reduced-motion settings. */
final class UiMotion {
    private static final long ENTER_MS = 240L;
    private static final long EXPAND_MS = 200L;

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
                .addTransition(new ChangeBounds())
                .addTransition(new Fade(Fade.IN).setStartDelay(40L))
                .addTransition(new Fade(Fade.OUT).setDuration(150L))
                .setDuration(ENTER_MS)
                .setInterpolator(new FastOutSlowInInterpolator());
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
                .setInterpolator(new FastOutSlowInInterpolator());
        TransitionManager.beginDelayedTransition(container, set);
    }
}
