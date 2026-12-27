package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import java.util.Arrays;

/**
 * Compact Material 3 animated sparkline view for embedded runtime resource tiles (Memory & CPU).
 *
 * <p>Smoothly interpolates each incoming sample along a cubic Bezier curve with a soft translucent
 * area fill and terminal point highlight, pausing animations cleanly under reduced-motion settings
 * or when detached.
 */
final class MiniSparklineView extends View {
    private static final int MAX_POINTS = 14;
    private static final long MORPH_MS = 320L;

    private final float[] prevValues = new float[MAX_POINTS];
    private final float[] nextValues = new float[MAX_POINTS];
    private int count;
    private float morphFraction = 1f;
    private ValueAnimator animator;

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path linePath = new Path();
    private final Path fillPath = new Path();

    private boolean fixedRange = true;
    private float fixedMin = 0f;
    private float fixedMax = 1f;
    private int accentColor;
    private int lastGradientHeight = -1;
    private int lastGradientColor;

    MiniSparklineView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(context, 2));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);
    }

    void setFixedRange(float min, float max) {
        this.fixedRange = true;
        this.fixedMin = min;
        this.fixedMax = Math.max(min + 0.001f, max);
    }

    void setAutoRange() {
        this.fixedRange = false;
    }

    void setAccentColor(int color) {
        if (this.accentColor != color) {
            this.accentColor = color;
            linePaint.setColor(color);
            dotPaint.setColor(color);
            lastGradientHeight = -1;
            invalidate();
        }
    }

    /** Appends a new sample and smoothly transitions the sparkline from the previous waveform. */
    void pushSample(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return;
        }
        float[] current = snapshotCurrent();
        if (count == 0) {
            Arrays.fill(prevValues, value);
            Arrays.fill(nextValues, value);
            count = 1;
            morphFraction = 1f;
            invalidate();
            return;
        }
        System.arraycopy(current, 0, prevValues, 0, MAX_POINTS);
        if (count < MAX_POINTS) {
            System.arraycopy(nextValues, 0, nextValues, 0, MAX_POINTS);
            // Keep existing points and advance right edge smoothly
            for (int i = count; i < MAX_POINTS; i++) {
                nextValues[i] = value;
            }
            nextValues[count] = value;
            count++;
        } else {
            System.arraycopy(nextValues, 1, nextValues, 0, MAX_POINTS - 1);
            nextValues[MAX_POINTS - 1] = value;
        }

        if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE
                || !UiMotion.animationsEnabled(getContext())) {
            cancelAnimator();
            morphFraction = 1f;
            invalidate();
            return;
        }

        cancelAnimator();
        morphFraction = 0f;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(MORPH_MS);
        animator.setInterpolator(UiMotion.EMPHASIZED_DECELERATE);
        animator.addUpdateListener(anim -> {
            morphFraction = (float) anim.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private float[] snapshotCurrent() {
        float[] out = new float[MAX_POINTS];
        for (int i = 0; i < MAX_POINTS; i++) {
            out[i] = prevValues[i] + (nextValues[i] - prevValues[i]) * morphFraction;
        }
        return out;
    }

    private void cancelAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) {
            cancelAnimator();
            morphFraction = 1f;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || accentColor == 0) return;

        float padTop = dp(getContext(), 3);
        float padBottom = dp(getContext(), 2);
        float padEnd = dp(getContext(), 3);
        float plotW = Math.max(1f, w - padEnd);
        float plotH = Math.max(1f, h - padTop - padBottom);

        if (lastGradientHeight != h || lastGradientColor != accentColor) {
            fillPaint.setShader(new LinearGradient(
                    0f, padTop, 0f, h,
                    ColorUtils.setAlphaComponent(accentColor, 54),
                    ColorUtils.setAlphaComponent(accentColor, 4),
                    Shader.TileMode.CLAMP));
            lastGradientHeight = h;
            lastGradientColor = accentColor;
        }

        if (count == 0) {
            // Calm placeholder baseline before the first sample arrives
            float y = h - padBottom - plotH * 0.18f;
            linePaint.setAlpha(70);
            canvas.drawLine(0f, y, plotW, y, linePaint);
            linePaint.setAlpha(255);
            return;
        }

        float[] values = snapshotCurrent();
        int n = Math.max(2, count);
        float minV;
        float maxV;
        if (fixedRange) {
            minV = fixedMin;
            // Use adaptive ceiling up to fixedMax so low CPU activity (2–15%) stays legible
            float peak = 0f;
            for (int i = 0; i < n; i++) peak = Math.max(peak, values[i]);
            maxV = Math.max(fixedMin + 0.25f, Math.min(fixedMax, peak * 1.35f));
        } else {
            minV = values[0];
            maxV = values[0];
            for (int i = 1; i < n; i++) {
                if (values[i] < minV) minV = values[i];
                if (values[i] > maxV) maxV = values[i];
            }
            float span = Math.max(maxV - minV, Math.max(1f, maxV * 0.28f));
            minV = Math.max(0f, minV - span * 0.35f);
            maxV = maxV + span * 0.25f;
            if (maxV - minV < 1f) maxV = minV + 1f;
        }

        linePath.reset();
        fillPath.reset();

        float stepX = plotW / (n - 1);
        float prevX = 0f;
        float prevY = 0f;
        float lastX = 0f;
        float lastY = 0f;

        for (int i = 0; i < n; i++) {
            float raw = i < count ? values[i] : values[count - 1];
            float norm = Math.max(0f, Math.min(1f, (raw - minV) / (maxV - minV)));
            // Keep a gentle 14% visual floor so near-zero values remain softly visible
            float visualNorm = 0.14f + norm * 0.80f;
            float x = i * stepX;
            float y = padTop + plotH * (1f - visualNorm);
            if (i == 0) {
                linePath.moveTo(x, y);
                fillPath.moveTo(x, h);
                fillPath.lineTo(x, y);
            } else {
                float midX = (prevX + x) * 0.5f;
                linePath.cubicTo(midX, prevY, midX, y, x, y);
                fillPath.cubicTo(midX, prevY, midX, y, x, y);
            }
            prevX = x;
            prevY = y;
            lastX = x;
            lastY = y;
        }

        fillPath.lineTo(lastX, h);
        fillPath.close();

        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(linePath, linePaint);
        canvas.drawCircle(lastX, lastY, dp(getContext(), 2) * 1.15f, dotPaint);
    }
}
