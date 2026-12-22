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
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.offlinecaptions.R;
import org.offlinecaptions.session.InferenceDiagnostics;
import org.offlinecaptions.settings.CaptionSettings;

import java.util.function.Consumer;

@SuppressLint("ViewConstructor") // Built programmatically with navigation and action callbacks.
final class SettingsPage extends LinearLayout {
    private final View liveSection;
    private final View fileSection;
    private final View llmSection;
    private final MaterialSwitch liveLlmSwitch;
    private final TextView exportAppliesNext;
    private final SharedPreferences settings;

    SettingsPage(Context context, SharedPreferences settings, String version, int edition,
                 OverlayStyleSheet overlayContent, Consumer<Boolean> onPauseBasedChanged,
                 Runnable onSettingsChanged, Runnable onTestLlm, Runnable onExportDiagnostics,
                 Runnable onUpdate, Runnable onSource, Runnable onFeedback) {
        super(context);
        this.settings = settings;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        add(this, heading(context, R.string.tab_settings), 0);

        // 1. General
        add(this, sectionHeading(context, R.string.settings_general), 20);
        LinearLayout generalCard = groupedCard(context, 8);
        addPickerRow(generalCard, R.string.language_label, 0,
                currentLanguageLabel(context), valueView -> showLanguageDialog(context));

        // 2. Live captions
        liveSection = sectionHeading(context, R.string.settings_live_captions);
        add(this, liveSection, 24);
        LinearLayout liveCard = groupedCard(context, 8);
        liveCard.addView(overlayContent);
        addDivider(liveCard);
        liveLlmSwitch = addSwitchRow(liveCard, R.string.ai_live_correction, R.string.ai_live_correction_detail,
                settings.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false), checked -> {
                    settings.edit().putBoolean(CaptionSettings.AI_LIVE_CORRECTION, checked).apply();
                    if (checked && "local".equals(settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online"))) {
                        new MaterialAlertDialogBuilder(context)
                                .setTitle(R.string.ai_live_local_notice_title)
                                .setMessage(R.string.ai_live_local_notice_message)
                                .setPositiveButton(android.R.string.ok, null)
                                .show();
                    }
                    onSettingsChanged.run();
                });
        addDivider(liveCard);
        addPickerRow(liveCard, R.string.translate_target_label, R.string.translate_target_detail,
                org.offlinecaptions.ai.SubtitleLanguages.label(context,
                        settings.getString(CaptionSettings.AI_LIVE_TARGET_LANG, "")),
                valueView -> showTargetLangDialog(context, CaptionSettings.AI_LIVE_TARGET_LANG,
                        valueView, onSettingsChanged));
        addDivider(liveCard);
        addPickerRow(liveCard, R.string.translate_mode_label, 0,
                org.offlinecaptions.ai.SubtitleLanguages.modeLabel(context,
                        settings.getString(CaptionSettings.AI_LIVE_DISPLAY_MODE,
                                org.offlinecaptions.ai.SubtitleLanguages.MODE_SPLIT)),
                valueView -> showDisplayModeDialog(context, CaptionSettings.AI_LIVE_DISPLAY_MODE,
                        true, valueView, onSettingsChanged));

        // 3. Video subtitle generation
        fileSection = sectionHeading(context, R.string.settings_video_subtitles);
        add(this, fileSection, 24);
        LinearLayout fileCard = groupedCard(context, 8);
        addPickerRow(fileCard, R.string.export_audio_track, R.string.export_audio_track_description,
                audioTrackLabel(context, settings.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto")),
                valueView -> showAudioTrackDialog(context, valueView, onSettingsChanged));
        addDivider(fileCard);
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT, false);
        addSwitchRow(fileCard, R.string.export_pause_based, R.string.export_pause_description,
                pauseBased, checked -> {
                    settings.edit().putBoolean(CaptionSettings.PAUSE_BASED_EXPORT, checked).apply();
                    onPauseBasedChanged.accept(checked);
                    onSettingsChanged.run();
                });
        exportAppliesNext = text(context, R.string.export_applies_next, 13, ON_VARIANT);
        exportAppliesNext.setVisibility(View.GONE);
        add(fileCard, exportAppliesNext, 6);
        addDivider(fileCard);
        addSwitchRow(fileCard, R.string.ai_file_correction, R.string.ai_file_correction_detail,
                settings.getBoolean(CaptionSettings.AI_FILE_CORRECTION, false), checked -> {
                    settings.edit().putBoolean(CaptionSettings.AI_FILE_CORRECTION, checked).apply();
                    onSettingsChanged.run();
                });
        addDivider(fileCard);
        addPickerRow(fileCard, R.string.translate_target_label, R.string.translate_target_detail,
                org.offlinecaptions.ai.SubtitleLanguages.label(context,
                        settings.getString(CaptionSettings.AI_FILE_TARGET_LANG, "")),
                valueView -> showTargetLangDialog(context, CaptionSettings.AI_FILE_TARGET_LANG,
                        valueView, onSettingsChanged));
        addDivider(fileCard);
        addPickerRow(fileCard, R.string.translate_mode_label, 0,
                org.offlinecaptions.ai.SubtitleLanguages.modeLabel(context,
                        settings.getString(CaptionSettings.AI_FILE_DISPLAY_MODE,
                                org.offlinecaptions.ai.SubtitleLanguages.MODE_BILINGUAL)),
                valueView -> showDisplayModeDialog(context, CaptionSettings.AI_FILE_DISPLAY_MODE,
                        false, valueView, onSettingsChanged));

        // 4. LLM correction engine
        llmSection = sectionHeading(context, R.string.settings_llm_config);
        add(this, llmSection, 24);
        LinearLayout llmCard = groupedCard(context, 8);
        AiCorrectionSheet aiConfig = new AiCorrectionSheet(context, settings, () -> {
            refreshLlmAvailability();
            onSettingsChanged.run();
        });
        llmCard.addView(aiConfig);
        refreshLlmAvailability();
        addDivider(llmCard);
        add(llmCard, iconButton(context, R.string.ai_test_chat_open,
                R.drawable.ic_state_play, true, onTestLlm), 4);

        // 5. Diagnostics
        add(this, sectionHeading(context, R.string.settings_diagnostics), 24);
        LinearLayout diagCard = groupedCard(context, 8);
        addSwitchRow(diagCard, R.string.diagnostics_record, R.string.diagnostics_detail,
                InferenceDiagnostics.enabled(context), checked -> InferenceDiagnostics.setEnabled(context, checked));
        addDivider(diagCard);
        add(diagCard, iconButton(context, R.string.diagnostics_export,
                R.drawable.ic_action_external, true, onExportDiagnostics), 4);

        // 6. About
        add(this, sectionHeading(context, R.string.about), 24);
        LinearLayout aboutCard = groupedCard(context, 8);
        TextView appName = text(context, R.string.app_title, 18, ON_SURFACE);
        appName.setTypeface(null, Typeface.BOLD);
        add(aboutCard, appName, 0);
        TextView versionLabel = text(context, 0, 13, ON_VARIANT);
        versionLabel.setText(context.getString(R.string.about_version_info, version, context.getString(edition)));
        add(aboutCard, versionLabel, 4);
        addDivider(aboutCard);
        MaterialButton update = iconButton(context, R.string.check_updates,
                R.drawable.ic_action_external, true, onUpdate);
        update.setId(R.id.check_updates);
        add(aboutCard, update, 0);
        add(aboutCard, iconButton(context, R.string.about_source,
                R.drawable.ic_action_external, false, onSource), 8);
        add(aboutCard, iconButton(context, R.string.about_feedback,
                R.drawable.ic_action_external, false, onFeedback), 8);
    }

