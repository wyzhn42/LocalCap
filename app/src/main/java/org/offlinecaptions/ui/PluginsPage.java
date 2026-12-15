package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.column;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.heading;
import static org.offlinecaptions.ui.Views.iconButton;
import static org.offlinecaptions.ui.Views.text;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.offlinecaptions.R;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.HardwareAcceleration;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

@SuppressLint("ViewConstructor") // Built programmatically with model callbacks.
final class PluginsPage extends LinearLayout {
    private final SharedPreferences settings;
    private final boolean accelerationSupported;
    private final Consumer<Boolean> onAccelerationChanged;
    private final Consumer<ModelPack> onSelect;
    private final Consumer<ModelPack> onDownloadPlugin;
    private final TextView modelHint;
    private final TextView modelStatus;
    private final MaterialButton importButton;
    private final LinearLayout modelList;
    private List<ModelLibrary.Option> renderedModels = Collections.emptyList();
    private String renderedSelection = "";
    private boolean renderedSelectable;

    PluginsPage(Context context, SharedPreferences settings, Runnable onDownload, Runnable onImport,
                Consumer<ModelPack> onSelect, Consumer<ModelPack> onDownloadPlugin,
                boolean accelerationSupported, Consumer<Boolean> onAccelerationChanged) {
        super(context);
        this.settings = settings;
        this.onSelect = onSelect;
        this.onDownloadPlugin = onDownloadPlugin;
        this.accelerationSupported = accelerationSupported;
        this.onAccelerationChanged = onAccelerationChanged;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        add(this, heading(context, R.string.plugin_heading), 0);
        MaterialButton release = iconButton(context, R.string.model_download,
                R.drawable.ic_action_external, true, onDownload);
        release.setId(R.id.model_download);
        add(this, release, 16);
        importButton = iconButton(context, R.string.model_import,
                R.drawable.ic_action_upload, false, onImport);
        importButton.setId(R.id.model_import);
        add(this, importButton, 8);
        modelHint = text(context, R.string.plugin_hint, 14, ON_VARIANT);
        add(this, modelHint, 8);
        modelStatus = text(context, 0, 14, ON_VARIANT);
        modelStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(this, modelStatus, 8);
        modelList = column(context, 0);
        add(this, modelList, 10);
    }

    void render(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                CharSequence message, boolean busy, boolean failure) {
        Context context = getContext();
        boolean any = options.stream().anyMatch(ModelLibrary.Option::available);
        modelHint.setVisibility(any ? View.GONE : View.VISIBLE);
        importButton.setEnabled(canChange);
        modelStatus.setText(message);
        int statusIcon = failure ? R.drawable.ic_state_error
                : busy ? R.drawable.ic_state_time : R.drawable.ic_state_check;
        int statusColor = failure ? androidx.appcompat.R.attr.colorError
                : busy ? ON_VARIANT : androidx.appcompat.R.attr.colorPrimary;
        modelStatus.setTextColor(color(context, statusColor));
        StatusMark.show(modelStatus, statusIcon, statusColor);
        modelStatus.setVisibility(TextUtils.isEmpty(message) ? View.GONE : View.VISIBLE);
        String selectedId = selected == null ? "" : selected.id();
        if (!options.equals(renderedModels) || !selectedId.equals(renderedSelection)
                || canChange != renderedSelectable) {
            renderModelRows(options, selectedId, canChange);
            renderedModels = options;
            renderedSelection = selectedId;
            renderedSelectable = canChange;
        }
    }

