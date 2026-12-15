package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.slider.Slider;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.card.MaterialCardView;

import org.offlinecaptions.R;
import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.session.InferenceDiagnostics;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.CaptionSettings.Appearance;
import org.offlinecaptions.settings.CaptionSettings.IntSetting;
import org.offlinecaptions.settings.HardwareAcceleration;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public final class MainScreen {
    public record FileActions(Runnable pickFiles, Runnable pickInputFolder, Runnable pickOutputFolder,
                              Runnable generate, Runnable cancel, Runnable stopLive, Runnable discard) {}
    private static final int ON_SURFACE = com.google.android.material.R.attr.colorOnSurface;
    private static final int ON_VARIANT = com.google.android.material.R.attr.colorOnSurfaceVariant;
    private final Context context;
    private final SharedPreferences settings;
    private final LinearLayout root;
    private final NavigationBarView navigation;
    private final ScrollView captionsPage;
    private final LinearLayout filesPage;
    private final FileSubtitlePage fileSubtitles;
    private final TextView status;
    private final MaterialButton actionButton;
    private final StatusCard currentModel;
    private final DashboardMetricCard resourceUsage;
    private final DashboardMetricCard acceleration;
    private CharSequence selectedModelValue = "";
    private CharSequence activeModelValue = "";
    private final MaterialButton fileProgress;
    private final ScrollView pluginsPage;
    private final ScrollView settingsPage;
    private final StatusCard languageCard;
    private final LinearLayout overlayContent;
    private final LinearLayout aboutContent;
    private final LinearLayout exportOptions;
    private final LinearLayout inferenceSettings;
    private final TextView accelerationExplanation;
    private final TextView exportAppliesNext;
    private BottomSheetDialog sheet;
    private int currentSheet;
    public static final int SHEET_MODEL = 1;
    public static final int SHEET_OVERLAY = 2;
    public static final int SHEET_ABOUT = 3;
    public static final int SHEET_EXPORT_OPTIONS = 4;
    public static final int SHEET_INFERENCE_SETTINGS = 5;
    private final LinearLayout modelList;
    private final TextView modelHint;
    private final TextView modelStatus;
    private final MaterialButton importButton;
    private final Consumer<ModelPack> onSelect;
    private final Consumer<ModelPack> onDownloadPlugin;
    private final boolean accelerationSupported;
    private final Consumer<Boolean> onAccelerationChanged;
    private final TextView preview;
    private final LinearLayout previewBox;
    private final Button previewStop;
    private final CenteredFrame previewFrame;
    private List<ModelLibrary.Option> renderedModels = Collections.emptyList();
    private String renderedSelection = "";
    private boolean renderedSelectable;

    public MainScreen(Context context, SharedPreferences settings, Runnable onAction,
                      Runnable onImport, Runnable onDownload, Runnable onUpdate,
                      Runnable onSource, Runnable onFeedback,
                      Consumer<ModelPack> onSelect, Consumer<ModelPack> onDownloadPlugin, FileActions fileActions,
                      String version, int edition, boolean accelerationSupported, boolean accelerationEnabled,
                      Consumer<Boolean> onAccelerationChanged, Runnable onExportDiagnostics) {
        this.context = context;
        this.settings = settings;
        this.onSelect = onSelect;
        this.onDownloadPlugin = onDownloadPlugin;
        this.accelerationSupported = accelerationSupported;
        this.onAccelerationChanged = onAccelerationChanged;
        root = column(0);
        root.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));
        MaterialToolbar toolbar = new MaterialToolbar(context);
        toolbar.setTitle(R.string.app_title);
        toolbar.setTitleTextColor(color(ON_SURFACE));
        add(root, toolbar, 0);

        boolean wide = context.getResources().getConfiguration().screenWidthDp >= 600;
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        FrameLayout pages = new FrameLayout(context);
        navigation = wide ? new NavigationRailView(context) : new BottomNavigationView(context);
        navigation.setId(R.id.bottom_navigation);
        Menu menu = navigation.getMenu();
        menu.add(Menu.NONE, R.id.nav_captions, 0, R.string.tab_captions).setIcon(R.drawable.ic_tab_captions);
        menu.add(Menu.NONE, R.id.nav_files, 1, R.string.tab_files).setIcon(R.drawable.ic_tab_files);
        menu.add(Menu.NONE, R.id.nav_plugins, 2, R.string.tab_plugins).setIcon(R.drawable.ic_tab_plugins);
        menu.add(Menu.NONE, R.id.nav_settings, 3, R.string.tab_settings).setIcon(R.drawable.ic_tab_settings);
        navigation.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
        if (wide) {
            body.addView(navigation, new LinearLayout.LayoutParams(dp(context, 104),
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }
        body.addView(pages, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        if (!wide) {
            root.addView(navigation, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            root.setPadding(bars.left, bars.top, bars.right, wide ? bars.bottom : 0);
            if (!wide) {
                navigation.setPadding(0, 0, 0, bars.bottom);
            }
            return WindowInsetsCompat.CONSUMED;
        });

        LinearLayout captions = column(24);
        captionsPage = page(pages, captions);
        add(captions, heading(R.string.tab_captions), 0);
        status = text(R.string.status_off, 16, ON_VARIANT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(captions, status, 8);
        actionButton = button(R.string.start, false, onAction);
        actionButton.setId(R.id.caption_action);
        actionButton.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        add(captions, actionButton, 16);
        fileProgress = button(R.string.file_view, true, () -> navigateTo(R.id.nav_files));
        add(captions, fileProgress, 8);
        StatusCard overlay = new StatusCard(context, R.string.appearance_label,
                R.drawable.ic_action_style, () -> openSheet(SHEET_OVERLAY));
        add(captions, overlay, 12);

        TextView dashboardHeading = text(R.string.dashboard_heading, 18, ON_SURFACE);
        dashboardHeading.setTypeface(null, Typeface.BOLD);
        dashboardHeading.setAccessibilityHeading(true);
        add(captions, dashboardHeading, 20);
        currentModel = new StatusCard(context, R.string.current_model, R.drawable.ic_tab_plugins, this::openModels);
        currentModel.setId(R.id.current_model_card);
        add(captions, currentModel, 8);

        resourceUsage = new DashboardMetricCard(context, R.string.dashboard_resources, R.drawable.ic_dashboard_memory);
        acceleration = new DashboardMetricCard(context, R.string.dashboard_acceleration,
                R.drawable.ic_dashboard_acceleration, () -> openSheet(SHEET_INFERENCE_SETTINGS));
        var configuration = context.getResources().getConfiguration();
        int contentWidth = Math.min(640, configuration.screenWidthDp - (wide ? 104 : 0)) - 48;
        if (contentWidth >= 440 * Math.max(1f, configuration.fontScale)) {
            LinearLayout metrics = new LinearLayout(context);
            metrics.setOrientation(LinearLayout.HORIZONTAL);
            metrics.addView(resourceUsage, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
            LinearLayout.LayoutParams accelerationLayout = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            accelerationLayout.setMarginStart(dp(context, 8));
            metrics.addView(acceleration, accelerationLayout);
            add(captions, metrics, 8);
        } else {
            add(captions, resourceUsage, 8);
            add(captions, acceleration, 8);
        }

        inferenceSettings = column(24);
        add(inferenceSettings, heading(R.string.inference_settings), 0);
        accelerationExplanation = text(0, 16, ON_SURFACE);
        add(inferenceSettings, accelerationExplanation, 12);
        add(inferenceSettings, iconButton(R.string.inference_open_plugins, R.drawable.ic_tab_plugins,
                true, this::openModels), 12);

        fileSubtitles = new FileSubtitlePage(context, fileActions, this::openModels,
                () -> openSheet(SHEET_EXPORT_OPTIONS));
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT, false);
        fileSubtitles.setPauseBased(pauseBased);
        exportOptions = column(24);
        add(exportOptions, heading(R.string.export_options), 0);
        MaterialSwitch pauseSwitch = new MaterialSwitch(context);
        pauseSwitch.setText(R.string.export_pause_based);
        pauseSwitch.setMinHeight(dp(context, 48));
        pauseSwitch.setChecked(pauseBased);
        add(exportOptions, pauseSwitch, 16);
        add(exportOptions, text(R.string.export_pause_description, 16, ON_SURFACE), 8);
        exportAppliesNext = text(R.string.export_applies_next, 15, ON_VARIANT);
        exportAppliesNext.setVisibility(View.GONE);
        add(exportOptions, exportAppliesNext, 8);
        pauseSwitch.setOnCheckedChangeListener((button, checked) -> {
            settings.edit().putBoolean(CaptionSettings.PAUSE_BASED_EXPORT, checked).apply();
            fileSubtitles.setPauseBased(checked);
        });
        StatusCard audioTrackCard = new StatusCard(context, R.string.export_audio_track,
                R.drawable.ic_tab_captions, null);
        audioTrackCard.setValue(audioTrackLabel(settings.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto")));
        audioTrackCard.setOnClickListener(view -> showAudioTrackDialog(audioTrackCard));
        add(exportOptions, audioTrackCard, 16);
        add(exportOptions, text(R.string.export_audio_track_description, 14, ON_VARIANT), 6);
        filesPage = column(0);
        filesPage.addView(scrollContent(fileSubtitles, true), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        CenteredFrame footer = new CenteredFrame(context, dp(context, 640));
        footer.setContent(fileSubtitles.footer());
        add(filesPage, footer, 0);
        pages.addView(filesPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout models = column(24);
        pluginsPage = page(pages, models);
        add(models, heading(R.string.plugin_heading), 0);
        MaterialButton release = iconButton(R.string.model_download, R.drawable.ic_action_external, true, onDownload);
        release.setId(R.id.model_download);
        add(models, release, 16);
        importButton = iconButton(R.string.model_import, R.drawable.ic_action_upload, false, onImport);
        importButton.setId(R.id.model_import);
        add(models, importButton, 8);
        modelHint = text(R.string.plugin_hint, 14, ON_VARIANT);
        add(models, modelHint, 8);
        modelStatus = text(0, 14, ON_VARIANT);
        modelStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(models, modelStatus, 8);
        modelList = column(0);
        add(models, modelList, 10);

        LinearLayout appearancePage = column(24);
        overlayContent = appearancePage;
        add(appearancePage, heading(R.string.appearance_label), 0);
        LinearLayout controls = appearancePage;

        MaterialSwitch showStop = new MaterialSwitch(context);
        showStop.setId(R.id.show_stop_switch);
        showStop.setText(R.string.show_stop);
        showStop.setMinHeight(dp(context, 48));
        showStop.setChecked(CaptionSettings.appearance(settings).showStopButton());
        showStop.setOnCheckedChangeListener((button, checked) -> {
            settings.edit().putBoolean(CaptionSettings.SHOW_STOP, checked).apply();
            refreshPreview();
        });

        add(controls, text(R.string.preview_label, 13, ON_VARIANT), 12);
        previewFrame = new CenteredFrame(context, Integer.MAX_VALUE);
        previewFrame.setPadding(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10));
        previewFrame.setBackground(Views.rounded(context,
                color(com.google.android.material.R.attr.colorTertiaryContainer), 16));
        previewBox = new LinearLayout(context);
        previewBox.setOrientation(LinearLayout.HORIZONTAL);
        previewBox.setGravity(Gravity.CENTER_VERTICAL);
        previewBox.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        preview = text(R.string.preview_text, 20, ON_SURFACE);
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
        add(controls, previewFrame, 6);

        slider(controls, IntSetting.FONT_SIZE, R.string.size_label, R.string.size_value, R.id.font_size_slider);
        slider(controls, IntSetting.WIDTH, R.string.width_label, R.string.percent_value, R.id.overlay_width_slider);
        slider(controls, IntSetting.OPACITY, R.string.opacity_label, R.string.percent_value, R.id.overlay_opacity_slider);
        slider(controls, IntSetting.LINES, R.string.lines_label, R.string.lines_value, R.id.overlay_lines_slider);
        add(controls, showStop, 4);

        LinearLayout settingsColumn = column(24);
        settingsPage = page(pages, settingsColumn);
        add(settingsColumn, heading(R.string.tab_settings), 0);

        add(settingsColumn, sectionHeading(R.string.settings_general), 20);
        languageCard = new StatusCard(context, R.string.language_label, R.drawable.ic_tab_models,
                this::showLanguageDialog);
        languageCard.setValue(currentLanguageLabel());
        add(settingsColumn, languageCard, 8);

        add(settingsColumn, sectionHeading(R.string.settings_captions_export), 24);
        add(settingsColumn, new StatusCard(context, R.string.appearance_label,
                R.drawable.ic_action_style, () -> openSheet(SHEET_OVERLAY)), 8);
        add(settingsColumn, new StatusCard(context, R.string.export_options,
                R.drawable.ic_action_folder, () -> openSheet(SHEET_EXPORT_OPTIONS)), 8);

        add(settingsColumn, sectionHeading(R.string.settings_diagnostics), 24);
        MaterialSwitch diagnostics = new MaterialSwitch(context);
        diagnostics.setText(R.string.diagnostics_record);
        diagnostics.setMinHeight(dp(context, 48));
        diagnostics.setChecked(InferenceDiagnostics.enabled(context));
        diagnostics.setOnCheckedChangeListener((button, checked) ->
                InferenceDiagnostics.setEnabled(context, checked));
        add(settingsColumn, diagnostics, 8);
        add(settingsColumn, text(R.string.diagnostics_detail, 14, ON_VARIANT), 4);
        add(settingsColumn, iconButton(R.string.diagnostics_export, R.drawable.ic_action_external,
                true, onExportDiagnostics), 8);

        add(settingsColumn, sectionHeading(R.string.about), 24);
        aboutContent = settingsColumn;
        TextView appName = text(R.string.app_title, 20, ON_SURFACE);
        appName.setTypeface(null, Typeface.BOLD);
        add(settingsColumn, appName, 10);
        TextView versionLabel = text(0, 14, ON_VARIANT);
        versionLabel.setText(context.getString(R.string.about_version_info, version,
                context.getString(edition)));
        add(settingsColumn, versionLabel, 4);
        add(settingsColumn, text(R.string.about_description, 15, ON_SURFACE), 10);

        MaterialCardView aboutQaCard = new MaterialCardView(context);
        aboutQaCard.setCardBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainer));
        aboutQaCard.setStrokeWidth(0);
        aboutQaCard.setCardElevation(0);
        aboutQaCard.setRadius(dp(context, 20));
        LinearLayout aboutQa = column(16);
        Views.addQaItem(aboutQa, R.drawable.ic_about, R.string.about_privacy,
                R.string.about_privacy_detail, true);
        Views.addQaItem(aboutQa, R.drawable.ic_action_folder, R.string.about_storage,
                R.string.about_storage_detail, false);
        aboutQaCard.addView(aboutQa);
        add(settingsColumn, aboutQaCard, 12);

        MaterialButton update = iconButton(R.string.check_updates, R.drawable.ic_action_external, true, onUpdate);
        update.setId(R.id.check_updates);
        add(settingsColumn, update, 14);
        add(settingsColumn, iconButton(R.string.about_source, R.drawable.ic_action_external, true, onSource), 4);
        add(settingsColumn, iconButton(R.string.about_feedback, R.drawable.ic_action_external, true, onFeedback), 4);

        refreshPreview();
        navigation.setOnItemSelectedListener(item -> {
            showPage(item.getItemId());
            return true;
        });
        showPage(R.id.nav_captions);
    }

    public View view() {
        return root;
    }

    public int currentTab() {
        return navigation.getSelectedItemId();
    }

    public void navigateTo(int tab) {
        navigateTo(tab, false);
    }

    private void navigateTo(int tab, boolean animate) {
        int destination = tab == R.id.nav_files || tab == R.id.nav_plugins || tab == R.id.nav_settings
                ? tab : R.id.nav_captions;
        navigation.setSelectedItemId(destination);
        showPage(destination, animate);
    }

    private void showPage(int tab) {
        showPage(tab, false);
    }

    private void showPage(int tab, boolean animate) {
        resetPageTransition(captionsPage);
        resetPageTransition(filesPage);
        resetPageTransition(pluginsPage);
        resetPageTransition(settingsPage);
        captionsPage.setVisibility(tab == R.id.nav_captions ? View.VISIBLE : View.GONE);
        filesPage.setVisibility(tab == R.id.nav_files ? View.VISIBLE : View.GONE);
        pluginsPage.setVisibility(tab == R.id.nav_plugins ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(tab == R.id.nav_settings ? View.VISIBLE : View.GONE);
        if (animate && tab == R.id.nav_plugins) {
            pluginsPage.setAlpha(0f);
            pluginsPage.setTranslationX(dp(context, 24));
            pluginsPage.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(200)
                    .setInterpolator(new FastOutSlowInInterpolator())
                    .start();
        }
    }

    private static void resetPageTransition(View page) {
        page.animate().cancel();
        page.setAlpha(1f);
        page.setTranslationX(0f);
    }

    public void openModels() {
        closeSheet();
        navigateTo(R.id.nav_plugins, true);
    }

    private TextView sectionHeading(int title) {
        TextView view = text(title, 18, ON_SURFACE);
        view.setTypeface(null, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        return view;
    }

    private CharSequence currentLanguageLabel() {
        String tags = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        if (tags.startsWith("zh")) return context.getString(R.string.language_zh);
        if (tags.startsWith("en")) return context.getString(R.string.language_en);
        return context.getString(R.string.language_system);
    }

    private void showLanguageDialog() {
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

    private CharSequence audioTrackLabel(String preference) {
        return switch (preference == null ? "auto" : preference) {
            case "first" -> context.getString(R.string.export_track_first);
            case "en" -> context.getString(R.string.export_track_en);
            case "zh" -> context.getString(R.string.export_track_zh);
            case "ja" -> context.getString(R.string.export_track_ja);
            case "ko" -> context.getString(R.string.export_track_ko);
            default -> context.getString(R.string.export_track_auto);
        };
    }

    private void showAudioTrackDialog(StatusCard card) {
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
                    String chosen = values[which];
                    settings.edit().putString(CaptionSettings.AUDIO_TRACK_PREFERENCE, chosen).apply();
                    card.setValue(labels[which]);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public int currentSheet() {
        return currentSheet;
    }

    public void openSheet(int panel) {
        if (panel == SHEET_ABOUT) {
            closeSheet();
            navigateTo(R.id.nav_settings);
            return;
        }
        if (panel == currentSheet || panel < SHEET_MODEL || panel > SHEET_INFERENCE_SETTINGS) {
            return;
        }
        if (panel == SHEET_MODEL) {
            openModels(); // Restores state saved by earlier builds.
            return;
        }
        closeSheet();
        LinearLayout content = switch (panel) {
            case SHEET_OVERLAY -> overlayContent;
            case SHEET_EXPORT_OPTIONS -> exportOptions;
            case SHEET_INFERENCE_SETTINGS -> inferenceSettings;
            default -> aboutContent;
        };
        if (content.getParent() instanceof ViewGroup parent) {
            parent.removeView(content);
        }
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        sheet = dialog;
        currentSheet = panel;
        dialog.setContentView(scrollContent(content, false));
        dialog.getBehavior().setMaxWidth(dp(context, 640));
        dialog.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        dialog.setOnDismissListener(ignored -> {
            if (sheet == dialog) {
                sheet = null;
                currentSheet = 0;
            }
        });
        dialog.show();
    }

    public void closeSheet() {
        if (sheet != null) {
            BottomSheetDialog previous = sheet;
            sheet = null;
            currentSheet = 0;
            previous.dismiss();
        }
    }

    public void renderCaption(int message, int action, boolean controlsEnabled, boolean exporting,
                              ModelPack selected, CharSequence modelStatusText) {
        if (message == R.string.overlay_required) {
            status.setText(context.getString(message, context.getString(R.string.app_name)));
        } else {
            status.setText(message);
        }
        int icon;
        if (message == R.string.status_on) {
            icon = R.drawable.ic_state_play;
        } else if (message == R.string.status_preparing || message == R.string.file_running) {
            icon = R.drawable.ic_state_time;
        } else if (message == R.string.status_off) {
            icon = R.drawable.ic_state_stop;
        } else {
            icon = R.drawable.ic_state_error;
        }
        StatusMark.show(status, icon, message == R.string.status_on
                ? androidx.appcompat.R.attr.colorPrimary : ON_VARIANT);
        actionButton.setText(action);
        actionButton.setIconResource(action == R.string.stop ? R.drawable.ic_state_stop
                : action == R.string.start ? R.drawable.ic_state_play : R.drawable.ic_action_external);
        actionButton.setEnabled(controlsEnabled);
        fileProgress.setVisibility(exporting ? View.VISIBLE : View.GONE);
        selectedModelValue = modelValue(selected, modelStatusText);
        updateModelCard();
    }

    /** The running job can have a different model from the next recognition job. */
    public void renderActiveModel(CharSequence value) {
        activeModelValue = value;
        updateModelCard();
    }

    private void updateModelCard() {
        currentModel.setValue(TextUtils.isEmpty(activeModelValue) ? selectedModelValue : activeModelValue);
    }

    public void renderResourceUsage(CharSequence value) {
        resourceUsage.setValue(value);
    }

    public void renderAcceleration(CharSequence value, CharSequence explanation) {
        acceleration.setValue(value);
        if (!TextUtils.equals(accelerationExplanation.getText(), explanation)) {
            accelerationExplanation.setText(explanation);
        }
    }

    public void renderFiles(List<String> inputs, String source, String destination, FileSubtitleService.State batch,
                            boolean canGenerate, boolean liveRunning, int scanMessage,
                            ModelPack selected, CharSequence modelStatusText) {
        exportAppliesNext.setVisibility(batch.active() || batch.resumable() ? View.VISIBLE : View.GONE);
        fileSubtitles.render(inputs, source, destination, batch, canGenerate, liveRunning, scanMessage,
                modelValue(selected, modelStatusText));
    }

    private CharSequence modelValue(ModelPack selected, CharSequence extra) {
        CharSequence name = selected == null ? context.getText(R.string.model_add) : modelName(selected);
        return TextUtils.isEmpty(extra) ? name : context.getString(R.string.label_and_value, name, extra);
    }

    public void renderModels(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                             CharSequence message, boolean busy, boolean error) {
        boolean any = options.stream().anyMatch(ModelLibrary.Option::available);
        modelHint.setVisibility(any ? View.GONE : View.VISIBLE);
        importButton.setEnabled(canChange);
        modelStatus.setText(message);
        int statusIcon = error ? R.drawable.ic_state_error
                : busy ? R.drawable.ic_state_time : R.drawable.ic_state_check;
        int statusColor = error ? androidx.appcompat.R.attr.colorError
                : busy ? ON_VARIANT : androidx.appcompat.R.attr.colorPrimary;
        modelStatus.setTextColor(color(statusColor));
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
            card.setCardBackgroundColor(color(selectedNow
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainer));
            LinearLayout contents = column(16);
            card.addView(contents, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(0, 18, ON_SURFACE);
            name.setText(modelName(pack));
            name.setTypeface(null, Typeface.BOLD);
            name.setAccessibilityHeading(true);
            header.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            int stateText = selectedNow ? R.string.plugin_active : option.bundled() ? R.string.plugin_bundled
                    : option.installed() ? R.string.plugin_installed : R.string.plugin_not_installed;
            int stateIcon = selectedNow ? R.drawable.ic_state_play : option.available()
                    ? R.drawable.ic_state_check : R.drawable.ic_action_download;
            int badgeBg = selectedNow ? color(com.google.android.material.R.attr.colorPrimaryContainer)
                    : option.available() ? color(com.google.android.material.R.attr.colorSecondaryContainer)
                    : color(com.google.android.material.R.attr.colorSurfaceVariant);
            int badgeFg = selectedNow ? color(com.google.android.material.R.attr.colorOnPrimaryContainer)
                    : option.available() ? color(com.google.android.material.R.attr.colorOnSecondaryContainer)
                    : color(ON_VARIANT);
            LinearLayout.LayoutParams statusBadgeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            statusBadgeParams.setMarginStart(dp(context, 8));
            header.addView(badge(context.getString(stateText), stateIcon, badgeBg, badgeFg), statusBadgeParams);
            add(contents, header, 0);

            LinearLayout metaRow = new LinearLayout(context);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            int metaBg = color(selectedNow
                    ? com.google.android.material.R.attr.colorSurfaceContainerLowest
                    : com.google.android.material.R.attr.colorSurfaceVariant);
            int metaFg = color(ON_VARIANT);
            metaRow.addView(badge(context.getString(R.string.plugin_version_badge, pack.version()),
                    0, metaBg, metaFg));
            LinearLayout.LayoutParams sizeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sizeParams.setMarginStart(dp(context, 8));
            metaRow.addView(badge(context.getString(R.string.plugin_size_badge,
                    Math.round(pack.bytes() / 1048576.0)), 0, metaBg, metaFg), sizeParams);
            add(contents, metaRow, 8);

            TextView detail = text(switch (pack.engine()) {
                case "nemotron" -> R.string.plugin_nemotron_detail;
                case "whisper" -> R.string.plugin_whisper_detail;
                case "qwen" -> R.string.plugin_qwen_detail;
                default -> R.string.plugin_asr_detail;
            }, 14, ON_VARIANT);
            detail.setLineSpacing(dp(context, 3), 1.0f);
            add(contents, detail, 10);

            if ("qwen".equals(pack.engine())) {
                add(contents, callout(R.string.plugin_qwen_live_warning), 10);
            }
            if (option.available()) {
                addPluginInferenceOptions(contents, pack.engine());
            }
            if (option.available() && !selectedNow) {
                MaterialButton use = iconButton(R.string.plugin_use, R.drawable.ic_state_play,
                        true, () -> onSelect.accept(pack));
                use.setEnabled(canChange);
                add(contents, use, 12);
            } else if (!option.available()) {
                add(contents, iconButton(R.string.plugin_download_zip, R.drawable.ic_action_download,
                        true, () -> onDownloadPlugin.accept(pack)), 12);
            }
            add(modelList, card, 12);
        }
    }

    private LinearLayout badge(CharSequence text, int iconRes, int bgColor, int fgColor) {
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

    private LinearLayout callout(int textRes) {
        int bg = color(com.google.android.material.R.attr.colorErrorContainer);
        int fg = color(com.google.android.material.R.attr.colorOnErrorContainer);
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
        if ("whisper".equals(engine)) {
            MaterialDivider divider = new MaterialDivider(context);
            add(contents, divider, 12);

            boolean nnapiOn = accelerationSupported && HardwareAcceleration.enabled(context);
            MaterialSwitch tryNnapi = new MaterialSwitch(context);
            tryNnapi.setText(R.string.inference_try_nnapi);
            tryNnapi.setTextSize(15);
            tryNnapi.setMinHeight(dp(context, 48));
            tryNnapi.setChecked(nnapiOn);
            tryNnapi.setEnabled(accelerationSupported);
            add(contents, tryNnapi, 8);
            add(contents, text(accelerationSupported ? R.string.inference_nnapi_support
                    : R.string.acceleration_detail_runtime, 13, ON_VARIANT), 2);

            MaterialSwitch nnapiFp16 = new MaterialSwitch(context);
            nnapiFp16.setText(R.string.inference_nnapi_fp16);
            nnapiFp16.setTextSize(15);
            nnapiFp16.setMinHeight(dp(context, 48));
            nnapiFp16.setChecked(accelerationSupported && HardwareAcceleration.fp16Enabled(context));
            nnapiFp16.setEnabled(nnapiOn);
            add(contents, nnapiFp16, 8);
            add(contents, text(R.string.inference_nnapi_fp16_detail, 13, ON_VARIANT), 2);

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
            MaterialDivider divider = new MaterialDivider(context);
            add(contents, divider, 12);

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
            add(contents, text(R.string.inference_nemotron_detail, 13, ON_VARIANT), 2);
        }
    }

    private CharSequence modelName(ModelPack pack) {
        return switch (pack.id()) {
            case "whisper-en-v1" -> context.getText(R.string.model_whisper);
            case "nemotron-en-v1" -> context.getText(R.string.model_nemotron);
            case "qwen-asr-v1" -> context.getText(R.string.model_qwen);
            default -> pack.name();
        };
    }

    private void slider(LinearLayout parent, IntSetting setting, int label, int format, int viewId) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = text(label, 15, ON_SURFACE);
        labelView.setLabelFor(viewId);
        row.addView(labelView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = text(0, 13, ON_VARIANT);
        row.addView(value);
        add(parent, row, 8);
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
            }
        });
        add(parent, slider, 0);
    }

    private void refreshPreview() {
        Appearance appearance = CaptionSettings.appearance(settings);
        previewFrame.setWidthPercent(appearance.widthPercent());
        preview.setTextSize(appearance.fontSize());
        preview.setMaxLines(appearance.maxLines());
        previewBox.setBackground(Views.rounded(context, Views.captionBackground(appearance.opacityPercent()), 8));
        previewStop.setVisibility(appearance.showStopButton() ? View.VISIBLE : View.GONE);
    }

    private ScrollView page(FrameLayout pages, LinearLayout content) {
        ScrollView scroll = scrollContent(content, true);
        pages.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return scroll;
    }

    private ScrollView scrollContent(LinearLayout content, boolean fill) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(fill);
        CenteredFrame frame = new CenteredFrame(context, dp(context, 640));
        scroll.addView(frame, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.setContent(content);
        return scroll;
    }

    private MaterialButton button(int title, boolean outlined, Runnable action) {
        MaterialButton button = outlined ? new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle) : new MaterialButton(context);
        if (title != 0) {
            button.setText(title);
        }
        button.setAllCaps(false);
        button.setMinHeight(dp(context, 52));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private MaterialButton iconButton(int title, int icon, boolean outlined, Runnable action) {
        MaterialButton button = button(title, outlined, action);
        button.setIconResource(icon);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        return button;
    }

    private TextView heading(int title) {
        TextView view = text(title, 28, ON_SURFACE);
        view.setTypeface(null, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        return view;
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
