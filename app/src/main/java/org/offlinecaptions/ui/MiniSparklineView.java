package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact Material 3 rolling strip-chart sparkline view for embedded runtime resource tiles
 * (Memory & CPU).
 *
 * <p>Uses a fixed horizontal time scale capped at the most recent {@link #WINDOW_MS} (5 seconds)
 * so the X-axis never compresses over time: while history is shorter than 5 seconds, the curve
 * occupies only the rightmost proportional span and grows leftward as new points arrive; once full,
 * every new sample smoothly slides the entire waveform leftward while the incoming segment enters
 * from the right edge and old points glide off the left edge.
 */
final class MiniSparklineView extends View {
    /** Fixed horizontal time span across the full sparkline width (5 seconds). */
    static final long WINDOW_MS = 5_000L;
    private static final long SLIDE_MS = 460L;

    private record Point(long timeMs, float value) {}

    private final List<Point> points = new ArrayList<>();
    private ValueAnimator animator;

    // Animated horizontal viewport clock (right edge timestamp in elapsedRealtime ms)
    private double fromNowMs;
    private double targetNowMs;
    private double displayNowMs;

    // Animated vertical Y bounds so auto-scaling glides smoothly alongside the horizontal slide
    private boolean hasRange;
    private float fromMinV;
    private float fromMaxV;
    private float targetMinV;
    private float targetMaxV;
    private float displayMinV;
    private float displayMaxV;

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

    /** Appends a new sample timestamped now and smoothly slides the waveform leftward. */
    void pushSample(float value) {
        pushSampleAt(SystemClock.elapsedRealtime(), value);
    }

    /** Appends a sample with an explicit monotonic timestamp (ms) and triggers the slide animation. */
    void pushSampleAt(long nowMs, float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return;
        }
        // Reset stale history if the app was backgrounded longer than the rolling window
        if (!points.isEmpty()) {
            Point latest = points.get(points.size() - 1);
            if (nowMs <= latest.timeMs() || nowMs - latest.timeMs() > WINDOW_MS) {
                points.clear();
                hasRange = false;
                cancelAnimator();
            }
        }

        points.add(new Point(nowMs, value));
        pruneExpired(Math.min(displayNowMs == 0 ? nowMs : displayNowMs, nowMs));

        float[] nextBounds = computeTargetRange(nowMs);
        if (points.size() == 1 || !hasRange) {
            cancelAnimator();
            fromNowMs = nowMs;
            targetNowMs = nowMs;
            displayNowMs = nowMs;
            fromMinV = targetMinV = displayMinV = nextBounds[0];
            fromMaxV = targetMaxV = displayMaxV = nextBounds[1];
            hasRange = true;
            invalidate();
            return;
        }

        fromNowMs = displayNowMs;
        targetNowMs = nowMs;
        fromMinV = displayMinV;
        fromMaxV = displayMaxV;
        targetMinV = nextBounds[0];
        targetMaxV = nextBounds[1];

        if (!isAttachedToWindow() || getWindowVisibility() != VISIBLE
                || !UiMotion.animationsEnabled(getContext())) {
            cancelAnimator();
            displayNowMs = targetNowMs;
            displayMinV = targetMinV;
            displayMaxV = targetMaxV;
            pruneExpired(displayNowMs);
            invalidate();
            return;
        }

        cancelAnimator();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(SLIDE_MS);
        animator.setInterpolator(UiMotion.EMPHASIZED_DECELERATE);
        animator.addUpdateListener(anim -> {
            float f = (float) anim.getAnimatedValue();
            displayNowMs = fromNowMs + (targetNowMs - fromNowMs) * f;
            displayMinV = fromMinV + (targetMinV - fromMinV) * f;
            displayMaxV = fromMaxV + (targetMaxV - fromMaxV) * f;
            invalidate();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (animator == animation) {
                    animator = null;
                    pruneExpired(displayNowMs);
                }
            }
        });
        animator.start();
    }

    /** Retains all points inside [clockMs - WINDOW_MS, +inf) plus one anchor point on the left. */
    private void pruneExpired(double clockMs) {
        double cutoff = clockMs - WINDOW_MS;
        while (points.size() > 2 && points.get(1).timeMs() < cutoff) {
            points.remove(0);
        }
    }

    private float[] computeTargetRange(long clockMs) {
        double cutoff = clockMs - WINDOW_MS;
        float minVal = Float.POSITIVE_INFINITY;
        float maxVal = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < points.size(); i++) {
            Point pt = points.get(i);
            if (pt.timeMs() >= cutoff || i == points.size() - 1) {
                if (pt.value() < minVal) minVal = pt.value();
                if (pt.value() > maxVal) maxVal = pt.value();
            }
        }
        if (!Float.isFinite(minVal)) {
            return new float[] { fixedMin, fixedMax };
        }
        if (fixedRange) {
            float top = Math.max(fixedMin + 0.25f, Math.min(fixedMax, maxVal * 1.35f));
            return new float[] { fixedMin, top };
        }
        float span = Math.max(maxVal - minVal, Math.max(1f, maxVal * 0.28f));
        float lo = Math.max(0f, minVal - span * 0.35f);
        float hi = maxVal + span * 0.25f;
        if (hi - lo < 1f) hi = lo + 1f;
        return new float[] { lo, hi };
    }

    /** Maps a sample timestamp to its horizontal coordinate under the fixed WINDOW_MS scale. */
    static float mapX(long sampleTimeMs, double viewportNowMs, float plotWidth, long windowMs) {
        double ageMs = viewportNowMs - sampleTimeMs;
        return (float) (plotWidth - (ageMs / (double) windowMs) * plotWidth);
    }

    /**
     * Evaluates the Y coordinate where the horizontal S-curve cubic Bezier from (x1, y1) to (x2, y2)
     * with control points ((x1+x2)/2, y1) and ((x1+x2)/2, y2) crosses {@code targetX}.
     */
    static float sampleCubicYAtX(float x1, float y1, float x2, float y2, float targetX) {
        if (Math.abs(x2 - x1) < 1e-4f) return y2;
        if (targetX <= x1) return y1;
        if (targetX >= x2) return y2;
        float midX = (x1 + x2) * 0.5f;
        float lo = 0f;
        float hi = 1f;
        for (int iter = 0; iter < 10; iter++) {
            float t = (lo + hi) * 0.5f;
            float u = 1f - t;
            float x = u * u * u * x1
                    + 3f * u * u * t * midX
                    + 3f * u * t * t * midX
                    + t * t * t * x2;
            if (x < targetX) {
                lo = t;
            } else {
                hi = t;
            }
        }
        float t = (lo + hi) * 0.5f;
        float u = 1f - t;
        return u * u * u * y1
                + 3f * u * u * t * y1
                + 3f * u * t * t * y2
                + t * t * t * y2;
    }

    private float mapY(float value, float padTop, float plotH) {
        float denom = Math.max(1e-4f, displayMaxV - displayMinV);
        float norm = Math.max(0f, Math.min(1f, (value - displayMinV) / denom));
        float visualNorm = 0.14f + norm * 0.80f;
        return padTop + plotH * (1f - visualNorm);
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
            displayNowMs = targetNowMs;
            displayMinV = targetMinV;
            displayMaxV = targetMaxV;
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
        float dotRadius = dp(getContext(), 2) * 1.15f;
        float padEnd = dotRadius + dp(getContext(), 1);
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

        if (points.isEmpty()) {
            float y = h - padBottom - plotH * 0.18f;
            linePaint.setAlpha(60);
            canvas.drawLine(0f, y, plotW, y, linePaint);
            linePaint.setAlpha(255);
            return;
        }

        if (points.size() == 1) {
            float y = mapY(points.get(0).value(), padTop, plotH);
            canvas.drawCircle(plotW, y, dotRadius, dotPaint);
            return;
        }

        linePath.reset();
        fillPath.reset();

        float firstX = 0f;
        float prevX = 0f;
        float prevY = 0f;
        float dotX = plotW;
        float dotY = mapY(points.get(points.size() - 1).value(), padTop, plotH);
        boolean foundRightEdge = false;

        int n = points.size();
        for (int i = 0; i < n; i++) {
            Point pt = points.get(i);
            float x = mapX(pt.timeMs(), displayNowMs, plotW, WINDOW_MS);
            float y = mapY(pt.value(), padTop, plotH);
            if (i == 0) {
                firstX = x;
                linePath.moveTo(x, y);
                fillPath.moveTo(x, h);
                fillPath.lineTo(x, y);
            } else {
                float midX = (prevX + x) * 0.5f;
                linePath.cubicTo(midX, prevY, midX, y, x, y);
                fillPath.cubicTo(midX, prevY, midX, y, x, y);
                if (!foundRightEdge && prevX <= plotW && x >= plotW) {
                    dotX = plotW;
                    dotY = sampleCubicYAtX(prevX, prevY, x, y, plotW);
                    foundRightEdge = true;
                }
            }
            prevX = x;
            prevY = y;
        }
        if (!foundRightEdge) {
            dotX = Math.min(plotW, prevX);
            dotY = prevY;
        }

        fillPath.lineTo(prevX, h);
        fillPath.lineTo(firstX, h);
        fillPath.close();

        // Clip waveform strictly to [0, plotW] so old points glide off left & new segments enter cleanly at right
        canvas.save();
        canvas.clipRect(0f, 0f, plotW, h);
        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(linePath, linePaint);
        canvas.restore();

        // Draw crisp terminal dot on top of the right edge without half-clipping
        canvas.drawCircle(dotX, dotY, dotRadius, dotPaint);
    }
}
