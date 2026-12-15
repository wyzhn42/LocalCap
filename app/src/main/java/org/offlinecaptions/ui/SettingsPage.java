package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.column;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.heading;
import static org.offlinecaptions.ui.Views.iconButton;
import static org.offlinecaptions.ui.Views.sectionHeading;
import static org.offlinecaptions.ui.Views.text;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import org.offlinecaptions.R;
import org.offlinecaptions.session.InferenceDiagnostics;

@SuppressLint("ViewConstructor") // Built programmatically with navigation and action callbacks.
final class SettingsPage extends LinearLayout {
    private final StatusCard aiCorrectionCard;
    private final SharedPreferences settings;

    SettingsPage(Context context, SharedPreferences settings, String version, int edition,
                 Runnable onOverlayStyle, Runnable onExportOptions, Runnable onAiCorrection,
                 Runnable onExportDiagnostics, Runnable onUpdate, Runnable onSource, Runnable onFeedback) {
        super(context);
        this.settings = settings;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        add(this, heading(context, R.string.tab_settings), 0);

        add(this, sectionHeading(context, R.string.settings_general), 20);
        StatusCard languageCard = new StatusCard(context, R.string.language_label, R.drawable.ic_tab_models,
                () -> showLanguageDialog(context));
        languageCard.setValue(currentLanguageLabel(context));
        add(this, languageCard, 8);

        add(this, sectionHeading(context, R.string.settings_captions_export), 24);
        add(this, new StatusCard(context, R.string.appearance_label,
                R.drawable.ic_action_style, onOverlayStyle), 8);
        add(this, new StatusCard(context, R.string.export_options,
                R.drawable.ic_action_folder, onExportOptions), 8);
        aiCorrectionCard = new StatusCard(context, R.string.ai_correction_title,
                R.drawable.ic_tab_plugins, onAiCorrection);
        refreshAiSummary();
        add(this, aiCorrectionCard, 8);

        add(this, sectionHeading(context, R.string.settings_diagnostics), 24);
        MaterialSwitch diagnostics = new MaterialSwitch(context);
        diagnostics.setText(R.string.diagnostics_record);
        diagnostics.setMinHeight(dp(context, 48));
        diagnostics.setChecked(InferenceDiagnostics.enabled(context));
        diagnostics.setOnCheckedChangeListener((button, checked) ->
                InferenceDiagnostics.setEnabled(context, checked));
        add(this, diagnostics, 8);
        add(this, text(context, R.string.diagnostics_detail, 14, ON_VARIANT), 4);
        add(this, iconButton(context, R.string.diagnostics_export,
                R.drawable.ic_action_external, true, onExportDiagnostics), 8);

        add(this, sectionHeading(context, R.string.about), 24);
        TextView appName = text(context, R.string.app_title, 20, ON_SURFACE);
        appName.setTypeface(null, Typeface.BOLD);
        add(this, appName, 10);
        TextView versionLabel = text(context, 0, 14, ON_VARIANT);
        versionLabel.setText(context.getString(R.string.about_version_info, version,
                context.getString(edition)));
        add(this, versionLabel, 4);
        add(this, text(context, R.string.about_description, 15, ON_SURFACE), 10);

        MaterialCardView aboutQaCard = new MaterialCardView(context);
        aboutQaCard.setCardBackgroundColor(color(context, com.google.android.material.R.attr.colorSurfaceContainer));
        aboutQaCard.setStrokeWidth(0);
        aboutQaCard.setCardElevation(0);
        aboutQaCard.setRadius(dp(context, 20));
        LinearLayout aboutQa = column(context, 16);
        Views.addQaItem(aboutQa, R.drawable.ic_about, R.string.about_privacy,
                R.string.about_privacy_detail, true);
        Views.addQaItem(aboutQa, R.drawable.ic_action_folder, R.string.about_storage,
                R.string.about_storage_detail, false);
        aboutQaCard.addView(aboutQa);
        add(this, aboutQaCard, 12);

        MaterialButton update = iconButton(context, R.string.check_updates,
                R.drawable.ic_action_external, true, onUpdate);
        update.setId(R.id.check_updates);
        add(this, update, 14);
        add(this, iconButton(context, R.string.about_source,
                R.drawable.ic_action_external, true, onSource), 4);
        add(this, iconButton(context, R.string.about_feedback,
                R.drawable.ic_action_external, true, onFeedback), 4);
    }

    void refreshAiSummary() {
        aiCorrectionCard.setValue(AiCorrectionSheet.summary(getContext(), settings));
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
}
