package org.offlinecaptions.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import java.util.WeakHashMap;

/**
 * Centralized Material 3 expand/collapse and filter-chip motion controller.
 *
 * <p>Peer to {@link AppCards}, {@link AppIcons}, and {@link UiMotion}. All expandable sections,
 * hierarchical task trees, FAQs, and animated filter chips across the app dispatch through this
 * class so Y-axis motion, Clean Fades, chevron rotation, interruptibility, and reduced-motion
 * handling stay strictly uniform.
 */
final class AppExpandable {
    static final float CHEVRON_TREE_CLOSED = 0f;
    static final float CHEVRON_TREE_OPEN = 90f;
    static final float CHEVRON_ACCORDION_CLOSED = 90f;
    static final float CHEVRON_ACCORDION_OPEN = 270f;

    static final float EXPAND_FADE_START = 0.15f;
    static final float EXPAND_FADE_END = 0.75f;
    static final float COLLAPSE_FADE_END = 0.35f;
    static final long CHIP_COLOR_MS = 180L;

    private static final WeakHashMap<View, ValueAnimator> EXPAND_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> TARGET_EXPANDED = new WeakHashMap<>();
    private static final WeakHashMap<TextView, ValueAnimator> CHIP_ANIMATORS = new WeakHashMap<>();
    private static final WeakHashMap<TextView, int[]> CHIP_TARGET_COLORS = new WeakHashMap<>();
    private static final WeakHashMap<TextView, int[]> CHIP_CURRENT_COLORS = new WeakHashMap<>();

    private static final Interpolator LINEAR = new LinearInterpolator();

    private AppExpandable() {}

    /**
     * Computes M3 Clean Fade opacity for an expand or collapse transition.
     *
     * <p>Expanding content waits until 15% of container growth before fading in and reaches full
     * opacity at 75%. Collapsing content clears cleanly to zero by 35% so text is never sliced.
     */
    static float cleanFadeAlpha(float rawProgress, boolean expanding) {
        float p = Math.max(0f, Math.min(1f, rawProgress));
        if (expanding) {
            if (p <= EXPAND_FADE_START) return 0f;
            if (p >= EXPAND_FADE_END) return 1f;
            return (p - EXPAND_FADE_START) / (EXPAND_FADE_END - EXPAND_FADE_START);
        }
        if (p >= COLLAPSE_FADE_END) return 0f;
        return 1f - (p / COLLAPSE_FADE_END);
    }

    /** Linearly interpolates chevron rotation from {@code fromDeg} to {@code toDeg}. */
    static float chevronRotation(float easedProgress, float fromDeg, float toDeg) {
        float p = Math.max(0f, Math.min(1f, easedProgress));
        return fromDeg + (toDeg - fromDeg) * p;
    }

    /** Computes height-aware M3 expand/collapse duration in milliseconds. */
    static long durationMs(int distancePx, boolean expanding) {
        int d = Math.max(0, distancePx);
        if (expanding) {
            return Math.round(Math.max(230f, Math.min(300f, 230f + d * 0.08f)));
        }
        return Math.round(Math.max(185f, Math.min(230f, 185f + d * 0.05f)));
    }

    /** Returns the tracked target state when animating, otherwise whether {@code content} is visible. */
    static boolean isExpandedOrExpanding(View content) {
        if (content == null) return false;
        Boolean target = TARGET_EXPANDED.get(content);
        if (target != null) return target;
        return content.getVisibility() == View.VISIBLE;
    }

    /** Immediately snaps a collapsible section and optional chevron without animation. */
    static void setImmediate(View content, boolean expanded, View chevron,
                             float closedDeg, float openDeg) {
        if (content == null) return;
        ValueAnimator existing = EXPAND_ANIMATORS.remove(content);
        if (existing != null) {
            existing.cancel();
        }
        TARGET_EXPANDED.put(content, expanded);
        if (chevron != null) {
            chevron.animate().cancel();
            chevron.setRotation(expanded ? openDeg : closedDeg);
        }
        snapState(content, expanded);
    }

