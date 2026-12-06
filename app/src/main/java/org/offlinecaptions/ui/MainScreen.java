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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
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
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.CaptionSettings.Appearance;
import org.offlinecaptions.settings.CaptionSettings.IntSetting;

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
    private final MaterialButton fileProgress;
    private final ScrollView pluginsPage;
    private final LinearLayout overlayContent;
    private final LinearLayout aboutContent;
    private BottomSheetDialog sheet;
    private int currentSheet;
    public static final int SHEET_MODEL = 1;
    public static final int SHEET_OVERLAY = 2;
    public static final int SHEET_ABOUT = 3;
    private final LinearLayout modelList;
    private final TextView modelEmpty;
    private final TextView modelStatus;
    private final MaterialButton importButton;
    private final MaterialButton downloadButton;
    private final Consumer<ModelPack> onSelect;
    private final Consumer<ModelPack> onDownloadPlugin;
    private final TextView preview;
    private final CenteredFrame previewFrame;
    private List<ModelLibrary.Option> renderedModels = Collections.emptyList();
    private String renderedSelection = "";
    private boolean renderedSelectable;

    public MainScreen(Context context, SharedPreferences settings, Runnable onAction,
                      Runnable onImport, Runnable onDownload, Runnable onUpdate,
                      Consumer<ModelPack> onSelect, Consumer<ModelPack> onDownloadPlugin, FileActions fileActions,
                      String version, int edition) {
        this.context = context;
        this.settings = settings;
        this.onSelect = onSelect;
        this.onDownloadPlugin = onDownloadPlugin;
        root = column(0);
        root.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));
        MaterialToolbar toolbar = new MaterialToolbar(context);
        toolbar.setTitle(R.string.app_title);
        toolbar.setTitleTextColor(color(ON_SURFACE));
        toolbar.getMenu().add(Menu.NONE, Menu.FIRST, 0, R.string.about)
                .setIcon(R.drawable.ic_about).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
        toolbar.setOnMenuItemClickListener(item -> {
            openSheet(SHEET_ABOUT);
            return true;
        });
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
        add(captions, actionButton, 16);
        fileProgress = button(R.string.file_view, true, () -> navigateTo(R.id.nav_files));
        add(captions, fileProgress, 8);
        currentModel = new StatusCard(context, R.string.current_model, this::openModels);
        currentModel.setId(R.id.current_model_card);
        add(captions, currentModel, 20);
        StatusCard overlay = new StatusCard(context, R.string.appearance_label, () -> openSheet(SHEET_OVERLAY));
        overlay.setValue(context.getText(R.string.overlay_controls));
        add(captions, overlay, 8);

        fileSubtitles = new FileSubtitlePage(context, fileActions, this::openModels);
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
        add(models, text(R.string.plugin_hint, 15, ON_VARIANT), 8);
        modelEmpty = text(R.string.plugin_empty, 15, ON_VARIANT);
        add(models, modelEmpty, 12);
        downloadButton = button(R.string.model_download, false, onDownload);
        downloadButton.setId(R.id.model_download);
        add(models, downloadButton, 12);
        importButton = button(R.string.model_import, true, onImport);
        importButton.setId(R.id.model_import);
        add(models, importButton, 8);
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
        showStop.setOnCheckedChangeListener((button, checked) ->
                settings.edit().putBoolean(CaptionSettings.SHOW_STOP, checked).apply());

        add(controls, text(R.string.preview_label, 13, ON_VARIANT), 12);
        previewFrame = new CenteredFrame(context, Integer.MAX_VALUE);
        previewFrame.setPadding(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10));
        previewFrame.setBackground(Views.rounded(context,
                color(com.google.android.material.R.attr.colorTertiaryContainer), 16));
        preview = text(R.string.preview_text, 20, ON_SURFACE);
        preview.setId(R.id.caption_preview);
        preview.setTextColor(Color.WHITE);
        preview.setShadowLayer(dp(context, 2), 0, dp(context, 1), Color.BLACK);
        preview.setGravity(Gravity.CENTER);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        previewFrame.setContent(preview);
        add(controls, previewFrame, 6);

        slider(controls, IntSetting.FONT_SIZE, R.string.size_label, R.string.size_value, R.id.font_size_slider);
        slider(controls, IntSetting.WIDTH, R.string.width_label, R.string.percent_value, R.id.overlay_width_slider);
        slider(controls, IntSetting.OPACITY, R.string.opacity_label, R.string.percent_value, R.id.overlay_opacity_slider);
        slider(controls, IntSetting.LINES, R.string.lines_label, R.string.lines_value, R.id.overlay_lines_slider);
        add(controls, showStop, 4);

        aboutContent = column(24);
        add(aboutContent, heading(R.string.about), 0);
        TextView versionLabel = text(0, 16, ON_VARIANT);
        versionLabel.setText(context.getString(R.string.version_info, context.getString(edition), version));
        add(aboutContent, versionLabel, 12);
        MaterialButton update = button(R.string.check_updates, true, onUpdate);
        update.setId(R.id.check_updates);
        add(aboutContent, update, 8);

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
        int destination = tab == R.id.nav_files || tab == R.id.nav_plugins ? tab : R.id.nav_captions;
        navigation.setSelectedItemId(destination);
        showPage(destination);
    }

    private void showPage(int tab) {
        captionsPage.setVisibility(tab == R.id.nav_captions ? View.VISIBLE : View.GONE);
        filesPage.setVisibility(tab == R.id.nav_files ? View.VISIBLE : View.GONE);
        pluginsPage.setVisibility(tab == R.id.nav_plugins ? View.VISIBLE : View.GONE);
    }

    public void openModels() {
        closeSheet();
        navigateTo(R.id.nav_plugins);
    }

    public int currentSheet() {
        return currentSheet;
    }

    public void openSheet(int panel) {
        if (panel == currentSheet || panel < SHEET_MODEL || panel > SHEET_ABOUT) {
            return;
        }
        if (panel == SHEET_MODEL) {
            openModels(); // Restores state saved by earlier builds.
            return;
        }
        closeSheet();
        LinearLayout content = panel == SHEET_OVERLAY ? overlayContent : aboutContent;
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
        actionButton.setText(action);
        actionButton.setEnabled(controlsEnabled);
        fileProgress.setVisibility(exporting ? View.VISIBLE : View.GONE);
        currentModel.setValue(modelValue(selected, modelStatusText));
    }

    public void renderFiles(List<String> inputs, String source, String destination, FileSubtitleService.State batch,
                            boolean canGenerate, boolean liveRunning, int scanMessage,
                            ModelPack selected, CharSequence modelStatusText) {
        fileSubtitles.render(inputs, source, destination, batch, canGenerate, liveRunning, scanMessage,
                modelValue(selected, modelStatusText));
    }

    private CharSequence modelValue(ModelPack selected, CharSequence extra) {
        CharSequence name = selected == null ? context.getText(R.string.model_add) : modelName(selected);
        return TextUtils.isEmpty(extra) ? name : context.getString(R.string.label_and_value, name, extra);
    }

    public void renderModels(List<ModelLibrary.Option> options, ModelPack selected, boolean canChange,
                             CharSequence message) {
        boolean any = options.stream().anyMatch(ModelLibrary.Option::available);
        modelEmpty.setVisibility(any ? View.GONE : View.VISIBLE);
        downloadButton.setVisibility(options.stream().allMatch(ModelLibrary.Option::available)
                ? View.GONE : View.VISIBLE);
        importButton.setEnabled(canChange);
        modelStatus.setText(message);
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
            boolean recommended = ModelLibrary.DEFAULT_SPEECH_ID.equals(pack.id());
            boolean selectedNow = pack.id().equals(selected);
            MaterialCardView card = new MaterialCardView(context);
            card.setRadius(dp(context, 20));
            card.setCardElevation(0);
            card.setCardBackgroundColor(color(selectedNow
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainer));
            LinearLayout contents = column(16);
            card.addView(contents, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView name = text(0, 19, ON_SURFACE);
            name.setText(modelName(pack));
            name.setTypeface(null, Typeface.BOLD);
            name.setAccessibilityHeading(true);
            add(contents, name, 0);
            TextView info = text(0, 13, ON_VARIANT);
            info.setText(context.getString(R.string.plugin_metadata,
                    Math.round(pack.bytes() / 1048576.0), context.getText(
                            option.bundled() ? R.string.plugin_bundled
                            : option.installed() ? R.string.plugin_installed : R.string.plugin_not_installed)));
            add(contents, info, 6);
            add(contents, text(switch (pack.engine()) {
                case "nemotron" -> R.string.plugin_nemotron_detail;
                case "whisper" -> R.string.plugin_whisper_detail;
                case "qwen" -> R.string.plugin_qwen_detail;
                default -> R.string.plugin_asr_detail;
            }, 14, ON_VARIANT), 6);
            if (recommended) {
                add(contents, text(R.string.plugin_recommended, 13, ON_SURFACE), 6);
            }
            if (option.available()) {
                MaterialButton use = button(selectedNow ? R.string.plugin_active : R.string.plugin_use,
                        true, () -> onSelect.accept(pack));
                use.setEnabled(canChange && !selectedNow);
                add(contents, use, 4);
            } else {
                add(contents, button(R.string.plugin_download_zip, false, () -> onDownloadPlugin.accept(pack)), 4);
            }
            add(modelList, card, 12);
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
        preview.setBackground(Views.rounded(context, Views.captionBackground(appearance.opacityPercent()), 8));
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
