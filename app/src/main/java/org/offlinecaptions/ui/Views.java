package org.offlinecaptions.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import com.google.android.material.color.MaterialColors;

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

    public static void addQaItem(LinearLayout parent, int iconRes, int questionRes, int answerRes, boolean first) {
        Context context = parent.getContext();
        int onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, Color.BLACK);
        int onVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY);
        int primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, onSurface);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.topMargin = first ? 0 : dp(context, 16);

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(primary);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(context, 18), dp(context, 18));
        iconParams.setMarginEnd(dp(context, 8));
        header.addView(icon, iconParams);

        TextView title = new TextView(context);
        title.setText(questionRes);
        title.setTextSize(15);
        title.setTextColor(onSurface);
        title.setTypeface(null, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        parent.addView(header, headerParams);

        TextView body = new TextView(context);
        body.setText(answerRes);
        body.setTextSize(14);
        body.setTextColor(onVariant);
        body.setLineSpacing(dp(context, 3), 1.0f);
        LinearLayout.LayoutParams answerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        answerParams.topMargin = dp(context, 6);
        answerParams.setMarginStart(dp(context, 26));
        parent.addView(body, answerParams);
    }
}
