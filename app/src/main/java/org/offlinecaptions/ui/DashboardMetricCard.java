package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import org.offlinecaptions.R;

/** A status metric, optionally linked to its settings. */
@SuppressLint("ViewConstructor")
final class DashboardMetricCard extends MaterialCardView {
    private final CharSequence label;
    private final TextView value;

    DashboardMetricCard(Context context, int labelResource, int icon) {
        this(context, labelResource, icon, null);
    }

    DashboardMetricCard(Context context, int labelResource, int icon, Runnable onOpen) {
        super(context);
        label = context.getText(labelResource);
        int surface = com.google.android.material.R.attr.colorSurfaceContainer;
        int onSurface = com.google.android.material.R.attr.colorOnSurface;
        int variant = com.google.android.material.R.attr.colorOnSurfaceVariant;
        setCardBackgroundColor(MaterialColors.getColor(context, surface, Color.TRANSPARENT));
        setStrokeWidth(0);
        setCardElevation(0);
        setRadius(dp(context, 20));
        setScreenReaderFocusable(true);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (onOpen == null) {
            setClickable(false);
            setFocusable(false);
        } else {
            setOnClickListener(ignored -> onOpen.run());
            setFocusable(true);
            setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(Button.class.getName());
                }
            });
        }

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(context, 16);
        content.setPadding(padding, dp(context, 12), padding, dp(context, 12));
        content.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        TextView title = new TextView(context);
        title.setText(label);
        title.setTextColor(MaterialColors.getColor(context, variant, Color.GRAY));
        title.setTextSize(14);
        StatusMark.show(title, icon, variant);
        if (onOpen == null) {
            content.addView(title);
        } else {
            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            titleRow.addView(title, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            ImageView chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_chevron);
            chevron.setColorFilter(MaterialColors.getColor(context, variant, Color.GRAY));
            LinearLayout.LayoutParams iconLayout = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
            iconLayout.setMarginStart(dp(context, 4));
            titleRow.addView(chevron, iconLayout);
            content.addView(titleRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        value = new TextView(context);
        value.setTextColor(MaterialColors.getColor(context, onSurface, Color.BLACK));
        value.setTextSize(18);
        value.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 4);
        content.addView(value, lp);
        addView(content);
        setValue(null);
    }

    void setValue(CharSequence text) {
        CharSequence display = TextUtils.isEmpty(text) ? getContext().getText(R.string.dashboard_unavailable) : text;
        if (TextUtils.equals(value.getText(), display)) return;
        value.setText(display);
        setContentDescription(getContext().getString(R.string.label_and_value, label, display));
    }
}
