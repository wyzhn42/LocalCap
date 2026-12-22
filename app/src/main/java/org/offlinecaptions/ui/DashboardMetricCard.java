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
    private final TextView subtitle;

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
        content.setPadding(padding, dp(context, 14), padding, dp(context, 14));
        content.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        TextView title = new TextView(context);
        title.setText(label);
        title.setTextColor(MaterialColors.getColor(context, variant, Color.GRAY));
        title.setTextSize(13);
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
            LinearLayout.LayoutParams iconLayout = new LinearLayout.LayoutParams(dp(context, 18), dp(context, 18));
            iconLayout.setMarginStart(dp(context, 4));
            titleRow.addView(chevron, iconLayout);
            content.addView(titleRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        value = new TextView(context);
        value.setTextColor(MaterialColors.getColor(context, onSurface, Color.BLACK));
        value.setTextSize(17);
        value.setTypeface(null, Typeface.BOLD);
        value.setFontFeatureSettings("tnum");
        value.setMaxLines(2);
        value.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(context, 6);
        content.addView(value, lp);

        subtitle = new TextView(context);
        subtitle.setTextColor(MaterialColors.getColor(context, variant, Color.GRAY));
        subtitle.setTextSize(13);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setVisibility(View.GONE);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(context, 2);
        content.addView(subtitle, subLp);

        addView(content);
        setValue(null, null);
    }

    void setValue(CharSequence text) {
        setValue(text, null);
    }

    void setValue(CharSequence text, CharSequence detail) {
        CharSequence display = TextUtils.isEmpty(text) ? getContext().getText(R.string.dashboard_unavailable) : text;
        boolean hasDetail = !TextUtils.isEmpty(detail);
        if (!TextUtils.equals(value.getText(), display)) {
            value.setText(display);
        }
        if (hasDetail && !TextUtils.equals(subtitle.getText(), detail)) {
            subtitle.setText(detail);
        }
        subtitle.setVisibility(hasDetail ? View.VISIBLE : View.GONE);
        CharSequence spoken = hasDetail
                ? getContext().getString(R.string.label_and_value, display, detail)
                : display;
        setContentDescription(getContext().getString(R.string.label_and_value, label, spoken));
    }
}
