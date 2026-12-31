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
import android.content.res.ColorStateList;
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

import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import org.offlinecaptions.R;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.HardwareAcceleration;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@SuppressLint("ViewConstructor") // Built programmatically with model callbacks.
final class PluginsPage extends LinearLayout {
    private final SharedPreferences settings;
    private final boolean accelerationSupported;
    private final Consumer<Boolean> onAccelerationChanged;
    private final Consumer<ModelPack> onSelect;
    private final Consumer<ModelPack> onDownloadPlugin;
    private final TextView pageHeading;
    private final MaterialButton importButton;
    private final MaterialCardView statusCard;
    private final CircularProgressIndicator statusSpinner;
    private final ImageView statusIcon;
    private final TextView modelStatus;
    private final LinearLayout modelList;
    private final Map<String, View> cardById = new HashMap<>();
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

        pageHeading = heading(context, R.string.plugin_heading);
        add(this, pageHeading, 0);

        // Side-by-side top actions: primary Import + outlined Download
        LinearLayout actionRow = new LinearLayout(context);
        actionRow.setOrientation(HORIZONTAL);
        importButton = iconButton(context, R.string.model_import,
                AppIcons.UPLOAD, false, onImport);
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
                AppIcons.EXTERNAL, true, onDownload);
        release.setId(R.id.model_download);
        release.setSingleLine(true);
        release.setEllipsize(TextUtils.TruncateAt.END);
        release.setIconPadding(dp(context, 6));
        release.setPadding(dp(context, 12), release.getPaddingTop(),
                dp(context, 12), release.getPaddingBottom());
        actionRow.addView(release, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        add(this, actionRow, 16);

        // Transient status / import progress card (unified 20dp radius via AppCards)
        statusCard = AppCards.notice(context,
                com.google.android.material.R.attr.colorSurfaceContainerHigh, false);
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

    TextView headingView() {
        return pageHeading;
    }

    View cardForPack(String packId) {
        return packId == null ? null : cardById.get(packId);
    }

    void render(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                CharSequence message, boolean busy, boolean failure) {
        Context context = getContext();
        importButton.setEnabled(canChange);
        boolean showStatus = !TextUtils.isEmpty(message);
        if (showStatus != lastStatusVisible) {
            UiMotion.beginReflow(this, statusCard);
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
                statusIcon.setImageResource(failure ? AppIcons.ERROR
                        : blockedNotice ? AppIcons.INFO
                        : AppIcons.CHECK);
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
        cardById.clear();
        List<ModelLibrary.Option> ordered = new java.util.ArrayList<>(options);
        ordered.sort(java.util.Comparator.comparing(option ->
                !ModelLibrary.DEFAULT_SPEECH_ID.equals(option.pack().id())));
        for (ModelLibrary.Option option : ordered) {
            ModelPack pack = option.pack();
            boolean selectedNow = pack.id().equals(selected);
            boolean available = option.available();

            int bgAttr = selectedNow
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : available
                            ? com.google.android.material.R.attr.colorSurfaceContainer
                            : com.google.android.material.R.attr.colorSurfaceContainerLow;
            MaterialCardView card = AppCards.standard(context, bgAttr);
            cardById.put(pack.id(), card);

            LinearLayout wrapper = new LinearLayout(context);
            wrapper.setOrientation(VERTICAL);
            card.addView(wrapper, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            int cardTitleColor = selectedNow
                    ? color(context, com.google.android.material.R.attr.colorOnSecondaryContainer)
                    : color(context, available ? ON_SURFACE : ON_VARIANT);
            int cardMutedColor = selectedNow
                    ? ColorUtils.setAlphaComponent(cardTitleColor, 210)
                    : color(context, ON_VARIANT);
            int dividerColor = selectedNow
                    ? ColorUtils.setAlphaComponent(cardTitleColor, 46)
                    : ColorUtils.setAlphaComponent(
                            color(context, com.google.android.material.R.attr.colorOutlineVariant), 160);

            // Top body zone: title + status badge + verbatim description + optional callout
            LinearLayout topZone = new LinearLayout(context);
            topZone.setOrientation(VERTICAL);
            topZone.setPadding(dp(context, 16), dp(context, 15), dp(context, 16), dp(context, 13));

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(context, 0, 17, available ? ON_SURFACE : ON_VARIANT);
            name.setText(modelName(context, pack));
            name.setTextColor(cardTitleColor);
            name.setTypeface(null, available ? Typeface.BOLD : Typeface.NORMAL);
            name.setAccessibilityHeading(true);
            header.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            String sizeText = context.getString(R.string.plugin_size_badge,
                    Math.round(pack.bytes() / 1048576.0));
            Runnable badgeAction = available ? null : () -> onDownloadPlugin.accept(pack);
            CharSequence badgeDesc = available ? null : context.getString(R.string.label_and_value,
                    context.getString(R.string.plugin_not_installed),
                    context.getString(R.string.plugin_download_size, sizeText));
            LayoutParams badgeLp = new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeLp.setMarginStart(dp(context, 8));
            header.addView(stateBadge(context, selectedNow, available, badgeAction, badgeDesc), badgeLp);
            topZone.addView(header, matchWrap());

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
                add(topZone, detail, 7);
            }

            if ("qwen".equals(pack.engine())) {
                add(topZone, AppCards.callout(context, R.string.plugin_qwen_live_warning), 9);
            }
            if ("llama-cpp".equals(pack.engine())) {
                add(topZone, AppCards.callout(context, R.string.plugin_qwen_llm_limit), 9);
            }
            if (pack.kind() == ModelPack.PluginKind.LLM_POST_PROCESS && available) {
                TextView ready = text(context, R.string.plugin_llm_ready, 13, ON_VARIANT);
                ready.setTextColor(cardMutedColor);
                add(topZone, ready, 8);
            }
            wrapper.addView(topZone, matchWrap());

            // Subtle hairline divider separating body from footer (Scheme 3 layout + Scheme 2 divider)
            wrapper.addView(AppCards.divider(context, 16, dividerColor), matchWrap());

            // Bottom footer row: version ONLY on left; primary action / inference toggle on right
            boolean hasInferenceOpts = available
                    && ("whisper".equals(pack.engine()) || "nemotron".equals(pack.engine()));
            boolean inlineInferenceFooter = selectedNow && hasInferenceOpts;

            LinearLayout footerRow = new LinearLayout(context);
            footerRow.setOrientation(HORIZONTAL);
            footerRow.setGravity(Gravity.CENTER_VERTICAL);
            footerRow.setMinimumHeight(dp(context, 48));
            footerRow.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8));

            TextView versionView = new TextView(context);
            versionView.setText(context.getString(R.string.plugin_version_badge, pack.version()));
            versionView.setTextSize(12.5f);
            versionView.setTextColor(cardMutedColor);
            versionView.setFontFeatureSettings("tnum");
            footerRow.addView(versionView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout optionsBody = null;
            if (inlineInferenceFooter) {
                TextView inferLabel = new TextView(context);
                inferLabel.setText("whisper".equals(pack.engine())
                        ? R.string.plugin_inference_options_nnapi
                        : R.string.plugin_inference_options);
                inferLabel.setTextSize(13);
                inferLabel.setTextColor(cardTitleColor);
                inferLabel.setTypeface(null, Typeface.BOLD);
                inferLabel.setSingleLine(true);
                inferLabel.setEllipsize(TextUtils.TruncateAt.END);
                LayoutParams lblLp = new LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lblLp.setMarginStart(dp(context, 8));
                footerRow.addView(inferLabel, lblLp);

                ImageView chevron = AppIcons.create(context, AppIcons.CHEVRON, cardTitleColor);
                chevron.setRotation(90f);
                LayoutParams chevLp = new LayoutParams(dp(context, 18), dp(context, 18));
                chevLp.setMarginStart(dp(context, 4));
                footerRow.addView(chevron, chevLp);

                optionsBody = new LinearLayout(context);
                optionsBody.setOrientation(VERTICAL);
                optionsBody.setPadding(dp(context, 12), dp(context, 2), dp(context, 12), dp(context, 10));
                optionsBody.setVisibility(View.GONE);
                populateInferenceOptions(optionsBody, pack.engine(), cardTitleColor, cardMutedColor, dividerColor);

                LinearLayout finalBody = optionsBody;
                footerRow.setClickable(true);
                footerRow.setFocusable(true);
                Views.applyCardRowRipple(footerRow, 0, AppCards.RADIUS_STANDARD);
                footerRow.setOnClickListener(view -> {
                    boolean expand = !AppExpandable.isExpandedOrExpanding(finalBody);
                    if (expand) {
                        Views.updateCardRowRipple(footerRow, 0, 0);
                    }
                    AppExpandable.setExpanded(finalBody, expand, chevron,
                            AppExpandable.CHEVRON_ACCORDION_CLOSED, AppExpandable.CHEVRON_ACCORDION_OPEN,
                            true, expand ? null
                                    : () -> Views.updateCardRowRipple(footerRow, 0, AppCards.RADIUS_STANDARD));
                });
            } else if (!available) {
                TextView sizeView = new TextView(context);
                sizeView.setText(sizeText);
                sizeView.setTextSize(12.5f);
                sizeView.setTextColor(cardMutedColor);
                sizeView.setFontFeatureSettings("tnum");
                LayoutParams sizeLp = new LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sizeLp.setMarginStart(dp(context, 8));
                footerRow.addView(sizeView, sizeLp);
            } else if (pack.kind() != ModelPack.PluginKind.LLM_POST_PROCESS && !selectedNow) {
                MaterialButton useBtn = compactFooterButton(context,
                        context.getString(R.string.plugin_use),
                        AppIcons.PLAY, () -> onSelect.accept(pack));
                useBtn.setEnabled(canChange);
                footerRow.addView(useBtn);
            }

            wrapper.addView(footerRow, matchWrap());
            if (optionsBody != null) {
                wrapper.addView(optionsBody, matchWrap());
            } else if (hasInferenceOpts) {
                // Installed but inactive model that also exposes inference options
                addSecondaryInferenceOptions(wrapper, pack.engine(), cardTitleColor, cardMutedColor, dividerColor);
            }

            add(modelList, card, 12);
        }
    }

    /** Compact tonal M3 footer CTA button for activating an installed model. */
    private static MaterialButton compactFooterButton(Context context, CharSequence label,
                                                      int iconRes, Runnable action) {
        MaterialButton button = new MaterialButton(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(12.5f);
        button.setIconResource(iconRes);
        button.setIconSize(dp(context, 15));
        button.setIconPadding(dp(context, 6));
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setCornerRadius(dp(context, 18));
        button.setMinHeight(dp(context, 36));
        button.setMinimumHeight(dp(context, 36));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(dp(context, 14), dp(context, 6), dp(context, 14), dp(context, 6));
        int bg = color(context, com.google.android.material.R.attr.colorPrimaryContainer);
        int fg = color(context, com.google.android.material.R.attr.colorOnPrimaryContainer);
        button.setBackgroundTintList(ColorStateList.valueOf(bg));
        button.setTextColor(fg);
        button.setIconTint(ColorStateList.valueOf(fg));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    /** 3-tier status badge: solid primary (active), tonal container (installed), clickable outlined action (missing). */
    private static LinearLayout stateBadge(Context context, boolean active, boolean available,
                                           Runnable onInstallClick, CharSequence actionDesc) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        boolean interactiveInstall = !available && onInstallClick != null;
        pill.setPadding(dp(context, interactiveInstall ? 12 : 10),
                dp(context, interactiveInstall ? 6 : 4),
                dp(context, interactiveInstall ? 12 : 10),
                dp(context, interactiveInstall ? 6 : 4));

        int iconRes;
        int fg;
        int labelRes;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(context, 13));
        if (active) {
            bg.setColor(color(context, androidx.appcompat.R.attr.colorPrimary));
            fg = color(context, com.google.android.material.R.attr.colorOnPrimary);
            iconRes = AppIcons.PLAY;
            labelRes = R.string.plugin_active;
            pill.setBackground(bg);
        } else if (available) {
            bg.setColor(color(context, com.google.android.material.R.attr.colorPrimaryContainer));
            fg = color(context, com.google.android.material.R.attr.colorOnPrimaryContainer);
            iconRes = AppIcons.CHECK;
            labelRes = R.string.plugin_installed;
            pill.setBackground(bg);
        } else {
            bg.setColor(0x00000000);
            bg.setStroke(dp(context, 1), color(context, com.google.android.material.R.attr.colorOutline));
            fg = interactiveInstall
                    ? color(context, androidx.appcompat.R.attr.colorPrimary)
                    : color(context, ON_VARIANT);
            iconRes = AppIcons.DOWNLOAD;
            labelRes = R.string.plugin_not_installed;
            if (interactiveInstall) {
                int highlight = color(context, androidx.appcompat.R.attr.colorControlHighlight);
                pill.setBackground(new android.graphics.drawable.RippleDrawable(
                        ColorStateList.valueOf(highlight), bg,
                        Views.rounded(context, android.graphics.Color.WHITE, 13)));
                pill.setClickable(true);
                pill.setFocusable(true);
                pill.setContentDescription(actionDesc);
                pill.setOnClickListener(view -> onInstallClick.run());
            } else {
                pill.setBackground(bg);
            }
        }

        ImageView icon = AppIcons.create(context, iconRes, fg);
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

    private void addSecondaryInferenceOptions(LinearLayout wrapper, String engine,
                                              int titleColor, int mutedColor, int dividerColor) {
        Context context = getContext();
        wrapper.addView(AppCards.divider(context, 16, dividerColor), matchWrap());

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 44));
        header.setPadding(dp(context, 16), dp(context, 6), dp(context, 16), dp(context, 6));
        header.setClickable(true);
        header.setFocusable(true);
        Views.applyCardRowRipple(header, 0, AppCards.RADIUS_STANDARD);
        TextView title = text(context, "whisper".equals(engine)
                ? R.string.plugin_inference_options_nnapi
                : R.string.plugin_inference_options, 13, ON_VARIANT);
        title.setTextColor(mutedColor);
        header.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView chevron = AppIcons.create(context, AppIcons.CHEVRON, mutedColor);
        chevron.setRotation(90f);
        header.addView(chevron, new LayoutParams(dp(context, 18), dp(context, 18)));
        wrapper.addView(header, matchWrap());

        LinearLayout optionsBody = new LinearLayout(context);
        optionsBody.setOrientation(VERTICAL);
        optionsBody.setPadding(dp(context, 12), dp(context, 2), dp(context, 12), dp(context, 10));
        optionsBody.setVisibility(View.GONE);
        populateInferenceOptions(optionsBody, engine, titleColor, mutedColor, dividerColor);
        wrapper.addView(optionsBody, matchWrap());

        header.setOnClickListener(view -> {
            boolean expand = !AppExpandable.isExpandedOrExpanding(optionsBody);
            if (expand) {
                Views.updateCardRowRipple(header, 0, 0);
            }
            AppExpandable.setExpanded(optionsBody, expand, chevron,
                    AppExpandable.CHEVRON_ACCORDION_CLOSED, AppExpandable.CHEVRON_ACCORDION_OPEN,
                    true, expand ? null
                            : () -> Views.updateCardRowRipple(header, 0, AppCards.RADIUS_STANDARD));
        });
    }

    private void populateInferenceOptions(LinearLayout container, String engine, int titleColor,
                                          int mutedColor, int dividerColor) {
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

            add(container, AppCards.divider(context, 4, dividerColor), 2);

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

    private static LayoutParams matchWrap() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
