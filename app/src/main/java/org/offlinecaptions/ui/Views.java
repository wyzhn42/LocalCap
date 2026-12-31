package org.offlinecaptions.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

public final class Views {
    static final int ON_SURFACE = com.google.android.material.R.attr.colorOnSurface;
    static final int ON_VARIANT = com.google.android.material.R.attr.colorOnSurfaceVariant;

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

    public static GradientDrawable roundedTop(Context context, int color, int radiusDp) {
        float r = dp(context, radiusDp);
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadii(new float[] { r, r, r, r, 0f, 0f, 0f, 0f });
        return background;
    }

    public static RippleDrawable buttonBackground(Context context, int color, int ripple, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(ripple),
                rounded(context, color, radius), null);
    }

    /** Applies the active theme's bounded Material 3 ripple for interactive list/card rows. */
    static void applyRipple(View view) {
        if (view == null) return;
        TypedValue out = new TypedValue();
        if (view.getContext().getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, out, true)) {
            view.setBackgroundResource(out.resourceId);
        }
    }

    /** Applies a corner-masked Material 3 ripple matching a 20dp rounded card edge. */
    static void applyCardRowRipple(View view, int topRadiusDp, int bottomRadiusDp) {
        applyCornerRipple(view, topRadiusDp, topRadiusDp, bottomRadiusDp, bottomRadiusDp);
    }

    /** Updates corner mask radii on an existing card-row RippleDrawable without interrupting active ripples. */
    static void updateCardRowRipple(View view, int topRadiusDp, int bottomRadiusDp) {
        if (view == null) return;
        if (view.getBackground() instanceof RippleDrawable ripple
                && ripple.findDrawableByLayerId(android.R.id.mask) instanceof GradientDrawable mask) {
            Context context = view.getContext();
            float t = dp(context, topRadiusDp);
            float b = dp(context, bottomRadiusDp);
            mask.setCornerRadii(new float[] { t, t, t, t, b, b, b, b });
            return;
        }
        applyCardRowRipple(view, topRadiusDp, bottomRadiusDp);
    }

    /**
     * Applies an RTL-aware corner-masked Material 3 ripple for grouped or split card cells.
     *
     * <p>Never call this (or {@link #applyCardRowRipple}) directly on a {@code CardView} or
     * {@code MaterialCardView}: those views enable {@code clipToOutline = true}, and a
     * {@code RippleDrawable} with {@code content == null} reports an empty outline that clips
     * every child view to invisible. Use a plain {@code LinearLayout} or {@code FrameLayout} row.
     */
    static void applyCornerRipple(View view, int topStartDp, int topEndDp, int bottomEndDp, int bottomStartDp) {
        if (view == null) return;
        Context context = view.getContext();
        boolean rtl = context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float ts = dp(context, topStartDp);
        float te = dp(context, topEndDp);
        float be = dp(context, bottomEndDp);
        float bs = dp(context, bottomStartDp);
        float[] radii = rtl
                ? new float[] { te, te, ts, ts, bs, bs, be, be }
                : new float[] { ts, ts, te, te, be, be, bs, bs };
        int highlight = color(context, androidx.appcompat.R.attr.colorControlHighlight);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadii(radii);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(highlight), null, mask));
    }

    /** Applies a soft rounded pill ripple for standalone inner headers/rows. */
    static void applyPillRipple(View view, int radiusDp) {
        applyCardRowRipple(view, radiusDp, radiusDp);
    }

    /** Applies a rounded tonal background with Material 3 ripple feedback (for chips/pills). */
    static void applyRoundedRipple(View view, int bgColor, int radiusDp) {
        if (view == null) return;
        Context context = view.getContext();
        int highlight = color(context, androidx.appcompat.R.attr.colorControlHighlight);
        view.setBackground(new RippleDrawable(
                ColorStateList.valueOf(highlight),
                rounded(context, bgColor, radiusDp),
                rounded(context, Color.WHITE, radiusDp)));
    }

    /** Builds a standard Material 3 modal bottom sheet header with 32x4dp drag handle and title. */
    static LinearLayout createSheetRoot(Context context, CharSequence titleText) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);

        View handle = new View(context);
        handle.setBackground(rounded(context,
                color(context, com.google.android.material.R.attr.colorOutlineVariant), 2));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(context, 32), dp(context, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.topMargin = dp(context, 14);
        handleLp.bottomMargin = dp(context, 10);
        root.addView(handle, handleLp);

        if (titleText != null && titleText.length() > 0) {
            TextView title = text(context, 0, 20, ON_SURFACE);
            title.setText(titleText);
            title.setTypeface(null, Typeface.BOLD);
            title.setPadding(dp(context, 24), dp(context, 2), dp(context, 24), dp(context, 12));
            ViewCompat.setAccessibilityHeading(title, true);
            root.addView(title, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return root;
    }

    /** Ensures every modal BottomSheetDialog has 28dp top corners, max width, and expanded state. */
    static void configureBottomSheet(com.google.android.material.bottomsheet.BottomSheetDialog dialog,
                                     Context context) {
        dialog.getBehavior().setMaxWidth(dp(context, 640));
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        dialog.setOnShowListener(ignored -> {
            View sheetFrame = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheetFrame != null) {
                sheetFrame.setBackground(roundedTop(context,
                        color(context, com.google.android.material.R.attr.colorSurfaceContainerLow), 28));
                sheetFrame.setClipToOutline(true);
            }
        });
    }

    static int color(Context context, int attr) {
        return MaterialColors.getColor(context, attr, Color.BLACK);
    }

    static LinearLayout column(Context context, int padding) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        int spacing = dp(context, padding);
        view.setPadding(spacing, spacing, spacing, spacing);
        return view;
    }

    static void add(LinearLayout parent, View view, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(parent.getContext(), gap);
        parent.addView(view, params);
    }

    static TextView text(Context context, int label, int size, int colorAttr) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(color(context, colorAttr));
        if (label != 0) {
            view.setText(label);
        }
        return view;
    }

    static TextView heading(Context context, int title) {
        TextView view = text(context, title, 28, ON_SURFACE);
        view.setTypeface(null, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(view, true);
        return view;
    }

    static TextView sectionHeading(Context context, int title) {
        TextView view = text(context, title, 14, androidx.appcompat.R.attr.colorPrimary);
        view.setTypeface(null, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(view, true);
        return view;
    }

    /**
     * Builds a standard Material 3 two-tier switch row: left column holds a 15sp title and optional
     * 13sp supporting text; right side holds the MaterialSwitch; entire row is clickable with ripple.
     */
    static LinearLayout switchRow(Context context, int titleRes, int detailRes, int titleColor,
                                  int detailColor, boolean initial, int switchId,
                                  java.util.function.Consumer<Boolean> onChanged,
                                  com.google.android.material.materialswitch.MaterialSwitch[] outSwitch) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPaddingRelative(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText(titleRes);
        title.setTextSize(15);
        title.setTextColor(titleColor);
        textCol.addView(title);
        if (detailRes != 0) {
            TextView detail = new TextView(context);
            detail.setText(detailRes);
            detail.setTextSize(13);
            detail.setTextColor(detailColor);
            LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            detailLp.topMargin = dp(context, 2);
            textCol.addView(detail, detailLp);
        }
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMarginEnd(dp(context, 12));
        row.addView(textCol, colLp);

        com.google.android.material.materialswitch.MaterialSwitch toggle =
                new com.google.android.material.materialswitch.MaterialSwitch(context);
        if (switchId != 0) {
            toggle.setId(switchId);
        }
        toggle.setMinHeight(dp(context, 48));
        toggle.setContentDescription(context.getString(titleRes));
        toggle.setChecked(initial);
        if (onChanged != null) {
            toggle.setOnCheckedChangeListener((button, checked) -> onChanged.accept(checked));
        }
        row.addView(toggle);
        row.setClickable(true);
        row.setFocusable(true);
        applyPillRipple(row, 12);
        row.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.toggle();
        });
        if (outSwitch != null && outSwitch.length > 0) {
            outSwitch[0] = toggle;
        }
        return row;
    }

    static MaterialButton button(Context context, int title, boolean outlined, Runnable action) {
        MaterialButton button = outlined ? new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle) : new MaterialButton(context);
        if (title != 0) {
            button.setText(title);
        }
        button.setAllCaps(false);
        button.setMinHeight(dp(context, 52));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    static MaterialButton iconButton(Context context, int title, int icon, boolean outlined, Runnable action) {
        MaterialButton button = button(context, title, outlined, action);
        button.setIconResource(icon);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        return button;
    }

    public static void addQaItem(LinearLayout parent, int iconRes, int questionRes, int answerRes, boolean first) {
        Context context = parent.getContext();
        int onSurface = color(context, ON_SURFACE);
        int onVariant = color(context, ON_VARIANT);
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

    static final class CenteredFrame extends FrameLayout {
        private final int maxWidth;
        private int widthPercent = 100;

        CenteredFrame(Context context, int maxWidth) {
            super(context);
            this.maxWidth = maxWidth;
        }

        void setContent(View view) {
            addView(view, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        }

        void setWidthPercent(int next) {
            if (next != widthPercent) {
                widthPercent = next;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int available = Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
            if (getChildCount() != 0 && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
                getChildAt(0).getLayoutParams().width = Math.min(maxWidth, available * widthPercent / 100);
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }
}