    View liveSection() {
        return liveSection;
    }

    View fileSection() {
        return fileSection;
    }

    View llmSection() {
        return llmSection;
    }

    void setExportAppliesNextVisible(boolean visible) {
        int next = visible ? View.VISIBLE : View.GONE;
        if (exportAppliesNext.getVisibility() != next) {
            UiMotion.beginTransition(this);
            exportAppliesNext.setVisibility(next);
        }
    }

    private void refreshLlmAvailability() {
        liveLlmSwitch.setEnabled(true);
    }

    private LinearLayout groupedCard(Context context, int topMarginDp) {
        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(color(context, com.google.android.material.R.attr.colorSurfaceContainer));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setRadius(dp(context, 20));
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(VERTICAL);
        int pad = dp(context, 16);
        body.setPadding(pad, pad, pad, pad);
        card.addView(body);
        add(this, card, topMarginDp);
        return body;
    }

    private static void addDivider(LinearLayout card) {
        Context context = card.getContext();
        MaterialDivider divider = new MaterialDivider(context);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(context, 12);
        params.bottomMargin = dp(context, 12);
        card.addView(divider, params);
    }

    private static MaterialSwitch addSwitchRow(LinearLayout card, int titleRes, int detailRes,
                                               boolean initial, Consumer<Boolean> onChanged) {
        Context context = card.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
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
        colParams.setMarginEnd(dp(context, 12));
        row.addView(textCol, colParams);
        MaterialSwitch toggle = new MaterialSwitch(context);
        toggle.setMinHeight(dp(context, 48));
        toggle.setContentDescription(context.getString(titleRes));
        toggle.setChecked(initial);
        toggle.setOnCheckedChangeListener((button, checked) -> onChanged.accept(checked));
        row.addView(toggle);
        card.addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return toggle;
    }

