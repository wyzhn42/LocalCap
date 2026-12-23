package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import org.offlinecaptions.R;

import java.util.List;

@SuppressLint("ViewConstructor") // Created with a label and navigation callback in code.
final class StatusCard extends MaterialCardView {
    record Badge(CharSequence text, boolean active) {}

    private final CharSequence label;
    private final TextView value;
    private final TextView titleView;
    private final BadgeFlowLayout badgeRow;

    StatusCard(Context context, int title, int icon, Runnable onClick) {
        super(context);
        label = context.getText(title);
        int surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainer,
                Color.TRANSPARENT);
        int variant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant,
                Color.GRAY);
        setCardBackgroundColor(surface);
        setStrokeWidth(0);
        setCardElevation(0);
        setRadius(dp(context, 20));
        setFocusable(true);
        setOnClickListener(view -> onClick.run());
        UiMotion.attachPressFeedback(this);

        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = dp(context, 16);
        row.setPadding(padding, dp(context, 12), padding, dp(context, 12));
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(context);
        titleView.setText(label);
        StatusMark.show(titleView, icon, com.google.android.material.R.attr.colorOnSurfaceVariant);
        labels.addView(titleView);
        value = new TextView(context);
        value.setTextColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface,
                Color.BLACK));
        value.setTextSize(18);
        labels.addView(value);

        badgeRow = new BadgeFlowLayout(context, dp(context, 6), dp(context, 6));
        badgeRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams badgeRowParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        badgeRowParams.topMargin = dp(context, 8);
        labels.addView(badgeRow, badgeRowParams);

        row.addView(labels, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(variant);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24)));
        addView(row);
        setValue("");
    }

    void setValue(CharSequence text) {
        boolean hasValue = text != null && text.length() > 0;
        titleView.setTextSize(hasValue ? 14 : 17);
        value.setText(text);
        value.setVisibility(hasValue ? View.VISIBLE : View.GONE);
        badgeRow.setVisibility(View.GONE);
        setContentDescription(hasValue ? getContext().getString(R.string.label_and_value, label, text) : label);
    }

    void setBadges(List<Badge> badges) {
        Context context = getContext();
        UiMotion.beginTransition(badgeRow);
        badgeRow.removeAllViews();
        boolean hasBadges = badges != null && !badges.isEmpty();
        titleView.setTextSize(hasBadges ? 14 : 17);
        value.setVisibility(View.GONE);
        badgeRow.setVisibility(hasBadges ? View.VISIBLE : View.GONE);
        if (!hasBadges) {
            setContentDescription(label);
            return;
        }
        int neutralBg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceVariant, Color.LTGRAY);
        int neutralFg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY);
        int activeBg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSecondaryContainer, Color.LTGRAY);
        int activeFg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSecondaryContainer, Color.BLACK);

        StringBuilder desc = new StringBuilder();
        for (Badge item : badges) {
            TextView pill = new TextView(context);
            pill.setText(item.text());
            pill.setTextSize(12);
            pill.setTypeface(null, Typeface.BOLD);
            pill.setTextColor(item.active() ? activeFg : neutralFg);
            pill.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
            pill.setBackground(Views.rounded(context, item.active() ? activeBg : neutralBg, 8));
            badgeRow.addView(pill, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (desc.length() > 0) desc.append(", ");
            desc.append(item.text());
        }
        setContentDescription(context.getString(R.string.label_and_value, label, desc.toString()));
    }

    /** Lightweight wrapping horizontal layout for pill badges. */
    static final class BadgeFlowLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        BadgeFlowLayout(Context context, int hGap, int vGap) {
            super(context);
            this.hGap = hGap;
            this.vGap = vGap;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int pl = getPaddingLeft();
            int pr = getPaddingRight();
            int pt = getPaddingTop();
            int pb = getPaddingBottom();
            int maxWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE : Math.max(0, MeasureSpec.getSize(widthMeasureSpec) - pl - pr);
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int measuredWidth = 0;
            int childWidthSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST);
            int childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                child.measure(childWidthSpec, childHeightSpec);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > maxWidth) {
                    y += rowHeight + vGap;
                    x = 0;
                    rowHeight = 0;
                }
                x += cw + hGap;
                measuredWidth = Math.max(measuredWidth, x - hGap);
                rowHeight = Math.max(rowHeight, ch);
            }
            int totalWidth = measuredWidth + pl + pr;
            int totalHeight = y + rowHeight + pt + pb;
            setMeasuredDimension(resolveSize(totalWidth, widthMeasureSpec),
                    resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int pl = getPaddingLeft();
            int pr = getPaddingRight();
            int pt = getPaddingTop();
            int maxWidth = Math.max(0, r - l - pl - pr);
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > maxWidth) {
                    y += rowHeight + vGap;
                    x = 0;
                    rowHeight = 0;
                }
                child.layout(pl + x, pt + y, pl + x + cw, pt + y + ch);
                x += cw + hGap;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
    }
}
