package org.offlinecaptions.ui.settings;

import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import org.offlinecaptions.R;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.CaptionSettings.Appearance;
import org.offlinecaptions.settings.CaptionSettings.IntSetting;
import org.offlinecaptions.ui.Views;

public final class SettingsScreen {
    private final Context context;
    private final SharedPreferences settings;
    private final ScrollView root;
    private final TextView status;
    private final MaterialButton actionButton;
    private final MaterialButton modelButton;
    private final MaterialButton importButton;
    private final TextView modelStatus;
    private final TextView preview;
    private final CenteredFrame previewFrame;

    public SettingsScreen(Context context, SharedPreferences settings, Runnable onAction,
                          Runnable onModel, Runnable onImport) {
        this.context = context;
        this.settings = settings;
        root = new ScrollView(context);
        root.setFillViewport(true);
        root.setClipToPadding(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets edges;
            if (Build.VERSION.SDK_INT >= 30) {
                edges = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            } else {
                edges = insets.getSystemWindowInsets();
            }
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
            return insets;
        });

        CenteredFrame page = new CenteredFrame(context, dp(context, 640));
        root.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout column = column(24);
        column.setId(R.id.settings_column);
        column.setPadding(dp(context, 24), dp(context, 24), dp(context, 24), dp(context, 24));
        page.setContent(column);

        TextView title = text(R.string.app_name, 30, com.google.android.material.R.attr.colorOnSurface);
        title.setTypeface(null, Typeface.BOLD);
        title.setAccessibilityHeading(true);
        add(column, title, 0);
        add(column, text(R.string.intro, 14, com.google.android.material.R.attr.colorOnSurfaceVariant), 8);

        status = text(R.string.status_off, 15, com.google.android.material.R.attr.colorOnSurfaceVariant);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(column, status, 20);

        actionButton = new MaterialButton(context);
        actionButton.setMinHeight(dp(context, 52));
        actionButton.setOnClickListener(view -> onAction.run());
        add(column, actionButton, 6);
        add(column, text(R.string.usage, 14, com.google.android.material.R.attr.colorOnSurfaceVariant), 8);

