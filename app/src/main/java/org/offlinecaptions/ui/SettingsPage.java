package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.heading;
import static org.offlinecaptions.ui.Views.iconButton;
import static org.offlinecaptions.ui.Views.sectionHeading;
import static org.offlinecaptions.ui.Views.text;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.os.LocaleListCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.offlinecaptions.R;
import org.offlinecaptions.ai.LlmProfile;
import org.offlinecaptions.ai.LlmProfileStore;
import org.offlinecaptions.ai.SubtitleCorrectorFactory;
import org.offlinecaptions.ai.SubtitleLanguages;
import org.offlinecaptions.recognition.models.LocalLlmCorrector;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.session.InferenceDiagnostics;
import org.offlinecaptions.settings.CaptionSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@SuppressLint("ViewConstructor") // Built programmatically with navigation and action callbacks.
final class SettingsPage extends LinearLayout {
    private final TextView pageHeading;
    private final View liveSection;
    private final MaterialCardView liveCardContainer;
    private final View fileSection;
    private final MaterialCardView fileCardContainer;
    private final View llmSection;
    private final MaterialCardView llmCardContainer;
    private final LinearLayout llmCard;
    private final LinearLayout llmListContainer;
    private final LinearLayout llmLocalMissingWrap;
    private final MaterialButton testLlmBtn;
    private final List<LlmRowHolder> llmRowHolders = new ArrayList<>();
    private final SwitchRow liveLlmRow;
    private final SwitchRow liveTranslateRow;
    private final PickerRow liveTargetRow;
    private final PickerRow liveDisplayModeRow;
    private final SwitchRow fileLlmRow;
    private final SwitchRow fileTranslateRow;
    private final PickerRow fileTargetRow;
    private final TextView overlayStyleValue;
    private final PickerRow fileExport;
    private final TextView exportAppliesNext;
    private final SharedPreferences settings;
    private final Consumer<String> onOpenPlugin;
    private final Runnable onSettingsChanged;
    private String llmListSignature = "";
    private boolean llmBinding;

    private record LlmRowHolder(LlmProfile profile, LinearLayout row, MaterialRadioButton radio,
                                TextView title, TextView typePill) {}