    /** Expands or collapses a container along the Y axis without a chevron. */
    static void setExpanded(View content, boolean expand, boolean animate) {
        setExpanded(content, expand, null, 0f, 0f, animate, null, null);
    }

    /** Expands or collapses a container with a synchronized rotating chevron and end callback. */
    static void setExpanded(View content, boolean expand, View chevron,
                            float closedDeg, float openDeg, boolean animate, Runnable onEnd) {
        setExpanded(content, expand, chevron, closedDeg, openDeg, animate, null, onEnd);
    }

    /**
     * Expands or collapses a container with pure Y-axis height animation, decoupled M3 Clean Fade,
     * clipped inner vertical settle, and synchronized chevron rotation driven from one animator.
     */
    static void setExpanded(View content, boolean expand, View chevron,
                            float closedDeg, float openDeg, boolean animate,
                            Runnable onUpdate, Runnable onEnd) {
        if (content == null) return;
        Boolean prevTarget = TARGET_EXPANDED.get(content);
        ValueAnimator active = EXPAND_ANIMATORS.get(content);
        boolean currentlyVisible = content.getVisibility() == View.VISIBLE;
        if (prevTarget != null && prevTarget == expand
                && (active != null || currentlyVisible == expand)) {
            if (active == null && chevron != null) {
                chevron.animate().cancel();
                chevron.setRotation(expand ? openDeg : closedDeg);
            }
            return;
        }
        TARGET_EXPANDED.put(content, expand);

        ValueAnimator existing = EXPAND_ANIMATORS.remove(content);
        if (existing != null) {
            existing.cancel();
        }
        if (chevron != null) {
            chevron.animate().cancel();
        }

        Context context = content.getContext();
        float endDeg = expand ? openDeg : closedDeg;
        ViewGroup.LayoutParams lp = content.getLayoutParams();
        if (lp == null) return;

        // Check parentView.isShown(), not content.isShown(), since GONE views always report false.
        if (!animate || !UiMotion.animationsEnabled(context) || !content.isAttachedToWindow()
                || !(content.getParent() instanceof View parentView)
                || !parentView.isLaidOut() || !parentView.isShown()) {
            snapState(content, expand);
            if (chevron != null) {
                chevron.setRotation(endDeg);
            }
            if (onEnd != null) {
                onEnd.run();
            }
            return;
        }

        int availWidth = measureAvailableWidth(content, parentView);
        if (availWidth <= 0) {
            snapState(content, expand);
            if (chevron != null) {
                chevron.setRotation(endDeg);
            }
            if (onEnd != null) {
                onEnd.run();
            }
            return;
        }

        int targetHeight = 0;
        if (expand) {
            content.measure(
                    View.MeasureSpec.makeMeasureSpec(availWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            targetHeight = content.getMeasuredHeight();
        }

        int startHeight;
        if (currentlyVisible) {
            startHeight = content.getHeight();
            if (startHeight <= 0 && lp.height > 0) {
                startHeight = lp.height;
            }
        } else {
            startHeight = 0;
        }
        float startAlpha = currentlyVisible ? content.getAlpha() : 0f;
        float startDeg = chevron != null ? chevron.getRotation() : (expand ? closedDeg : openDeg);

        if (startHeight == targetHeight) {
            snapState(content, expand);
            if (chevron != null) {
                chevron.setRotation(endDeg);
            }
            if (onEnd != null) {
                onEnd.run();
            }
            return;
        }

        if (content instanceof ViewGroup vg) {
            vg.setClipChildren(true);
            vg.setClipToPadding(true);
        }

        int distance = Math.abs(targetHeight - startHeight);
        float shiftPx = Views.dp(context, distance < Views.dp(context, 72) ? 4 : 6);
        if (expand && !currentlyVisible) {
            lp.height = 0;
            content.setLayoutParams(lp);
            content.setAlpha(0f);
            setChildTranslationY(content, -shiftPx);
            content.setVisibility(View.VISIBLE);
        }

        Interpolator heightInterp = expand
                ? UiMotion.EMPHASIZED_DECELERATE
                : UiMotion.EMPHASIZED_ACCELERATE;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(durationMs(distance, expand));
        animator.setInterpolator(LINEAR);

        final int fromH = startHeight;
        final int toH = targetHeight;
        final float fromA = startAlpha;
        final boolean[] cancelled = {false};

        animator.addUpdateListener(anim -> {
            if (!content.isAttachedToWindow()) {
                anim.cancel();
                return;
            }
            float rawT = (float) anim.getAnimatedValue();
            float eased = heightInterp.getInterpolation(rawT);
            lp.height = Math.max(0, Math.round(fromH + (toH - fromH) * eased));
            content.setLayoutParams(lp);

            float fade = cleanFadeAlpha(rawT, expand);
            content.setAlpha(expand ? (fromA + (1f - fromA) * fade) : (fromA * fade));

            float innerShift = expand
                    ? (-shiftPx * (1f - eased))
                    : (-shiftPx * Math.min(1f, rawT / 0.45f));
            setChildTranslationY(content, innerShift);

            if (chevron != null) {
                chevron.setRotation(chevronRotation(eased, startDeg, endDeg));
            }
            if (onUpdate != null) {
                onUpdate.run();
            }
        });

        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled[0] = true;
                if (EXPAND_ANIMATORS.get(content) == animator) {
                    EXPAND_ANIMATORS.remove(content);
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (EXPAND_ANIMATORS.get(content) == animator) {
                    EXPAND_ANIMATORS.remove(content);
                }
                if (cancelled[0]) return;
                snapState(content, expand);
                if (chevron != null) {
                    chevron.setRotation(endDeg);
                }
                if (onEnd != null) {
                    onEnd.run();
                }
            }
        });

        EXPAND_ANIMATORS.put(content, animator);
        animator.start();
    }

