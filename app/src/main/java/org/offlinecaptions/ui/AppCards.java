package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;

/**
 * Centralized Material 3 (Material You) card factory and design token registry.
 *
 * <p>All cards across Live Captions, File Subtitles, Plugins, Settings, and sheets must be created
 * through this class so corner radii, surfaces, dividers, press feedback, and transient reveal
 * transitions remain strictly uniform across the app.
 */
final class AppCards {
    /** Hero primary action card on Live Captions. */
    static final int RADIUS_HERO_HOME = 28;
    /** Hero dual-column cards (Input/Output) and active batch summary card on File Subtitles. */
    static final int RADIUS_HERO_SUB = 24;
    /** Unified corner radius for all standard, grouped, plugin, and top-level notice/update cards. */
    static final int RADIUS_STANDARD = 20;
    /** Inner facing corner radius for M3 Expressive segmented card groups. */
    static final int RADIUS_SEGMENT_INNER = 6;
    /** Gap between segments in an M3 Expressive segmented card group. */
    static final int SEGMENT_GAP_DP = 3;
    /** Corner radius for embedded metric tiles inside a standard card. */
    static final int RADIUS_NESTED_TILE = 14;
    /** Concentric inner corner radius for non-fatal callout boxes nested inside 20dp cards. */
    static final int RADIUS_CALLOUT = 12;

    private AppCards() {}

    /** Creates a hero card (28dp home primary or 24dp file hero/summary), zero stroke/elevation. */
    static MaterialCardView hero(Context context, int radiusDp, int bgAttr, boolean clickable) {
        MaterialCardView card = base(context, bgAttr);
        card.setRadius(dp(context, radiusDp));
        if (clickable) {
            makeInteractive(card);
        }
        return card;
    }

    /** Creates a standard 20dp surfaceContainer card (zero stroke, zero elevation). */
    static MaterialCardView standard(Context context) {
        return standard(context, com.google.android.material.R.attr.colorSurfaceContainer);
    }

    /** Creates a standard 20dp card with an explicit Material 3 surface/container color attribute. */
    static MaterialCardView standard(Context context, int bgAttr) {
        MaterialCardView card = base(context, bgAttr);
        card.setRadius(dp(context, RADIUS_STANDARD));
        return card;
    }

    /** Creates a standalone clickable 20dp card with unified Material 3 press scale feedback. */
    static MaterialCardView clickableStandard(Context context) {
        return clickableStandard(context, com.google.android.material.R.attr.colorSurfaceContainer);
    }

    /** Creates a standalone clickable 20dp card with custom surface attribute and press feedback. */
    static MaterialCardView clickableStandard(Context context, int bgAttr) {
        MaterialCardView card = standard(context, bgAttr);
        makeInteractive(card);
        return card;
    }

    /** Creates a top-level notice or update banner card (unified 20dp radius, zero stroke). */
    static MaterialCardView notice(Context context, int bgAttr, boolean clickable) {
        MaterialCardView card = standard(context, bgAttr);
        if (clickable) {
            makeInteractive(card);
        }
        return card;
    }

    /** Creates the top segment of an M3 Expressive segmented card pair (20dp outer, 6dp inner). */
    static MaterialCardView segmentedTop(Context context, int bgAttr, boolean clickable) {
        MaterialCardView card = base(context, bgAttr);
        float outer = dp(context, RADIUS_STANDARD);
        float inner = dp(context, RADIUS_SEGMENT_INNER);
        card.setShapeAppearanceModel(ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, outer)
                .setTopRightCorner(CornerFamily.ROUNDED, outer)
                .setBottomLeftCorner(CornerFamily.ROUNDED, inner)
                .setBottomRightCorner(CornerFamily.ROUNDED, inner)
                .build());
        if (clickable) {
            makeInteractive(card);
        }
        return card;
    }

    /** Creates the bottom segment of an M3 Expressive segmented card pair (6dp inner, 20dp outer). */
    static MaterialCardView segmentedBottom(Context context, int bgAttr, boolean clickable) {
        MaterialCardView card = base(context, bgAttr);
        float outer = dp(context, RADIUS_STANDARD);
        float inner = dp(context, RADIUS_SEGMENT_INNER);
        card.setShapeAppearanceModel(ShapeAppearanceModel.builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, inner)
                .setTopRightCorner(CornerFamily.ROUNDED, inner)
                .setBottomLeftCorner(CornerFamily.ROUNDED, outer)
                .setBottomRightCorner(CornerFamily.ROUNDED, outer)
                .build());
        if (clickable) {
            makeInteractive(card);
        }
        return card;
    }

    /** Standard soft hairline divider for multi-row grouped cards and two-zone plugin cards. */
    static MaterialDivider divider(Context context, int insetDp) {
        return divider(context, insetDp,
                ColorUtils.setAlphaComponent(
                        color(context, com.google.android.material.R.attr.colorOutlineVariant), 160));
    }

    /** Soft hairline divider with an explicit color (e.g. tinted for active container cards). */
    static MaterialDivider divider(Context context, int insetDp, int dividerColor) {
        MaterialDivider divider = new MaterialDivider(context);
        divider.setDividerThickness(dp(context, 1));
        divider.setDividerInsetStart(dp(context, insetDp));
        divider.setDividerInsetEnd(dp(context, insetDp));
        divider.setDividerColor(dividerColor);
        return divider;
    }

    /** Concentric 12dp non-fatal callout box nested inside a 20dp card. */
    static LinearLayout callout(Context context, int textRes) {
        int bg = color(context, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        int fg = color(context, ON_VARIANT);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        box.setBackground(Views.rounded(context, bg, RADIUS_CALLOUT));
        ImageView icon = AppIcons.create(context, AppIcons.INFO, fg);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(context, 16), dp(context, 16));
        iconParams.setMarginEnd(dp(context, 8));
        box.addView(icon, iconParams);
        TextView label = new TextView(context);
        label.setText(textRes);
        label.setTextSize(13);
        label.setTextColor(fg);
        box.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return box;
    }

    /** Concentric 12dp error-toned callout container for actual failed states nested inside hero or standard cards. */
    static LinearLayout errorCallout(Context context) {
        int bg = color(context, com.google.android.material.R.attr.colorErrorContainer);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        box.setBackground(Views.rounded(context, bg, RADIUS_CALLOUT));
        return box;
    }

    /** Marks a standalone clickable card interactive with uniform press scale feedback. */
    static void makeInteractive(MaterialCardView card) {
        card.setClickable(true);
        card.setFocusable(true);
        UiMotion.attachPressFeedback(card);
    }

    private static MaterialCardView base(Context context, int bgAttr) {
        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(color(context, bgAttr));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        return card;
    }
}
