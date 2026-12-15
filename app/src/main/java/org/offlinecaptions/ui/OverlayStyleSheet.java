package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.heading;
import static org.offlinecaptions.ui.Views.text;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import org.offlinecaptions.R;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.CaptionSettings.Appearance;
import org.offlinecaptions.settings.CaptionSettings.IntSetting;
import org.offlinecaptions.ui.Views.CenteredFrame;

@SuppressLint("ViewConstructor") // Built programmatically with SharedPreferences.
final class OverlayStyleSheet extends LinearLayout {
    private final SharedPreferences settings;
    private final Runnable onChanged;
    private final CenteredFrame previewFrame;
    private final LinearLayout previewBox;
    private final TextView preview;
    private final Button previewStop;

    OverlayStyleSheet(Context context, SharedPreferences settings, Runnable onChanged) {
        super(context);
        this.settings = settings;
        this.onChanged = onChanged;
        setOrientation(VERTICAL);

        MaterialSwitch showStop = new MaterialSwitch(context);
        showStop.setId(R.id.show_stop_switch);
        showStop.setText(R.string.show_stop);
        showStop.setTextSize(15);
        showStop.setMinHeight(dp(context, 48));
        showStop.setChecked(CaptionSettings.appearance(settings).showStopButton());
        showStop.setOnCheckedChangeListener((button, checked) -> {
            settings.edit().putBoolean(CaptionSettings.SHOW_STOP, checked).apply();
            refreshPreview();
            if (onChanged != null) onChanged.run();
        });

        add(this, text(context, R.string.preview_label, 13, ON_VARIANT), 0);
        previewFrame = new CenteredFrame(context, Integer.MAX_VALUE);
        previewFrame.setPadding(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10));
        previewFrame.setBackground(Views.rounded(context,
                color(context, com.google.android.material.R.attr.colorTertiaryContainer), 16));
        previewBox = new LinearLayout(context);
        previewBox.setOrientation(LinearLayout.HORIZONTAL);
        previewBox.setGravity(Gravity.CENTER_VERTICAL);
        previewBox.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        preview = text(context, R.string.preview_text, 20, ON_SURFACE);
        preview.setId(R.id.caption_preview);
        preview.setTextColor(Color.WHITE);
        preview.setShadowLayer(dp(context, 2), 0, dp(context, 1), Color.BLACK);
        preview.setGravity(Gravity.CENTER);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        previewBox.addView(preview, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        previewStop = new Button(context);
        previewStop.setAllCaps(false);
        previewStop.setText(R.string.overlay_stop);
        previewStop.setTextSize(13);
        previewStop.setTextColor(Color.WHITE);
        previewStop.setMinWidth(dp(context, 52));
        previewStop.setMinHeight(dp(context, 48));
        previewStop.setPadding(dp(context, 8), 0, dp(context, 8), 0);
        previewStop.setStateListAnimator(null);
        previewStop.setClickable(false);
        previewStop.setFocusable(false);
        previewStop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        previewStop.setBackground(Views.buttonBackground(context, 0x20ffffff, 0x33ffffff, 10));
        int buttonWidth = Math.max(dp(context, 52),
                (int) Math.ceil(previewStop.getPaint().measureText(previewStop.getText().toString()))
                        + dp(context, 16));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(buttonWidth, dp(context, 48));
        stopParams.leftMargin = dp(context, 6);
        previewBox.addView(previewStop, stopParams);
        previewFrame.setContent(previewBox);
        add(this, previewFrame, 6);

        slider(IntSetting.FONT_SIZE, R.string.size_label, R.string.size_value, R.id.font_size_slider);
        slider(IntSetting.WIDTH, R.string.width_label, R.string.percent_value, R.id.overlay_width_slider);
        slider(IntSetting.OPACITY, R.string.opacity_label, R.string.percent_value, R.id.overlay_opacity_slider);
        slider(IntSetting.LINES, R.string.lines_label, R.string.lines_value, R.id.overlay_lines_slider);
        add(this, showStop, 4);
        refreshPreview();
    }

    private void slider(IntSetting setting, int label, int format, int viewId) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = text(context, label, 15, ON_SURFACE);
        labelView.setLabelFor(viewId);
        row.addView(labelView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = text(context, 0, 13, ON_VARIANT);
        row.addView(value);
        add(this, row, 8);
        Slider slider = new Slider(context);
        slider.setId(viewId);
        slider.setContentDescription(context.getString(label));
        slider.setValueFrom(setting.min);
        slider.setValueTo(setting.max);
        slider.setStepSize(1);
        slider.setLabelFormatter(progress -> context.getString(format, (int) progress));
        int saved = setting.read(settings);
        slider.setValue(saved);
        value.setText(context.getString(format, saved));
        slider.addOnChangeListener((view, progress, fromUser) -> {
            value.setText(context.getString(format, (int) progress));
            if (fromUser) {
                settings.edit().putInt(setting.key, (int) progress).apply();
                refreshPreview();
                if (onChanged != null) onChanged.run();
            }
        });
        add(this, slider, 0);
    }

    void refreshPreview() {
        Context context = getContext();
        Appearance appearance = CaptionSettings.appearance(settings);
        previewFrame.setWidthPercent(appearance.widthPercent());
        preview.setTextSize(appearance.fontSize());
        preview.setMaxLines(appearance.maxLines());
        previewBox.setBackground(Views.rounded(context, Views.captionBackground(appearance.opacityPercent()), 8));
        previewStop.setVisibility(appearance.showStopButton() ? View.VISIBLE : View.GONE);
    }
}
