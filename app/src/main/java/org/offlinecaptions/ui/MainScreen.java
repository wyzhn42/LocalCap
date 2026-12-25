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

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.offlinecaptions.R;
import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.ui.Views.CenteredFrame;

import java.util.List;
import java.util.function.Consumer;

public final class MainScreen {
    public record FileActions(Runnable pickFiles, Runnable pickInputFolder, Runnable pickSubtitles,
                              Runnable pickOutputFolder, Runnable generate, Runnable cancel,
                              Runnable stopLive, Runnable discard,
                              Consumer<java.util.Set<String>> setCheckedPaths,
                              Consumer<FileSubtitleService.BatchOptions> setBatchOptions,
                              Runnable dismissResults) {}

    public static final int SHEET_MODEL = 1;
    public static final int SHEET_ABOUT = 3;
    public static final int SHEET_INFERENCE_SETTINGS = 5;
    public static final int SHEET_LLM_TEST = 6;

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
    private final LinearLayout inferenceSettings;
    private final LlmTestSheet llmTestSheet;
    private final LinearLayout captionsContainer;
    private final MaterialCardView updateCard;
    private final TextView updateCardTitle;
    private final ImageView updateDismiss;
    private final TextView status;
    private final FrameLayout statusIconWrap;
    private final ImageView statusIcon;
    private final WaveformBars waveform;
    private final CircularProgressIndicator exportMiniProgress;
    private final MaterialButton actionButton;
    private final TextView currentModelValue;
    private final TextView liveSettingsValue;
    private final StatusCard.BadgeFlowLayout liveBadgeRow;
    private final TextView memoryBadge;
    private final TextView cpuBadge;
    private final LinearProgressIndicator cpuBar;
    private final ImageView accelerationIcon;
    private final TextView accelerationValue;
    private final TextView accelSheetStatus;
    private final TextView accelSheetModel;
    private final TextView accelSheetSupport;
    private final TextView accelerationExplanation;
    private final Runnable onPrimaryAction;
    private final Runnable onSettingsChanged;
    private int lastHomeMode = -1;
    private CharSequence selectedModelValue = "";
    private CharSequence activeModelValue = "";
    private boolean hasSelectedModel;
    private BottomSheetDialog sheet;
    private int currentSheet;
    private int activeTab = -1;
    private boolean suppressingNavListener;

    public MainScreen(Context context, SharedPreferences settings, Runnable onAction,
                      Runnable onImport, Runnable onDownload, Runnable onUpdate,
                      Runnable onSource, Runnable onFeedback,
                      Consumer<ModelPack> onSelect, Consumer<ModelPack> onDownloadPlugin, FileActions fileActions,
                      String version, int edition, boolean accelerationSupported, boolean accelerationEnabled,
                      Consumer<Boolean> onAccelerationChanged, Runnable onExportDiagnostics,
                      Runnable onSettingsChanged) {
        this.context = context;
        this.settings = settings;
        this.onPrimaryAction = onAction;
        this.onSettingsChanged = onSettingsChanged;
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

        captionsContainer = column(context, 24);
        captionsPage = page(pages, captionsContainer);
        add(captionsContainer, heading(context, R.string.tab_captions), 0);

        // Optional stable update notice card (shown only when a newer official release exists)
        updateCard = new MaterialCardView(context);
        updateCard.setCardBackgroundColor(color(context, com.google.android.material.R.attr.colorPrimaryContainer));
        updateCard.setStrokeWidth(0);
        updateCard.setCardElevation(0);
        updateCard.setRadius(dp(context, 18));
        updateCard.setClickable(true);
        updateCard.setFocusable(true);
        updateCard.setVisibility(View.GONE);
        LinearLayout updateRow = new LinearLayout(context);
        updateRow.setOrientation(LinearLayout.HORIZONTAL);
        updateRow.setGravity(Gravity.CENTER_VERTICAL);
        updateRow.setPadding(dp(context, 16), dp(context, 12), dp(context, 8), dp(context, 12));

        ImageView updateIcon = new ImageView(context);
        updateIcon.setImageResource(R.drawable.ic_action_download);
        updateIcon.setColorFilter(color(context, com.google.android.material.R.attr.colorOnPrimaryContainer));
        updateIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams uIconLp = new LinearLayout.LayoutParams(dp(context, 22), dp(context, 22));
        uIconLp.setMarginEnd(dp(context, 12));
        updateRow.addView(updateIcon, uIconLp);

        LinearLayout updateTexts = new LinearLayout(context);
        updateTexts.setOrientation(LinearLayout.VERTICAL);
        updateCardTitle = text(context, 0, 14, com.google.android.material.R.attr.colorOnPrimaryContainer);
        updateCardTitle.setTypeface(null, Typeface.BOLD);
        updateTexts.addView(updateCardTitle, matchWrap());
        TextView updateSub = text(context, R.string.update_card_subtitle, 12,
                com.google.android.material.R.attr.colorOnPrimaryContainer);
        updateSub.setAlpha(0.85f);
        LinearLayout.LayoutParams uSubLp = matchWrap();
        uSubLp.topMargin = dp(context, 2);
        updateTexts.addView(updateSub, uSubLp);
        updateRow.addView(updateTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        updateDismiss = new ImageView(context);
        updateDismiss.setImageResource(R.drawable.ic_close);
        updateDismiss.setColorFilter(color(context, com.google.android.material.R.attr.colorOnPrimaryContainer));
        int closePad = dp(context, 10);
        updateDismiss.setPadding(closePad, closePad, closePad, closePad);
        updateDismiss.setClickable(true);
        updateDismiss.setFocusable(true);
        updateDismiss.setContentDescription(context.getString(R.string.update_dismiss));
        Views.applyPillRipple(updateDismiss, 20);
        updateRow.addView(updateDismiss, new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40)));

