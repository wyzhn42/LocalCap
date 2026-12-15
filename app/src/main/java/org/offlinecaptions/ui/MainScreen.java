package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.button;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.column;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.heading;
import static org.offlinecaptions.ui.Views.iconButton;
import static org.offlinecaptions.ui.Views.text;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;

import org.offlinecaptions.R;
import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.ui.Views.CenteredFrame;

import java.util.List;
import java.util.function.Consumer;

public final class MainScreen {
    public record FileActions(Runnable pickFiles, Runnable pickInputFolder, Runnable pickOutputFolder,
                              Runnable generate, Runnable cancel, Runnable stopLive, Runnable discard) {}

    public static final int SHEET_MODEL = 1;
    public static final int SHEET_OVERLAY = 2;
    public static final int SHEET_ABOUT = 3;
    public static final int SHEET_EXPORT_OPTIONS = 4;
    public static final int SHEET_INFERENCE_SETTINGS = 5;
    public static final int SHEET_AI_CORRECTION = 6;

    private final Context context;
    private final SharedPreferences settings;
    private final LinearLayout root;
    private final NavigationBarView navigation;
    private final ScrollView captionsPage;
    private final LinearLayout filesPage;
    private final FileSubtitlePage fileSubtitles;
    private final ScrollView pluginsScroll;
    private final PluginsPage pluginsPage;
    private final ScrollView settingsPage;
    private final SettingsPage settingsContent;
    private final OverlayStyleSheet overlayContent;
    private final AiCorrectionSheet aiCorrectionContent;
    private final LinearLayout exportOptions;
    private final LinearLayout inferenceSettings;
    private final TextView status;
    private final MaterialButton actionButton;
    private final StatusCard currentModel;
    private final DashboardMetricCard resourceUsage;
    private final DashboardMetricCard acceleration;
    private final MaterialButton fileProgress;
    private final TextView accelerationExplanation;
    private final TextView exportAppliesNext;
    private CharSequence selectedModelValue = "";
    private CharSequence activeModelValue = "";
    private BottomSheetDialog sheet;
    private int currentSheet;