    private void renderModelRows(List<ModelLibrary.Option> options, String selected, boolean canChange) {
        Context context = getContext();
        modelList.removeAllViews();
        List<ModelLibrary.Option> ordered = new java.util.ArrayList<>(options);
        ordered.sort(java.util.Comparator.comparing(option ->
                !ModelLibrary.DEFAULT_SPEECH_ID.equals(option.pack().id())));
        for (ModelLibrary.Option option : ordered) {
            ModelPack pack = option.pack();
            boolean selectedNow = pack.id().equals(selected);
            MaterialCardView card = new MaterialCardView(context);
            card.setRadius(dp(context, 20));
            card.setStrokeWidth(0);
            card.setCardElevation(0);
            card.setCardBackgroundColor(color(context, selectedNow
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainer));
            LinearLayout contents = column(context, 16);
            card.addView(contents, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(context, 0, 18, ON_SURFACE);
            name.setText(modelName(context, pack));
            name.setTypeface(null, Typeface.BOLD);
            name.setAccessibilityHeading(true);
            header.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            int stateText = selectedNow ? R.string.plugin_active : option.bundled() ? R.string.plugin_bundled
                    : option.installed() ? R.string.plugin_installed : R.string.plugin_not_installed;
            int stateIcon = selectedNow ? R.drawable.ic_state_play : option.available()
                    ? R.drawable.ic_state_check : R.drawable.ic_action_download;
            int badgeBg = selectedNow ? color(context, com.google.android.material.R.attr.colorPrimaryContainer)
                    : option.available() ? color(context, com.google.android.material.R.attr.colorSecondaryContainer)
                    : color(context, com.google.android.material.R.attr.colorSurfaceVariant);
            int badgeFg = selectedNow ? color(context, com.google.android.material.R.attr.colorOnPrimaryContainer)
                    : option.available() ? color(context, com.google.android.material.R.attr.colorOnSecondaryContainer)
                    : color(context, ON_VARIANT);
            LinearLayout.LayoutParams statusBadgeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            statusBadgeParams.setMarginStart(dp(context, 8));
            header.addView(badge(context, context.getString(stateText), stateIcon, badgeBg, badgeFg), statusBadgeParams);
            add(contents, header, 0);

            LinearLayout metaRow = new LinearLayout(context);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            int metaBg = color(context, selectedNow
                    ? com.google.android.material.R.attr.colorSurfaceContainerLowest
                    : com.google.android.material.R.attr.colorSurfaceVariant);
            int metaFg = color(context, ON_VARIANT);
            metaRow.addView(badge(context, context.getString(R.string.plugin_version_badge, pack.version()),
                    0, metaBg, metaFg));
            LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sizeParams.setMarginStart(dp(context, 8));
            metaRow.addView(badge(context, context.getString(R.string.plugin_size_badge,
                    Math.round(pack.bytes() / 1048576.0)), 0, metaBg, metaFg), sizeParams);
            add(contents, metaRow, 8);

            TextView detail = text(context, switch (pack.engine()) {
                case "nemotron" -> R.string.plugin_nemotron_detail;
                case "whisper" -> R.string.plugin_whisper_detail;
                case "qwen" -> R.string.plugin_qwen_detail;
                case "llama-cpp" -> R.string.plugin_qwen_llm_detail;
                default -> R.string.plugin_asr_detail;
            }, 14, ON_VARIANT);
            detail.setLineSpacing(dp(context, 3), 1.0f);
            add(contents, detail, 10);

            if ("qwen".equals(pack.engine())) {
                add(contents, callout(context, R.string.plugin_qwen_live_warning), 10);
            }
            if (option.available()) {
                addPluginInferenceOptions(contents, pack.engine());
            }
            if (pack.kind() == ModelPack.PluginKind.LLM_POST_PROCESS) {
                if (option.available()) {
                    add(contents, text(context, R.string.plugin_llm_ready, 13, ON_VARIANT), 10);
                } else {
                    add(contents, iconButton(context, R.string.plugin_download_zip, R.drawable.ic_action_download,
                            true, () -> onDownloadPlugin.accept(pack)), 12);
                }
            } else if (option.available() && !selectedNow) {
                MaterialButton use = iconButton(context, R.string.plugin_use, R.drawable.ic_state_play,
                        true, () -> onSelect.accept(pack));
                use.setEnabled(canChange);
                add(contents, use, 12);
            } else if (!option.available()) {
                add(contents, iconButton(context, R.string.plugin_download_zip, R.drawable.ic_action_download,
                        true, () -> onDownloadPlugin.accept(pack)), 12);
            }
            add(modelList, card, 12);
        }
    }

    private static LinearLayout badge(Context context, CharSequence text, int iconRes, int bgColor, int fgColor) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
        pill.setBackground(Views.rounded(context, bgColor, 8));
        if (iconRes != 0) {
            ImageView icon = new ImageView(context);
            icon.setImageResource(iconRes);
            icon.setColorFilter(fgColor);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(context, 14), dp(context, 14));
            iconParams.setMarginEnd(dp(context, 4));
            pill.addView(icon, iconParams);
        }
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(12);
        label.setTextColor(fgColor);
        label.setTypeface(null, Typeface.BOLD);
        pill.addView(label);
        return pill;
    }

    private static LinearLayout callout(Context context, int textRes) {
        int bg = color(context, com.google.android.material.R.attr.colorErrorContainer);
        int fg = color(context, com.google.android.material.R.attr.colorOnErrorContainer);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        box.setBackground(Views.rounded(context, bg, 12));
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_about);
        icon.setColorFilter(fg);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(context, 16), dp(context, 16));
        iconParams.setMarginEnd(dp(context, 8));
        box.addView(icon, iconParams);
        TextView label = new TextView(context);
        label.setText(textRes);
        label.setTextSize(13);
        label.setTextColor(fg);
        box.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return box;
    }

    private void addPluginInferenceOptions(LinearLayout contents, String engine) {
        Context context = getContext();
        if ("whisper".equals(engine)) {
            add(contents, new MaterialDivider(context), 12);

            boolean nnapiOn = accelerationSupported && HardwareAcceleration.enabled(context);
            MaterialSwitch tryNnapi = new MaterialSwitch(context);
            tryNnapi.setText(R.string.inference_try_nnapi);
            tryNnapi.setTextSize(15);
            tryNnapi.setMinHeight(dp(context, 48));
            tryNnapi.setChecked(nnapiOn);
            tryNnapi.setEnabled(accelerationSupported);
            add(contents, tryNnapi, 8);
            add(contents, text(context, accelerationSupported ? R.string.inference_nnapi_support
                    : R.string.acceleration_detail_runtime, 13, ON_VARIANT), 2);

            MaterialSwitch nnapiFp16 = new MaterialSwitch(context);
            nnapiFp16.setText(R.string.inference_nnapi_fp16);
            nnapiFp16.setTextSize(15);
            nnapiFp16.setMinHeight(dp(context, 48));
            nnapiFp16.setChecked(accelerationSupported && HardwareAcceleration.fp16Enabled(context));
            nnapiFp16.setEnabled(nnapiOn);
            add(contents, nnapiFp16, 8);
            add(contents, text(context, R.string.inference_nnapi_fp16_detail, 13, ON_VARIANT), 2);

            if (accelerationSupported) {
                tryNnapi.setOnCheckedChangeListener((button, checked) -> {
                    nnapiFp16.setEnabled(checked);
                    onAccelerationChanged.accept(checked);
                });
                nnapiFp16.setOnCheckedChangeListener((button, checked) -> {
                    HardwareAcceleration.setFp16Enabled(context, checked);
                    onAccelerationChanged.accept(HardwareAcceleration.enabled(context));
                });
            }
        } else if ("nemotron".equals(engine)) {
            add(contents, new MaterialDivider(context), 12);

            MaterialSwitch tuneNemotron = new MaterialSwitch(context);
            tuneNemotron.setText(R.string.inference_nemotron_tuning);
            tuneNemotron.setTextSize(15);
            tuneNemotron.setMinHeight(dp(context, 48));
            tuneNemotron.setChecked(settings.getBoolean(CaptionSettings.NEMOTRON_CPU_TUNING, false));
            tuneNemotron.setOnCheckedChangeListener((button, checked) -> {
                settings.edit().putBoolean(CaptionSettings.NEMOTRON_CPU_TUNING, checked).apply();
                onAccelerationChanged.accept(HardwareAcceleration.enabled(context));
            });
            add(contents, tuneNemotron, 8);
            add(contents, text(context, R.string.inference_nemotron_detail, 13, ON_VARIANT), 2);
        }
    }

    static CharSequence modelName(Context context, ModelPack pack) {
        return switch (pack.id()) {
            case "whisper-en-v1" -> context.getText(R.string.model_whisper);
            case "nemotron-en-v1" -> context.getText(R.string.model_nemotron);
            case "qwen-asr-v1" -> context.getText(R.string.model_qwen);
            default -> pack.name();
        };
    }
}
