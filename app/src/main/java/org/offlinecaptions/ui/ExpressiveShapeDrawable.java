package org.offlinecaptions.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Material 3 Expressive icon container drawable morphing smoothly between a calm Circle
 * ({@code morph = 0f}) and an 8-sided soft Cookie ({@code morph = 1f}).
 */
final class ExpressiveShapeDrawable extends Drawable {
    private static final int SAMPLES = 96;
    private static final float COOKIE_AMPLITUDE = 0.08f;
    private static final int COOKIE_LOBES = 8;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int color;
    private float morph;

    ExpressiveShapeDrawable(int color, float morph) {
        this.color = color;
        this.morph = clamp01(morph);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    /**
     * Normalized polar radius multiplier for the circle-to-8-sided-cookie curve.
     * Always lies in {@code (0, 1]} so peaks kiss the inscribed circle without clipping bounds.
     */
    static float cookieRadiusFactor(double theta, float morph) {
        float m = clamp01(morph);
        return (1f + COOKIE_AMPLITUDE * m * (float) Math.cos(COOKIE_LOBES * theta))
                / (1f + COOKIE_AMPLITUDE * m);
    }

    int getColor() {
        return color;
    }

    void setColor(int color) {
        if (this.color == color) return;
        this.color = color;
        paint.setColor(color);
        invalidateSelf();
    }

    float getMorph() {
        return morph;
    }

    void setMorph(float morph) {
        float clamped = clamp01(morph);
        if (this.morph == clamped) return;
        this.morph = clamped;
        rebuildPath(getBounds());
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        rebuildPath(bounds);
    }

    private void rebuildPath(Rect bounds) {
        path.reset();
        float w = bounds.width();
        float h = bounds.height();
        if (w <= 0f || h <= 0f) return;
        float cx = bounds.exactCenterX();
        float cy = bounds.exactCenterY();
        float baseR = Math.min(w, h) * 0.5f;
        for (int i = 0; i < SAMPLES; i++) {
            double theta = (Math.PI * 2.0 * i) / SAMPLES;
            float r = baseR * cookieRadiusFactor(theta, morph);
            float x = cx + r * (float) Math.cos(theta);
            float y = cy + r * (float) Math.sin(theta);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (path.isEmpty() && !getBounds().isEmpty()) {
            rebuildPath(getBounds());
        }
        canvas.drawPath(path, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    private static float clamp01(float value) {
        if (value <= 0f) return 0f;
        if (value >= 1f) return 1f;
        return value;
    }
}
