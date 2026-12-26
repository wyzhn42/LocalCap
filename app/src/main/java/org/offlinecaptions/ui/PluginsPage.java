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
import android.graphics.drawable.GradientDrawable;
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
import com.google.android.material.progressindicator.CircularProgressIndicator;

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
    private final MaterialButton importButton;
    private final MaterialCardView statusCard;
    private final CircularProgressIndicator statusSpinner;
    private final ImageView statusIcon;
    private final TextView modelStatus;
    private final LinearLayout modelList;
    private List<ModelLibrary.Option> renderedModels = Collections.emptyList();
    private String renderedSelection = "";
    private boolean renderedSelectable;
    private boolean lastStatusVisible;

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

        // Side-by-side top actions: primary Import + outlined Download
        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(HORIZONTAL);
        importButton = iconButton(context, R.string.model_import,
                R.drawable.ic_action_upload, false, onImport);
        importButton.setId(R.id.model_import);
        importButton.setSingleLine(true);
        importButton.setEllipsize(TextUtils.TruncateAt.END);
        importButton.setIconPadding(dp(context, 6));
        importButton.setPadding(dp(context, 12), importButton.getPaddingTop(),
                dp(context, 12), importButton.getPaddingBottom());
        LayoutParams importLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        importLp.setMarginEnd(dp(context, 8));
        actionRow.addView(importButton, importLp);

        MaterialButton release = iconButton(context, R.string.model_download,
                R.drawable.ic_action_external, true, onDownload);
        release.setId(R.id.model_download);
        release.setSingleLine(true);
        release.setEllipsize(TextUtils.TruncateAt.END);
        release.setIconPadding(dp(context, 6));
        release.setPadding(dp(context, 12), release.getPaddingTop(),
                dp(context, 12), release.getPaddingBottom());
        actionRow.addView(release, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        add(this, actionRow, 16);

        // Transient status / import progress card (animates smoothly with UiMotion)
        statusCard = new MaterialCardView(context);
        statusCard.setRadius(dp(context, 20));
        statusCard.setStrokeWidth(0);
        statusCard.setCardElevation(0);
        statusCard.setCardBackgroundColor(color(context,
                com.google.android.material.R.attr.colorSurfaceContainerHigh));
        LinearLayout statusBody = new LinearLayout(context);
        statusBody.setOrientation(HORIZONTAL);
        statusBody.setGravity(Gravity.CENTER_VERTICAL);
        statusBody.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));

        statusSpinner = new CircularProgressIndicator(context);
        statusSpinner.setIndeterminate(true);
        statusSpinner.setIndicatorSize(dp(context, 20));
        statusSpinner.setTrackThickness(dp(context, 3));
        statusSpinner.setTrackCornerRadius(dp(context, 2));
        statusSpinner.setIndicatorColor(color(context, androidx.appcompat.R.attr.colorPrimary));
        statusSpinner.setTrackColor(color(context,
                com.google.android.material.R.attr.colorSurfaceContainerHighest));
        LayoutParams spinnerLp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spinnerLp.setMarginEnd(dp(context, 12));
        statusBody.addView(statusSpinner, spinnerLp);

        statusIcon = new ImageView(context);
        statusIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconLp = new LayoutParams(dp(context, 20), dp(context, 20));
        iconLp.setMarginEnd(dp(context, 12));
        statusBody.addView(statusIcon, iconLp);

        modelStatus = text(context, 0, 14, ON_SURFACE);
        modelStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusBody.addView(modelStatus, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusCard.addView(statusBody);
        statusCard.setVisibility(View.GONE);
        add(this, statusCard, 12);

        modelList = column(context, 0);
        add(this, modelList, 4);
    }

    void render(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                CharSequence message, boolean busy, boolean failure) {
        Context context = getContext();
        importButton.setEnabled(canChange);
        boolean showStatus = !TextUtils.isEmpty(message);
        if (showStatus != lastStatusVisible) {
            UiMotion.beginTransition(this);
            lastStatusVisible = showStatus;
        }
        statusCard.setVisibility(showStatus ? View.VISIBLE : View.GONE);
        if (showStatus) {
            boolean blockedNotice = !busy && !failure && !canChange;
            modelStatus.setText(message);
            int bgAttr = failure ? com.google.android.material.R.attr.colorErrorContainer
                    : blockedNotice ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainerHigh;
            int fgAttr = failure ? com.google.android.material.R.attr.colorOnErrorContainer
                    : blockedNotice ? com.google.android.material.R.attr.colorOnSecondaryContainer
                    : ON_SURFACE;
            statusCard.setCardBackgroundColor(color(context, bgAttr));
            modelStatus.setTextColor(color(context, fgAttr));
            statusSpinner.setVisibility(busy ? View.VISIBLE : View.GONE);
            statusIcon.setVisibility(busy ? View.GONE : View.VISIBLE);
            if (!busy) {
                statusIcon.setImageResource(failure ? R.drawable.ic_state_error
                        : blockedNotice ? R.drawable.ic_about
                        : R.drawable.ic_state_check);
                statusIcon.setColorFilter(color(context, failure
                        ? com.google.android.material.R.attr.colorOnErrorContainer
                        : blockedNotice ? com.google.android.material.R.attr.colorOnSecondaryContainer
                        : androidx.appcompat.R.attr.colorPrimary));
            }
        }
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
            boolean available = option.available();

            MaterialCardView card = new MaterialCardView(context);
            card.setRadius(dp(context, 20));
            card.setCardElevation(0);
            if (selectedNow) {
                card.setStrokeWidth(0);
                card.setCardBackgroundColor(color(context,
                        com.google.android.material.R.attr.colorSecondaryContainer));
            } else if (available) {
                card.setStrokeWidth(0);
                card.setCardBackgroundColor(color(context,
                        com.google.android.material.R.attr.colorSurfaceContainer));
            } else {
                card.setStrokeWidth(0);
                card.setCardBackgroundColor(color(context,
                        com.google.android.material.R.attr.colorSurfaceContainerLow));
            }

            LinearLayout contents = column(context, 16);
            card.addView(contents, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            int cardTitleColor = selectedNow
                    ? color(context, com.google.android.material.R.attr.colorOnSecondaryContainer)
                    : color(context, available ? ON_SURFACE : ON_VARIANT);
            int cardMutedColor = selectedNow
                    ? androidx.core.graphics.ColorUtils.setAlphaComponent(cardTitleColor, 210)
                    : color(context, ON_VARIANT);

            // Header: model name + clear 3-tier high-contrast status badge with 14dp icon
            LinearLayout header = new LinearLayout(context);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(context, 0, 16, available ? ON_SURFACE : ON_VARIANT);
            name.setText(modelName(context, pack));
            name.setTextColor(cardTitleColor);
            name.setTypeface(null, available ? Typeface.BOLD : Typeface.NORMAL);
            name.setAccessibilityHeading(true);
            header.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeLp.setMarginStart(dp(context, 8));
            header.addView(stateBadge(context, selectedNow, available), badgeLp);
            add(contents, header, 0);

            // Compact wrapping meta row: version, size, and source (built-in / imported)
            StatusCard.BadgeFlowLayout metaRow = new StatusCard.BadgeFlowLayout(context, dp(context, 10), dp(context, 4));
            TextView ver = metaText(context, context.getString(R.string.plugin_version_badge, pack.version()),
                    cardMutedColor);
            ver.setFontFeatureSettings("tnum");
            metaRow.addView(ver);
            TextView size = metaText(context, context.getString(R.string.plugin_size_badge,
                    Math.round(pack.bytes() / 1048576.0)), cardMutedColor);
            size.setFontFeatureSettings("tnum");
            metaRow.addView(size);
            if (available) {
                int sourceColor = selectedNow
                        ? cardTitleColor
                        : color(context, option.bundled() ? androidx.appcompat.R.attr.colorPrimary : ON_VARIANT);
                TextView src = metaText(context,
                        context.getString(option.bundled() ? R.string.plugin_source_bundled : R.string.plugin_source_imported),
                        sourceColor);
                if (selectedNow && option.bundled()) {
                    src.setTypeface(null, Typeface.BOLD);
                }
                metaRow.addView(src);
            }
            add(contents, metaRow, 4);

            // Concise description
            int detailRes = switch (pack.engine()) {
                case "nemotron" -> R.string.plugin_nemotron_detail;
                case "whisper" -> R.string.plugin_whisper_detail;
                case "qwen" -> R.string.plugin_qwen_detail;
                case "llama-cpp" -> R.string.plugin_qwen_llm_detail;
                default -> 0;
            };
            if (detailRes != 0) {
                TextView detail = text(context, detailRes, 13, ON_VARIANT);
                detail.setTextColor(cardMutedColor);
                detail.setLineSpacing(dp(context, 2), 1.0f);
                add(contents, detail, 6);
            }

            if ("qwen".equals(pack.engine())) {
                add(contents, callout(context, R.string.plugin_qwen_live_warning), 8);
            }
            if ("llama-cpp".equals(pack.engine())) {
                add(contents, callout(context, R.string.plugin_qwen_llm_limit), 8);
            }

            // Primary per-card action
            if (pack.kind() == ModelPack.PluginKind.LLM_POST_PROCESS) {
                if (available) {
                    add(contents, text(context, R.string.plugin_llm_ready, 13, ON_VARIANT), 8);
                } else {
                    add(contents, iconButton(context, R.string.plugin_download_zip, R.drawable.ic_action_download,
                            true, () -> onDownloadPlugin.accept(pack)), 10);
                }
            } else if (available && !selectedNow) {
                MaterialButton use = iconButton(context, R.string.plugin_use, R.drawable.ic_state_play,
                        true, () -> onSelect.accept(pack));
                use.setEnabled(canChange);
                add(contents, use, 10);
            } else if (!available) {
                add(contents, iconButton(context, R.string.plugin_download_zip, R.drawable.ic_action_download,
                        true, () -> onDownloadPlugin.accept(pack)), 10);
            }

            // Collapsible per-engine inference options (keeps cards compact while preserving every control)
            if (available && ("whisper".equals(pack.engine()) || "nemotron".equals(pack.engine()))) {
                addCollapsibleInferenceOptions(card, contents, pack.engine(), cardTitleColor, cardMutedColor);
            }

            add(modelList, card, 12);
        }
    }

    /** 3-tier high-contrast status badge: solid primary (active), tonal container (installed), outlined (missing). */
    private static LinearLayout stateBadge(Context context, boolean active, boolean available) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));

        int iconRes;
        int fg;
        int labelRes;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(context, 13));
        if (active) {
            bg.setColor(color(context, androidx.appcompat.R.attr.colorPrimary));
            fg = color(context, com.google.android.material.R.attr.colorOnPrimary);
            iconRes = R.drawable.ic_state_play;
            labelRes = R.string.plugin_active;
        } else if (available) {
            bg.setColor(color(context, com.google.android.material.R.attr.colorPrimaryContainer));
            fg = color(context, com.google.android.material.R.attr.colorOnPrimaryContainer);
            iconRes = R.drawable.ic_state_check;
            labelRes = R.string.plugin_installed;
        } else {
            bg.setColor(0x00000000);
            bg.setStroke(dp(context, 1), color(context, com.google.android.material.R.attr.colorOutline));
            fg = color(context, ON_VARIANT);
            iconRes = R.drawable.ic_action_download;
            labelRes = R.string.plugin_not_installed;
        }
        pill.setBackground(bg);

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(fg);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconLp = new LayoutParams(dp(context, 14), dp(context, 14));
        iconLp.setMarginEnd(dp(context, 4));
        pill.addView(icon, iconLp);

        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setTextSize(12);
        label.setTextColor(fg);
        label.setTypeface(null, Typeface.BOLD);
        pill.addView(label);
        return pill;
    }

    private static TextView metaText(Context context, CharSequence text, int colorValue) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(colorValue);
        return tv;
    }

    private static LinearLayout callout(Context context, int textRes) {
        int bg = color(context, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        int fg = color(context, ON_VARIANT);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        box.setBackground(Views.rounded(context, bg, 12));
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_about);
        icon.setColorFilter(fg);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconParams = new LayoutParams(dp(context, 16), dp(context, 16));
        iconParams.setMarginEnd(dp(context, 8));
        box.addView(icon, iconParams);
        TextView label = new TextView(context);
        label.setText(textRes);
        label.setTextSize(13);
        label.setTextColor(fg);
        box.addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return box;
    }

    private void addCollapsibleInferenceOptions(MaterialCardView card, LinearLayout contents,
                                                String engine, int titleColor, int mutedColor) {
        Context context = getContext();
        add(contents, new MaterialDivider(context), 10);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 48));
        header.setPadding(dp(context, 8), 0, dp(context, 8), 0);
        header.setClickable(true);
        header.setFocusable(true);
        Views.applyPillRipple(header, 12);
        TextView title = text(context, "whisper".equals(engine)
                ? R.string.plugin_inference_options_nnapi
                : R.string.plugin_inference_options, 14, ON_SURFACE);
        title.setTextColor(titleColor);
        header.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(mutedColor);
        chevron.setRotation(90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LayoutParams(dp(context, 20), dp(context, 20)));
        add(contents, header, 2);

        LinearLayout optionsBody = new LinearLayout(context);
        optionsBody.setOrientation(VERTICAL);
        optionsBody.setVisibility(View.GONE);
        populateInferenceOptions(optionsBody, engine, titleColor, mutedColor);
        add(contents, optionsBody, 0);

        header.setOnClickListener(view -> {
            UiMotion.beginExpand(modelList);
            boolean expand = optionsBody.getVisibility() != View.VISIBLE;
            optionsBody.setVisibility(expand ? View.VISIBLE : View.GONE);
            chevron.animate().rotation(expand ? 270f : 90f).setDuration(180L).start();
        });
    }

    private void populateInferenceOptions(LinearLayout container, String engine, int titleColor, int mutedColor) {
        Context context = getContext();
        if ("whisper".equals(engine)) {
            boolean nnapiOn = accelerationSupported && HardwareAcceleration.enabled(context);
            MaterialSwitch[] nnapiHolder = new MaterialSwitch[1];
            MaterialSwitch[] fp16Holder = new MaterialSwitch[1];

            LinearLayout nnapiRow = Views.switchRow(context, R.string.inference_try_nnapi,
                    accelerationSupported ? R.string.inference_nnapi_support : R.string.acceleration_detail_runtime,
                    titleColor, mutedColor, nnapiOn, 0, null, nnapiHolder);
            nnapiHolder[0].setEnabled(accelerationSupported);
            add(container, nnapiRow, 2);

            add(container, new MaterialDivider(context), 2);

            LinearLayout fp16Row = Views.switchRow(context, R.string.inference_nnapi_fp16,
                    R.string.inference_nnapi_fp16_detail, titleColor, mutedColor,
                    accelerationSupported && HardwareAcceleration.fp16Enabled(context), 0, null, fp16Holder);
            fp16Holder[0].setEnabled(nnapiOn);
            add(container, fp16Row, 2);

            if (accelerationSupported) {
                nnapiHolder[0].setOnCheckedChangeListener((button, checked) -> {
                    fp16Holder[0].setEnabled(checked);
                    onAccelerationChanged.accept(checked);
                });
                fp16Holder[0].setOnCheckedChangeListener((button, checked) -> {
                    HardwareAcceleration.setFp16Enabled(context, checked);
                    onAccelerationChanged.accept(HardwareAcceleration.enabled(context));
                });
            }
        } else if ("nemotron".equals(engine)) {
            LinearLayout tuneRow = Views.switchRow(context, R.string.inference_nemotron_tuning,
                    R.string.inference_nemotron_detail, titleColor, mutedColor,
                    settings.getBoolean(CaptionSettings.NEMOTRON_CPU_TUNING, false), 0, checked -> {
                        settings.edit().putBoolean(CaptionSettings.NEMOTRON_CPU_TUNING, checked).apply();
                        onAccelerationChanged.accept(HardwareAcceleration.enabled(context));
                    }, null);
            add(container, tuneRow, 2);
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