    private static void addPickerRow(LinearLayout card, int titleRes, int detailRes,
                                     CharSequence initialValue, Consumer<TextView> onClick) {
        Context context = card.getContext();
        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(VERTICAL);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 48));

        TextView title = text(context, titleRes, 15, ON_SURFACE);
        LayoutParams titleParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleParams.setMarginEnd(dp(context, 8));
        header.addView(title, titleParams);

        TextView valueView = text(context, 0, 14, ON_VARIANT);
        valueView.setText(initialValue);
        valueView.setSingleLine(true);
        valueView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(valueView);

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(color(context, ON_VARIANT));
        LayoutParams chevParams = new LayoutParams(dp(context, 18), dp(context, 18));
        chevParams.setMarginStart(dp(context, 4));
        header.addView(chevron, chevParams);

        wrapper.addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (detailRes != 0) {
            TextView detail = text(context, detailRes, 13, ON_VARIANT);
            LayoutParams detailParams = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            detailParams.topMargin = dp(context, 2);
            wrapper.addView(detail, detailParams);
        }
        wrapper.setClickable(true);
        wrapper.setFocusable(true);
        wrapper.setOnClickListener(v -> onClick.accept(valueView));
        card.addView(wrapper, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
                context.getString(R.string.export_track_auto),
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
                    valueView.setText(labels[which]);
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

    private void showTargetLangDialog(Context context, String prefKey, TextView valueView,
                                      Runnable onSettingsChanged) {
        String current = settings.getString(prefKey, "");
        int checked = org.offlinecaptions.ai.SubtitleLanguages.indexOf(current);
        String[] labels = org.offlinecaptions.ai.SubtitleLanguages.labels(context);
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.translate_target_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    String code = org.offlinecaptions.ai.SubtitleLanguages.CODES[which];
                    settings.edit().putString(prefKey, code).apply();
                    valueView.setText(labels[which]);
                    onSettingsChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showDisplayModeDialog(Context context, String prefKey, boolean isLive,
                                       TextView valueView, Runnable onSettingsChanged) {
        String[] values = isLive
                ? org.offlinecaptions.ai.SubtitleLanguages.liveModeValues()
                : org.offlinecaptions.ai.SubtitleLanguages.fileModeValues();
        String[] labels = isLive
                ? org.offlinecaptions.ai.SubtitleLanguages.liveModeLabels(context)
                : org.offlinecaptions.ai.SubtitleLanguages.fileModeLabels(context);
        String fallback = isLive
                ? org.offlinecaptions.ai.SubtitleLanguages.MODE_SPLIT
                : org.offlinecaptions.ai.SubtitleLanguages.MODE_BILINGUAL;
        String current = settings.getString(prefKey, fallback);
        int checked = org.offlinecaptions.ai.SubtitleLanguages.modeIndex(values, current);
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.translate_mode_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    settings.edit().putString(prefKey, values[which]).apply();
                    valueView.setText(labels[which]);
                    onSettingsChanged.run();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
