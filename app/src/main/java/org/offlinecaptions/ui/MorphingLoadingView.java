package org.offlinecaptions.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Android 16 Material 3 Expressive morphing geometric loading indicator.
 *
 * <p>Continuously rotates and morphs a smooth rounded polygon through expressive silhouettes
 * (4-lobe clover -> rounded diamond -> 6-lobe scallop -> soft pill-triangle) in {@code colorPrimary}.
 * Respects reduced-motion settings by showing a crisp static 4-lobe shape, and stops immediately
 * when hidden or detached.
 */
final class MorphingLoadingView extends View {
    private static final int SAMPLES = 72;
    private static final long CYCLE_MS = 2800L;

    // Keyframe silhouettes: (lobe count k, radial modulation amplitude)
    private static final float[] K_STAGES = { 4f, 4f, 6f, 3f };
    private static final float[] AMP_STAGES = { 0.16f, 0.06f, 0.13f, 0.11f };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private ValueAnimator animator;
    private float progress;
    private boolean active;

    MorphingLoadingView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStyle(Paint.Style.FILL);
    }

    void setActive(boolean active, int color) {
        boolean changed = this.active != active || paint.getColor() != color;
        this.active = active;
        paint.setColor(color);
        if (active && isAttachedToWindow() && getWindowVisibility() == VISIBLE
                && getVisibility() == VISIBLE && UiMotion.animationsEnabled(getContext())) {
            startAnimator();
        } else {
            stopAnimator();
        }
        if (changed) {
            invalidate();
        }
    }

    private void startAnimator() {
        if (animator != null) return;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(CYCLE_MS);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(anim -> {
            progress = (float) anim.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void stopAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (active && getWindowVisibility() == VISIBLE && getVisibility() == VISIBLE
                && UiMotion.animationsEnabled(getContext())) {
            startAnimator();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && active && getVisibility() == VISIBLE
                && UiMotion.animationsEnabled(getContext())) {
            startAnimator();
        } else {
            stopAnimator();
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && active && isAttachedToWindow()
                && getWindowVisibility() == VISIBLE && UiMotion.animationsEnabled(getContext())) {
            startAnimator();
        } else {
            stopAnimator();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimator();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float baseR = Math.min(w, h) * 0.42f;

        float stagePos = progress * K_STAGES.length;
        int idxA = ((int) Math.floor(stagePos)) % K_STAGES.length;
        int idxB = (idxA + 1) % K_STAGES.length;
        float frac = stagePos - (float) Math.floor(stagePos);
        // Smooth cosine ease inside each morph transition
        float blend = (float) (0.5 - 0.5 * Math.cos(Math.PI * frac));

        float rotation = progress * 360f;

        path.reset();
        for (int i = 0; i <= SAMPLES; i++) {
            double theta = (2.0 * Math.PI * i) / SAMPLES;
            double rA = 1.0 + AMP_STAGES[idxA] * Math.cos(K_STAGES[idxA] * theta);
            double rB = 1.0 + AMP_STAGES[idxB] * Math.cos(K_STAGES[idxB] * theta);
            float r = (float) (baseR * (rA + (rB - rA) * blend));
            float x = cx + r * (float) Math.cos(theta);
            float y = cy + r * (float) Math.sin(theta);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();

        canvas.save();
        canvas.rotate(rotation, cx, cy);
        canvas.drawPath(path, paint);
        canvas.restore();
    }
}
