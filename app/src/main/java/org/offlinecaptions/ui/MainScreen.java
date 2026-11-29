package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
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
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.radiobutton.MaterialRadioButton;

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
                              Runnable generate, Runnable cancel) {}
    private static final int ON_SURFACE = com.google.android.material.R.attr.colorOnSurface;
    private static final int ON_VARIANT = com.google.android.material.R.attr.colorOnSurfaceVariant;
    private static final int PRIMARY = androidx.appcompat.R.attr.colorPrimary;
    private final Context context;
    private final SharedPreferences settings;
    private final LinearLayout root;
    private final BottomNavigationView navigation;
    private final ScrollView captionsPage;
    private final ScrollView modelsPage;
    private final ScrollView filesPage;
    private final ScrollView settingsPage;
    private final FileSubtitlePage fileSubtitles;
    private final TextView status;
    private final MaterialButton actionButton;
    private final StatusCard currentModel;
    private final LinearLayout modelList;
    private final TextView modelEmpty;
    private final TextView modelStatus;
    private final MaterialButton importButton;
    private final MaterialButton downloadButton;
    private final Consumer<ModelPack> onSelect;
    private final TextView preview;
    private final CenteredFrame previewFrame;
    private List<ModelLibrary.Option> renderedModels = Collections.emptyList();
    private String renderedSelection = "";
    private boolean renderedSelectable;

    public MainScreen(Context context, SharedPreferences settings, Runnable onAction,
                      Runnable onImport, Runnable onDownload, Runnable onUpdate,
                      Consumer<ModelPack> onSelect, FileActions fileActions, String version, int edition) {
        this.context = context;
        this.settings = settings;
        this.onSelect = onSelect;
        root = column(0);
        root.setBackgroundColor(color(com.google.android.material.R.attr.colorSurface));
        FrameLayout pages = new FrameLayout(context);
        root.addView(pages, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        navigation = new BottomNavigationView(context);
        navigation.setId(R.id.bottom_navigation);
        Menu menu = navigation.getMenu();
        menu.add(Menu.NONE, R.id.nav_captions, 0, R.string.tab_captions).setIcon(R.drawable.ic_tab_captions);
        menu.add(Menu.NONE, R.id.nav_files, 1, R.string.tab_files).setIcon(R.drawable.ic_tab_files);
        menu.add(Menu.NONE, R.id.nav_models, 2, R.string.tab_models).setIcon(R.drawable.ic_tab_models);
        menu.add(Menu.NONE, R.id.nav_settings, 3, R.string.tab_settings).setIcon(R.drawable.ic_tab_settings);
        navigation.setLabelVisibilityMode(BottomNavigationView.LABEL_VISIBILITY_LABELED);
        root.addView(navigation, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            root.setPadding(bars.left, bars.top, bars.right, 0);
            navigation.setPadding(0, 0, 0, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        LinearLayout captions = column(24);
        captionsPage = page(pages, captions);
        add(captions, heading(R.string.tab_captions), 0);
        LinearLayout session = card(captions, 16);
        status = text(R.string.status_off, 16, ON_SURFACE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(session, status, 0);
        actionButton = button(R.string.start, false, onAction);
        actionButton.setId(R.id.caption_action);
        add(session, actionButton, 12);
        currentModel = new StatusCard(context, R.string.current_model, () -> navigateTo(R.id.nav_models));
        currentModel.setId(R.id.current_model_card);
        add(captions, currentModel, 12);

        fileSubtitles = new FileSubtitlePage(context, fileActions);
        filesPage = page(pages, fileSubtitles);

        LinearLayout models = column(24);
        modelsPage = page(pages, models);
        add(models, heading(R.string.model_heading), 0);
        modelEmpty = text(R.string.model_pick_zip, 15, ON_VARIANT);
        add(models, modelEmpty, 12);
        modelList = column(0);
        add(models, modelList, 10);
        downloadButton = button(R.string.model_download, false, onDownload);
        downloadButton.setId(R.id.model_download);
        add(models, downloadButton, 12);
        importButton = button(R.string.model_import, true, onImport);
        importButton.setId(R.id.model_import);
        add(models, importButton, 8);
        modelStatus = text(0, 14, ON_VARIANT);
        modelStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(models, modelStatus, 8);

        LinearLayout appearancePage = column(24);
        settingsPage = page(pages, appearancePage);
        add(appearancePage, heading(R.string.tab_settings), 0);
        LinearLayout controls = card(appearancePage, 14);
        TextView appearanceTitle = text(R.string.appearance_label, 18, ON_SURFACE);
        appearanceTitle.setAccessibilityHeading(true);
        add(controls, appearanceTitle, 0);
        slider(controls, IntSetting.FONT_SIZE, R.string.size_label, R.string.size_value, R.id.font_size_slider);
        slider(controls, IntSetting.WIDTH, R.string.width_label, R.string.percent_value, R.id.overlay_width_slider);
        slider(controls, IntSetting.OPACITY, R.string.opacity_label, R.string.percent_value, R.id.overlay_opacity_slider);
        slider(controls, IntSetting.LINES, R.string.lines_label, R.string.lines_value, R.id.overlay_lines_slider);

        MaterialSwitch showStop = new MaterialSwitch(context);
        showStop.setId(R.id.show_stop_switch);
        showStop.setText(R.string.show_stop);
        showStop.setMinHeight(dp(context, 48));
        showStop.setChecked(CaptionSettings.appearance(settings).showStopButton());
        showStop.setOnCheckedChangeListener((button, checked) ->
                settings.edit().putBoolean(CaptionSettings.SHOW_STOP, checked).apply());
        add(controls, showStop, 4);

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

        LinearLayout updates = card(appearancePage, 14);
        TextView versionLabel = text(0, 14, ON_VARIANT);
        versionLabel.setText(context.getString(R.string.version_info, context.getString(edition), version));
        add(updates, versionLabel, 0);
        MaterialButton update = button(R.string.check_updates, true, onUpdate);
        update.setId(R.id.check_updates);
        add(updates, update, 4);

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
        navigation.setSelectedItemId(tab);
        showPage(tab);
    }

    private void showPage(int tab) {
        captionsPage.setVisibility(tab == R.id.nav_captions ? View.VISIBLE : View.GONE);
        filesPage.setVisibility(tab == R.id.nav_files ? View.VISIBLE : View.GONE);
        modelsPage.setVisibility(tab == R.id.nav_models ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(tab == R.id.nav_settings ? View.VISIBLE : View.GONE);
    }

    public void renderCaption(int message, int action, boolean running, ModelPack selected) {
        if (message == R.string.overlay_required) {
            status.setText(context.getString(message, context.getString(R.string.app_name)));
        } else {
            status.setText(message);
        }
        actionButton.setText(action);
        actionButton.setBackgroundTintList(ColorStateList.valueOf(color(running
                ? com.google.android.material.R.attr.colorSecondaryContainer : PRIMARY)));
        actionButton.setTextColor(color(running ? com.google.android.material.R.attr.colorOnSecondaryContainer
                : com.google.android.material.R.attr.colorOnPrimary));
        currentModel.setVisibility(selected == null ? View.GONE : View.VISIBLE);
        if (selected != null) {
            currentModel.setValue(modelName(selected));
        }
    }

    public void renderFiles(List<String> inputs, String source, String destination, FileSubtitleService.State batch,
                            int action, int notice, int scanMessage) {
        fileSubtitles.render(inputs, source, destination, batch, action, notice, scanMessage);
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
        for (ModelLibrary.Option option : options) {
            if (option.available()) {
                ModelPack pack = option.pack();
                MaterialRadioButton row = new MaterialRadioButton(context);
                row.setMinHeight(dp(context, 52));
                row.setText(context.getString(option.bundled() ? R.string.model_built_in : R.string.model_local,
                        modelName(pack)));
                row.setChecked(pack.id().equals(selected));
                row.setEnabled(canChange);
                row.setOnClickListener(view -> onSelect.accept(pack));
                add(modelList, row, 0);
            }
        }
    }

    private CharSequence modelName(ModelPack pack) {
        return switch (pack.engine()) {
            case "whisper" -> context.getText(R.string.model_whisper);
            case "nemotron" -> context.getText(R.string.model_nemotron);
            case "qwen" -> context.getText(R.string.model_qwen);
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
        SeekBar seekBar = new SeekBar(context);
        seekBar.setId(viewId);
        seekBar.setContentDescription(context.getString(label));
        seekBar.setMin(setting.min);
        seekBar.setMax(setting.max);
        seekBar.setMinHeight(dp(context, 48));
        seekBar.setProgressTintList(ColorStateList.valueOf(color(PRIMARY)));
        seekBar.setThumbTintList(ColorStateList.valueOf(color(PRIMARY)));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(color(
                com.google.android.material.R.attr.colorSurfaceVariant)));
        int saved = setting.read(settings);
        seekBar.setProgress(saved);
        value.setText(context.getString(format, saved));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar view, int progress, boolean fromUser) {
                value.setText(context.getString(format, progress));
                if (fromUser) {
                    settings.edit().putInt(setting.key, progress).apply();
                    refreshPreview();
                }
            }

            @Override public void onStartTrackingTouch(SeekBar view) {}
            @Override public void onStopTrackingTouch(SeekBar view) {}
        });
        add(parent, seekBar, 0);
    }

    private void refreshPreview() {
        Appearance appearance = CaptionSettings.appearance(settings);
        previewFrame.setWidthPercent(appearance.widthPercent());
        preview.setTextSize(appearance.fontSize());
        preview.setMaxLines(appearance.maxLines());
        preview.setBackground(Views.rounded(context, Views.captionBackground(appearance.opacityPercent()), 8));
    }

    private ScrollView page(FrameLayout pages, LinearLayout content) {
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        CenteredFrame frame = new CenteredFrame(context, dp(context, 640));
        scroll.addView(frame, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.setContent(content);
        pages.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return scroll;
    }

    private LinearLayout card(LinearLayout parent, int gap) {
        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(color(com.google.android.material.R.attr.colorSurfaceContainer));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setRadius(dp(context, 20));
        LinearLayout content = column(16);
        card.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        add(parent, card, gap);
        return content;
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
