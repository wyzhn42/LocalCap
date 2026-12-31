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

    /**
     * Animates layout bounds and sibling vertical positions smoothly without fade flashes
     * when live text wraps or unwraps (e.g., active progress summary changing between 1 and 2 lines).
     */
    static void beginBoundsReflow(ViewGroup container, View... extraTargets) {
        if (container == null || !container.isLaidOut() || !container.isShown()
                || !animationsEnabled(container.getContext())) {
            return;
        }
        TransitionManager.endTransitions(container);
        ChangeBounds bounds = new ChangeBounds();
        bounds.setDuration(220L);
        bounds.setInterpolator(EMPHASIZED_DECELERATE);
        bounds.addTarget(container);
        for (int i = 0; i < container.getChildCount(); i++) {
            bounds.addTarget(container.getChildAt(i));
        }
        if (extraTargets != null) {
            for (View target : extraTargets) {
                if (target != null) bounds.addTarget(target);
            }
        }
        TransitionManager.beginDelayedTransition(container, bounds);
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

    private static final java.util.WeakHashMap<View, ValueAnimator> EXPAND_ANIMATORS =
            new java.util.WeakHashMap<>();

    /**
     * Smoothly expands or collapses a section inside a card by animating its layout height and alpha
     * directly so the enclosing MaterialCardView resizes on every frame without clipping or overlay bleed.
     */
    static void animateExpandCollapse(View content, boolean expand, View chevron,
                                      Runnable onCollapsed) {
        if (content == null) return;
        ValueAnimator existing = EXPAND_ANIMATORS.remove(content);
        if (existing != null) {
            existing.cancel();
        }
        if (chevron != null) {
            chevron.animate().cancel();
            float targetRotation = expand ? 270f : 90f;
            if (animationsEnabled(content.getContext())) {
                chevron.animate()
                        .rotation(targetRotation)
                        .setDuration(expand ? EXPAND_MS : 180L)
                        .setInterpolator(EMPHASIZED_DECELERATE)
                        .start();
            } else {
                chevron.setRotation(targetRotation);
            }
        }
        ViewGroup.LayoutParams lp = content.getLayoutParams();
        if (lp == null) return;

        if (!animationsEnabled(content.getContext())) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            content.setLayoutParams(lp);
            content.setAlpha(1f);
            content.setVisibility(expand ? View.VISIBLE : View.GONE);
            if (!expand && onCollapsed != null) onCollapsed.run();
            return;
        }

        int width = content.getWidth();
        if (width <= 0 && content.getParent() instanceof View parent) {
            width = parent.getWidth();
        }
        int targetHeight = 0;
        if (expand) {
            if (width <= 0) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                content.setLayoutParams(lp);
                content.setAlpha(1f);
                content.setVisibility(View.VISIBLE);
                return;
            }
            content.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            targetHeight = content.getMeasuredHeight();
        }

        int startHeight = content.getVisibility() == View.VISIBLE ? content.getHeight() : 0;
        float startAlpha = content.getVisibility() == View.VISIBLE ? content.getAlpha() : 0f;
        float endAlpha = expand ? 1f : 0f;
        if (expand && content.getVisibility() != View.VISIBLE) {
            lp.height = 0;
            content.setLayoutParams(lp);
            content.setAlpha(0f);
            content.setVisibility(View.VISIBLE);
        }
        if (startHeight == targetHeight) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            content.setLayoutParams(lp);
            content.setAlpha(1f);
            content.setVisibility(expand ? View.VISIBLE : View.GONE);
            if (!expand && onCollapsed != null) onCollapsed.run();
            return;
        }

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(expand ? 240L : 180L);
        animator.setInterpolator(expand ? EMPHASIZED_DECELERATE : EMPHASIZED_ACCELERATE);
        final int fromH = startHeight;
        final int toH = targetHeight;
        final float fromA = startAlpha;
        final float toA = endAlpha;
        final boolean[] cancelled = { false };
        animator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            lp.height = Math.round(fromH + (toH - fromH) * f);
            content.setLayoutParams(lp);
            content.setAlpha(fromA + (toA - fromA) * f);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled[0] = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (EXPAND_ANIMATORS.get(content) == animator) {
                    EXPAND_ANIMATORS.remove(content);
                }
                if (cancelled[0]) return;
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                content.setLayoutParams(lp);
                content.setAlpha(1f);
                if (!expand) {
                    content.setVisibility(View.GONE);
                    if (onCollapsed != null) onCollapsed.run();
                }
            }
        });
        EXPAND_ANIMATORS.put(content, animator);
        animator.start();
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

    private static final java.util.WeakHashMap<View, Boolean> TARGET_SHAPES =
            new java.util.WeakHashMap<>();

    /**
     * Smoothly transitions an icon container between a calm Circle ({@code activeShape = false})
     * and an 8-sided soft Cookie ({@code activeShape = true}) while animating its fill color.
     */
    static void animateExpressiveBadge(View view, int targetColor, boolean activeShape) {
        if (view == null) return;
        float targetMorph = activeShape ? 1f : 0f;
        Integer prevColor = TARGET_COLORS.get(view);
        Boolean prevShape = TARGET_SHAPES.get(view);
        if (prevColor != null && prevColor == targetColor
                && prevShape != null && prevShape == activeShape) {
            return;
        }
        TARGET_COLORS.put(view, targetColor);
        TARGET_SHAPES.put(view, activeShape);

        ValueAnimator running = COLOR_ANIMATORS.remove(view);
        if (running != null) running.cancel();

        ExpressiveShapeDrawable drawable = view.getBackground() instanceof ExpressiveShapeDrawable existing
                ? existing
                : new ExpressiveShapeDrawable(targetColor, targetMorph);
        if (view.getBackground() != drawable) {
            view.setBackground(drawable);
        }

        int fromColor = drawable.getColor();
        float fromMorph = drawable.getMorph();
        if (!view.isLaidOut() || !view.isShown() || !animationsEnabled(view.getContext())
                || prevColor == null || (fromColor == targetColor && fromMorph == targetMorph)) {
            drawable.setColor(targetColor);
            drawable.setMorph(targetMorph);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(260L);
        anim.setInterpolator(EMPHASIZED_DECELERATE);
        anim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            drawable.setColor(androidx.core.graphics.ColorUtils.blendARGB(fromColor, targetColor, f));
            drawable.setMorph(fromMorph + (targetMorph - fromMorph) * f);
        });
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

    /**
     * ScrollView subclass that notifies an optional listener on any user ACTION_DOWN touch
     * without consuming or interfering with child touch/click handling.
     */
    static final class InterceptingScrollView extends android.widget.ScrollView {
        private Runnable onUserTouch;

        InterceptingScrollView(Context context) {
            super(context);
        }

        void setOnUserTouch(Runnable listener) {
            this.onUserTouch = listener;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && onUserTouch != null) {
                Runnable r = onUserTouch;
                onUserTouch = null;
                r.run();
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && onUserTouch != null) {
                Runnable r = onUserTouch;
                onUserTouch = null;
                r.run();
            }
            return super.onTouchEvent(ev);
        }
    }

    private static final long HIGHLIGHT_DURATION_MS = 3000L;
    private static final java.util.WeakHashMap<View, Runnable> ACTIVE_HIGHLIGHTS =
            new java.util.WeakHashMap<>();

    /**
     * Smoothly scrolls {@code scrollView} so {@code scrollTarget} is clearly visible, then
     * highlights {@code highlightTarget} with a Material 3 tonal overlay for 3 seconds or until
     * the user touches/interacts with the page.
     */
    static void scrollAndHighlight(android.widget.ScrollView scrollView, View scrollTarget, View highlightTarget) {
        if (scrollView == null || highlightTarget == null) return;
        View anchor = scrollTarget != null ? scrollTarget : highlightTarget;
        Context context = scrollView.getContext();
        scrollView.post(() -> {
            if (!anchor.isAttachedToWindow() || !highlightTarget.isAttachedToWindow()) return;
            int top = relativeTop(anchor, scrollView);
            int destY = Math.max(0, top - Views.dp(context, 20));
            if (animationsEnabled(context)) {
                scrollView.smoothScrollTo(0, destY);
            } else {
                scrollView.scrollTo(0, destY);
            }
            highlightTarget(scrollView, highlightTarget);
        });
    }

    private static int relativeTop(View child, View ancestor) {
        int top = 0;
        View current = child;
        while (current != null && current != ancestor) {
            top += current.getTop();
            if (current.getParent() instanceof View parentView) {
                current = parentView;
            } else {
                break;
            }
        }
        return top;
    }

    private static void highlightTarget(android.widget.ScrollView scrollView, View target) {
        Runnable existing = ACTIVE_HIGHLIGHTS.remove(target);
        if (existing != null) existing.run();

        Context context = target.getContext();
        int primary = Views.color(context, androidx.appcompat.R.attr.colorPrimary);
        float radiusPx = target instanceof MaterialCardView mcv
                ? mcv.getRadius()
                : Views.dp(context, AppCards.RADIUS_STANDARD);

        android.graphics.drawable.GradientDrawable overlay = new android.graphics.drawable.GradientDrawable();
        overlay.setCornerRadius(radiusPx);
        overlay.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(primary, 36));
        overlay.setStroke(Views.dp(context, 2),
                androidx.core.graphics.ColorUtils.setAlphaComponent(primary, 170));
        overlay.setBounds(0, 0, target.getWidth(), target.getHeight());
        overlay.setAlpha(0);
        target.getOverlay().add(overlay);

        View.OnLayoutChangeListener layoutSync = (v, l, t, r, b, ol, ot, or2, ob) ->
                overlay.setBounds(0, 0, r - l, b - t);
        target.addOnLayoutChangeListener(layoutSync);

        final ValueAnimator[] activeAnim = new ValueAnimator[1];
        final boolean[] dismissed = { false };

        Runnable[] dismissRef = new Runnable[1];
        Runnable autoDismiss = () -> {
            if (dismissRef[0] != null) dismissRef[0].run();
        };

        Runnable dismiss = () -> {
            if (dismissed[0]) return;
            dismissed[0] = true;
            target.removeCallbacks(autoDismiss);
            ACTIVE_HIGHLIGHTS.remove(target);
            if (scrollView instanceof InterceptingScrollView isv) {
                isv.setOnUserTouch(null);
            }
            if (activeAnim[0] != null) {
                activeAnim[0].cancel();
                activeAnim[0] = null;
            }
            if (!target.isAttachedToWindow() || !animationsEnabled(context)) {
                target.removeOnLayoutChangeListener(layoutSync);
                target.getOverlay().remove(overlay);
                return;
            }
            ValueAnimator fadeOut = ValueAnimator.ofInt(overlay.getAlpha(), 0);
            fadeOut.setDuration(220L);
            fadeOut.setInterpolator(EMPHASIZED_ACCELERATE);
            fadeOut.addUpdateListener(a -> overlay.setAlpha((int) a.getAnimatedValue()));
            fadeOut.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    target.removeOnLayoutChangeListener(layoutSync);
                    target.getOverlay().remove(overlay);
                }
            });
            fadeOut.start();
        };
        dismissRef[0] = dismiss;
        ACTIVE_HIGHLIGHTS.put(target, dismiss);

        if (scrollView instanceof InterceptingScrollView isv) {
            isv.setOnUserTouch(dismiss);
        }

        if (animationsEnabled(context)) {
            ValueAnimator fadeIn = ValueAnimator.ofInt(0, 255);
            fadeIn.setDuration(260L);
            fadeIn.setInterpolator(EMPHASIZED_DECELERATE);
            fadeIn.addUpdateListener(a -> overlay.setAlpha((int) a.getAnimatedValue()));
            fadeIn.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (dismissed[0] || !target.isAttachedToWindow()) return;
                    // Gentle breathing pulse while highlighted
                    ValueAnimator pulse = ValueAnimator.ofInt(255, 130, 245);
                    pulse.setDuration(1100L);
                    pulse.setRepeatCount(ValueAnimator.INFINITE);
                    pulse.setInterpolator(STANDARD);
                    pulse.addUpdateListener(a -> overlay.setAlpha((int) a.getAnimatedValue()));
                    activeAnim[0] = pulse;
                    pulse.start();
                }
            });
            activeAnim[0] = fadeIn;
            fadeIn.start();
        } else {
            overlay.setAlpha(230);
        }

        target.postDelayed(autoDismiss, HIGHLIGHT_DURATION_MS);
    }

    /**
     * Animated dual-label title container for MaterialToolbar supporting simultaneous
     * Material 3 fade + vertical slide transitions between the app title and scrolled page titles.
     */
    static final class ToolbarTitleSwitcher extends android.widget.FrameLayout {
        private final android.widget.TextView labelA;
        private final android.widget.TextView labelB;
        private boolean showingA = true;
        private CharSequence currentText = "";

        ToolbarTitleSwitcher(Context context) {
            super(context);
            labelA = createTitleView(context);
            labelB = createTitleView(context);
            labelB.setAlpha(0f);
            labelB.setVisibility(INVISIBLE);
            LayoutParams lp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.CENTER_VERTICAL);
            addView(labelA, lp);
            addView(labelB, new LayoutParams(lp));
        }

        private static android.widget.TextView createTitleView(Context context) {
            android.widget.TextView tv = new android.widget.TextView(context);
            tv.setTextSize(20);
            tv.setTextColor(Views.color(context, Views.ON_SURFACE));
            tv.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            return tv;
        }

        /**
         * Transitions to {@code nextTitle}.
         *
         * @param slideUp true when entering a page title (scroll down); false when returning to app title (scroll up).
         */
        void setTitle(CharSequence nextTitle, boolean animate, boolean slideUp) {
            CharSequence target = nextTitle == null ? "" : nextTitle;
            if (android.text.TextUtils.equals(currentText, target)) return;
            currentText = target;

            android.widget.TextView out = showingA ? labelA : labelB;
            android.widget.TextView in = showingA ? labelB : labelA;
            showingA = !showingA;

            out.animate().cancel();
            in.animate().cancel();

            if (!animate || !isLaidOut() || !animationsEnabled(getContext())) {
                out.setVisibility(INVISIBLE);
                out.setAlpha(0f);
                out.setTranslationY(0f);
                in.setText(target);
                in.setVisibility(VISIBLE);
                in.setAlpha(1f);
                in.setTranslationY(0f);
                return;
            }

            float shift = Views.dp(getContext(), 10) * (slideUp ? 1f : -1f);
            out.animate()
                    .alpha(0f)
                    .translationY(-shift)
                    .setDuration(140L)
                    .setInterpolator(EMPHASIZED_ACCELERATE)
                    .withEndAction(() -> {
                        out.setVisibility(INVISIBLE);
                        out.setTranslationY(0f);
                    })
                    .start();

            in.setText(target);
            in.setVisibility(VISIBLE);
            in.setAlpha(0f);
            in.setTranslationY(shift);
            in.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220L)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .start();
        }
    }
}
