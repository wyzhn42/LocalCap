package org.offlinecaptions.ui;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.widget.TextView;
import androidx.appcompat.content.res.AppCompatResources;
import com.google.android.material.color.MaterialColors;
import static org.offlinecaptions.ui.Views.dp;

/** Decorative icon with a readable label; no focusable pill or color-only state. */
final class StatusMark {
    private StatusMark() {}

    static void show(TextView text, int icon, int colorAttribute) {
        var context = text.getContext();
        int tone = MaterialColors.getColor(context, colorAttribute, Color.BLACK);
        Drawable mark = AppCompatResources.getDrawable(context, icon);
        if (mark != null) {
            mark = mark.mutate();
            mark.setTintList(ColorStateList.valueOf(tone));
            int size = dp(context, 18);
            mark.setBounds(0, 0, size, size);
        }
        text.setCompoundDrawablesRelative(mark, null, null, null);
        text.setCompoundDrawablePadding(dp(context, 8));
        text.setTextColor(tone);
    }
}