        TextView modelHeading = text(R.string.model_heading, 18, com.google.android.material.R.attr.colorOnSurface);
        modelHeading.setAccessibilityHeading(true);
        add(column, modelHeading, 18);
        modelButton = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        modelButton.setOnClickListener(view -> onModel.run());
        modelButton.setAllCaps(false);
        add(column, modelButton, 2);
        importButton = new MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        importButton.setText(R.string.model_import);
        importButton.setOnClickListener(view -> onImport.run());
        add(column, importButton, 2);
        modelStatus = text(0, 13, com.google.android.material.R.attr.colorOnSurfaceVariant);
        modelStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(column, modelStatus, 2);

        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainer));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setRadius(dp(context, 20));
        add(column, card, 24);
        LinearLayout controls = column(16);
        card.addView(controls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView heading = text(R.string.appearance_label, 20, com.google.android.material.R.attr.colorOnSurface);
        heading.setAccessibilityHeading(true);
        add(controls, heading, 0);

        previewFrame = new CenteredFrame(context, Integer.MAX_VALUE);
        previewFrame.setPadding(dp(context, 4), dp(context, 14), dp(context, 4), dp(context, 14));
        previewFrame.setBackground(Views.rounded(context,
                color(com.google.android.material.R.attr.colorTertiaryContainer), 16));
        preview = new TextView(context);
        preview.setId(R.id.caption_preview);
        preview.setText(R.string.preview_text);
        preview.setTextColor(Color.WHITE);
        preview.setShadowLayer(dp(context, 2), 0, dp(context, 1), Color.BLACK);
        preview.setGravity(Gravity.CENTER);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        previewFrame.setContent(preview);
        add(controls, text(R.string.preview_label, 13, com.google.android.material.R.attr.colorOnSurfaceVariant), 12);
        add(controls, previewFrame, 6);

        slider(controls, IntSetting.FONT_SIZE, R.string.size_label, R.string.size_value, R.id.font_size_slider);
        slider(controls, IntSetting.WIDTH, R.string.width_label, R.string.percent_value, R.id.overlay_width_slider);
        slider(controls, IntSetting.OPACITY, R.string.opacity_label, R.string.percent_value, R.id.overlay_opacity_slider);
        slider(controls, IntSetting.LINES, R.string.lines_label, R.string.lines_value, R.id.overlay_lines_slider);

        MaterialSwitch showStop = new MaterialSwitch(context);
        showStop.setId(R.id.show_stop_switch);
        showStop.setText(R.string.show_stop);
        showStop.setMinHeight(dp(context, 48));
        showStop.setChecked(CaptionSettings.appearance(settings).showStopButton());
        showStop.setOnCheckedChangeListener((button, checked) ->
                settings.edit().putBoolean(CaptionSettings.SHOW_STOP, checked).apply());
        add(controls, showStop, 12);
        add(controls, text(R.string.stop_hint, 13, com.google.android.material.R.attr.colorOnSurfaceVariant), 2);

        add(column, text(R.string.privacy, 14, com.google.android.material.R.attr.colorOnSurfaceVariant), 16);
        refreshPreview();
    }

    public View view() {
        return root;
    }

    public void renderStatus(int message, int action, boolean running) {
        status.setText(message);
        actionButton.setText(action);
        actionButton.setBackgroundTintList(ColorStateList.valueOf(color(running
                ? com.google.android.material.R.attr.colorSecondaryContainer
                : androidx.appcompat.R.attr.colorPrimary)));
        actionButton.setTextColor(color(running
                ? com.google.android.material.R.attr.colorOnSecondaryContainer
                : com.google.android.material.R.attr.colorOnPrimary));
    }

    public void renderModel(String selected, boolean canChoose, boolean canImport, CharSequence message) {
        modelButton.setText(selected);
        modelButton.setEnabled(canChoose);
        modelButton.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        importButton.setEnabled(canImport);
        modelStatus.setText(message);
        modelStatus.setVisibility(TextUtils.isEmpty(message) ? View.GONE : View.VISIBLE);
    }

    public void setCanStart(boolean enabled) {
        actionButton.setEnabled(enabled);
    }

    private void slider(LinearLayout parent, IntSetting setting, int label, int format, int viewId) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = text(label, 15, com.google.android.material.R.attr.colorOnSurface);
        labelView.setLabelFor(viewId);
        row.addView(labelView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = text(0, 13, com.google.android.material.R.attr.colorOnSurfaceVariant);
        row.addView(value);
        add(parent, row, 12);

        Slider slider = new Slider(context);
        slider.setId(viewId);
        slider.setContentDescription(context.getString(label));
        slider.setValueFrom(setting.min);
        slider.setValueTo(setting.max);
        slider.setStepSize(1);
        slider.setLabelFormatter(number -> context.getString(format, (int) number));
        int savedValue = setting.read(settings);
        slider.setValue(savedValue);
        value.setText(context.getString(format, savedValue));
        slider.addOnChangeListener((view, current, fromUser) -> {
            int next = Math.round(current);
            value.setText(context.getString(format, next));
            if (fromUser) {
                settings.edit().putInt(setting.key, next).apply();
                refreshPreview();
            }
        });
        add(parent, slider, 0);
    }

    private void refreshPreview() {
        Appearance appearance = CaptionSettings.appearance(settings);
        previewFrame.setWidthPercent(appearance.widthPercent());
        preview.setTextSize(appearance.fontSize());
        preview.setMaxLines(appearance.maxLines());
        preview.setBackground(Views.rounded(context, Views.captionBackground(appearance.opacityPercent()), 8));
    }

    private int color(int attr) {
        return MaterialColors.getColor(context, attr, Color.BLACK);
    }

    private TextView text(int label, int size, int colorAttr) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(color(colorAttr));
        if (label != 0) {
            view.setText(label);
        }
        return view;
    }

    private LinearLayout column(int padding) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        int spacing = dp(context, padding);
        view.setPadding(spacing, spacing, spacing, spacing);
        return view;
    }

    private void add(LinearLayout parent, View view, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, gap);
        parent.addView(view, params);
    }

    private static final class CenteredFrame extends FrameLayout {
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
