package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import org.offlinecaptions.CaptionTileService;
import org.offlinecaptions.R;

import java.util.Date;

/**
 * Material 3 modal bottom sheet previewing the LocalCap Quick Settings tile inside a
 * pixel-accurate AOSP dark Quick Settings shade (Android 16 M3 Expressive active tile morph),
 * adapting dynamically to the user's Material You wallpaper palette and app language.
 */
final class QuickSettingsTileSheet {
    private static final int SHADE_BG = 0xFF141812;
    private static final int SHADE_RIM = 0x12FFFFFF;
    private static final int TILE_INACTIVE_BG = 0xFF262A24;
    private static final int SHADE_ON_DARK = 0xFFE3E5DF;
    private static final int SHADE_ON_DARK_MUTED = 0xFFA6ACA1;
    private static final int SHADE_UTIL_ICON = 0xFFC6CBC1;

    private QuickSettingsTileSheet() {}

    static void show(Context context) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = Views.createSheetRoot(context, context.getString(R.string.qs_tile_add_title));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 20), dp(context, 2), dp(context, 20), dp(context, 24));

        content.addView(buildAospShadePreview(context), matchWrap());

        TextView desc = Views.text(context, R.string.qs_tile_sheet_desc, 14, ON_VARIANT);
        desc.setLineSpacing(dp(context, 2), 1.0f);
        LinearLayout.LayoutParams descLp = matchWrap();
        descLp.topMargin = dp(context, 14);
        descLp.bottomMargin = dp(context, 16);
        descLp.setMarginStart(dp(context, 2));
        descLp.setMarginEnd(dp(context, 2));
        content.addView(desc, descLp);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton cancelBtn = Views.button(context, android.R.string.cancel, true, dialog::dismiss);
        cancelBtn.setMinHeight(dp(context, 48));
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cancelLp.setMarginEnd(dp(context, 10));
        actions.addView(cancelBtn, cancelLp);

        MaterialButton addBtn = Views.button(context, R.string.qs_tile_sheet_confirm, false, () -> {
            dialog.dismiss();
            CaptionTileService.requestAddTile(context);
        });
        addBtn.setMinHeight(dp(context, 48));
        actions.addView(addBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(actions, matchWrap());

        root.addView(content, matchWrap());
        dialog.setContentView(root);
        Views.configureBottomSheet(dialog, context);
        dialog.show();
    }

    private static View buildAospShadePreview(Context context) {
        boolean night = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        // Real AOSP Quick Settings shade is always dark; use light pastel dynamic accent + dark ink.
        int activeTileBg = color(context, night
                ? androidx.appcompat.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorPrimaryContainer);
        int activeTileFg = color(context, night
                ? com.google.android.material.R.attr.colorOnPrimary
                : com.google.android.material.R.attr.colorOnPrimaryContainer);
        int activeTileSub = androidx.core.graphics.ColorUtils.setAlphaComponent(activeTileFg, 204);

        LinearLayout shade = new LinearLayout(context);
        shade.setOrientation(LinearLayout.VERTICAL);
        shade.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        GradientDrawable shadeBg = new GradientDrawable();
        shadeBg.setColor(SHADE_BG);
        shadeBg.setCornerRadius(dp(context, 24));
        shadeBg.setStroke(dp(context, 1), SHADE_RIM);
        shade.setBackground(shadeBg);
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        // 1. Authentic AOSP status bar inside Quick Settings shade
        LinearLayout statusBar = new LinearLayout(context);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setGravity(Gravity.CENTER_VERTICAL);
        statusBar.setPadding(dp(context, 4), 0, dp(context, 4), dp(context, 11));

        TextView timeView = new TextView(context);
        timeView.setText(DateFormat.getTimeFormat(context).format(new Date()));
        timeView.setTextSize(12.5f);
        timeView.setTextColor(SHADE_ON_DARK);
        timeView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        timeView.setFontFeatureSettings("tnum");
        statusBar.addView(timeView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView fiveG = new TextView(context);
        fiveG.setText("5G");
        fiveG.setTextSize(10.5f);
        fiveG.setTextColor(SHADE_ON_DARK);
        fiveG.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        statusBar.addView(fiveG);

        StatusIconsView sysIcons = new StatusIconsView(context);
        LinearLayout.LayoutParams iconsLp = new LinearLayout.LayoutParams(dp(context, 52), dp(context, 12));
        iconsLp.setMarginStart(dp(context, 5));
        iconsLp.setMarginEnd(dp(context, 5));
        statusBar.addView(sysIcons, iconsLp);

        TextView batteryPct = new TextView(context);
        batteryPct.setText("92%");
        batteryPct.setTextSize(11f);
        batteryPct.setTextColor(SHADE_ON_DARK);
        batteryPct.setFontFeatureSettings("tnum");
        statusBar.addView(batteryPct);
        shade.addView(statusBar, matchWrap());

        // 2. Authentic AOSP brightness slider pill
        FrameLayout brightTrack = new FrameLayout(context);
        brightTrack.setBackground(Views.rounded(context, TILE_INACTIVE_BG, 20));
        LinearLayout brightFillRow = new LinearLayout(context);
        brightFillRow.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout brightFill = new FrameLayout(context);
        brightFill.setBackground(Views.rounded(context, activeTileBg, 20));
        GlyphView sun = new GlyphView(context, GlyphView.SUN, activeTileFg);
        FrameLayout.LayoutParams sunLp = new FrameLayout.LayoutParams(dp(context, 18), dp(context, 18));
        sunLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        sunLp.setMarginEnd(dp(context, 12));
        brightFill.addView(sun, sunLp);
        brightFillRow.addView(brightFill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.68f));
        brightFillRow.addView(new View(context), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.32f));
        brightTrack.addView(brightFillRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams brightLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 38));
        brightLp.bottomMargin = dp(context, 11);
        shade.addView(brightTrack, brightLp);

        // 3. Authentic 2x2 AOSP QS tiles (M3 Expressive: inactive 31dp pill, active 18dp rounded-rect)
        LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        View tileBt = buildInactiveTile(context, GlyphView.BLUETOOTH,
                R.string.qs_preview_bluetooth, R.string.qs_tile_state_off, true);
        LinearLayout.LayoutParams leftLp1 = new LinearLayout.LayoutParams(0, dp(context, 60), 1f);
        leftLp1.setMarginEnd(dp(context, 9));
        row1.addView(tileBt, leftLp1);
        View tileCap = buildActiveLocalCapTile(context, activeTileBg, activeTileFg, activeTileSub);
        row1.addView(tileCap, new LinearLayout.LayoutParams(0, dp(context, 60), 1f));
        LinearLayout.LayoutParams row1Lp = matchWrap();
        row1Lp.bottomMargin = dp(context, 9);
        shade.addView(row1, row1Lp);

        LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        View tileDnd = buildInactiveTile(context, GlyphView.DND,
                R.string.qs_preview_dnd, R.string.qs_tile_state_off, false);
        LinearLayout.LayoutParams leftLp2 = new LinearLayout.LayoutParams(0, dp(context, 60), 1f);
        leftLp2.setMarginEnd(dp(context, 9));
        row2.addView(tileDnd, leftLp2);
        View tileTorch = buildInactiveTile(context, GlyphView.TORCH,
                R.string.qs_preview_flashlight, R.string.qs_tile_state_off, false);
        row2.addView(tileTorch, new LinearLayout.LayoutParams(0, dp(context, 60), 1f));
        shade.addView(row2, matchWrap());

        // 4. Page indicator dots + bottom utility icons
        FrameLayout footer = new FrameLayout(context);
        LinearLayout dots = new LinearLayout(context);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        View dot1 = new View(context);
        dot1.setBackground(Views.rounded(context, SHADE_ON_DARK, 3));
        LinearLayout.LayoutParams d1 = new LinearLayout.LayoutParams(dp(context, 5), dp(context, 5));
        d1.setMarginEnd(dp(context, 5));
        dots.addView(dot1, d1);
        View dot2 = new View(context);
        dot2.setBackground(Views.rounded(context, 0x4DE3E5DF, 3));
        dots.addView(dot2, new LinearLayout.LayoutParams(dp(context, 5), dp(context, 5)));
        FrameLayout.LayoutParams dotsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotsLp.gravity = Gravity.CENTER;
        footer.addView(dots, dotsLp);

        LinearLayout utils = new LinearLayout(context);
        utils.setOrientation(LinearLayout.HORIZONTAL);
        utils.setGravity(Gravity.CENTER_VERTICAL);
        utils.addView(utilCircle(context, GlyphView.EDIT), utilLp(context, true));
        utils.addView(utilCircle(context, GlyphView.GEAR), utilLp(context, true));
        utils.addView(utilCircle(context, GlyphView.POWER), utilLp(context, false));
        FrameLayout.LayoutParams utilsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        utilsLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        footer.addView(utils, utilsLp);

        LinearLayout.LayoutParams footerLp = matchWrap();
        footerLp.topMargin = dp(context, 11);
        footerLp.setMarginStart(dp(context, 4));
        footerLp.setMarginEnd(dp(context, 4));
        shade.addView(footer, footerLp);

        return shade;
    }

    private static View buildActiveLocalCapTile(Context context, int bgColor, int fgColor, int subColor) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPaddingRelative(dp(context, 13), 0, dp(context, 12), 0);
        // Android 16 M3 Expressive active morph: 18dp rounded rectangle vs 30dp inactive pill
        tile.setBackground(Views.rounded(context, bgColor, 18));

        ImageView icon = AppIcons.create(context, AppIcons.QS_LIVE_CAPTIONS, fgColor);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
        iconLp.setMarginEnd(dp(context, 10));
        tile.addView(icon, iconLp);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText(R.string.tab_captions);
        title.setTextSize(13f);
        title.setTextColor(fgColor);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);

        TextView sub = new TextView(context);
        sub.setText(R.string.qs_tile_state_on);
        sub.setTextSize(11.5f);
        sub.setTextColor(subColor);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(sub);

        tile.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return tile;
    }

    private static View buildInactiveTile(Context context, int glyphKind, int titleRes, int subRes,
                                          boolean hasChevron) {
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPaddingRelative(dp(context, 13), 0, dp(context, 11), 0);
        tile.setBackground(Views.rounded(context, TILE_INACTIVE_BG, 30));

        GlyphView icon = new GlyphView(context, glyphKind, SHADE_ON_DARK);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(context, 19), dp(context, 19));
        iconLp.setMarginEnd(dp(context, 10));
        tile.addView(icon, iconLp);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText(titleRes);
        title.setTextSize(13f);
        title.setTextColor(SHADE_ON_DARK);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);

        TextView sub = new TextView(context);
        sub.setText(subRes);
        sub.setTextSize(11.5f);
        sub.setTextColor(SHADE_ON_DARK_MUTED);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(sub);
        tile.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (hasChevron) {
            ImageView chev = AppIcons.create(context, AppIcons.CHEVRON, SHADE_ON_DARK_MUTED);
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(context, 14), dp(context, 14));
            chevLp.setMarginStart(dp(context, 2));
            tile.addView(chev, chevLp);
        }
        return tile;
    }

    private static View utilCircle(Context context, int glyphKind) {
        FrameLayout circle = new FrameLayout(context);
        circle.setBackground(Views.rounded(context, TILE_INACTIVE_BG, 12));
        GlyphView icon = new GlyphView(context, glyphKind, SHADE_UTIL_ICON);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(context, 12), dp(context, 12));
        lp.gravity = Gravity.CENTER;
        circle.addView(icon, lp);
        return circle;
    }

    private static LinearLayout.LayoutParams utilLp(Context context, boolean endGap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 24), dp(context, 24));
        if (endGap) lp.setMarginEnd(dp(context, 6));
        return lp;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /** Draws crisp AOSP status bar icons (4-bar signal + Wi-Fi arcs + horizontal battery). */
    private static final class StatusIconsView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        StatusIconsView(Context context) {
            super(context);
            fill.setColor(SHADE_ON_DARK);
            fill.setStyle(Paint.Style.FILL);
            stroke.setColor(SHADE_ON_DARK);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float h = getHeight();
            float w = getWidth();
            float unit = h / 12f;

            // 4-bar cellular signal (left 0..14u)
            float barW = unit * 2.1f;
            float[] heights = { 3.5f, 6f, 8.5f, 11f };
            for (int i = 0; i < 4; i++) {
                float x = i * unit * 3.1f;
                float bh = heights[i] * unit;
                rect.set(x, h - bh, x + barW, h);
                canvas.drawRoundRect(rect, unit * 0.6f, unit * 0.6f, fill);
            }

            // Wi-Fi arcs (middle)
            float wifiCx = w * 0.45f;
            float wifiCy = h * 0.88f;
            canvas.drawCircle(wifiCx, wifiCy - unit * 0.5f, unit * 1.15f, fill);
            stroke.setStrokeWidth(unit * 1.45f);
            for (float r : new float[] { 4.2f, 7.6f }) {
                float rr = r * unit;
                rect.set(wifiCx - rr, wifiCy - rr, wifiCx + rr, wifiCy + rr);
                canvas.drawArc(rect, -135f, 90f, false, stroke);
            }

            // Horizontal AOSP battery (right)
            float bx = w - unit * 19.5f;
            float by = unit * 1.6f;
            float bw = unit * 16.5f;
            float bh = unit * 8.8f;
            stroke.setStrokeWidth(unit * 1.2f);
            rect.set(bx, by, bx + bw, by + bh);
            canvas.drawRoundRect(rect, unit * 2.0f, unit * 2.0f, stroke);
            rect.set(bx + unit * 1.9f, by + unit * 1.9f, bx + bw * 0.78f, by + bh - unit * 1.9f);
            canvas.drawRoundRect(rect, unit * 0.8f, unit * 0.8f, fill);
            rect.set(bx + bw + unit * 0.8f, by + bh * 0.28f, bx + bw + unit * 2.2f, by + bh * 0.72f);
            canvas.drawRoundRect(rect, unit * 0.6f, unit * 0.6f, fill);
        }
    }

    /** Crisp vector-drawn AOSP Quick Settings glyphs without bloating drawable resources. */
    private static final class GlyphView extends View {
        static final int SUN = 0;
        static final int BLUETOOTH = 1;
        static final int DND = 2;
        static final int TORCH = 3;
        static final int EDIT = 4;
        static final int GEAR = 5;
        static final int POWER = 6;

        private final int kind;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        GlyphView(Context context, int kind, int color) {
            super(context);
            this.kind = kind;
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight());
            if (s <= 0) return;
            float u = s / 24f;
            stroke.setStrokeWidth(u * 2.0f);
            switch (kind) {
                case SUN -> {
                    canvas.drawCircle(12 * u, 12 * u, 4.2f * u, fill);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI * 2.0 * i / 8.0;
                        float x1 = (float) (12 + Math.cos(a) * 7.2) * u;
                        float y1 = (float) (12 + Math.sin(a) * 7.2) * u;
                        float x2 = (float) (12 + Math.cos(a) * 9.8) * u;
                        float y2 = (float) (12 + Math.sin(a) * 9.8) * u;
                        canvas.drawLine(x1, y1, x2, y2, stroke);
                    }
                }
                case BLUETOOTH -> {
                    path.reset();
                    path.moveTo(7 * u, 7.5f * u);
                    path.lineTo(17 * u, 16.5f * u);
                    path.lineTo(12 * u, 21 * u);
                    path.lineTo(12 * u, 3 * u);
                    path.lineTo(17 * u, 7.5f * u);
                    path.lineTo(7 * u, 16.5f * u);
                    canvas.drawPath(path, stroke);
                }
                case DND -> {
                    canvas.drawCircle(12 * u, 12 * u, 8.5f * u, stroke);
                    canvas.drawLine(8 * u, 12 * u, 16 * u, 12 * u, stroke);
                }
                case TORCH -> {
                    path.reset();
                    path.moveTo(8 * u, 3 * u);
                    path.lineTo(16 * u, 3 * u);
                    path.lineTo(16 * u, 6.5f * u);
                    path.lineTo(14.5f * u, 9 * u);
                    path.lineTo(14.5f * u, 21 * u);
                    path.lineTo(9.5f * u, 21 * u);
                    path.lineTo(9.5f * u, 9 * u);
                    path.lineTo(8 * u, 6.5f * u);
                    path.close();
                    canvas.drawPath(path, stroke);
                    canvas.drawCircle(12 * u, 12.5f * u, 1.3f * u, fill);
                }
                case EDIT -> {
                    stroke.setStrokeWidth(u * 2.2f);
                    canvas.drawLine(5 * u, 19 * u, 17 * u, 7 * u, stroke);
                    canvas.drawLine(14.5f * u, 4.5f * u, 19.5f * u, 9.5f * u, stroke);
                }
                case GEAR -> {
                    stroke.setStrokeWidth(u * 2.2f);
                    canvas.drawCircle(12 * u, 12 * u, 4.2f * u, stroke);
                    for (int i = 0; i < 6; i++) {
                        double a = Math.PI * 2.0 * i / 6.0;
                        float x1 = (float) (12 + Math.cos(a) * 6.5) * u;
                        float y1 = (float) (12 + Math.sin(a) * 6.5) * u;
                        float x2 = (float) (12 + Math.cos(a) * 9.5) * u;
                        float y2 = (float) (12 + Math.sin(a) * 9.5) * u;
                        canvas.drawLine(x1, y1, x2, y2, stroke);
                    }
                }
                case POWER -> {
                    stroke.setStrokeWidth(u * 2.2f);
                    canvas.drawLine(12 * u, 3.5f * u, 12 * u, 11.5f * u, stroke);
                    rect.set(5 * u, 5.5f * u, 19 * u, 19.5f * u);
                    canvas.drawArc(rect, -55f, 290f, false, stroke);
                }
                default -> { }
            }
        }
    }
}