    public MainScreen(Context context, SharedPreferences settings, Runnable onAction,
                      Runnable onImport, Runnable onDownload, Runnable onUpdate,
                      Runnable onSource, Runnable onFeedback,
                      Consumer<ModelPack> onSelect, Consumer<ModelPack> onDownloadPlugin, FileActions fileActions,
                      String version, int edition, boolean accelerationSupported, boolean accelerationEnabled,
                      Consumer<Boolean> onAccelerationChanged, Runnable onExportDiagnostics) {
        this.context = context;
        this.settings = settings;
        root = column(context, 0);
        root.setBackgroundColor(color(context, com.google.android.material.R.attr.colorSurface));
        MaterialToolbar toolbar = new MaterialToolbar(context);
        toolbar.setTitle(R.string.app_title);
        toolbar.setTitleTextColor(color(context, ON_SURFACE));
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

        LinearLayout captions = column(context, 24);
        captionsPage = page(pages, captions);
        add(captions, heading(context, R.string.tab_captions), 0);
        status = text(context, R.string.status_off, 16, ON_VARIANT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(captions, status, 8);
        actionButton = button(context, R.string.start, false, onAction);
        actionButton.setId(R.id.caption_action);
        actionButton.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        add(captions, actionButton, 16);
        fileProgress = button(context, R.string.file_view, true, () -> navigateTo(R.id.nav_files));
        add(captions, fileProgress, 8);
        add(captions, new StatusCard(context, R.string.appearance_label,
                R.drawable.ic_action_style, () -> openSheet(SHEET_OVERLAY)), 12);

        TextView dashboardHeading = text(context, R.string.dashboard_heading, 18, ON_SURFACE);
        dashboardHeading.setTypeface(null, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(dashboardHeading, true);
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

        inferenceSettings = column(context, 24);
        add(inferenceSettings, heading(context, R.string.inference_settings), 0);
        accelerationExplanation = text(context, 0, 16, ON_SURFACE);
        add(inferenceSettings, accelerationExplanation, 12);
        add(inferenceSettings, iconButton(context, R.string.inference_open_plugins, R.drawable.ic_tab_plugins,
                true, this::openModels), 12);

        fileSubtitles = new FileSubtitlePage(context, fileActions, this::openModels,
                () -> openSheet(SHEET_EXPORT_OPTIONS));
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT, false);
        fileSubtitles.setPauseBased(pauseBased);
        exportOptions = column(context, 24);
        add(exportOptions, heading(context, R.string.export_options), 0);
        MaterialSwitch pauseSwitch = new MaterialSwitch(context);
        pauseSwitch.setText(R.string.export_pause_based);
        pauseSwitch.setMinHeight(dp(context, 48));
        pauseSwitch.setChecked(pauseBased);
        add(exportOptions, pauseSwitch, 16);
        add(exportOptions, text(context, R.string.export_pause_description, 16, ON_SURFACE), 8);
        exportAppliesNext = text(context, R.string.export_applies_next, 15, ON_VARIANT);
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
        add(exportOptions, text(context, R.string.export_audio_track_description, 14, ON_VARIANT), 6);

        filesPage = column(context, 0);
        filesPage.addView(scrollContent(fileSubtitles, true), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        CenteredFrame footer = new CenteredFrame(context, dp(context, 640));
        footer.setContent(fileSubtitles.footer());
        add(filesPage, footer, 0);
        pages.addView(filesPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pluginsPage = new PluginsPage(context, settings, onDownload, onImport, onSelect, onDownloadPlugin,
                accelerationSupported, onAccelerationChanged);
        pluginsScroll = page(pages, pluginsPage);

        overlayContent = new OverlayStyleSheet(context, settings);

        SettingsPage[] settingsRef = new SettingsPage[1];
        aiCorrectionContent = new AiCorrectionSheet(context, settings, () -> {
            if (settingsRef[0] != null) settingsRef[0].refreshAiSummary();
        });
        settingsContent = new SettingsPage(context, settings, version, edition,
                () -> openSheet(SHEET_OVERLAY), () -> openSheet(SHEET_EXPORT_OPTIONS),
                () -> openSheet(SHEET_AI_CORRECTION),
                onExportDiagnostics, onUpdate, onSource, onFeedback);
        settingsRef[0] = settingsContent;
        settingsPage = page(pages, settingsContent);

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
        resetPageTransition(pluginsScroll);
        resetPageTransition(settingsPage);
        captionsPage.setVisibility(tab == R.id.nav_captions ? View.VISIBLE : View.GONE);
        filesPage.setVisibility(tab == R.id.nav_files ? View.VISIBLE : View.GONE);
        pluginsScroll.setVisibility(tab == R.id.nav_plugins ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(tab == R.id.nav_settings ? View.VISIBLE : View.GONE);
        if (animate && tab == R.id.nav_plugins) {
            pluginsScroll.setAlpha(0f);
            pluginsScroll.setTranslationX(dp(context, 24));
            pluginsScroll.animate()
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
        if (panel == currentSheet || panel < SHEET_MODEL || panel > SHEET_AI_CORRECTION) {
            return;
        }
        if (panel == SHEET_MODEL) {
            openModels();
            return;
        }
        closeSheet();
        View content = switch (panel) {
            case SHEET_OVERLAY -> overlayContent;
            case SHEET_EXPORT_OPTIONS -> exportOptions;
            case SHEET_AI_CORRECTION -> aiCorrectionContent;
            default -> inferenceSettings;
        };
        if (content.getParent() instanceof ViewGroup parent) {
            parent.removeView(content);
        }
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        sheet = dialog;
        currentSheet = panel;
        dialog.setContentView(scrollContent(content, false));
        dialog.getBehavior().setMaxWidth(dp(context, 640));
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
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
        CharSequence name = selected == null ? context.getText(R.string.model_add) : PluginsPage.modelName(context, selected);
        return TextUtils.isEmpty(extra) ? name : context.getString(R.string.label_and_value, name, extra);
    }

    public void renderModels(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                             CharSequence message, boolean busy, boolean error) {
        pluginsPage.render(options, selected, canChange, message, busy, error);
    }

    private ScrollView page(FrameLayout pages, View content) {
        ScrollView scroll = scrollContent(content, true);
        pages.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return scroll;
    }

    private ScrollView scrollContent(View content, boolean fill) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(fill);
        CenteredFrame frame = new CenteredFrame(context, dp(context, 640));
        scroll.addView(frame, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.setContent(content);
        return scroll;
    }
}