    /** Animates single-line to multi-line text reflow alongside a synchronized chevron rotation. */
    static void animateTextExpand(ViewGroup container, View chevron, boolean expanded,
                                  Runnable mutateText) {
        if (container != null) {
            UiMotion.beginBoundsReflow(container);
        }
        if (mutateText != null) {
            mutateText.run();
        }
        if (chevron == null) return;
        chevron.animate().cancel();
        float targetDeg = expanded ? CHEVRON_ACCORDION_OPEN : CHEVRON_ACCORDION_CLOSED;
        if (UiMotion.animationsEnabled(chevron.getContext())) {
            chevron.animate()
                    .rotation(targetDeg)
                    .setDuration(220L)
                    .setInterpolator(UiMotion.EMPHASIZED_DECELERATE)
                    .start();
        } else {
            chevron.setRotation(targetDeg);
        }
    }

    /** Smoothly scrolls the enclosing ScrollView just enough to keep an expanding card visible. */
    static void keepVisibleInScrollView(View card) {
        if (card == null || !card.isAttachedToWindow() || !card.isShown()) return;
        ViewParent parent = card.getParent();
        while (parent != null && !(parent instanceof ScrollView)) {
            parent = parent.getParent();
        }
        if (!(parent instanceof ScrollView scroll)) return;
        Rect cardRect = new Rect(0, 0, card.getWidth(), card.getHeight());
        scroll.offsetDescendantRectToMyCoords(card, cardRect);
        int visibleBottom = scroll.getScrollY() + scroll.getHeight() - scroll.getPaddingBottom();
        int overflow = cardRect.bottom + Views.dp(card.getContext(), 16) - visibleBottom;
        if (overflow <= 0) return;
        int maxScroll = Math.max(0, cardRect.top - Views.dp(card.getContext(), 12) - scroll.getScrollY());
        int delta = Math.min(overflow, maxScroll);
        if (delta > 0) {
            scroll.scrollBy(0, delta);
        }
    }

