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

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.progressindicator.CircularProgressIndicator;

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
                              Consumer<java.util.Set<String>> setCheckedTaskIds,
                              java.util.function.BiConsumer<String, Boolean> toggleTask,
                              Runnable dismissResults,
                              Runnable retryFailed) {}

    public static final int SHEET_MODEL = 1;
    public static final int SHEET_ABOUT = 3;
    public static final int SHEET_INFERENCE_SETTINGS = 5;
    public static final int SHEET_LLM_TEST = 6;

    private final Context context;
    private final SharedPreferences settings;
    private final LinearLayout root;
    private final UiMotion.ToolbarTitleSwitcher titleSwitcher;
    private final NavigationBarView navigation;
    private final ScrollView captionsPage;
    private final TextView captionsHeading;
    private final LinearLayout filesPage;
    private final ScrollView filesScroll;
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
    private final MaterialCardView statusCard;
    private final TextView status;
    private final WaveformBars waveform;
    private final CircularProgressIndicator exportMiniProgress;
    private final FrameLayout heroActionWrap;
    private final ImageView heroActionIcon;
    private final MaterialCardView captionNoticeCard;
    private final ImageView captionNoticeIcon;
    private final TextView captionNoticeText;
    private final ImageView currentModelIcon;
    private final TextView currentModelValue;
    private final MaterialCardView liveSettingsCard;
    private final LinearLayout liveRow;
    private final TextView liveSettingsValue;
    private final StatusCard.BadgeFlowLayout liveBadgeRow;
    private final TextView memoryValueView;
    private final MiniSparklineView memorySparkline;
    private final TextView cpuValueView;
    private final CircularProgressIndicator cpuRing;
    private final MiniSparklineView cpuSparkline;
    private final ImageView accelerationIcon;
    private final TextView accelerationValue;
    private final TextView accelSheetStatus;
    private final TextView accelSheetModel;
    private final TextView accelSheetSupport;
    private final TextView accelerationExplanation;
    private final Runnable onPrimaryAction;
    private final Runnable onSettingsChanged;
    private int lastHomeMode = -1;
    private int lastNoticeRes;
    private CharSequence selectedModelValue = "";
    private CharSequence activeModelValue = "";
    private String selectedModelId = "";
    private String pendingPluginHighlightId;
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
        toolbar.setTitle((CharSequence) null);
        titleSwitcher = new UiMotion.ToolbarTitleSwitcher(context);
        titleSwitcher.setTitle(context.getText(R.string.app_title), false, false);
        MaterialToolbar.LayoutParams titleLp = new MaterialToolbar.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        titleLp.setMarginStart(dp(context, 8));
        titleLp.setMarginEnd(dp(context, 16));
        toolbar.addView(titleSwitcher, titleLp);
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
        captionsHeading = heading(context, R.string.tab_captions);
        add(captionsContainer, captionsHeading, 0);

        // Optional stable update notice card (unified 20dp radius via AppCards)
        updateCard = AppCards.notice(context, com.google.android.material.R.attr.colorPrimaryContainer, true);
        updateCard.setVisibility(View.GONE);
        LinearLayout updateRow = new LinearLayout(context);
        updateRow.setOrientation(LinearLayout.HORIZONTAL);
        updateRow.setGravity(Gravity.CENTER_VERTICAL);
        updateRow.setPadding(dp(context, 16), dp(context, 12), dp(context, 8), dp(context, 12));

        ImageView updateIcon = AppIcons.create(context, AppIcons.DOWNLOAD,
                color(context, com.google.android.material.R.attr.colorOnPrimaryContainer));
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
        updateDismiss.setImageResource(AppIcons.CLOSE);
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

        // Card 1: Whole-card primary action (Android MainSwitchBar-style, 28dp hero via AppCards)
        statusCard = AppCards.hero(context, AppCards.RADIUS_HERO_HOME,
                com.google.android.material.R.attr.colorPrimaryContainer, true);
        statusCard.setId(R.id.caption_action);

        LinearLayout heroRow = new LinearLayout(context);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setMinimumHeight(dp(context, 104));
        heroRow.setPaddingRelative(dp(context, 24), dp(context, 22), dp(context, 22), dp(context, 22));

        status = text(context, R.string.start, 22, com.google.android.material.R.attr.colorOnPrimaryContainer);
        status.setTypeface(null, Typeface.BOLD);
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        heroRow.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        waveform = new WaveformBars(context);
        waveform.setVisibility(View.GONE);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(dp(context, 30), dp(context, 22));
        waveLp.setMarginStart(dp(context, 12));
        heroRow.addView(waveform, waveLp);

        exportMiniProgress = new CircularProgressIndicator(context);
        exportMiniProgress.setIndicatorSize(dp(context, 22));
        exportMiniProgress.setTrackThickness(dp(context, 3));
        exportMiniProgress.setTrackCornerRadius(dp(context, 2));
        exportMiniProgress.setIndicatorColor(color(context, androidx.appcompat.R.attr.colorPrimary));
        exportMiniProgress.setTrackColor(color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest));
        exportMiniProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams miniLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        miniLp.setMarginStart(dp(context, 12));
        heroRow.addView(exportMiniProgress, miniLp);

        heroActionWrap = new FrameLayout(context);
        heroActionWrap.setBackground(Views.rounded(context,
                color(context, androidx.appcompat.R.attr.colorPrimary), 26));
        heroActionIcon = AppIcons.create(context, AppIcons.PLAY_GLYPH,
                color(context, com.google.android.material.R.attr.colorOnPrimary));
        FrameLayout.LayoutParams heroIconLp = new FrameLayout.LayoutParams(dp(context, 24), dp(context, 24));
        heroIconLp.gravity = Gravity.CENTER;
        heroActionWrap.addView(heroActionIcon, heroIconLp);
        LinearLayout.LayoutParams heroWrapLp = new LinearLayout.LayoutParams(dp(context, 52), dp(context, 52));
        heroWrapLp.setMarginStart(dp(context, 12));
        heroRow.addView(heroActionWrap, heroWrapLp);

        statusCard.addView(heroRow, matchWrap());
        add(captionsContainer, statusCard, 16);

        // Transient permission / error notice card (unified 20dp radius via AppCards)
        captionNoticeCard = AppCards.notice(context,
                com.google.android.material.R.attr.colorSecondaryContainer, false);
        captionNoticeCard.setVisibility(View.GONE);
        LinearLayout noticeRow = new LinearLayout(context);
        noticeRow.setOrientation(LinearLayout.HORIZONTAL);
        noticeRow.setGravity(Gravity.CENTER_VERTICAL);
        noticeRow.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        captionNoticeIcon = new ImageView(context);
        captionNoticeIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams noticeIconLp = new LinearLayout.LayoutParams(dp(context, 20), dp(context, 20));
        noticeIconLp.setMarginEnd(dp(context, 10));
        noticeRow.addView(captionNoticeIcon, noticeIconLp);
        captionNoticeText = text(context, 0, 13, ON_SURFACE);
        captionNoticeText.setLineSpacing(dp(context, 2), 1.0f);
        noticeRow.addView(captionNoticeText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        captionNoticeCard.addView(noticeRow, matchWrap());
        add(captionsContainer, captionNoticeCard, 10);

        // Card 2: Current Model card (unified surfaceContainer + uniform press feedback)
        MaterialCardView modelCard = AppCards.clickableStandard(context);
        modelCard.setOnClickListener(view -> openSelectedModel());
        currentModelValue = valueLabel(context);
        LinearLayout modelRow = homeNavRow(context, AppIcons.TAB_PLUGINS, R.string.current_model,
                currentModelValue, true, false, null);
        modelRow.setId(R.id.current_model_card);
        currentModelIcon = (ImageView) modelRow.getChildAt(0);
        currentModelIcon.setColorFilter(color(context, androidx.appcompat.R.attr.colorPrimary));
        modelCard.addView(modelRow, matchWrap());
        add(captionsContainer, modelCard, 14);

        // Card 3: Live Caption Settings card (unified surfaceContainer + uniform press feedback)
        liveSettingsCard = AppCards.clickableStandard(context);
        liveSettingsCard.setOnClickListener(view -> openLiveSettings());
        LinearLayout liveEntry = new LinearLayout(context);
        liveEntry.setOrientation(LinearLayout.VERTICAL);

        liveSettingsValue = valueLabel(context);
        liveSettingsValue.setText(R.string.home_live_settings_value);
        liveRow = homeNavRow(context, AppIcons.STYLE, R.string.live_settings_entry,
                liveSettingsValue, true, false, null);
        liveEntry.addView(liveRow, matchWrap());

        liveBadgeRow = new StatusCard.BadgeFlowLayout(context, dp(context, 6), dp(context, 6));
        liveBadgeRow.setPaddingRelative(dp(context, 50), 0, dp(context, 16), dp(context, 14));
        liveBadgeRow.setVisibility(View.GONE);
        liveEntry.addView(liveBadgeRow, matchWrap());
        liveSettingsCard.addView(liveEntry, matchWrap());
        add(captionsContainer, liveSettingsCard, 14);

        // Card 4: M3 Expressive Segmented Runtime Group (Scheme D: App usage + 3dp gap + Hardware acceleration)
        MaterialCardView usageCard = AppCards.segmentedTop(context,
                com.google.android.material.R.attr.colorSurfaceContainer, false);
        LinearLayout usageBody = new LinearLayout(context);
        usageBody.setOrientation(LinearLayout.VERTICAL);
        usageBody.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));

        LinearLayout usageHeader = new LinearLayout(context);
        usageHeader.setOrientation(LinearLayout.HORIZONTAL);
        usageHeader.setGravity(Gravity.CENTER_VERTICAL);
        usageHeader.addView(AppIcons.rowIcon(context, AppIcons.MEMORY), AppIcons.leadingRowParams(context));
        TextView usageLabel = text(context, R.string.dashboard_resources, 15, ON_SURFACE);
        usageHeader.addView(usageLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        usageBody.addView(usageHeader, matchWrap());

        int tileBg = color(context, com.google.android.material.R.attr.colorSurfaceContainerLow);
        int neutralAccent = androidx.core.graphics.ColorUtils.setAlphaComponent(color(context, ON_VARIANT), 165);
        int trackBg = color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest);

        LinearLayout tilesRow = new LinearLayout(context);
        tilesRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tilesRowLp = matchWrap();
        tilesRowLp.topMargin = dp(context, 12);

        // Left tile: Memory (label + bold tnum value + animated auto-scaled sparkline)
        LinearLayout memTile = new LinearLayout(context);
        memTile.setOrientation(LinearLayout.VERTICAL);
        memTile.setBackground(Views.rounded(context, tileBg, AppCards.RADIUS_NESTED_TILE));
        memTile.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        TextView memLabel = text(context, R.string.dashboard_memory_label, 12, ON_VARIANT);
        memTile.addView(memLabel, matchWrap());
        memoryValueView = text(context, R.string.dashboard_placeholder, 18, ON_SURFACE);
        memoryValueView.setTypeface(null, Typeface.BOLD);
        memoryValueView.setFontFeatureSettings("tnum");
        memoryValueView.setSingleLine(true);
        memoryValueView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams memValLp = matchWrap();
        memValLp.topMargin = dp(context, 2);
        memTile.addView(memoryValueView, memValLp);

        memorySparkline = new MiniSparklineView(context);
        memorySparkline.setAutoRange();
        memorySparkline.setAccentColor(neutralAccent);
        LinearLayout.LayoutParams memSparkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 26));
        memSparkLp.topMargin = dp(context, 8);
        memTile.addView(memorySparkline, memSparkLp);

        LinearLayout.LayoutParams memTileLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        memTileLp.setMarginEnd(dp(context, 10));
        tilesRow.addView(memTile, memTileLp);

        // Right tile: CPU (label + bold tnum value + mini circular progress ring + animated sparkline)
        LinearLayout cpuTile = new LinearLayout(context);
        cpuTile.setOrientation(LinearLayout.VERTICAL);
        cpuTile.setBackground(Views.rounded(context, tileBg, AppCards.RADIUS_NESTED_TILE));
        cpuTile.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));

        LinearLayout cpuTop = new LinearLayout(context);
        cpuTop.setOrientation(LinearLayout.HORIZONTAL);
        cpuTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout cpuTextCol = new LinearLayout(context);
        cpuTextCol.setOrientation(LinearLayout.VERTICAL);
        TextView cpuLabel = text(context, R.string.dashboard_cpu_label, 12, ON_VARIANT);
        cpuTextCol.addView(cpuLabel, matchWrap());
        cpuValueView = text(context, R.string.dashboard_placeholder, 18, ON_SURFACE);
        cpuValueView.setTypeface(null, Typeface.BOLD);
        cpuValueView.setFontFeatureSettings("tnum");
        cpuValueView.setSingleLine(true);
        LinearLayout.LayoutParams cpuValLp = matchWrap();
        cpuValLp.topMargin = dp(context, 2);
        cpuTextCol.addView(cpuValueView, cpuValLp);
        cpuTop.addView(cpuTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        cpuRing = new CircularProgressIndicator(context);
        cpuRing.setIndeterminate(false);
        cpuRing.setMax(100);
        cpuRing.setProgress(0);
        cpuRing.setIndicatorSize(dp(context, 24));
        cpuRing.setTrackThickness(dp(context, 3));
        cpuRing.setTrackCornerRadius(dp(context, 2));
        cpuRing.setIndicatorColor(neutralAccent);
        cpuRing.setTrackColor(trackBg);
        LinearLayout.LayoutParams ringLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ringLp.setMarginStart(dp(context, 6));
        cpuTop.addView(cpuRing, ringLp);
        cpuTile.addView(cpuTop, matchWrap());

        cpuSparkline = new MiniSparklineView(context);
        cpuSparkline.setFixedRange(0f, 1f);
        cpuSparkline.setAccentColor(neutralAccent);
        LinearLayout.LayoutParams cpuSparkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 26));
        cpuSparkLp.topMargin = dp(context, 8);
        cpuTile.addView(cpuSparkline, cpuSparkLp);

        tilesRow.addView(cpuTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        usageBody.addView(tilesRow, tilesRowLp);
        usageCard.addView(usageBody, matchWrap());
        add(captionsContainer, usageCard, 14);

        MaterialCardView accelCard = AppCards.segmentedBottom(context,
                com.google.android.material.R.attr.colorSurfaceContainer, true);
        accelCard.setOnClickListener(view -> openSheet(SHEET_INFERENCE_SETTINGS));
        accelerationValue = valueLabel(context);
        accelerationValue.setText(R.string.dashboard_unavailable);
        LinearLayout accelRow = homeNavRow(context, AppIcons.ACCELERATION,
                R.string.dashboard_acceleration, accelerationValue, true, false, null);
        accelerationIcon = (ImageView) accelRow.getChildAt(0);
        accelCard.addView(accelRow, matchWrap());
        add(captionsContainer, accelCard, AppCards.SEGMENT_GAP_DP);

        inferenceSettings = column(context, 24);
        inferenceSettings.setPadding(dp(context, 24), dp(context, 4), dp(context, 24), dp(context, 24));

        MaterialCardView accelInfoCard = AppCards.standard(context);
        LinearLayout accelInfoBody = new LinearLayout(context);
        accelInfoBody.setOrientation(LinearLayout.VERTICAL);

        accelSheetStatus = valueLabel(context);
        accelInfoBody.addView(accelDetailRow(context, R.string.accel_row_status, accelSheetStatus), matchWrap());
        accelInfoBody.addView(AppCards.divider(context, 16));

        accelSheetModel = valueLabel(context);
        accelInfoBody.addView(accelDetailRow(context, R.string.accel_row_model, accelSheetModel), matchWrap());
        accelInfoBody.addView(AppCards.divider(context, 16));

        accelSheetSupport = valueLabel(context);
        accelInfoBody.addView(accelDetailRow(context, R.string.accel_row_support, accelSheetSupport), matchWrap());

        accelInfoCard.addView(accelInfoBody);
        add(inferenceSettings, accelInfoCard, 4);

        accelerationExplanation = text(context, 0, 14, ON_VARIANT);
        add(inferenceSettings, accelerationExplanation, 14);
        add(inferenceSettings, iconButton(context, R.string.inference_open_plugins, AppIcons.TAB_PLUGINS,
                true, this::openSelectedModel), 16);

        fileSubtitles = new FileSubtitlePage(context, fileActions, this::openSelectedModel,
                this::openFileSettings);
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT,
                CaptionSettings.DEFAULT_PAUSE_BASED_EXPORT);
        fileSubtitles.setPauseBased(pauseBased);

        filesPage = column(context, 0);
        filesScroll = scrollContent(fileSubtitles, true);
        filesPage.addView(filesScroll, new LinearLayout.LayoutParams(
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

        attachScrollTitleListener(captionsPage, R.id.nav_captions);
        attachScrollTitleListener(filesScroll, R.id.nav_files);
        attachScrollTitleListener(pluginsScroll, R.id.nav_plugins);
        attachScrollTitleListener(settingsPage, R.id.nav_settings);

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
        if (tab == R.id.nav_settings && settingsContent != null) {
            settingsContent.refreshLlmSection();
        }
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
        syncToolbarTitle(false);
    }

    private void attachScrollTitleListener(ScrollView scrollView, int tabId) {
        scrollView.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (activeTab == tabId) {
                syncToolbarTitle(true);
            }
        });
    }

    private void syncToolbarTitle(boolean animate) {
        ScrollView activeScroll = activeScrollView(activeTab);
        TextView headingView = activeHeadingView(activeTab);
        int pageTitleRes = activePageTitleRes(activeTab);
        boolean collapsed = false;
        if (activeScroll != null && headingView != null && headingView.getBottom() > 0) {
            int threshold = Math.max(dp(context, 24), headingView.getBottom() - dp(context, 6));
            collapsed = activeScroll.getScrollY() > threshold;
        }
        CharSequence targetTitle = context.getText(collapsed ? pageTitleRes : R.string.app_title);
        titleSwitcher.setTitle(targetTitle, animate, collapsed);
    }

    private ScrollView activeScrollView(int tab) {
        if (tab == R.id.nav_files) return filesScroll;
        if (tab == R.id.nav_plugins) return pluginsScroll;
        if (tab == R.id.nav_settings) return settingsPage;
        return captionsPage;
    }

    private TextView activeHeadingView(int tab) {
        if (tab == R.id.nav_files) return fileSubtitles.headingView();
        if (tab == R.id.nav_plugins) return pluginsPage.headingView();
        if (tab == R.id.nav_settings) return settingsContent.headingView();
        return captionsHeading;
    }

    private static int activePageTitleRes(int tab) {
        if (tab == R.id.nav_files) return R.string.tab_files;
        if (tab == R.id.nav_plugins) return R.string.plugin_heading;
        if (tab == R.id.nav_settings) return R.string.tab_settings;
        return R.string.tab_captions;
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
        openModels(null);
    }

    private void openSelectedModel() {
        openModels(TextUtils.isEmpty(selectedModelId) ? null : selectedModelId);
    }

    public void openModels(String highlightPackId) {
        closeSheet();
        navigateTo(R.id.nav_plugins, true);
        if (TextUtils.isEmpty(highlightPackId)) {
            pendingPluginHighlightId = null;
            return;
        }
        View card = pluginsPage.cardForPack(highlightPackId);
        if (card != null) {
            pendingPluginHighlightId = null;
            UiMotion.scrollAndHighlight(pluginsScroll, card, card);
        } else {
            pendingPluginHighlightId = highlightPackId;
        }
    }

    private void openFilesProgress() {
        closeSheet();
        navigateTo(R.id.nav_files, true);
        View summary = fileSubtitles.summaryCard();
        if (summary != null && summary.getVisibility() == View.VISIBLE) {
            UiMotion.scrollAndHighlight(filesScroll, summary, summary);
        }
    }

    private void openLiveSettings() {
        openSettingsSection(settingsContent.liveSection(), settingsContent.liveCard());
    }

    private void openFileSettings() {
        openSettingsSection(settingsContent.fileSection(), settingsContent.fileCard());
    }

    private void openSettingsSection(View section, View highlightCard) {
        closeSheet();
        navigateTo(R.id.nav_settings);
        UiMotion.scrollAndHighlight(settingsPage, section, highlightCard != null ? highlightCard : section);
    }

    private void refreshSettingsSummaries() {
        refreshSettingsSummaries(true);
    }

    private void refreshSettingsSummaries(boolean notifyHost) {
        if (settingsContent != null) {
            settingsContent.refreshOverlaySummary();
            settingsContent.refreshLlmSection();
        }
        org.offlinecaptions.ai.LlmProfile activeLlm =
                org.offlinecaptions.ai.LlmProfileStore.activeProfile(context, settings);
        CharSequence llmLabel = activeLlm != null
                ? activeLlm.displayTitle(context.getString(R.string.ai_engine_local_qwen3))
                : context.getString(R.string.ai_api_config_unset);
        boolean liveLlm = settings.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false);
        boolean liveTrans = org.offlinecaptions.ai.SubtitleCorrectorFactory.isLiveTranslateEnabled(settings);
        CharSequence liveTarget = org.offlinecaptions.ai.SubtitleLanguages.label(context,
                org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveTargetLanguage(settings, false));

        liveSettingsValue.setText(R.string.home_live_settings_value);
        List<StatusCard.Badge> liveBadges = new java.util.ArrayList<>();
        if (liveLlm) {
            liveBadges.add(new StatusCard.Badge(context.getString(R.string.badge_llm, llmLabel), true));
        }
        if (liveTrans) {
            liveBadges.add(new StatusCard.Badge(context.getString(R.string.badge_translate, liveTarget), true));
        }
        renderLiveBadges(liveBadges);

        String trackPref = settings.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto");
        CharSequence track = SettingsPage.audioTrackLabel(context, trackPref);
        boolean pauseBased = settings.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT,
                CaptionSettings.DEFAULT_PAUSE_BASED_EXPORT);
        boolean includeIntro = settings.getBoolean(CaptionSettings.EXPORT_INCLUDE_INTRO,
                CaptionSettings.DEFAULT_EXPORT_INCLUDE_INTRO);
        boolean fileLlmConfigured = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileLlmConfigured(context, settings);
        boolean fileLlm = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileCorrectionEnabled(settings)
                && fileLlmConfigured;
        boolean fileTrans = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileTranslateEnabled(settings);
        CharSequence fileTarget = org.offlinecaptions.ai.SubtitleLanguages.label(context,
                org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveTargetLanguage(settings, true));
        List<StatusCard.Badge> fileBadges = new java.util.ArrayList<>();
        if (!"auto".equals(trackPref)) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_track, track), false));
        }
        if (pauseBased) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_pause_split), true));
        }
        if (includeIntro) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_intro_cue), true));
        }
        if (fileLlm) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_llm, llmLabel), true));
        }
        if (fileTrans) {
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_translate, fileTarget), true));
            fileBadges.add(new StatusCard.Badge(context.getString(R.string.badge_export_language,
                    org.offlinecaptions.ai.SubtitleLanguages.exportLabel(context,
                            org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveExportLanguage(settings))), true));
        }
        fileSubtitles.setSettingsBadges(fileBadges, context.getString(R.string.badge_track, track));
        if (notifyHost && onSettingsChanged != null) {
            onSettingsChanged.run();
        }
    }

    private void renderLiveBadges(List<StatusCard.Badge> badges) {
        boolean hasBadges = badges != null && !badges.isEmpty();
        boolean wasVisible = liveBadgeRow.getVisibility() == View.VISIBLE;
        if (wasVisible != hasBadges) {
            UiMotion.beginReflow(captionsContainer);
        } else {
            UiMotion.beginTransition(liveBadgeRow);
        }
        liveBadgeRow.removeAllViews();
        liveBadgeRow.setVisibility(hasBadges ? View.VISIBLE : View.GONE);
        liveRow.setPadding(dp(context, 16), dp(context, 11), dp(context, 16), dp(context, hasBadges ? 6 : 11));
        if (!hasBadges) {
            return;
        }
        int neutralBg = color(context, com.google.android.material.R.attr.colorSurfaceContainerHighest);
        int neutralFg = color(context, ON_VARIANT);
        int activeBg = color(context, com.google.android.material.R.attr.colorPrimaryContainer);
        int activeFg = color(context, com.google.android.material.R.attr.colorOnPrimaryContainer);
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
        sheetRoot.addView(nestedScrollContent(content), new LinearLayout.LayoutParams(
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
        selectedModelId = selected == null ? "" : selected.id();
        boolean missingModel = !hasSelectedModel && !exporting && message != R.string.status_on;
        boolean running = message == R.string.status_on;
        boolean preparing = !missingModel && !exporting && !running && message == R.string.status_preparing;
        int nextMode = missingModel ? 0 : exporting ? 3 : running ? 2 : preparing ? 4 : 1;
        boolean modeChanged = lastHomeMode != -1 && lastHomeMode != nextMode;
        lastHomeMode = nextMode;

        int primary = color(context, androidx.appcompat.R.attr.colorPrimary);
        int onPrimary = color(context, com.google.android.material.R.attr.colorOnPrimary);
        int primaryContainer = color(context, com.google.android.material.R.attr.colorPrimaryContainer);
        int onPrimaryContainer = color(context, com.google.android.material.R.attr.colorOnPrimaryContainer);
        int error = color(context, androidx.appcompat.R.attr.colorError);
        int onError = color(context, com.google.android.material.R.attr.colorOnError);
        int errorContainer = color(context, com.google.android.material.R.attr.colorErrorContainer);
        int onErrorContainer = color(context, com.google.android.material.R.attr.colorOnErrorContainer);
        int surfaceHigh = color(context, com.google.android.material.R.attr.colorSurfaceContainerHigh);
        int onSurface = color(context, ON_SURFACE);

        int noticeRes = 0;
        boolean noticeIsError = false;
        CharSequence nextHeroTitle;
        int targetCardBg;
        int targetTitleFg;
        int targetCircleBg;
        int targetIconFg;
        int targetIconRes;
        boolean showWave;
        boolean showSpinner;
        boolean cardEnabled;
        View.OnClickListener clickListener;

        if (missingModel) {
            nextHeroTitle = context.getText(R.string.home_install_model);
            targetCardBg = errorContainer;
            targetTitleFg = onErrorContainer;
            targetCircleBg = error;
            targetIconFg = onError;
            targetIconRes = AppIcons.ARROW_FORWARD;
            showWave = false;
            showSpinner = false;
            cardEnabled = true;
            clickListener = v -> openModels();
        } else if (exporting) {
            nextHeroTitle = context.getText(R.string.file_running);
            targetCardBg = surfaceHigh;
            targetTitleFg = onSurface;
            targetCircleBg = primary;
            targetIconFg = onPrimary;
            targetIconRes = AppIcons.ARROW_FORWARD;
            showWave = false;
            showSpinner = true;
            cardEnabled = true;
            clickListener = v -> openFilesProgress();
        } else if (running) {
            nextHeroTitle = context.getText(R.string.status_on);
            targetCardBg = primary;
            targetTitleFg = onPrimary;
            targetCircleBg = onPrimary;
            targetIconFg = primary;
            targetIconRes = R.drawable.ic_stop_glyph;
            showWave = true;
            showSpinner = false;
            cardEnabled = controlsEnabled;
            clickListener = v -> {
                if (onPrimaryAction != null) onPrimaryAction.run();
            };
        } else if (preparing) {
            nextHeroTitle = context.getText(R.string.status_preparing);
            targetCardBg = primaryContainer;
            targetTitleFg = onPrimaryContainer;
            targetCircleBg = primary;
            targetIconFg = onPrimary;
            targetIconRes = action == R.string.stop ? R.drawable.ic_stop_glyph : R.drawable.ic_play_glyph;
            showWave = false;
            showSpinner = true;
            cardEnabled = controlsEnabled;
            clickListener = v -> {
                if (onPrimaryAction != null) onPrimaryAction.run();
            };
        } else {
            nextHeroTitle = context.getText(action != 0 ? action : R.string.start);
            targetCardBg = primaryContainer;
            targetTitleFg = onPrimaryContainer;
            targetCircleBg = primary;
            targetIconFg = onPrimary;
            targetIconRes = action == R.string.stop ? R.drawable.ic_stop_glyph
                    : action == R.string.start ? R.drawable.ic_play_glyph : R.drawable.ic_arrow_forward;
            showWave = false;
            showSpinner = false;
            cardEnabled = controlsEnabled;
            clickListener = v -> {
                if (onPrimaryAction != null) onPrimaryAction.run();
            };
            if (message != 0 && message != R.string.status_off) {
                noticeRes = message;
                noticeIsError = isCaptionErrorMessage(message);
            }
        }

        boolean titleChanged = !TextUtils.equals(status.getText(), nextHeroTitle);
        status.setText(nextHeroTitle);
        status.setTextColor(targetTitleFg);
        if (titleChanged && modeChanged) {
            UiMotion.animateContentSwap(status);
        }

        UiMotion.animateCardColor(statusCard, targetCardBg);
        UiMotion.animateRoundedColor(heroActionWrap, targetCircleBg, 26);
        UiMotion.animateIconSwap(heroActionIcon, targetIconRes, targetIconFg);

        waveform.setActive(showWave, onPrimary);
        UiMotion.animateInlineVisibility(waveform, showWave);

        if (preparing && !exportMiniProgress.isIndeterminate()) {
            exportMiniProgress.setVisibility(View.GONE);
            exportMiniProgress.setIndeterminate(true);
        }
        exportMiniProgress.setIndicatorColor(preparing ? onPrimaryContainer : primary);
        UiMotion.animateInlineVisibility(exportMiniProgress, showSpinner);

        statusCard.setEnabled(cardEnabled);
        statusCard.setAlpha(cardEnabled ? 1f : 0.6f);
        statusCard.setOnClickListener(clickListener);
        statusCard.setContentDescription(nextHeroTitle);

        updateCaptionNotice(noticeRes, noticeIsError);

        selectedModelValue = modelValue(selected, modelStatusText);
        updateModelCard();
    }

    private static boolean isCaptionErrorMessage(int message) {
        return message == R.string.start_failed
                || message == R.string.overlay_failed
                || message == R.string.model_failed
                || message == R.string.capture_failed
                || message == R.string.engine_failed;
    }

    private void updateCaptionNotice(int noticeRes, boolean isError) {
        boolean show = noticeRes != 0;
        boolean wasVisible = captionNoticeCard.getVisibility() == View.VISIBLE;
        if (wasVisible != show) {
            UiMotion.beginReflow(captionsContainer, captionNoticeCard);
        }
        if (!show) {
            lastNoticeRes = 0;
            captionNoticeCard.setVisibility(View.GONE);
            return;
        }
        boolean swapped = wasVisible && lastNoticeRes != 0 && lastNoticeRes != noticeRes;
        lastNoticeRes = noticeRes;
        int bgAttr = isError
                ? com.google.android.material.R.attr.colorErrorContainer
                : com.google.android.material.R.attr.colorSecondaryContainer;
        int fgAttr = isError
                ? com.google.android.material.R.attr.colorOnErrorContainer
                : com.google.android.material.R.attr.colorOnSecondaryContainer;
        int iconColor = color(context, isError
                ? androidx.appcompat.R.attr.colorError : androidx.appcompat.R.attr.colorPrimary);
        captionNoticeCard.setCardBackgroundColor(color(context, bgAttr));
        captionNoticeText.setTextColor(color(context, fgAttr));
        captionNoticeIcon.setImageResource(isError ? R.drawable.ic_state_error : R.drawable.ic_about);
        captionNoticeIcon.setColorFilter(iconColor);
        if (noticeRes == R.string.overlay_required) {
            captionNoticeText.setText(context.getString(noticeRes, context.getString(R.string.app_name)));
        } else {
            captionNoticeText.setText(noticeRes);
        }
        captionNoticeCard.setVisibility(View.VISIBLE);
        if (swapped) {
            UiMotion.animateContentSwap(captionNoticeCard.getChildAt(0));
        }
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
        if (fileExportingUi()) {
            UiMotion.animateInlineVisibility(exportMiniProgress, true);
        }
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
        int primary = color(context, androidx.appcompat.R.attr.colorPrimary);
        int error = color(context, androidx.appcompat.R.attr.colorError);
        int onSurface = color(context, ON_SURFACE);
        if (!TextUtils.isEmpty(activeModelValue)) {
            currentModelValue.setText(activeModelValue);
            currentModelValue.setTextColor(onSurface);
            currentModelIcon.setColorFilter(primary);
        } else if (!hasSelectedModel) {
            currentModelValue.setText(R.string.home_install_action);
            currentModelValue.setTextColor(error);
            currentModelIcon.setColorFilter(error);
        } else {
            currentModelValue.setText(selectedModelValue);
            currentModelValue.setTextColor(onSurface);
            currentModelIcon.setColorFilter(primary);
        }
    }

    public void renderResourceUsage(CharSequence memory, CharSequence cpu, double cpuShare) {
        renderResourceUsage(-1L, memory, cpu, cpuShare);
    }

    public void renderResourceUsage(long memoryBytes, CharSequence memoryValue,
                                    CharSequence cpuValue, double cpuShare) {
        CharSequence placeholder = context.getText(R.string.dashboard_placeholder);
        memoryValueView.setText(TextUtils.isEmpty(memoryValue) ? placeholder : memoryValue);

        int neutralAccent = androidx.core.graphics.ColorUtils.setAlphaComponent(color(context, ON_VARIANT), 165);
        int primaryAccent = color(context, androidx.appcompat.R.attr.colorPrimary);

        if (memoryBytes > 0L) {
            float mb = memoryBytes / 1048576f;
            memorySparkline.setAccentColor(mb > 450f ? primaryAccent : neutralAccent);
            memorySparkline.pushSample(mb);
        }

        if (Double.isNaN(cpuShare) || TextUtils.isEmpty(cpuValue)) {
            cpuValueView.setText(placeholder);
            cpuRing.setIndicatorColor(neutralAccent);
            cpuRing.setProgressCompat(0, true);
            cpuSparkline.setAccentColor(neutralAccent);
        } else {
            cpuValueView.setText(cpuValue);
            int pct = Math.max(0, Math.min(100, (int) Math.round(cpuShare * 100.0)));
            boolean activeLoad = pct > 15;
            int cpuAccent = activeLoad ? primaryAccent : neutralAccent;
            cpuRing.setIndicatorColor(cpuAccent);
            cpuRing.setProgressCompat(Math.max(pct, pct > 0 ? 4 : 0), true);
            cpuSparkline.setAccentColor(cpuAccent);
            cpuSparkline.pushSample((float) Math.max(0.0, Math.min(1.0, cpuShare)));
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
                            java.util.Set<String> checkedPaths,
                            boolean llmReady, CharSequence targetLangLabel,
                            int blockMessage, boolean hasJobModel, boolean translateEnabled,
                            List<FileSubtitleService.TaskSpec> plannedTasks,
                            java.util.Set<String> checkedTaskIds) {
        settingsContent.setExportAppliesNextVisible(batch.active() || batch.resumable());
        fileSubtitles.render(inputs, source, destination, batch, canGenerate, liveRunning, scanMessage,
                modelValue(selected, modelStatusText), checkedPaths,
                llmReady, targetLangLabel, blockMessage, hasJobModel, translateEnabled,
                plannedTasks, checkedTaskIds);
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
        if (!TextUtils.isEmpty(pendingPluginHighlightId) && activeTab == R.id.nav_plugins) {
            View card = pluginsPage.cardForPack(pendingPluginHighlightId);
            if (card != null) {
                pendingPluginHighlightId = null;
                UiMotion.scrollAndHighlight(pluginsScroll, card, card);
            }
        }
    }

    private TextView valueLabel(Context context) {
        TextView view = text(context, 0, 13, ON_VARIANT);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        int maxDp = context.getResources().getConfiguration().screenWidthDp >= 600 ? 260 : 150;
        view.setMaxWidth(dp(context, maxDp));
        return view;
    }

    private LinearLayout homeNavRow(Context context, int iconRes, int titleRes, TextView valueView,
                                    boolean chevronVisible, boolean muted, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, muted ? 50 : 56));
        int vPad = dp(context, muted ? 11 : 13);
        row.setPadding(dp(context, 16), vPad, dp(context, 16), vPad);
        if (onClick != null) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(view -> onClick.run());
        }

        row.addView(AppIcons.rowIcon(context, iconRes), AppIcons.leadingRowParams(context));
        TextView title = text(context, titleRes, muted ? 14 : 15, muted ? ON_VARIANT : ON_SURFACE);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valLp.setMarginStart(dp(context, 8));
        row.addView(valueView, valLp);

        if (chevronVisible) {
            row.addView(AppIcons.chevron(context), AppIcons.trailingChevronParams(context, 20));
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
        ScrollView scroll = new UiMotion.InterceptingScrollView(context);
        scroll.setFillViewport(fill);
        CenteredFrame frame = new CenteredFrame(context, dp(context, 640));
        scroll.addView(frame, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.setContent(content);
        return scroll;
    }

    private androidx.core.widget.NestedScrollView nestedScrollContent(View content) {
        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(context);
        scroll.setNestedScrollingEnabled(true);
        CenteredFrame frame = new CenteredFrame(context, dp(context, 640));
        scroll.addView(frame, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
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