    SettingsPage(Context context, SharedPreferences settings, String version, int edition,
                 OverlayStyleSheet overlayContent, Consumer<Boolean> onPauseBasedChanged,
                 Runnable onSettingsChanged, Consumer<String> onOpenPlugin, Runnable onTestLlm,
                 Runnable onExportDiagnostics, Runnable onUpdate, Runnable onSource, Runnable onFeedback) {
        super(context);
        this.settings = settings;
        this.onOpenPlugin = onOpenPlugin;
        this.onSettingsChanged = onSettingsChanged;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        pageHeading = heading(context, R.string.tab_settings);
        add(this, pageHeading, 0);

        // 1. General
        add(this, sectionHeading(context, R.string.settings_general), 20);
        LinearLayout generalCard = groupedCard(context, 8);
        View langRow = rowOf(addPickerRow(generalCard, R.string.language_label, 0,
                currentLanguageLabel(context), valueView -> showLanguageDialog(context)));
        Views.applyCardRowRipple(langRow, 20, 20);

        // 2. Live captions (module toggles + independent live translation options; sliders live in sheet)
        liveSection = sectionHeading(context, R.string.settings_live_captions);
        add(this, liveSection, 24);
        LinearLayout liveCard = groupedCard(context, 8);
        liveCardContainer = (MaterialCardView) liveCard.getParent();
        overlayStyleValue = addPickerRow(liveCard, R.string.settings_overlay_style, 0,
                overlaySummary(context),
                valueView -> showEmbeddedSheet(context, R.string.settings_overlay_style, overlayContent));
        Views.applyCardRowRipple(rowOf(overlayStyleValue), 20, 0);
        addDivider(liveCard);
        liveLlmRow = addSwitchRowEntry(liveCard, R.string.ai_live_correction, 0, R.string.badge_experimental,
                settings.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false), checked -> {
                    settings.edit().putBoolean(CaptionSettings.AI_LIVE_CORRECTION, checked).apply();
                    if (checked && isLocalMode()) {
                        new MaterialAlertDialogBuilder(context)
                                .setTitle(R.string.ai_live_local_notice_title)
                                .setMessage(R.string.ai_live_local_notice_message)
                                .setPositiveButton(android.R.string.ok, null)
                                .show();
                    }
                    onSettingsChanged.run();
                });
        addDivider(liveCard);
        liveTranslateRow = addSwitchRowEntry(liveCard, R.string.translate_live_switch,
                0, R.string.badge_experimental,
                SubtitleCorrectorFactory.isLiveTranslateEnabled(settings),
                checked -> {
                    settings.edit().putBoolean(CaptionSettings.AI_LIVE_TRANSLATE, checked).apply();
                    refreshLlmDependentControls(context);
                    onSettingsChanged.run();
                });
        addDivider(liveCard);
        liveTargetRow = addPickerRowEntry(liveCard, R.string.translate_target_label, 0, "",
                valueView -> showTargetLangDialog(context, false, onSettingsChanged));
        addDivider(liveCard);
        liveDisplayModeRow = addPickerRowEntry(liveCard, R.string.translate_mode_label, 0, "",
                valueView -> showLiveDisplayModeSheet(context, onSettingsChanged));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            addDivider(liveCard);
            View qsTileRow = addActionRow(liveCard, R.string.qs_tile_add_title, R.string.qs_tile_add_detail,
                    () -> QuickSettingsTileSheet.show(context));
            Views.applyCardRowRipple(qsTileRow, 0, 20);
        }

        // 3. File subtitles (matches tab name; pause splitting and LLM correction default ON)
        fileSection = sectionHeading(context, R.string.settings_video_subtitles);
        add(this, fileSection, 24);
        LinearLayout fileCard = groupedCard(context, 8);
        fileCardContainer = (MaterialCardView) fileCard.getParent();
        View trackRow = rowOf(addPickerRow(fileCard, R.string.export_audio_track, 0,
                audioTrackLabel(context, settings.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto")),
                valueView -> showAudioTrackDialog(context, valueView, onSettingsChanged)));
        Views.applyCardRowRipple(trackRow, 20, 0);
        addDivider(fileCard);
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT,
                CaptionSettings.DEFAULT_PAUSE_BASED_EXPORT);
        exportAppliesNext = addSwitchRowWithDetail(fileCard, R.string.export_pause_based, 0,
                context.getString(R.string.export_applies_next),
                pauseBased, checked -> {
                    settings.edit().putBoolean(CaptionSettings.PAUSE_BASED_EXPORT, checked).apply();
                    onPauseBasedChanged.accept(checked);
                    onSettingsChanged.run();
                });
        exportAppliesNext.setVisibility(View.GONE);
        Views.applyCardRowRipple(rowOf(exportAppliesNext), 0, 0);
        addDivider(fileCard);
        boolean includeIntro = settings.getBoolean(CaptionSettings.EXPORT_INCLUDE_INTRO,
                CaptionSettings.DEFAULT_EXPORT_INCLUDE_INTRO);
        MaterialSwitch introSwitch = addSwitchRow(fileCard, R.string.export_include_intro,
                R.string.export_include_intro_desc, 0, includeIntro, checked -> {
                    settings.edit().putBoolean(CaptionSettings.EXPORT_INCLUDE_INTRO, checked).apply();
                    onSettingsChanged.run();
                });
        Views.applyCardRowRipple((View) introSwitch.getParent(), 0, 0);
        addDivider(fileCard);
        fileLlmRow = addSwitchRowEntry(fileCard, R.string.ai_file_correction, R.string.ai_file_correction_detail,
                0, SubtitleCorrectorFactory.isFileCorrectionEnabled(settings), checked -> {
                    settings.edit().putBoolean(CaptionSettings.AI_FILE_CORRECTION, checked).apply();
                    onSettingsChanged.run();
                });
        addDivider(fileCard);
        fileTranslateRow = addSwitchRowEntry(fileCard, R.string.translate_file_switch, 0, 0,
                SubtitleCorrectorFactory.isFileTranslateEnabled(settings),
                checked -> {
                    settings.edit().putBoolean(CaptionSettings.AI_FILE_TRANSLATE, checked).apply();
                    refreshLlmDependentControls(context);
                    onSettingsChanged.run();
                });
        addDivider(fileCard);
        fileTargetRow = addPickerRowEntry(fileCard, R.string.translate_target_label, 0, "",
                valueView -> showTargetLangDialog(context, true, onSettingsChanged));
        addDivider(fileCard);
        fileExport = addPickerRowEntry(fileCard, R.string.export_language_label, 0, "",
                valueView -> showExportLanguageDialog(context, onSettingsChanged));

        // 5. Language model: Saved model list (local/online) -> Add model -> Test action
        LlmProfileStore.ensureMigrated(context, settings);
        llmSection = sectionHeading(context, R.string.settings_llm_config);
        add(this, llmSection, 24);
        llmCard = groupedCard(context, 8);
        llmCardContainer = (MaterialCardView) llmCard.getParent();

        llmListContainer = new LinearLayout(context);
        llmListContainer.setOrientation(VERTICAL);
        llmCard.addView(llmListContainer, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        llmLocalMissingWrap = new LinearLayout(context);
        llmLocalMissingWrap.setOrientation(VERTICAL);
        llmLocalMissingWrap.setClipChildren(true);
        LinearLayout missingBanner = new LinearLayout(context);
        missingBanner.setOrientation(HORIZONTAL);
        missingBanner.setGravity(Gravity.CENTER_VERTICAL);
        missingBanner.setMinimumHeight(dp(context, 48));
        missingBanner.setPadding(dp(context, 12), dp(context, 10), dp(context, 10), dp(context, 10));
        Views.applyRoundedRipple(missingBanner,
                color(context, com.google.android.material.R.attr.colorSurfaceContainerHigh),
                AppCards.RADIUS_CALLOUT);
        ImageView downloadIcon = AppIcons.create(context, AppIcons.DOWNLOAD,
                color(context, androidx.appcompat.R.attr.colorPrimary));
        LayoutParams dlIconLp = new LayoutParams(dp(context, 18), dp(context, 18));
        dlIconLp.setMarginEnd(dp(context, 10));
        missingBanner.addView(downloadIcon, dlIconLp);
        TextView missingText = text(context, R.string.ai_model_local_missing_banner, 13, ON_VARIANT);
        missingBanner.addView(missingText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView missingChevron = AppIcons.chevron(context);
        missingBanner.addView(missingChevron, AppIcons.trailingChevronParams(context, 18));
        missingBanner.setClickable(true);
        missingBanner.setFocusable(true);
        missingBanner.setOnClickListener(v -> {
            if (onOpenPlugin != null) {
                onOpenPlugin.accept(LocalLlmCorrector.QWEN3_LLM_ID);
            }
        });
        LayoutParams bannerLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerLp.setMargins(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 12));
        llmLocalMissingWrap.addView(missingBanner, bannerLp);
        llmLocalMissingWrap.setVisibility(View.GONE);
        llmCard.addView(llmLocalMissingWrap, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addDivider(llmCard);
        LinearLayout llmBtnWrap = new LinearLayout(context);
        llmBtnWrap.setOrientation(VERTICAL);
        llmBtnWrap.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 14));
        MaterialButton addModelBtn = iconButton(context, R.string.ai_model_add,
                AppIcons.ADD, false, () -> showAddModelSheet(context));
        llmBtnWrap.addView(addModelBtn, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        testLlmBtn = iconButton(context, R.string.ai_test_chat_open,
                AppIcons.PLAY, true, onTestLlm);
        LayoutParams testBtnLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testBtnLp.topMargin = dp(context, 8);
        llmBtnWrap.addView(testLlmBtn, testBtnLp);
        add(llmCard, llmBtnWrap, 0);

        refreshLlmSection(false);
        refreshLlmDependentControls(context);

        // 6. Diagnostics
        add(this, sectionHeading(context, R.string.settings_diagnostics), 24);
        LinearLayout diagCard = groupedCard(context, 8);
        MaterialSwitch diagSwitch = addSwitchRow(diagCard, R.string.diagnostics_record, R.string.diagnostics_detail,
                0, InferenceDiagnostics.enabled(context), checked -> InferenceDiagnostics.setEnabled(context, checked));
        Views.applyCardRowRipple((View) diagSwitch.getParent(), 20, 0);
        addDivider(diagCard);
        View exportDiagRow = addActionRow(diagCard, R.string.diagnostics_export, onExportDiagnostics);
        Views.applyCardRowRipple(exportDiagRow, 0, 20);

        // 7. About
        add(this, sectionHeading(context, R.string.about), 24);
        LinearLayout aboutCard = groupedCard(context, 8);
        LinearLayout aboutHeader = new LinearLayout(context);
        aboutHeader.setOrientation(VERTICAL);
        aboutHeader.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 8));
        TextView appName = text(context, R.string.app_title, 18, ON_SURFACE);
        appName.setTypeface(null, Typeface.BOLD);
        aboutHeader.addView(appName);
        TextView versionLabel = text(context, 0, 13, ON_VARIANT);
        versionLabel.setText(context.getString(R.string.about_version_info, version, context.getString(edition)));
        LayoutParams verLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        verLp.topMargin = dp(context, 4);
        aboutHeader.addView(versionLabel, verLp);
        add(aboutCard, aboutHeader, 0);
        addDivider(aboutCard);
        LinearLayout aboutBtns = new LinearLayout(context);
        aboutBtns.setOrientation(VERTICAL);
        aboutBtns.setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 16));
        MaterialButton update = iconButton(context, R.string.check_updates,
                AppIcons.EXTERNAL, true, onUpdate);
        update.setId(R.id.check_updates);
        add(aboutBtns, update, 0);
        add(aboutBtns, iconButton(context, R.string.about_source,
                AppIcons.EXTERNAL, false, onSource), 8);
        add(aboutBtns, iconButton(context, R.string.about_feedback,
                AppIcons.EXTERNAL, false, onFeedback), 8);
        add(aboutCard, aboutBtns, 0);
    }

    private static View rowOf(View inner) {
        return (View) inner.getParent().getParent();
    }

    TextView headingView() {
        return pageHeading;
    }

    View liveSection() {
        return liveSection;
    }

    MaterialCardView liveCard() {
        return liveCardContainer;
    }

    View fileSection() {
        return fileSection;
    }

    MaterialCardView fileCard() {
        return fileCardContainer;
    }

    View llmSection() {
        return llmSection;
    }

    MaterialCardView llmCard() {
        return llmCardContainer;
    }

    void setExportAppliesNextVisible(boolean visible) {
        int next = visible ? View.VISIBLE : View.GONE;
        if (exportAppliesNext.getVisibility() != next) {
            UiMotion.beginTransition(this);
            exportAppliesNext.setVisibility(next);
        }
    }

    private boolean isLocalMode() {
        LlmProfile active = LlmProfileStore.activeProfile(getContext(), settings);
        return active != null && active.isLocal();
    }

    private void refreshLlmDependentControls(Context context) {
        boolean llmAvailable = SubtitleCorrectorFactory.isLlmAvailable(context, settings);
        boolean liveTranslate = SubtitleCorrectorFactory.isLiveTranslateEnabled(settings);
        boolean fileTranslate = SubtitleCorrectorFactory.isFileTranslateEnabled(settings);
        int liveModeBottomRadius = android.os.Build.VERSION.SDK_INT >= 33 ? 0 : 20;

        applySwitchRowState(liveLlmRow, llmAvailable, R.string.ai_requires_available_llm, 0, 0);
        applySwitchRowState(liveTranslateRow, llmAvailable, R.string.ai_requires_available_llm, 0, 0);
        applyPickerRowState(liveTargetRow, llmAvailable && liveTranslate,
                SubtitleLanguages.label(context, SubtitleCorrectorFactory.resolveTargetLanguage(settings, false)),
                !llmAvailable ? R.string.ai_requires_available_llm : R.string.translate_needs_live_switch,
                0, 0);
        applyPickerRowState(liveDisplayModeRow, llmAvailable && liveTranslate,
                SubtitleLanguages.modeLabel(context, SubtitleCorrectorFactory.resolveDisplayMode(settings, true)),
                !llmAvailable ? R.string.ai_requires_available_llm : R.string.translate_needs_live_switch,
                0, liveModeBottomRadius);

        applySwitchRowState(fileLlmRow, llmAvailable, R.string.ai_requires_available_llm, 0, 0);
        applySwitchRowState(fileTranslateRow, llmAvailable, R.string.ai_requires_available_llm, 0, 0);
        applyPickerRowState(fileTargetRow, llmAvailable && fileTranslate,
                SubtitleLanguages.label(context, SubtitleCorrectorFactory.resolveTargetLanguage(settings, true)),
                !llmAvailable ? R.string.ai_requires_available_llm : R.string.export_language_needs_translate,
                0, 0);
        applyPickerRowState(fileExport, llmAvailable && fileTranslate,
                SubtitleLanguages.exportLabel(context, SubtitleCorrectorFactory.resolveExportLanguage(settings)),
                !llmAvailable ? R.string.ai_requires_available_llm : R.string.export_language_needs_translate,
                0, 20);
    }

    private static void applySwitchRowState(SwitchRow entry, boolean enabled, int disabledReasonRes,
                                            int topRadiusDp, int bottomRadiusDp) {
        entry.row().setEnabled(enabled);
        entry.row().setClickable(enabled);
        entry.row().setFocusable(enabled);
        entry.toggle().setEnabled(enabled);
        entry.row().setAlpha(enabled ? 1f : 0.55f);
        if (enabled) {
            if (entry.row().getBackground() == null) {
                Views.applyCardRowRipple(entry.row(), topRadiusDp, bottomRadiusDp);
            }
            if (entry.defaultDetailRes() != 0) {
                entry.detail().setText(entry.defaultDetailRes());
                entry.detail().setVisibility(View.VISIBLE);
            } else {
                entry.detail().setVisibility(View.GONE);
            }
        } else {
            entry.row().setBackground(null);
            entry.detail().setText(disabledReasonRes);
            entry.detail().setVisibility(View.VISIBLE);
        }
    }

    private static void applyPickerRowState(PickerRow entry, boolean enabled, CharSequence activeValue,
                                            int disabledReasonRes, int topRadiusDp, int bottomRadiusDp) {
        entry.row().setEnabled(enabled);
        entry.row().setClickable(enabled);
        entry.row().setFocusable(enabled);
        entry.row().setAlpha(enabled ? 1f : 0.55f);
        if (enabled) {
            entry.value().setVisibility(View.VISIBLE);
            entry.value().setText(activeValue);
            entry.detail().setVisibility(View.GONE);
            entry.chevron().setVisibility(View.VISIBLE);
            if (entry.row().getBackground() == null) {
                Views.applyCardRowRipple(entry.row(), topRadiusDp, bottomRadiusDp);
            }
        } else {
            entry.value().setVisibility(View.GONE);
            entry.detail().setVisibility(View.VISIBLE);
            entry.detail().setText(disabledReasonRes);
            entry.chevron().setVisibility(View.GONE);
            entry.row().setBackground(null);
        }
    }

    private boolean isLocalPluginInstalled(Context context) {
        return new ModelLibrary(context.getApplicationContext())
                .available(LocalLlmCorrector.QWEN3_LLM_ID) != null;
    }

    void refreshLlmSection() {
        refreshLlmSection(true);
    }

    private void refreshLlmSection(boolean animate) {
        Context context = getContext();
        List<LlmProfile> profiles = LlmProfileStore.loadProfiles(settings);
        String activeId = LlmProfileStore.activeProfileId(settings, profiles);
        boolean localInstalled = isLocalPluginInstalled(context);
        String signature = llmProfileSignature(profiles, localInstalled);

        if (!signature.equals(llmListSignature)) {
            if (animate) {
                UiMotion.beginTransition(llmCard);
            }
            llmListSignature = signature;
            llmRowHolders.clear();
            llmListContainer.removeAllViews();

            if (profiles.isEmpty()) {
                LinearLayout emptyBox = new LinearLayout(context);
                emptyBox.setOrientation(VERTICAL);
                emptyBox.setPadding(dp(context, 16), dp(context, 16), dp(context, 16), dp(context, 14));
                TextView emptyTitle = text(context, R.string.ai_model_empty_title, 15, ON_SURFACE);
                emptyBox.addView(emptyTitle);
                TextView emptyDesc = text(context, R.string.ai_model_empty_desc, 13, ON_VARIANT);
                LayoutParams descLp = new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                descLp.topMargin = dp(context, 2);
                emptyBox.addView(emptyDesc, descLp);
                llmListContainer.addView(emptyBox, new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                String qwenLabel = context.getString(R.string.ai_engine_local_qwen3);
                for (int i = 0; i < profiles.size(); i++) {
                    if (i > 0) {
                        llmListContainer.addView(AppCards.divider(context, 16), new LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    }
                    LlmProfile profile = profiles.get(i);
                    LinearLayout row = new LinearLayout(context);
                    row.setOrientation(HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(dp(context, 56));
                    row.setPadding(dp(context, 12), dp(context, 10), dp(context, 8), dp(context, 10));
                    row.setClickable(true);
                    row.setFocusable(true);
                    Views.applyCardRowRipple(row, i == 0 ? 20 : 0, 0);

                    MaterialRadioButton radio = new MaterialRadioButton(context);
                    radio.setClickable(false);
                    radio.setFocusable(false);
                    radio.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    radio.setMinimumWidth(0);
                    radio.setMinimumHeight(0);
                    LayoutParams radioLp = new LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    radioLp.setMarginEnd(dp(context, 6));
                    row.addView(radio, radioLp);

                    LinearLayout textCol = new LinearLayout(context);
                    textCol.setOrientation(VERTICAL);

                    LinearLayout titleRow = new LinearLayout(context);
                    titleRow.setOrientation(HORIZONTAL);
                    titleRow.setGravity(Gravity.CENTER_VERTICAL);

                    TextView title = text(context, 0, 15, ON_SURFACE);
                    title.setText(profile.displayTitle(qwenLabel));
                    title.setSingleLine(true);
                    title.setEllipsize(TextUtils.TruncateAt.END);
                    LayoutParams titleLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    titleLp.setMarginEnd(dp(context, 8));
                    titleRow.addView(title, titleLp);

                    TextView typePill = new TextView(context);
                    typePill.setText(profile.isLocal() ? R.string.ai_model_type_local : R.string.ai_model_type_online);
                    typePill.setTextSize(11);
                    typePill.setTypeface(null, Typeface.BOLD);
                    typePill.setPadding(dp(context, 7), dp(context, 2), dp(context, 7), dp(context, 2));
                    titleRow.addView(typePill, new LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    textCol.addView(titleRow, new LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    TextView subtitle = text(context, 0, 13, ON_VARIANT);
                    subtitle.setText(profile.isLocal()
                            ? context.getString(localInstalled ? R.string.ai_local_plugin_ready : R.string.ai_local_plugin_missing)
                            : profile.onlineSubtitle());
                    subtitle.setSingleLine(true);
                    subtitle.setEllipsize(TextUtils.TruncateAt.END);
                    LayoutParams subLp = new LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    subLp.topMargin = dp(context, 2);
                    textCol.addView(subtitle, subLp);

                    LayoutParams colLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    colLp.setMarginEnd(dp(context, 4));
                    row.addView(textCol, colLp);

                    ImageView moreBtn = AppIcons.create(context, AppIcons.MORE_VERT, color(context, ON_VARIANT));
                    int btnPad = dp(context, 10);
                    moreBtn.setPadding(btnPad, btnPad, btnPad, btnPad);
                    moreBtn.setClickable(true);
                    moreBtn.setFocusable(true);
                    moreBtn.setContentDescription(context.getString(R.string.ai_model_more_actions));
                    moreBtn.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                    Views.applyPillRipple(moreBtn, 22);
                    moreBtn.setOnClickListener(v -> showProfileActionsMenu(context, moreBtn, profile, localInstalled));
                    row.addView(moreBtn, new LayoutParams(dp(context, 44), dp(context, 44)));

                    row.setOnClickListener(v -> {
                        if (llmBinding) return;
                        LlmProfileStore.setActiveProfile(context, settings, profile.id());
                        syncLlmSelectionInPlace(profile.id(), isLocalPluginInstalled(context), true);
                        onSettingsChanged.run();
                    });

                    llmListContainer.addView(row, new LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    llmRowHolders.add(new LlmRowHolder(profile, row, radio, title, typePill));
                }
            }
        }

        syncLlmSelectionInPlace(activeId, localInstalled, animate);
    }

    private void syncLlmSelectionInPlace(String activeId, boolean localInstalled, boolean animate) {
        Context context = getContext();
        int activeBg = color(context, com.google.android.material.R.attr.colorPrimaryContainer);
        int activeFg = color(context, com.google.android.material.R.attr.colorOnPrimaryContainer);
        int idleBg = color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int idleFg = color(context, ON_VARIANT);

        LlmProfile activeProfile = null;
        llmBinding = true;
        try {
            for (LlmRowHolder holder : llmRowHolders) {
                boolean selected = holder.profile.id().equals(activeId);
                if (selected) {
                    activeProfile = holder.profile;
                }
                if (holder.radio.isChecked() != selected) {
                    holder.radio.setChecked(selected);
                }
                holder.row.setSelected(selected);
                holder.title.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
                AppExpandable.animateChipColors(holder.typePill,
                        selected ? activeBg : idleBg,
                        selected ? activeFg : idleFg,
                        8);
            }
        } finally {
            llmBinding = false;
        }

        testLlmBtn.setEnabled(activeProfile != null);
        boolean showLocalMissing = activeProfile != null && activeProfile.isLocal() && !localInstalled;
        if (animate) {
            AppExpandable.setExpanded(llmLocalMissingWrap, showLocalMissing, true);
        } else {
            AppExpandable.setImmediate(llmLocalMissingWrap, showLocalMissing, null, 0f, 0f);
        }
        refreshLlmDependentControls(context);
    }

    private static String llmProfileSignature(List<LlmProfile> profiles, boolean localInstalled) {
        StringBuilder sb = new StringBuilder();
        sb.append(localInstalled ? '1' : '0').append(';');
        for (LlmProfile profile : profiles) {
            sb.append(profile.id()).append(',')
                    .append(profile.kind().id()).append(',')
                    .append(profile.name()).append(',')
                    .append(profile.localPluginId()).append(',')
                    .append(profile.baseUrl()).append(',')
                    .append(profile.model()).append(';');
        }
        return sb.toString();
    }

    private void showProfileActionsMenu(Context context, View anchor, LlmProfile profile,
                                        boolean localInstalled) {
        PopupMenu menu = new PopupMenu(context, anchor);
        if (profile.isOnline()) {
            menu.getMenu().add(0, 1, 0, R.string.ai_model_edit);
        } else if (!localInstalled) {
            menu.getMenu().add(0, 2, 0, R.string.ai_model_install_plugin);
        }
        menu.getMenu().add(0, 3, 1, R.string.ai_model_delete);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                openOnlineProfileEditor(context, profile);
                return true;
            }
            if (item.getItemId() == 2) {
                if (onOpenPlugin != null) {
                    onOpenPlugin.accept(profile.localPluginId());
                }
                return true;
            }
            if (item.getItemId() == 3) {
                confirmDeleteProfile(context, profile);
                return true;
            }
            return false;
        });
        menu.show();
    }

    private void confirmDeleteProfile(Context context, LlmProfile profile) {
        String name = profile.displayTitle(context.getString(R.string.ai_engine_local_qwen3));
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.ai_model_delete_confirm_title)
                .setMessage(context.getString(R.string.ai_model_delete_confirm_message, name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.ai_model_delete, (dialog, which) -> {
                    LlmProfileStore.deleteProfile(context, settings, profile.id());
                    refreshLlmSection(true);
                    onSettingsChanged.run();
                })
                .show();
    }

    private void showAddModelSheet(Context context) {
        BottomSheetDialog sheet = new BottomSheetDialog(context);
        LinearLayout root = Views.createSheetRoot(context, context.getString(R.string.ai_model_add_title));
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(context, 12), 0, dp(context, 12), dp(context, 20));
        list.addView(addModelSheetRow(context, AppIcons.MEMORY, R.string.ai_mode_local,
                R.string.ai_model_add_local_desc, () -> {
                    sheet.dismiss();
                    showAddLocalModelDialog(context);
                }), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        list.addView(addModelSheetRow(context, AppIcons.EXTERNAL, R.string.ai_model_online,
                R.string.ai_model_add_online_desc, () -> {
                    sheet.dismiss();
                    openOnlineProfileEditor(context, null);
                }), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(list, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.setContentView(root);
        Views.configureBottomSheet(sheet, context);
        sheet.show();
    }

    private static LinearLayout addModelSheetRow(Context context, int iconRes, int titleRes,
                                                 int descRes, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 64));
        row.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        row.setClickable(true);
        row.setFocusable(true);
        Views.applyPillRipple(row, 16);
        UiMotion.attachPressFeedback(row);
        row.setOnClickListener(view -> onClick.run());

        LinearLayout iconBox = new LinearLayout(context);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Views.rounded(context,
                color(context, com.google.android.material.R.attr.colorPrimaryContainer), 20));
        ImageView icon = AppIcons.create(context, iconRes,
                color(context, com.google.android.material.R.attr.colorOnPrimaryContainer));
        iconBox.addView(icon, new LayoutParams(dp(context, 20), dp(context, 20)));
        LayoutParams boxParams = new LayoutParams(dp(context, 40), dp(context, 40));
        boxParams.setMarginEnd(dp(context, 14));
        row.addView(iconBox, boxParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        texts.addView(text(context, titleRes, 15, ON_SURFACE));
        TextView desc = text(context, descRes, 13, ON_VARIANT);
        LayoutParams descParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descParams.topMargin = dp(context, 2);
        texts.addView(desc, descParams);
        row.addView(texts, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void showAddLocalModelDialog(Context context) {
        String qwenName = context.getString(R.string.ai_engine_local_qwen3);
        String status = context.getString(isLocalPluginInstalled(context)
                ? R.string.ai_local_plugin_ready : R.string.ai_local_plugin_missing);
        boolean alreadyAdded = LlmProfileStore.hasProfile(settings, LlmProfile.LOCAL_QWEN3_ID);
        CharSequence optionLabel = context.getString(
                alreadyAdded ? R.string.ai_model_local_option_added : R.string.ai_model_local_option_status,
                qwenName, status);
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.ai_model_add_local_title)
                .setItems(new CharSequence[] {optionLabel}, (dialog, which) -> {
                    if (alreadyAdded) {
                        LlmProfileStore.setActiveProfile(context, settings, LlmProfile.LOCAL_QWEN3_ID);
                    } else {
                        LlmProfileStore.saveProfile(context, settings, LlmProfile.localQwen3(), true);
                    }
                    refreshLlmSection(true);
                    onSettingsChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openOnlineProfileEditor(Context context, LlmProfile editingProfile) {
        AiCorrectionSheet sheetContent = new AiCorrectionSheet(context, settings, editingProfile, () -> {
            refreshLlmSection(true);
            onSettingsChanged.run();
        });
        int titleRes = editingProfile == null
                ? R.string.ai_model_add_online_title
                : R.string.ai_model_edit_online_title;
        android.app.Dialog dialog = showEmbeddedSheet(context, titleRes, sheetContent);
        sheetContent.setOnSavedDismiss(dialog::dismiss);
    }

    private void showExportLanguageDialog(Context context, Runnable onChanged) {
        if (!SubtitleCorrectorFactory.isLlmAvailable(context, settings)
                || !SubtitleCorrectorFactory.isFileTranslateEnabled(settings)) return;
        String[] values = SubtitleLanguages.exportValues();
        String[] labels = SubtitleLanguages.exportLabels(context);
        String[] details = SubtitleLanguages.exportDetails(context);
        String current = SubtitleCorrectorFactory.resolveExportLanguage(settings);

        BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = Views.createSheetRoot(context, context.getString(R.string.export_language_label));
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(VERTICAL);
        body.setPadding(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 24));

        for (int i = 0; i < values.length; i++) {
            final int idx = i;
            String value = values[i];
            boolean selected = value.equals(current);
            MaterialCardView card = AppCards.clickableStandard(context, selected
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainer);
            card.setOnClickListener(v -> {
                dialog.dismiss();
                settings.edit().putString(CaptionSettings.FILE_EXPORT_LANGUAGE, value).apply();
                refreshLlmDependentControls(context);
                onChanged.run();
            });

            LinearLayout inner = new LinearLayout(context);
            inner.setOrientation(VERTICAL);
            inner.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout titleCol = new LinearLayout(context);
            titleCol.setOrientation(VERTICAL);
            TextView title = text(context, 0, 15, selected
                    ? com.google.android.material.R.attr.colorOnSecondaryContainer : ON_SURFACE);
            title.setText(labels[i]);
            title.setTypeface(null, Typeface.BOLD);
            titleCol.addView(title);
            TextView desc = text(context, 0, 13, selected
                    ? com.google.android.material.R.attr.colorOnSecondaryContainer : ON_VARIANT);
            desc.setText(details[i]);
            LayoutParams descLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descLp.topMargin = dp(context, 2);
            titleCol.addView(desc, descLp);
            header.addView(titleCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (selected) {
                ImageView check = new ImageView(context);
                check.setImageResource(R.drawable.ic_state_check);
                check.setColorFilter(color(context, androidx.appcompat.R.attr.colorPrimary));
                LayoutParams checkLp = new LayoutParams(dp(context, 20), dp(context, 20));
                checkLp.setMarginStart(dp(context, 8));
                header.addView(check, checkLp);
            }
            inner.addView(header, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout previewRow = new LinearLayout(context);
            previewRow.setOrientation(HORIZONTAL);
            previewRow.setGravity(Gravity.CENTER_VERTICAL);
            int pillBg = color(context, selected
                    ? com.google.android.material.R.attr.colorSurface
                    : com.google.android.material.R.attr.colorSurfaceContainerHigh);
            int pillFg = color(context, selected
                    ? com.google.android.material.R.attr.colorOnSurface : ON_VARIANT);
            switch (value) {
                case SubtitleLanguages.EXPORT_TARGET -> previewRow.addView(
                        exportFilePill(context, R.string.export_preview_target_file, pillBg, pillFg));
                case SubtitleLanguages.EXPORT_BOTH -> {
                    View srcPill = exportFilePill(context, R.string.export_preview_source_file, pillBg, pillFg);
                    LayoutParams p1 = new LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    p1.setMarginEnd(dp(context, 8));
                    previewRow.addView(srcPill, p1);
                    previewRow.addView(exportFilePill(context, R.string.export_preview_target_file, pillBg, pillFg));
                }
                case SubtitleLanguages.EXPORT_MERGED -> {
                    String targetLang = SubtitleCorrectorFactory.resolveTargetLanguage(settings, true)
                            .toLowerCase(java.util.Locale.US);
                    boolean toEnglish = targetLang.contains("english") || targetLang.contains("英");
                    String srcSample = context.getString(toEnglish
                            ? R.string.translate_preview_dst_zh : R.string.translate_preview_src_en);
                    String dstSample = context.getString(toEnglish
                            ? R.string.translate_preview_src_en : R.string.translate_preview_dst_zh);
                    LinearLayout block = new LinearLayout(context);
                    block.setOrientation(VERTICAL);
                    block.setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8));
                    block.setBackground(Views.rounded(context, pillBg, 10));
                    block.addView(exportFilePillInline(context, R.string.export_preview_bilingual_file, pillFg));
                    TextView sample = new TextView(context);
                    sample.setText(srcSample + "\n" + dstSample);
                    sample.setTextSize(12);
                    sample.setTextColor(color(context, ON_SURFACE));
                    LayoutParams sampleLp = new LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    sampleLp.topMargin = dp(context, 6);
                    block.addView(sample, sampleLp);
                    previewRow.addView(block, new LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                default -> previewRow.addView(
                        exportFilePill(context, R.string.export_preview_source_file, pillBg, pillFg));
            }
            LayoutParams pLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.topMargin = dp(context, 10);
            inner.addView(previewRow, pLp);

            card.addView(inner);
            LayoutParams cardLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (idx > 0) cardLp.topMargin = dp(context, 10);
            body.addView(card, cardLp);
        }

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.addView(body);
        root.addView(scroll, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(root);
        Views.configureBottomSheet(dialog, context);
        dialog.show();
    }

    private static View exportFilePill(Context context, int labelRes, int bgColor, int fgColor) {
        LinearLayout pill = exportFilePillInline(context, labelRes, fgColor);
        pill.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
        pill.setBackground(Views.rounded(context, bgColor, 8));
        return pill;
    }

    private static LinearLayout exportFilePillInline(Context context, int labelRes, int fgColor) {
        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_file_srt);
        icon.setColorFilter(fgColor);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconLp = new LayoutParams(dp(context, 14), dp(context, 14));
        iconLp.setMarginEnd(dp(context, 6));
        pill.addView(icon, iconLp);
        TextView label = new TextView(context);
        label.setText(labelRes);
        label.setTextSize(12);
        label.setTextColor(fgColor);
        pill.addView(label);
        return pill;
    }

    private String overlaySummary(Context context) {
        return context.getString(R.string.settings_overlay_summary,
                CaptionSettings.IntSetting.FONT_SIZE.read(settings),
                CaptionSettings.IntSetting.LINES.read(settings));
    }

    void refreshOverlaySummary() {
        overlayStyleValue.setText(overlaySummary(getContext()));
    }

    private static BottomSheetDialog showEmbeddedSheet(Context context, int titleRes, View content) {
        if (content.getParent() instanceof ViewGroup parent) {
            parent.removeView(content);
        }
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = Views.createSheetRoot(context, context.getString(titleRes));

        NestedScrollView scroll = new NestedScrollView(context);
        LinearLayout pad = new LinearLayout(context);
        pad.setOrientation(VERTICAL);
        pad.setPadding(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 24));
        pad.addView(content, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(pad);
        root.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        Views.configureBottomSheet(dialog, context);
        dialog.setOnDismissListener(d -> {
            if (content.getParent() instanceof ViewGroup parent) {
                parent.removeView(content);
            }
        });
        dialog.show();
        return dialog;
    }

    private LinearLayout groupedCard(Context context, int topMarginDp) {
        MaterialCardView card = AppCards.standard(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(VERTICAL);
        card.addView(body);
        add(this, card, topMarginDp);
        return body;
    }

    private static void addDivider(LinearLayout card) {
        card.addView(AppCards.divider(card.getContext(), 16), new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static View buildTitleWithBadge(Context context, int titleRes, int badgeRes) {
        if (badgeRes == 0) {
            return text(context, titleRes, 15, ON_SURFACE);
        }
        StatusCard.BadgeFlowLayout flow = new StatusCard.BadgeFlowLayout(context, dp(context, 6), dp(context, 4));
        TextView title = text(context, titleRes, 15, ON_SURFACE);
        flow.addView(title, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView badge = new TextView(context);
        badge.setText(badgeRes);
        badge.setTextSize(11);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setTextColor(color(context, com.google.android.material.R.attr.colorOnSecondaryContainer));
        badge.setPadding(dp(context, 7), dp(context, 2), dp(context, 7), dp(context, 2));
        badge.setBackground(Views.rounded(context,
                color(context, com.google.android.material.R.attr.colorSecondaryContainer), 8));
        flow.addView(badge, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return flow;
    }

    private record SwitchRow(LinearLayout row, MaterialSwitch toggle, TextView detail, int defaultDetailRes) {}

    private static MaterialSwitch addSwitchRow(LinearLayout card, int titleRes, int detailRes,
                                               int badgeRes, boolean initial, Consumer<Boolean> onChanged) {
        return addSwitchRowEntry(card, titleRes, detailRes, badgeRes, initial, onChanged).toggle();
    }

    private static SwitchRow addSwitchRowEntry(LinearLayout card, int titleRes, int detailRes,
                                               int badgeRes, boolean initial, Consumer<Boolean> onChanged) {
        Context context = card.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(VERTICAL);
        textCol.addView(buildTitleWithBadge(context, titleRes, badgeRes));
        TextView detail = text(context, detailRes, 13, ON_VARIANT);
        detail.setVisibility(detailRes != 0 ? View.VISIBLE : View.GONE);
        LayoutParams detailParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(context, 2);
        textCol.addView(detail, detailParams);
        LayoutParams colParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        colParams.setMarginEnd(dp(context, 12));
        row.addView(textCol, colParams);
        MaterialSwitch toggle = new MaterialSwitch(context);
        toggle.setMinHeight(dp(context, 48));
        toggle.setContentDescription(context.getString(titleRes));
        toggle.setChecked(initial);
        toggle.setOnCheckedChangeListener((button, checked) -> onChanged.accept(checked));
        row.addView(toggle);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.toggle();
        });
        card.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new SwitchRow(row, toggle, detail, detailRes);
    }

    private record PickerRow(LinearLayout row, TextView value, TextView detail, ImageView chevron) {}

    private static TextView addPickerRow(LinearLayout card, int titleRes, int detailRes,
                                         CharSequence initialValue, Consumer<TextView> onClick) {
        return addPickerRowEntry(card, titleRes, detailRes, initialValue, onClick).value();
    }

    private static PickerRow addPickerRowEntry(LinearLayout card, int titleRes, int detailRes,
                                               CharSequence initialValue, Consumer<TextView> onClick) {
        Context context = card.getContext();
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(VERTICAL);
        wrapper.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 32));

        TextView title = text(context, titleRes, 15, ON_SURFACE);
        LayoutParams titleParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleParams.setMarginEnd(dp(context, 8));
        header.addView(title, titleParams);

        TextView valueView = text(context, 0, 14, ON_VARIANT);
        valueView.setText(initialValue);
        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.END);
        int valueMaxDp = context.getResources().getConfiguration().screenWidthDp >= 600 ? 280 : 160;
        valueView.setMaxWidth(dp(context, valueMaxDp));
        header.addView(valueView);

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(color(context, ON_VARIANT));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams chevParams = new LayoutParams(dp(context, 18), dp(context, 18));
        chevParams.setMarginStart(dp(context, 4));
        header.addView(chevron, chevParams);

        wrapper.addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView detail = text(context, detailRes, 13, ON_VARIANT);
        detail.setVisibility(detailRes != 0 ? View.VISIBLE : View.GONE);
        LayoutParams detailParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(context, 2);
        wrapper.addView(detail, detailParams);

        wrapper.setMinimumHeight(dp(context, 56));
        wrapper.setGravity(Gravity.CENTER_VERTICAL);
        wrapper.setClickable(true);
        wrapper.setFocusable(true);
        wrapper.setOnClickListener(v -> onClick.accept(valueView));
        card.addView(wrapper, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new PickerRow(wrapper, valueView, detail, chevron);
    }

    private static View addActionRow(LinearLayout card, int titleRes, Runnable onClick) {
        return addActionRow(card, titleRes, 0, onClick);
    }

    private static View addActionRow(LinearLayout card, int titleRes, int detailRes, Runnable onClick) {
        Context context = card.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(VERTICAL);
        TextView title = text(context, titleRes, 15, ON_SURFACE);
        textCol.addView(title);
        if (detailRes != 0) {
            TextView detail = text(context, detailRes, 13, ON_VARIANT);
            LayoutParams detailParams = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            detailParams.topMargin = dp(context, 2);
            textCol.addView(detail, detailParams);
        }
        LayoutParams colParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        colParams.setMarginEnd(dp(context, 8));
        row.addView(textCol, colParams);

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(color(context, ON_VARIANT));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron, new LayoutParams(dp(context, 18), dp(context, 18)));

        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());
        card.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    static CharSequence audioTrackLabel(Context context, String pref) {
        return context.getString(switch (pref) {
            case "first" -> R.string.export_track_first;
            case "en" -> R.string.export_track_en;
            case "zh" -> R.string.export_track_zh;
            case "ja" -> R.string.export_track_ja;
            case "ko" -> R.string.export_track_ko;
            default -> R.string.export_track_auto;
        });
    }

    private void showAudioTrackDialog(Context context, TextView valueView, Runnable onChanged) {
        String[] values = {"auto", "first", "en", "zh", "ja", "ko"};
        CharSequence[] labels = {
                context.getString(R.string.export_track_auto_option),
                context.getString(R.string.export_track_first),
                context.getString(R.string.export_track_en),
                context.getString(R.string.export_track_zh),
                context.getString(R.string.export_track_ja),
                context.getString(R.string.export_track_ko)
        };
        String current = settings.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto");
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                checked = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.export_audio_track)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    settings.edit().putString(CaptionSettings.AUDIO_TRACK_PREFERENCE, values[which]).apply();
                    valueView.setText(audioTrackLabel(context, values[which]));
                    onChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static CharSequence currentLanguageLabel(Context context) {
        String tags = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        if (tags.startsWith("zh")) return context.getString(R.string.language_zh);
        if (tags.startsWith("en")) return context.getString(R.string.language_en);
        return context.getString(R.string.language_system);
    }

    private static void showLanguageDialog(Context context) {
        String tags = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        int checked = tags.startsWith("zh") ? 1 : tags.startsWith("en") ? 2 : 0;
        CharSequence[] options = {
                context.getString(R.string.language_system),
                context.getString(R.string.language_zh),
                context.getString(R.string.language_en)
        };
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.language_label)
                .setSingleChoiceItems(options, checked, (dialog, which) -> {
                    dialog.dismiss();
                    LocaleListCompat next = switch (which) {
                        case 1 -> LocaleListCompat.forLanguageTags("zh");
                        case 2 -> LocaleListCompat.forLanguageTags("en");
                        default -> LocaleListCompat.getEmptyLocaleList();
                    };
                    if (!next.equals(AppCompatDelegate.getApplicationLocales())) {
                        AppCompatDelegate.setApplicationLocales(next);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static TextView addSwitchRowWithDetail(LinearLayout card, int titleRes, int badgeRes,
                                                   CharSequence detailText,
                                                   boolean initial, Consumer<Boolean> onChanged) {
        Context context = card.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(VERTICAL);
        textCol.addView(buildTitleWithBadge(context, titleRes, badgeRes));
        TextView detail = text(context, 0, 13, ON_VARIANT);
        detail.setText(detailText);
        LayoutParams detailParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(context, 2);
        textCol.addView(detail, detailParams);
        LayoutParams colParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        colParams.setMarginEnd(dp(context, 12));
        row.addView(textCol, colParams);
        MaterialSwitch toggle = new MaterialSwitch(context);
        toggle.setMinHeight(dp(context, 48));
        toggle.setContentDescription(context.getString(titleRes));
        toggle.setChecked(initial);
        toggle.setOnCheckedChangeListener((buttonView, checked) -> onChanged.accept(checked));
        row.addView(toggle);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.toggle();
        });
        card.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return detail;
    }

    private void showTargetLangDialog(Context context, boolean isFile, Runnable onChanged) {
        if (!SubtitleCorrectorFactory.isLlmAvailable(context, settings)) return;
        if (isFile ? !SubtitleCorrectorFactory.isFileTranslateEnabled(settings)
                : !SubtitleCorrectorFactory.isLiveTranslateEnabled(settings)) return;
        String current = SubtitleCorrectorFactory.resolveTargetLanguage(settings, isFile);
        String prefKey = isFile ? CaptionSettings.AI_FILE_TARGET_LANG : CaptionSettings.AI_LIVE_TARGET_LANG;
        String[] allCodes = SubtitleLanguages.CODES;
        String[] allLabels = SubtitleLanguages.labels(context);
        int presetCount = allCodes.length - 1;
        String[] codes = new String[presetCount];
        CharSequence[] labels = new CharSequence[presetCount + 1];
        System.arraycopy(allCodes, 1, codes, 0, presetCount);
        System.arraycopy(allLabels, 1, labels, 0, presetCount);

        boolean isCustom = !SubtitleLanguages.isPreset(current) && !current.isBlank();
        labels[presetCount] = isCustom
                ? context.getString(R.string.translate_target_custom_current, current)
                : context.getString(R.string.translate_target_custom);

        int checked = presetCount;
        if (!isCustom) {
            checked = 0;
            for (int i = 0; i < codes.length; i++) {
                if (codes[i].equals(current)) {
                    checked = i;
                    break;
                }
            }
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.translate_target_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == presetCount) {
                        showCustomTargetLangDialog(context, isFile, isCustom ? current : "", onChanged);
                    } else {
                        settings.edit().putString(prefKey, codes[which]).apply();
                        refreshLlmDependentControls(context);
                        onChanged.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showCustomTargetLangDialog(Context context, boolean isFile, String initial,
                                            Runnable onChanged) {
        String prefKey = isFile ? CaptionSettings.AI_FILE_TARGET_LANG : CaptionSettings.AI_LIVE_TARGET_LANG;
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(VERTICAL);
        container.setPadding(dp(context, 24), dp(context, 12), dp(context, 24), dp(context, 4));
        TextInputLayout inputLayout = new TextInputLayout(context);
        inputLayout.setHint(context.getString(R.string.translate_target_custom_hint));
        TextInputEditText input = new TextInputEditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        if (!initial.isEmpty()) {
            input.setText(initial);
            input.setSelection(initial.length());
        }
        inputLayout.addView(input);
        container.addView(inputLayout, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.translate_target_custom_title)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    Editable raw = input.getText();
                    String chosen = raw == null ? "" : raw.toString().trim();
                    if (chosen.isEmpty()) {
                        inputLayout.setError(context.getString(R.string.translate_target_custom_empty));
                        return;
                    }
                    settings.edit().putString(prefKey, chosen).apply();
                    refreshLlmDependentControls(context);
                    onChanged.run();
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private void showLiveDisplayModeSheet(Context context, Runnable onChanged) {
        if (!SubtitleCorrectorFactory.isLlmAvailable(context, settings)
                || !SubtitleCorrectorFactory.isLiveTranslateEnabled(settings)) return;
        String[] values = SubtitleLanguages.liveModeValues();
        String[] labels = SubtitleLanguages.liveModeLabels(context);
        int[] descs = {
                R.string.translate_mode_preview_target_desc,
                R.string.translate_mode_preview_bilingual_desc,
                R.string.translate_mode_preview_split_desc
        };
        String current = SubtitleCorrectorFactory.resolveDisplayMode(settings, true);
        String targetLang = SubtitleCorrectorFactory.resolveTargetLanguage(settings, false).toLowerCase(java.util.Locale.US);
        boolean toEnglish = targetLang.contains("english") || targetLang.contains("英");
        String srcSample = context.getString(toEnglish ? R.string.translate_preview_dst_zh : R.string.translate_preview_src_en);
        String dstSample = context.getString(toEnglish ? R.string.translate_preview_src_en : R.string.translate_preview_dst_zh);

        BottomSheetDialog dialog = new BottomSheetDialog(context);
        LinearLayout root = Views.createSheetRoot(context, context.getString(R.string.translate_mode_label));
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(VERTICAL);
        body.setPadding(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 24));

        for (int i = 0; i < values.length; i++) {
            final int idx = i;
            boolean selected = values[i].equals(current);
            MaterialCardView card = AppCards.clickableStandard(context, selected
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainer);
            card.setOnClickListener(v -> {
                dialog.dismiss();
                settings.edit().putString(CaptionSettings.TRANSLATE_DISPLAY_MODE, values[idx]).apply();
                refreshLlmDependentControls(context);
                onChanged.run();
            });

            LinearLayout inner = new LinearLayout(context);
            inner.setOrientation(VERTICAL);
            inner.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout titleCol = new LinearLayout(context);
            titleCol.setOrientation(VERTICAL);
            TextView title = text(context, 0, 15, selected
                    ? com.google.android.material.R.attr.colorOnSecondaryContainer : ON_SURFACE);
            title.setText(labels[i]);
            title.setTypeface(null, Typeface.BOLD);
            titleCol.addView(title);
            TextView desc = text(context, descs[i], 13, selected
                    ? com.google.android.material.R.attr.colorOnSecondaryContainer : ON_VARIANT);
            LayoutParams descLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descLp.topMargin = dp(context, 2);
            titleCol.addView(desc, descLp);
            header.addView(titleCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (selected) {
                ImageView check = new ImageView(context);
                check.setImageResource(R.drawable.ic_state_check);
                check.setColorFilter(color(context, androidx.appcompat.R.attr.colorPrimary));
                LayoutParams checkLp = new LayoutParams(dp(context, 20), dp(context, 20));
                checkLp.setMarginStart(dp(context, 8));
                header.addView(check, checkLp);
            }
            inner.addView(header, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Realistic miniature overlay preview matching CaptionOverlay rendering
            LinearLayout previewWrap = new LinearLayout(context);
            previewWrap.setOrientation(VERTICAL);
            previewWrap.setGravity(Gravity.CENTER_HORIZONTAL);
            previewWrap.setPadding(dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8));
            previewWrap.setBackground(Views.rounded(context, Views.captionBackground(78), 10));

            if (SubtitleLanguages.MODE_SPLIT.equals(values[i])) {
                TextView srcLine = new TextView(context);
                srcLine.setText(srcSample);
                srcLine.setTextSize(11);
                srcLine.setTextColor(0xccffffff);
                srcLine.setGravity(Gravity.CENTER);
                previewWrap.addView(srcLine);
                View line = new View(context);
                line.setBackgroundColor(0x33ffffff);
                LayoutParams divLp = new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 1)));
                divLp.topMargin = dp(context, 4);
                divLp.bottomMargin = dp(context, 4);
                previewWrap.addView(line, divLp);
                TextView dstLine = new TextView(context);
                dstLine.setText(dstSample);
                dstLine.setTextSize(13);
                dstLine.setTextColor(Color.WHITE);
                dstLine.setGravity(Gravity.CENTER);
                previewWrap.addView(dstLine);
            } else if (SubtitleLanguages.MODE_BILINGUAL.equals(values[i])) {
                TextView merged = new TextView(context);
                merged.setText(srcSample + "\n" + dstSample);
                merged.setTextSize(13);
                merged.setTextColor(Color.WHITE);
                merged.setGravity(Gravity.CENTER);
                previewWrap.addView(merged);
            } else {
                TextView targetOnly = new TextView(context);
                targetOnly.setText(dstSample);
                targetOnly.setTextSize(13);
                targetOnly.setTextColor(Color.WHITE);
                targetOnly.setGravity(Gravity.CENTER);
                previewWrap.addView(targetOnly);
            }
            LayoutParams pLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.topMargin = dp(context, 10);
            inner.addView(previewWrap, pLp);

            card.addView(inner);
            LayoutParams cardLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cardLp.topMargin = dp(context, 10);
            body.addView(card, cardLp);
        }

        NestedScrollView scroll = new NestedScrollView(context);
        scroll.addView(body);
        root.addView(scroll, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(root);
        Views.configureBottomSheet(dialog, context);
        dialog.show();
    }
}