    /**
     * Smoothly transitions a filter chip's background fill and text color by mutating the existing
     * {@link RippleDrawable} content layer in place so active ink ripples are never interrupted.
     */
    static void animateChipColors(TextView chip, int targetBgColor, int targetFgColor, int radiusDp) {
        if (chip == null) return;
        GradientDrawable bgLayer = extractRippleFillLayer(chip);
        if (bgLayer == null) {
            Views.applyRoundedRipple(chip, targetBgColor, radiusDp);
            chip.setTextColor(targetFgColor);
            CHIP_TARGET_COLORS.put(chip, new int[] {targetBgColor, targetFgColor});
            CHIP_CURRENT_COLORS.put(chip, new int[] {targetBgColor, targetFgColor});
            return;
        }
        int[] prevTarget = CHIP_TARGET_COLORS.get(chip);
        if (prevTarget != null && prevTarget[0] == targetBgColor && prevTarget[1] == targetFgColor) {
            return;
        }
        ValueAnimator running = CHIP_ANIMATORS.remove(chip);
        if (running != null) {
            running.cancel();
        }
        int[] current = CHIP_CURRENT_COLORS.get(chip);
        int fromBg = current != null ? current[0] : (prevTarget != null ? prevTarget[0] : targetBgColor);
        int fromFg = chip.getCurrentTextColor();
        CHIP_TARGET_COLORS.put(chip, new int[] {targetBgColor, targetFgColor});

        if (!chip.isLaidOut() || !chip.isShown() || !UiMotion.animationsEnabled(chip.getContext())
                || (fromBg == targetBgColor && fromFg == targetFgColor)) {
            bgLayer.setColor(targetBgColor);
            chip.setTextColor(targetFgColor);
            CHIP_CURRENT_COLORS.put(chip, new int[] {targetBgColor, targetFgColor});
            return;
        }

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(CHIP_COLOR_MS);
        animator.setInterpolator(UiMotion.EMPHASIZED_DECELERATE);
        animator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            int curBg = ColorUtils.blendARGB(fromBg, targetBgColor, f);
            int curFg = ColorUtils.blendARGB(fromFg, targetFgColor, f);
            bgLayer.setColor(curBg);
            chip.setTextColor(curFg);
            CHIP_CURRENT_COLORS.put(chip, new int[] {curBg, curFg});
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (CHIP_ANIMATORS.get(chip) == animator) {
                    CHIP_ANIMATORS.remove(chip);
                }
            }
        });
        CHIP_ANIMATORS.put(chip, animator);
        animator.start();
    }

    private static GradientDrawable extractRippleFillLayer(TextView chip) {
        Drawable bg = chip.getBackground();
        if (bg instanceof RippleDrawable ripple && ripple.getNumberOfLayers() > 0) {
            Drawable content = ripple.getDrawable(0);
            if (content instanceof GradientDrawable gd) {
                return (GradientDrawable) gd.mutate();
            }
        }
        return null;
    }

    private static int measureAvailableWidth(View content, View parentView) {
        int width = parentView.getWidth() - parentView.getPaddingLeft() - parentView.getPaddingRight();
        if (content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams mlp) {
            width -= mlp.leftMargin + mlp.rightMargin;
        }
        return width;
    }

    private static void snapState(View content, boolean expanded) {
        ViewGroup.LayoutParams lp = content.getLayoutParams();
        if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            content.setLayoutParams(lp);
        }
        content.setAlpha(1f);
        resetChildTranslationY(content);
        content.setVisibility(expanded ? View.VISIBLE : View.GONE);
    }

    private static void setChildTranslationY(View content, float translationY) {
        if (content instanceof ViewGroup vg) {
            int count = vg.getChildCount();
            for (int i = 0; i < count; i++) {
                vg.getChildAt(i).setTranslationY(translationY);
            }
        }
    }

    private static void resetChildTranslationY(View content) {
        setChildTranslationY(content, 0f);
    }
}