        updateCard.addView(updateRow, matchWrap());
        add(captionsContainer, updateCard, 12);

        // Card 1: Status + animated waveform / circular export progress + primary action button
        MaterialCardView statusCard = groupedCard(context);
        LinearLayout statusBody = column(context, 16);
        LinearLayout statusRow = new LinearLayout(context);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);

        statusIconWrap = new FrameLayout(context);
        statusIconWrap.setBackground(Views.rounded(context,
                color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest), 16));
        statusIcon = new ImageView(context);
        statusIcon.setImageResource(R.drawable.ic_tab_captions);
        statusIcon.setColorFilter(color(context, ON_VARIANT));
        FrameLayout.LayoutParams iconInCircle = new FrameLayout.LayoutParams(dp(context, 18), dp(context, 18));
        iconInCircle.gravity = Gravity.CENTER;
        statusIconWrap.addView(statusIcon, iconInCircle);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(dp(context, 32), dp(context, 32));
        wrapLp.setMarginEnd(dp(context, 12));
        statusRow.addView(statusIconWrap, wrapLp);

        status = text(context, R.string.status_off, 15, ON_SURFACE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusRow.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        waveform = new WaveformBars(context);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(dp(context, 32), dp(context, 24));
        waveLp.setMarginStart(dp(context, 8));
        statusRow.addView(waveform, waveLp);

        exportMiniProgress = new CircularProgressIndicator(context);
        exportMiniProgress.setIndicatorSize(dp(context, 20));
        exportMiniProgress.setTrackThickness(dp(context, 3));
        exportMiniProgress.setTrackCornerRadius(dp(context, 2));
        exportMiniProgress.setIndicatorColor(color(context, androidx.appcompat.R.attr.colorPrimary));
        exportMiniProgress.setTrackColor(color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        exportMiniProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams miniLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        miniLp.setMarginStart(dp(context, 8));
        statusRow.addView(exportMiniProgress, miniLp);

        statusBody.addView(statusRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        actionButton = button(context, R.string.start, false, onAction);
        actionButton.setId(R.id.caption_action);
        actionButton.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        add(statusBody, actionButton, 14);
        statusCard.addView(statusBody);
        add(captionsContainer, statusCard, 16);

        // Card 2: Grouped Configuration Card (Current model + Live caption settings)
        MaterialCardView configCard = groupedCard(context);
        LinearLayout configBody = new LinearLayout(context);
        configBody.setOrientation(LinearLayout.VERTICAL);

        currentModelValue = valueLabel(context);
        LinearLayout modelRow = homeNavRow(context, R.drawable.ic_tab_plugins, R.string.current_model,
                currentModelValue, true, this::openModels);
        modelRow.setId(R.id.current_model_card);
        Views.applyCardRowRipple(modelRow, 20, 0);
        configBody.addView(modelRow, matchWrap());
        configBody.addView(cardDivider(context));

        LinearLayout liveEntry = new LinearLayout(context);
        liveEntry.setOrientation(LinearLayout.VERTICAL);
        liveEntry.setClickable(true);
        liveEntry.setFocusable(true);
        Views.applyCardRowRipple(liveEntry, 0, 20);
        liveEntry.setOnClickListener(view -> openLiveSettings());

        liveSettingsValue = valueLabel(context);
        liveSettingsValue.setText(R.string.home_live_settings_value);
        LinearLayout liveRow = homeNavRow(context, R.drawable.ic_action_style, R.string.live_settings_entry,
                liveSettingsValue, true, null);
        liveRow.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 6));
        liveEntry.addView(liveRow, matchWrap());

        liveBadgeRow = new StatusCard.BadgeFlowLayout(context, dp(context, 6), dp(context, 6));
        liveBadgeRow.setPadding(dp(context, 50), 0, dp(context, 16), dp(context, 14));
        liveEntry.addView(liveBadgeRow, matchWrap());
        configBody.addView(liveEntry, matchWrap());

        configCard.addView(configBody);
        add(captionsContainer, configCard, 12);

        // Card 3: Grouped Runtime Status Card (App usage with separate badges + CPU bar + Hardware acceleration)
        MaterialCardView runtimeCard = groupedCard(context);
        LinearLayout runtimeBody = new LinearLayout(context);
        runtimeBody.setOrientation(LinearLayout.VERTICAL);

        LinearLayout usageRow = new LinearLayout(context);
        usageRow.setOrientation(LinearLayout.VERTICAL);
        usageRow.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
        LinearLayout usageTop = new LinearLayout(context);
        usageTop.setOrientation(LinearLayout.HORIZONTAL);
        usageTop.setGravity(Gravity.CENTER_VERTICAL);
        ImageView memIcon = rowIcon(context, R.drawable.ic_dashboard_memory);
        usageTop.addView(memIcon, rowIconParams(context));
        TextView usageLabel = text(context, R.string.dashboard_resources, 15, ON_SURFACE);
        usageTop.addView(usageLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        memoryBadge = metricPill(context,
                color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest),
                color(context, ON_VARIANT));
        memoryBadge.setText(R.string.dashboard_unavailable);
        usageTop.addView(memoryBadge);

        cpuBadge = metricPill(context,
                color(context, com.google.android.material.R.attr.colorPrimaryContainer),
                color(context, com.google.android.material.R.attr.colorOnPrimaryContainer));
        cpuBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams cpuBadgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpuBadgeLp.setMarginStart(dp(context, 6));
        usageTop.addView(cpuBadge, cpuBadgeLp);
        usageRow.addView(usageTop, matchWrap());

        cpuBar = new LinearProgressIndicator(context);
        cpuBar.setTrackCornerRadius(dp(context, 2));
        cpuBar.setTrackThickness(dp(context, 4));
        cpuBar.setIndicatorColor(color(context, androidx.appcompat.R.attr.colorPrimary));
        cpuBar.setTrackColor(color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        cpuBar.setProgress(0);
        LinearLayout.LayoutParams cpuBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpuBarLp.topMargin = dp(context, 10);
        cpuBarLp.setMarginStart(dp(context, 34));
        usageRow.addView(cpuBar, cpuBarLp);
        runtimeBody.addView(usageRow, matchWrap());
        runtimeBody.addView(cardDivider(context));

        accelerationValue = valueLabel(context);
        accelerationValue.setText(R.string.dashboard_unavailable);
        LinearLayout accelRow = homeNavRow(context, R.drawable.ic_dashboard_acceleration,
                R.string.dashboard_acceleration, accelerationValue, true, () -> openSheet(SHEET_INFERENCE_SETTINGS));
        Views.applyCardRowRipple(accelRow, 0, 20);
        accelerationIcon = (ImageView) accelRow.getChildAt(0);
        runtimeBody.addView(accelRow, matchWrap());
        runtimeCard.addView(runtimeBody);
        add(captionsContainer, runtimeCard, 12);

        inferenceSettings = column(context, 24);
        inferenceSettings.setPadding(dp(context, 24), dp(context, 4), dp(context, 24), dp(context, 24));

        MaterialCardView accelInfoCard = groupedCard(context);
        LinearLayout accelInfoBody = new LinearLayout(context);
        accelInfoBody.setOrientation(LinearLayout.VERTICAL);

        accelSheetStatus = valueLabel(context);
        accelInfoBody.addView(accelDetailRow(context, R.string.accel_row_status, accelSheetStatus), matchWrap());
        accelInfoBody.addView(cardDivider(context));

        accelSheetModel = valueLabel(context);
        accelInfoBody.addView(accelDetailRow(context, R.string.accel_row_model, accelSheetModel), matchWrap());
        accelInfoBody.addView(cardDivider(context));

        accelSheetSupport = valueLabel(context);
        accelInfoBody.addView(accelDetailRow(context, R.string.accel_row_support, accelSheetSupport), matchWrap());

        accelInfoCard.addView(accelInfoBody);
        add(inferenceSettings, accelInfoCard, 4);

        accelerationExplanation = text(context, 0, 14, ON_VARIANT);
        add(inferenceSettings, accelerationExplanation, 14);
        add(inferenceSettings, iconButton(context, R.string.inference_open_plugins, R.drawable.ic_tab_plugins,
                true, this::openModels), 16);

        fileSubtitles = new FileSubtitlePage(context, fileActions, this::openModels,
                this::openFileSettings);
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT,
                CaptionSettings.DEFAULT_PAUSE_BASED_EXPORT);
        fileSubtitles.setPauseBased(pauseBased);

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

        llmTestSheet = new LlmTestSheet(context, settings);
        OverlayStyleSheet overlayContent = new OverlayStyleSheet(context, settings, this::refreshSettingsSummaries);
        settingsContent = new SettingsPage(context, settings, version, edition, overlayContent,
                fileSubtitles::setPauseBased, this::refreshSettingsSummaries, this::openModels,
                () -> openSheet(SHEET_LLM_TEST), onExportDiagnostics, onUpdate, onSource, onFeedback);
        settingsPage = page(pages, settingsContent);
        refreshSettingsSummaries(false);

        navigation.setOnItemSelectedListener(item -> {
            if (!suppressingNavListener) {
                showPage(item.getItemId(), true);
            }
            return true;
        });
        showPage(R.id.nav_captions, false);
    }

    public View view() {
        return root;
    }

    public int currentTab() {
        return navigation.getSelectedItemId();
    }

    public void restoreTab(int tab) {
        navigateTo(tab, false);
    }

    public void navigateTo(int tab) {
        navigateTo(tab, true);
    }

    private void navigateTo(int tab, boolean animate) {
        int destination = tab == R.id.nav_files || tab == R.id.nav_plugins || tab == R.id.nav_settings
                ? tab : R.id.nav_captions;
        suppressingNavListener = true;
        try {
            navigation.setSelectedItemId(destination);
        } finally {
            suppressingNavListener = false;
        }
        showPage(destination, animate);
    }

    private void showPage(int tab, boolean animate) {
        int previous = activeTab;
        activeTab = tab;
        resetPageTransition(captionsPage);
        resetPageTransition(filesPage);
        resetPageTransition(pluginsScroll);
        resetPageTransition(settingsPage);
        captionsPage.setVisibility(tab == R.id.nav_captions ? View.VISIBLE : View.GONE);
        filesPage.setVisibility(tab == R.id.nav_files ? View.VISIBLE : View.GONE);
        pluginsScroll.setVisibility(tab == R.id.nav_plugins ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(tab == R.id.nav_settings ? View.VISIBLE : View.GONE);
        if (animate && previous != -1 && previous != tab && UiMotion.animationsEnabled(context)) {
            View target = pageView(tab);
            float direction = tabOrder(tab) >= tabOrder(previous) ? 1f : -1f;
            target.setAlpha(0f);
            target.setScaleX(0.985f);
            target.setScaleY(0.985f);
            target.setTranslationX(direction * dp(context, 16));
            target.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationX(0f)
                    .setDuration(UiMotion.PAGE_ENTER_MS)
                    .setInterpolator(UiMotion.EMPHASIZED_DECELERATE)
                    .start();
        }
    }

    private View pageView(int tab) {
        if (tab == R.id.nav_files) return filesPage;
        if (tab == R.id.nav_plugins) return pluginsScroll;
        if (tab == R.id.nav_settings) return settingsPage;
        return captionsPage;
    }

    private static int tabOrder(int tab) {
        if (tab == R.id.nav_files) return 1;
        if (tab == R.id.nav_plugins) return 2;
        if (tab == R.id.nav_settings) return 3;
        return 0;
    }

    private static void resetPageTransition(View page) {
        page.animate().cancel();
        page.setAlpha(1f);
        page.setScaleX(1f);
        page.setScaleY(1f);
        page.setTranslationX(0f);
    }

    public void openModels() {
        closeSheet();
        navigateTo(R.id.nav_plugins, true);
    }

    private void openLiveSettings() {
        openSettingsSection(settingsContent.liveSection());
    }

    private void openFileSettings() {
        openSettingsSection(settingsContent.fileSection());
    }

    private void openSettingsSection(View section) {
        closeSheet();
        navigateTo(R.id.nav_settings);
        settingsPage.post(() -> settingsPage.smoothScrollTo(0, Math.max(0, section.getTop() - dp(context, 16))));
    }

    private void refreshSettingsSummaries() {
        refreshSettingsSummaries(true);
    }

    private void refreshSettingsSummaries(boolean notifyHost) {
        if (settingsContent != null) {
            settingsContent.refreshOverlaySummary();
        }
        String mode = settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online");
        CharSequence modeText = AiCorrectionSheet.modeLabel(context, mode);
        boolean liveLlm = settings.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false);
        boolean liveTrans = org.offlinecaptions.ai.SubtitleCorrectorFactory.isLiveTranslateEnabled(settings);
        CharSequence liveTarget = org.offlinecaptions.ai.SubtitleLanguages.label(context,
                org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveTargetLanguage(settings, false));

        liveSettingsValue.setText(R.string.home_live_settings_value);
        List<StatusCard.Badge> liveBadges = new java.util.ArrayList<>();
        liveBadges.add(new StatusCard.Badge(
                context.getString(R.string.badge_llm, liveLlm ? modeText : context.getString(R.string.state_off)),
                liveLlm));
        liveBadges.add(new StatusCard.Badge(
                context.getString(R.string.badge_translate, liveTrans ? liveTarget : context.getString(R.string.state_off)),
                liveTrans));
        renderLiveBadges(liveBadges);

        CharSequence track = SettingsPage.audioTrackLabel(context,
                settings.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto"));
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT,
                CaptionSettings.DEFAULT_PAUSE_BASED_EXPORT);
        boolean fileLlmConfigured = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileLlmConfigured(context, settings);
        boolean fileLlm = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileCorrectionEnabled(settings)
                && fileLlmConfigured;
        boolean fileTrans = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileTranslateEnabled(settings);
        CharSequence fileTarget = org.offlinecaptions.ai.SubtitleLanguages.label(context,
                org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveTargetLanguage(settings, true));
        CharSequence fileLlmText = fileLlm ? modeText : context.getString(R.string.state_off);
        List<StatusCard.Badge> fileBadges = new java.util.ArrayList<>();
        fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_track, track), false));
        if (pauseBased) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_pause_split), true));
        }
        fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_llm, fileLlmText), fileLlm));
        fileBadges.add(new StatusCard.Badge(
                context.getString(R.string.badge_translate, fileTrans ? fileTarget : context.getString(R.string.state_off)),
                fileTrans));
        if (fileTrans) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_export_language,
                    org.offlinecaptions.ai.SubtitleLanguages.exportLabel(context,
                            org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveExportLanguage(settings))), true));
        }
        fileSubtitles.setSettingsBadges(fileBadges);
        if (notifyHost && onSettingsChanged != null) {
            onSettingsChanged.run();
        }
    }

    private void renderLiveBadges(List<StatusCard.Badge> badges) {
        UiMotion.beginTransition(liveBadgeRow);
        liveBadgeRow.removeAllViews();
        int neutralBg = color(context, com.google.android.material.R.attr.colorSurfaceVariant);
        int neutralFg = color(context, ON_VARIANT);
        int activeBg = color(context, com.google.android.material.R.attr.colorSecondaryContainer);
        int activeFg = color(context, com.google.android.material.R.attr.colorOnSecondaryContainer);
        for (StatusCard.Badge item : badges) {
            TextView pill = new TextView(context);
            pill.setText(item.text());
            pill.setTextSize(12);
            pill.setTypeface(null, Typeface.BOLD);
            pill.setTextColor(item.active() ? activeFg : neutralFg);
            pill.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
            pill.setBackground(Views.rounded(context, item.active() ? activeBg : neutralBg, 8));
            liveBadgeRow.addView(pill, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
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
        if (panel == currentSheet || (panel != SHEET_MODEL
                && panel != SHEET_INFERENCE_SETTINGS && panel != SHEET_LLM_TEST)) {
            return;
        }
        if (panel == SHEET_MODEL) {
            openModels();
            return;
        }
        closeSheet();
        if (panel == SHEET_LLM_TEST) {
            llmTestSheet.refreshTarget();
        }
        View content = panel == SHEET_LLM_TEST ? llmTestSheet : inferenceSettings;
        if (content.getParent() instanceof ViewGroup parent) {
            parent.removeView(content);
        }
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        sheet = dialog;
        currentSheet = panel;
        LinearLayout sheetRoot = Views.createSheetRoot(context, context.getString(
                panel == SHEET_LLM_TEST ? R.string.ai_test_title : R.string.dashboard_acceleration));
        sheetRoot.addView(scrollContent(content, false), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(sheetRoot);
        Views.configureBottomSheet(dialog, context);
        dialog.setOnDismissListener(ignored -> {
            if (panel == SHEET_LLM_TEST) {
                llmTestSheet.releaseSession();
            }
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
            int closedPanel = currentSheet;
            sheet = null;
            currentSheet = 0;
            if (closedPanel == SHEET_LLM_TEST) {
                llmTestSheet.releaseSession();
            }
            previous.dismiss();
        }
    }

    public void showUpdateCard(String latestTag, Runnable onOpen, Runnable onDismiss) {
        updateCardTitle.setText(context.getString(R.string.update_available_title, latestTag));
        updateCard.setOnClickListener(v -> onOpen.run());
        updateDismiss.setOnClickListener(v -> onDismiss.run());
        if (updateCard.getVisibility() != View.VISIBLE) {
            UiMotion.beginReflow(captionsContainer, updateCard);
            updateCard.setVisibility(View.VISIBLE);
        }
    }

    public void hideUpdateCard() {
        if (updateCard.getVisibility() != View.GONE) {
            UiMotion.beginReflow(captionsContainer, updateCard);
            updateCard.setVisibility(View.GONE);
        }
    }

    public void renderCaption(int message, int action, boolean controlsEnabled, boolean exporting,
                              ModelPack selected, CharSequence modelStatusText) {
        hasSelectedModel = selected != null;
        boolean missingModel = !hasSelectedModel && !exporting && message != R.string.status_on;
        boolean running = message == R.string.status_on;
        int nextMode = missingModel ? 0 : exporting ? 3 : running ? 2 : 1;
        if (lastHomeMode != -1 && lastHomeMode != nextMode) {
            UiMotion.beginTransition(captionsContainer);
        }
        lastHomeMode = nextMode;

        int primary = color(context, androidx.appcompat.R.attr.colorPrimary);
        int primaryContainer = color(context, com.google.android.material.R.attr.colorPrimaryContainer);
        int highest = color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int variant = color(context, ON_VARIANT);

        if (missingModel) {
            status.setText(R.string.home_no_model_status);
            status.setTypeface(null, Typeface.NORMAL);
            statusIconWrap.setBackground(Views.rounded(context, highest, 16));
            statusIcon.setImageResource(R.drawable.ic_action_download);
            statusIcon.setColorFilter(variant);
            waveform.setActive(false, variant);
            waveform.setVisibility(View.GONE);
            exportMiniProgress.setVisibility(View.GONE);
            actionButton.setText(R.string.home_open_plugins);
            actionButton.setIconResource(R.drawable.ic_tab_plugins);
            actionButton.setEnabled(true);
            actionButton.setOnClickListener(v -> openModels());
        } else if (exporting) {
            status.setText(R.string.file_running);
            status.setTypeface(null, Typeface.BOLD);
            statusIconWrap.setBackground(Views.rounded(context, primaryContainer, 16));
            statusIcon.setImageResource(R.drawable.ic_tab_files);
            statusIcon.setColorFilter(primary);
            waveform.setActive(false, variant);
            waveform.setVisibility(View.GONE);
            exportMiniProgress.setVisibility(View.VISIBLE);
            actionButton.setText(R.string.file_view);
            actionButton.setIconResource(R.drawable.ic_tab_files);
            actionButton.setEnabled(true);
            actionButton.setOnClickListener(v -> navigateTo(R.id.nav_files));
        } else {
            if (message == R.string.overlay_required) {
                status.setText(context.getString(message, context.getString(R.string.app_name)));
            } else {
                status.setText(message);
            }
            status.setTypeface(null, running ? Typeface.BOLD : Typeface.NORMAL);
            statusIconWrap.setBackground(Views.rounded(context, running ? primaryContainer : highest, 16));
            statusIcon.setImageResource(R.drawable.ic_tab_captions);
            statusIcon.setColorFilter(running ? primary : variant);
            exportMiniProgress.setVisibility(View.GONE);
            waveform.setVisibility(View.VISIBLE);
            waveform.setActive(running, running ? primary
                    : color(context, com.google.android.material.R.attr.colorOutlineVariant));
            actionButton.setText(action);
            actionButton.setIconResource(action == R.string.stop ? R.drawable.ic_state_stop
                    : action == R.string.start ? R.drawable.ic_state_play : R.drawable.ic_action_external);
            actionButton.setEnabled(controlsEnabled);
            actionButton.setOnClickListener(v -> {
                if (onPrimaryAction != null) onPrimaryAction.run();
            });
        }
        selectedModelValue = modelValue(selected, modelStatusText);
        updateModelCard();
    }

    public void renderFileExportProgress(int percent) {
        if (percent < 0) {
            if (!exportMiniProgress.isIndeterminate()) {
                exportMiniProgress.setVisibility(View.GONE);
                exportMiniProgress.setIndeterminate(true);
            }
        } else {
            if (exportMiniProgress.isIndeterminate()) {
                exportMiniProgress.setVisibility(View.GONE);
                exportMiniProgress.setIndeterminate(false);
            }
            exportMiniProgress.setProgressCompat(Math.min(100, percent), true);
        }
        if (fileExportingUi()) exportMiniProgress.setVisibility(View.VISIBLE);
    }

    private boolean fileExportingUi() {
        return lastHomeMode == 3
                || TextUtils.equals(status.getText(), context.getText(R.string.file_running));
    }

    /** The running job can have a different model from the next recognition job. */
    public void renderActiveModel(CharSequence value) {
        activeModelValue = value;
        updateModelCard();
    }

    private void updateModelCard() {
        if (!TextUtils.isEmpty(activeModelValue)) {
            currentModelValue.setText(activeModelValue);
            currentModelValue.setTextColor(color(context, ON_VARIANT));
        } else if (!hasSelectedModel) {
            currentModelValue.setText(R.string.home_install_action);
            currentModelValue.setTextColor(color(context, androidx.appcompat.R.attr.colorPrimary));
        } else {
            currentModelValue.setText(selectedModelValue);
            currentModelValue.setTextColor(color(context, ON_VARIANT));
        }
    }

    public void renderResourceUsage(CharSequence memory, CharSequence cpu, double cpuShare) {
        memoryBadge.setText(TextUtils.isEmpty(memory)
                ? context.getText(R.string.dashboard_unavailable) : memory);
        boolean hasCpu = !TextUtils.isEmpty(cpu);
        cpuBadge.setVisibility(hasCpu ? View.VISIBLE : View.GONE);
        if (hasCpu) cpuBadge.setText(cpu);
        if (Double.isNaN(cpuShare)) {
            cpuBar.setProgressCompat(0, true);
        } else {
            int pct = Math.max(0, Math.min(100, (int) Math.round(cpuShare * 100.0)));
            cpuBar.setProgressCompat(pct, true);
        }
    }

    public void renderAcceleration(CharSequence value, CharSequence explanation) {
        renderAcceleration(value, explanation, "", "");
    }

    public void renderAcceleration(CharSequence value, CharSequence explanation,
                                   CharSequence modelName, CharSequence supportText) {
        int primary = color(context, androidx.appcompat.R.attr.colorPrimary);
        int variant = color(context, ON_VARIANT);
        CharSequence shownStatus;
        boolean nnapiActive;
        if (!hasSelectedModel && TextUtils.isEmpty(activeModelValue)) {
            shownStatus = context.getText(R.string.home_waiting_model);
            nnapiActive = false;
        } else {
            shownStatus = TextUtils.isEmpty(value)
                    ? context.getText(R.string.dashboard_unavailable) : value;
            nnapiActive = TextUtils.equals(value, context.getText(R.string.acceleration_state_nnapi));
        }
        int tint = nnapiActive ? primary : variant;
        accelerationValue.setText(shownStatus);
        accelerationValue.setTextColor(tint);
        accelerationValue.setTypeface(null, nnapiActive ? Typeface.BOLD : Typeface.NORMAL);
        accelerationIcon.setColorFilter(tint);

        accelSheetStatus.setText(shownStatus);
        accelSheetStatus.setTextColor(nnapiActive ? primary : color(context, ON_SURFACE));
        accelSheetStatus.setTypeface(null, nnapiActive ? Typeface.BOLD : Typeface.NORMAL);
        accelSheetModel.setText(TextUtils.isEmpty(modelName)
                ? context.getText(R.string.accel_model_none) : modelName);
        accelSheetSupport.setText(TextUtils.isEmpty(supportText)
                ? context.getText(R.string.dashboard_unavailable) : supportText);
        if (!TextUtils.equals(accelerationExplanation.getText(), explanation)) {
            accelerationExplanation.setText(explanation);
        }
    }

    private LinearLayout accelDetailRow(Context context, int labelRes, TextView valueView) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 52));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        TextView label = text(context, labelRes, 15, ON_SURFACE);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.setMarginStart(dp(context, 12));
        row.addView(valueView, vp);
        return row;
    }

    public void renderFiles(List<String> inputs, String source, String destination, FileSubtitleService.State batch,
                            boolean canGenerate, boolean liveRunning, int scanMessage,
                            ModelPack selected, CharSequence modelStatusText,
                            java.util.Set<String> checkedPaths, FileSubtitleService.BatchOptions batchOptions,
                            boolean canRemoveSubtitles, boolean llmReady, CharSequence targetLangLabel,
                            int blockMessage, boolean hasJobModel, boolean translateEnabled) {
        settingsContent.setExportAppliesNextVisible(batch.active() || batch.resumable());
        fileSubtitles.render(inputs, source, destination, batch, canGenerate, liveRunning, scanMessage,
                modelValue(selected, modelStatusText), checkedPaths, batchOptions,
                canRemoveSubtitles, llmReady, targetLangLabel, blockMessage, hasJobModel, translateEnabled);
        if (batch.active()) {
            renderFileExportProgress(batch.percent());
        }
    }

    private CharSequence modelValue(ModelPack selected, CharSequence extra) {
        return selected == null ? context.getText(R.string.model_add) : PluginsPage.modelName(context, selected);
    }

    public void renderModels(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                             CharSequence message, boolean busy, boolean error) {
        pluginsPage.render(options, selected, canChange, message, busy, error);
    }

    private MaterialCardView groupedCard(Context context) {
        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(color(context, com.google.android.material.R.attr.colorSurfaceContainer));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setRadius(dp(context, 20));
        return card;
    }

    private MaterialDivider cardDivider(Context context) {
        MaterialDivider divider = new MaterialDivider(context);
        divider.setDividerThickness(dp(context, 1));
        divider.setDividerInsetStart(dp(context, 16));
        divider.setDividerInsetEnd(dp(context, 16));
        return divider;
    }

    private ImageView rowIcon(Context context, int resId) {
        ImageView icon = new ImageView(context);
        icon.setImageResource(resId);
        icon.setColorFilter(color(context, ON_VARIANT));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private LinearLayout.LayoutParams rowIconParams(Context context) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
        lp.setMarginEnd(dp(context, 14));
        return lp;
    }

    private TextView valueLabel(Context context) {
        TextView view = text(context, 0, 13, ON_VARIANT);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private TextView metricPill(Context context, int bgColor, int fgColor) {
        TextView pill = new TextView(context);
        pill.setTextSize(12);
        pill.setTextColor(fgColor);
        pill.setFontFeatureSettings("tnum");
        pill.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3));
        pill.setBackground(Views.rounded(context, bgColor, 8));
        return pill;
    }

    private LinearLayout homeNavRow(Context context, int iconRes, int titleRes, TextView valueView,
                                    boolean chevronVisible, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 56));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        if (onClick != null) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(view -> onClick.run());
        }

        row.addView(rowIcon(context, iconRes), rowIconParams(context));
        TextView title = text(context, titleRes, 15, ON_SURFACE);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valLp.setMarginStart(dp(context, 8));
        row.addView(valueView, valLp);

        if (chevronVisible) {
            ImageView chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_chevron);
            chevron.setColorFilter(color(context, ON_VARIANT));
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
            chevLp.setMarginStart(dp(context, 4));
            row.addView(chevron, chevLp);
        }
        return row;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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

    /** Minimal 5-bar waveform indicator with gentle Material 3 motion while active. */
    private static final class WaveformBars extends View {
        private static final float[] BASE_HEIGHTS = {0.35f, 0.80f, 0.50f, 0.95f, 0.42f};
        private static final float[] PHASES = {0f, 1.3f, 2.5f, 0.7f, 1.9f};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private ValueAnimator animator;
        private float phase;
        private boolean active;
        private int barColor;

        WaveformBars(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setActive(boolean active, int color) {
            boolean changed = this.active != active || this.barColor != color;
            this.active = active;
            this.barColor = color;
            paint.setColor(color);
            if (active && isAttachedToWindow() && getWindowVisibility() == VISIBLE
                    && UiMotion.animationsEnabled(getContext())) {
                startAnimator();
            } else {
                stopAnimator();
            }
            if (changed) invalidate();
        }

        private void startAnimator() {
            if (animator != null) return;
            animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
            animator.setDuration(1400L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(anim -> {
                phase = (float) anim.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        private void stopAnimator() {
            if (animator != null) {
                animator.cancel();
                animator = null;
                phase = 0f;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (active && getWindowVisibility() == VISIBLE && UiMotion.animationsEnabled(getContext())) {
                startAnimator();
            }
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE && active && UiMotion.animationsEnabled(getContext())) {
                startAnimator();
            } else {
                stopAnimator();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            stopAnimator();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float barW = dp(getContext(), 3);
            float gap = (w - barW * BASE_HEIGHTS.length) / (BASE_HEIGHTS.length - 1);
            float radius = barW / 2f;
            float cy = h / 2f;
            for (int i = 0; i < BASE_HEIGHTS.length; i++) {
                float barH;
                if (active) {
                    float wave = animator != null
                            ? (float) (0.72 + 0.28 * Math.sin(phase + PHASES[i]))
                            : 1f;
                    barH = Math.max(barW * 1.6f, h * BASE_HEIGHTS[i] * wave);
                } else {
                    barH = barW * 1.3f;
                }
                float left = i * (barW + gap);
                rect.set(left, cy - barH / 2f, left + barW, cy + barH / 2f);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
        }
    }
}
