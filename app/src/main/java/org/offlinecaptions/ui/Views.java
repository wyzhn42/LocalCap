package org.offlinecaptions.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;

public final class Views {
    private Views() {}

    public static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                value, context.getResources().getDisplayMetrics()));
    }

    public static int captionBackground(int opacityPercent) {
        return (Math.round(opacityPercent * 255f / 100) << 24) | 0x171321;
    }

    public static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        return background;
    }

    public static RippleDrawable buttonBackground(Context context, int color, int ripple, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(ripple),
                rounded(context, color, radius), null);
    }
}
