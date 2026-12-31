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
    private final LinearLayout row;
    private final TextView value;
    private final TextView inlineValue;
    private final TextView titleView;
    private final BadgeFlowLayout badgeRow;
    private boolean secondaryStyle;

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
        setRadius(dp(context, AppCards.RADIUS_STANDARD));
        AppCards.makeInteractive(this);
        setOnClickListener(view -> onClick.run());

        row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = dp(context, 16);
        row.setPadding(padding, dp(context, 14), padding, dp(context, 14));
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);

        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(context);
        titleView.setText(label);
        titleView.setTextColor(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface,
                Color.BLACK));
        titleView.setTextSize(15);
        StatusMark.show(titleView, icon, com.google.android.material.R.attr.colorOnSurfaceVariant);
        headerRow.addView(titleView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        inlineValue = new TextView(context);
        inlineValue.setTextSize(13.5f);
        inlineValue.setTextColor(variant);
        inlineValue.setSingleLine(true);
        inlineValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
        inlineValue.setMaxWidth(dp(context, 140));
        inlineValue.setVisibility(View.GONE);
        LinearLayout.LayoutParams inlineLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        inlineLp.setMarginStart(dp(context, 8));
        headerRow.addView(inlineValue, inlineLp);
        labels.addView(headerRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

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

        ImageView chevron = AppIcons.chevron(context);
        row.addView(chevron, AppIcons.trailingChevronParams(context, 20));
        addView(row);
        setValue("");
    }

    /** Demotes card to lower-emphasis surfaceContainerLow and compact padding for secondary entries. */
    void setSecondaryStyle(boolean enabled) {
        secondaryStyle = enabled;
        Context context = getContext();
        int bgAttr = enabled
                ? com.google.android.material.R.attr.colorSurfaceContainerLow
                : com.google.android.material.R.attr.colorSurfaceContainer;
        setCardBackgroundColor(MaterialColors.getColor(context, bgAttr, Color.TRANSPARENT));
        int vPad = dp(context, enabled ? 11 : 14);
        row.setPadding(dp(context, 16), vPad, dp(context, 16), vPad);
        titleView.setTextColor(MaterialColors.getColor(context,
                enabled ? com.google.android.material.R.attr.colorOnSurfaceVariant
                        : com.google.android.material.R.attr.colorOnSurface, Color.BLACK));
        titleView.setTextSize(enabled ? 14 : 15);
    }

    void setValue(CharSequence text) {
        boolean hasValue = text != null && text.length() > 0;
        titleView.setTextSize(secondaryStyle ? 14 : 15);
        value.setText(text);
        value.setVisibility(hasValue ? View.VISIBLE : View.GONE);
        inlineValue.setVisibility(View.GONE);
        badgeRow.setVisibility(View.GONE);
        setContentDescription(hasValue ? getContext().getString(R.string.label_and_value, label, text) : label);
    }

    void setBadges(List<Badge> badges) {
        setBadges(badges, "");
    }

    /** Embeds this StatusCard as a borderless row inside a grouped MaterialCardView. */
    void embedInGroup(int topRadiusDp, int bottomRadiusDp) {
        setCardBackgroundColor(Color.TRANSPARENT);
        setRadius(0);
        setOnTouchListener(null);
        Views.applyCardRowRipple(this, topRadiusDp, bottomRadiusDp);
    }

    /** Updates corner ripple mask radii when sibling rows in a grouped card change visibility. */
    void updateGroupCorners(int topRadiusDp, int bottomRadiusDp) {
        Views.updateCardRowRipple(this, topRadiusDp, bottomRadiusDp);
    }

    void setBadges(List<Badge> badges, CharSequence fallbackSummary) {
        Context context = getContext();
        boolean hasBadges = badges != null && !badges.isEmpty();
        boolean wasVisible = badgeRow.getVisibility() == View.VISIBLE;
        if (wasVisible != hasBadges && getParent() instanceof ViewGroup parent) {
            UiMotion.beginTransition(parent);
        } else {
            UiMotion.beginTransition(badgeRow);
        }
        badgeRow.removeAllViews();
        titleView.setTextSize(secondaryStyle ? 14 : 15);
        value.setVisibility(View.GONE);
        badgeRow.setVisibility(hasBadges ? View.VISIBLE : View.GONE);
        boolean showFallback = !hasBadges && fallbackSummary != null && fallbackSummary.length() > 0;
        inlineValue.setText(showFallback ? fallbackSummary : "");
        inlineValue.setVisibility(showFallback ? View.VISIBLE : View.GONE);
        if (!hasBadges) {
            setContentDescription(showFallback
                    ? context.getString(R.string.label_and_value, label, fallbackSummary) : label);
            return;
        }
        int neutralBg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
        int neutralFg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY);
        int activeBg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorPrimaryContainer, Color.LTGRAY);
        int activeFg = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnPrimaryContainer, Color.BLACK);

        StringBuilder desc = new StringBuilder();
        for (Badge item : badges) {
            TextView pill = new TextView(context);
            pill.setText(item.text());
            pill.setTextSize(12);
            pill.setTypeface(null, item.active() ? Typeface.BOLD : Typeface.NORMAL);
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
            int childCount = getChildCount();
            int i = 0;
            int y = 0;
            while (i < childCount) {
                int rowStart = i;
                int x = 0;
                int rowHeight = 0;
                while (i < childCount) {
                    View child = getChildAt(i);
                    if (child.getVisibility() == GONE) {
                        i++;
                        continue;
                    }
                    int cw = child.getMeasuredWidth();
                    int ch = child.getMeasuredHeight();
                    if (x > 0 && x + cw > maxWidth) {
                        break;
                    }
                    x += cw + hGap;
                    rowHeight = Math.max(rowHeight, ch);
                    i++;
                }
                int drawX = 0;
                for (int j = rowStart; j < i; j++) {
                    View child = getChildAt(j);
                    if (child.getVisibility() == GONE) continue;
                    int cw = child.getMeasuredWidth();
                    int ch = child.getMeasuredHeight();
                    int topOffset = (rowHeight - ch) / 2;
                    child.layout(pl + drawX, pt + y + topOffset, pl + drawX + cw, pt + y + topOffset + ch);
                    drawX += cw + hGap;
                }
                if (rowHeight > 0) {
                    y += rowHeight + vGap;
                }
            }
        }
    }
}
