package org.offlinecaptions.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.provider.Settings;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.Transition;
import android.transition.TransitionListenerAdapter;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.transition.TransitionValues;
import android.transition.Visibility;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;

import com.google.android.material.card.MaterialCardView;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Shared Material 3 (Material You) motion tokens and helpers respecting reduced-motion settings. */
final class UiMotion {
    static final Interpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);
    static final Interpolator EMPHASIZED_ACCELERATE = new PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f);
    static final Interpolator STANDARD = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);

    static final long PAGE_ENTER_MS = 280L;
    private static final long ENTER_MS = 240L;
    private static final long EXIT_MS = 140L;
    private static final long REFLOW_MS = 280L;
    private static final long REVEAL_ENTER_MS = 220L;
    private static final long REVEAL_EXIT_MS = 135L;
    private static final long REVEAL_ENTER_DELAY_MS = 35L;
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
        if (container == null || !container.isLaidOut() || !container.isShown()
                || !animationsEnabled(container.getContext())) {
            return;
        }
        TransitionManager.endTransitions(container);
        TransitionSet set = new TransitionSet()
                .setOrdering(TransitionSet.ORDERING_TOGETHER)
                .addTransition(new ChangeBounds()
                        .setDuration(ENTER_MS)
                        .setInterpolator(EMPHASIZED_DECELERATE))
                .addTransition(new Fade(Fade.IN)
                        .setStartDelay(40L)
                        .setDuration(ENTER_MS)
                        .setInterpolator(EMPHASIZED_DECELERATE))
                .addTransition(new Fade(Fade.OUT)
                        .setDuration(EXIT_MS)
                        .setInterpolator(EMPHASIZED_ACCELERATE));
        TransitionManager.beginDelayedTransition(container, set);
    }

    /**
     * Smoothly glide direct children up/down with ChangeBounds while notice/warning cards
     * unfold gently into place and tuck/fade out quickly before rising siblings collide.
     */
    static void beginReflow(ViewGroup container, View... revealTargets) {
        if (container == null || !container.isLaidOut() || !container.isShown()
                || !animationsEnabled(container.getContext())) {
            return;
        }
        TransitionManager.endTransitions(container);

        Set<View> revealSet = Collections.newSetFromMap(new IdentityHashMap<>());
        if (revealTargets != null) {
            for (View v : revealTargets) {
                if (v != null) revealSet.add(v);
            }
        }

        ChangeBounds bounds = new ChangeBounds();
        bounds.setDuration(REFLOW_MS);
        bounds.setInterpolator(EMPHASIZED_DECELERATE);
        bounds.addTarget(container);

        CardRevealTransition revealIn = new CardRevealTransition(Visibility.MODE_IN);
        revealIn.setStartDelay(REVEAL_ENTER_DELAY_MS);
        revealIn.setDuration(REVEAL_ENTER_MS);
        revealIn.setInterpolator(EMPHASIZED_DECELERATE);

        CardRevealTransition revealOut = new CardRevealTransition(Visibility.MODE_OUT);
        revealOut.setDuration(REVEAL_EXIT_MS);
        revealOut.setInterpolator(EMPHASIZED_ACCELERATE);

        Fade fadeIn = new Fade(Fade.IN);
        fadeIn.setStartDelay(40L);
        fadeIn.setDuration(ENTER_MS);
        fadeIn.setInterpolator(EMPHASIZED_DECELERATE);

        Fade fadeOut = new Fade(Fade.OUT);
        fadeOut.setDuration(EXIT_MS);
        fadeOut.setInterpolator(EMPHASIZED_ACCELERATE);

        boolean hasOtherTargets = false;
        boolean hasRevealTargets = false;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            bounds.addTarget(child);
            if (revealSet.contains(child)) {
                revealIn.addTarget(child);
                revealOut.addTarget(child);
                hasRevealTargets = true;
            } else {
                fadeIn.addTarget(child);
                fadeOut.addTarget(child);
                hasOtherTargets = true;
            }
        }

        TransitionSet set = new TransitionSet().setOrdering(TransitionSet.ORDERING_TOGETHER);
        set.addTransition(bounds);
        if (hasRevealTargets) {
            set.addTransition(revealOut);
            set.addTransition(revealIn);
        }
        if (hasOtherTargets) {
            set.addTransition(fadeOut);
            set.addTransition(fadeIn);
        }
        TransitionManager.beginDelayedTransition(container, set);
    }

    /** Soft alpha pulse when an already-visible notice card swaps message text. */
    static void animateContentSwap(View content) {
        if (content == null || !content.isLaidOut() || !animationsEnabled(content.getContext())) {
            return;
        }
        content.animate().cancel();
        content.setAlpha(0.55f);
        content.animate()
                .alpha(1f)
                .setDuration(160L)
                .setInterpolator(EMPHASIZED_DECELERATE)
                .start();
    }

    /** Crisp expand/collapse transition for inline detail rows and long file paths. */
    static void beginExpand(ViewGroup container) {
        if (container == null || !container.isLaidOut() || !animationsEnabled(container.getContext())) {
            return;
        }
        TransitionManager.endTransitions(container);
        TransitionSet set = new TransitionSet()
                .setOrdering(TransitionSet.ORDERING_TOGETHER)
                .addTransition(new ChangeBounds())
                .addTransition(new Fade())
                .setDuration(EXPAND_MS)
                .setInterpolator(EMPHASIZED_DECELERATE);
        TransitionManager.beginDelayedTransition(container, set);
    }

    /** Unfold/tuck visibility transition for transient warning and status cards. */
    private static final class CardRevealTransition extends Visibility {
        private static final float SCALE_HIDDEN = 0.94f;
        private static final float ENTER_SHIFT_DP = 8f;
        private static final float EXIT_SHIFT_DP = 6f;

        CardRevealTransition(int mode) {
            setMode(mode);
        }

        @Override
        public Animator onAppear(ViewGroup sceneRoot, View view,
                                 TransitionValues startValues, TransitionValues endValues) {
            float startY = -Views.dp(view.getContext(), Math.round(ENTER_SHIFT_DP));
            float baseAlpha = view.getAlpha();
            if (baseAlpha <= 0f) baseAlpha = 1f;
            view.setPivotY(0f);
            view.setAlpha(0f);
            view.setTranslationY(startY);
            view.setScaleY(SCALE_HIDDEN);

            AnimatorSet anim = new AnimatorSet();
            anim.playTogether(
                    ObjectAnimator.ofFloat(view, View.ALPHA, 0f, baseAlpha),
                    ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, startY, 0f),
                    ObjectAnimator.ofFloat(view, View.SCALE_Y, SCALE_HIDDEN, 1f)
            );
            attachCleanup(view, baseAlpha);
            return anim;
        }

        @Override
        public Animator onDisappear(ViewGroup sceneRoot, View view,
                                    TransitionValues startValues, TransitionValues endValues) {
            float endY = -Views.dp(view.getContext(), Math.round(EXIT_SHIFT_DP));
            float baseAlpha = view.getAlpha();
            if (baseAlpha <= 0f) baseAlpha = 1f;
            view.setPivotY(0f);

            AnimatorSet anim = new AnimatorSet();
            anim.playTogether(
                    ObjectAnimator.ofFloat(view, View.ALPHA, baseAlpha, 0f),
                    ObjectAnimator.ofFloat(view, View.TRANSLATION_Y, view.getTranslationY(), endY),
                    ObjectAnimator.ofFloat(view, View.SCALE_Y, view.getScaleY(), SCALE_HIDDEN)
            );
            attachCleanup(view, baseAlpha);
            return anim;
        }

        private void attachCleanup(View view, float restoreAlpha) {
            addListener(new TransitionListenerAdapter() {
                @Override
                public void onTransitionEnd(Transition transition) {
                    view.setAlpha(restoreAlpha);
                    view.setTranslationY(0f);
                    view.setScaleY(1f);
                    transition.removeListener(this);
                }

                @Override
                public void onTransitionCancel(Transition transition) {
                    view.setAlpha(restoreAlpha);
                    view.setTranslationY(0f);
                    view.setScaleY(1f);
                    transition.removeListener(this);
                }
            });
        }
    }

    private static final java.util.WeakHashMap<View, ValueAnimator> COLOR_ANIMATORS =
            new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<View, Integer> TARGET_COLORS =
            new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<ImageView, Integer> CURRENT_ICONS =
            new java.util.WeakHashMap<>();

    /** Smoothly animates a MaterialCardView background color between states. */
    static void animateCardColor(MaterialCardView card, int targetColor) {
        if (card == null) return;
        Integer prevTarget = TARGET_COLORS.get(card);
        if (prevTarget != null && prevTarget == targetColor) return;
        TARGET_COLORS.put(card, targetColor);

        ValueAnimator running = COLOR_ANIMATORS.remove(card);
        if (running != null) running.cancel();

        ColorStateList currentList = card.getCardBackgroundColor();
        int fromColor = currentList != null ? currentList.getDefaultColor() : targetColor;
        if (!card.isLaidOut() || !card.isShown() || !animationsEnabled(card.getContext())
                || fromColor == targetColor) {
            card.setCardBackgroundColor(targetColor);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofArgb(fromColor, targetColor);
        anim.setDuration(ENTER_MS);
        anim.setInterpolator(EMPHASIZED_DECELERATE);
        anim.addUpdateListener(a -> card.setCardBackgroundColor((int) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (COLOR_ANIMATORS.get(card) == anim) COLOR_ANIMATORS.remove(card);
            }
        });
        COLOR_ANIMATORS.put(card, anim);
        anim.start();
    }

    /** Smoothly animates a rounded view background color between states. */
    static void animateRoundedColor(View view, int targetColor, int radiusDp) {
        if (view == null) return;
        Integer prevTarget = TARGET_COLORS.get(view);
        if (prevTarget != null && prevTarget == targetColor) return;
        int fromColor = prevTarget != null ? prevTarget : targetColor;
        TARGET_COLORS.put(view, targetColor);

        ValueAnimator running = COLOR_ANIMATORS.remove(view);
        if (running != null) running.cancel();

        if (!view.isLaidOut() || !view.isShown() || !animationsEnabled(view.getContext())
                || prevTarget == null || fromColor == targetColor) {
            view.setBackground(Views.rounded(view.getContext(), targetColor, radiusDp));
            return;
        }
        ValueAnimator anim = ValueAnimator.ofArgb(fromColor, targetColor);
        anim.setDuration(220L);
        anim.setInterpolator(EMPHASIZED_DECELERATE);
        anim.addUpdateListener(a ->
                view.setBackground(Views.rounded(view.getContext(), (int) a.getAnimatedValue(), radiusDp)));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (COLOR_ANIMATORS.get(view) == anim) COLOR_ANIMATORS.remove(view);
            }
        });
        COLOR_ANIMATORS.put(view, anim);
        anim.start();
    }

    /** Cross-scales an ImageView when its icon resource changes, honoring reduced motion. */
    static void animateIconSwap(ImageView view, int drawableRes, int tintColor) {
        if (view == null) return;
        Integer current = CURRENT_ICONS.get(view);
        boolean changed = current != null && current != drawableRes;
        CURRENT_ICONS.put(view, drawableRes);
        if (!changed || !view.isLaidOut() || !view.isShown() || !animationsEnabled(view.getContext())) {
            view.animate().cancel();
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setImageResource(drawableRes);
            view.setColorFilter(tintColor);
            return;
        }
        view.animate().cancel();
        view.animate()
                .alpha(0f)
                .scaleX(0.72f)
                .scaleY(0.72f)
                .setDuration(95L)
                .setInterpolator(EMPHASIZED_ACCELERATE)
                .withEndAction(() -> {
                    view.setImageResource(drawableRes);
                    view.setColorFilter(tintColor);
                    view.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(165L)
                            .setInterpolator(EMPHASIZED_DECELERATE)
                            .start();
                })
                .start();
    }

    /** Smoothly animates an inline element appearing or disappearing inside a row. */
    static void animateInlineVisibility(View view, boolean show) {
        if (view == null) return;
        boolean currentlyVisible = view.getVisibility() == View.VISIBLE;
        if (!view.isLaidOut() && !currentlyVisible && !show) {
            return;
        }
        ViewGroup parent = view.getParent() instanceof ViewGroup vg ? vg : null;
        if (parent == null || !parent.isLaidOut() || !parent.isShown()
                || !animationsEnabled(view.getContext())) {
            view.animate().cancel();
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setVisibility(show ? View.VISIBLE : View.GONE);
            return;
        }
        if (show) {
            if (currentlyVisible && view.getAlpha() >= 0.99f) return;
            view.animate().cancel();
            if (!currentlyVisible) {
                beginTransition(parent);
                view.setAlpha(0f);
                view.setScaleX(0.82f);
                view.setScaleY(0.82f);
                view.setVisibility(View.VISIBLE);
            }
            view.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(200L)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .start();
        } else {
            if (!currentlyVisible) return;
            view.animate().cancel();
            view.animate()
                    .alpha(0f)
                    .scaleX(0.82f)
                    .scaleY(0.82f)
                    .setDuration(130L)
                    .setInterpolator(EMPHASIZED_ACCELERATE)
                    .withEndAction(() -> {
                        if (view.getParent() instanceof ViewGroup p) {
                            beginTransition(p);
                        }
                        view.setVisibility(View.GONE);
                        view.setAlpha(1f);
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                    })
                    .start();
        }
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
