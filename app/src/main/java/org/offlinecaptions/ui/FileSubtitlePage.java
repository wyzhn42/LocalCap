package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import org.offlinecaptions.R;
import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.State;
import org.offlinecaptions.files.FileSubtitleService.Step;
import org.offlinecaptions.files.FileSubtitleService.TaskKind;
import org.offlinecaptions.files.FileSubtitleService.TaskSpec;
import org.offlinecaptions.files.TaskFolderTree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@SuppressLint("ViewConstructor") // Created with the file actions in code.
final class FileSubtitlePage extends LinearLayout {
    private static final int PREVIEW_ROWS = 6;

    private final MainScreen.FileActions actions;
    private final Runnable onModel;
    private final Runnable onOptions;

    private final TextView pageHeading;

    // Hero summary card (shown in Active / Resumable / Completed)
    private final MaterialCardView summaryCard;
    private final LinearLayout summaryBody;
    private final TextView summaryPrimary;
    private final MorphingLoadingView summaryMorph;
    private final TextView summaryFraction;
    private final TextView summaryEta;
    private final SegmentedProgressBar segmentedBar;
    private final LinearProgressIndicator indeterminateBar;
    private final TextView summarySubtitle;
    private final LinearLayout failureSummaryBox;
    private final TextView failureTitle;
    private final LinearLayout failureRows;
    private final MaterialButton retryFailed;
    private final MaterialButton newTask;

    // Hero Input -> Output cards and Model card (Idle / Ready / Completed)
    private final ViewGroup flowRow;
    private final MaterialCardView sourceCard;
    private final ImageView sourceIcon;
    private final TextView sourceTitle;
    private final TextView sourceValue;
    private final MaterialCardView folderCard;
    private final ImageView folderIcon;
    private final TextView folderTitle;
    private final TextView folderValue;
    private final ImageView flowArrow;
    private final MaterialCardView configCard;
    private final LinearLayout modelRow;
    private final TextView modelValueView;
    private final View configModelDivider;
    private final StatusCard options;

    // Compact read-only paths card (Active / Resumable)
    private final MaterialCardView pathSummaryCard;
    private final TextView pathInputValue;
    private final TextView pathOutputValue;
    private final View pathModelDivider;
    private final LinearLayout pathModelRow;
    private final TextView pathModelValue;

    // Messages
    private final NoticeCard scanStatus;
    private final NoticeCard message;
    private final NoticeCard liveNotice;
    private final MaterialButton stopLive;

    // Selected file preview + quick-select chips (Ready)
    private final LinearLayout selectionHeaderRow;
    private final TextView selectionHeading;
    private final TextView selectionRatio;
    private final MaterialCardView selectionCard;
    private final TextView chipAllSelect;
    private final TextView chipMediaOnly;
    private final TextView chipSubtitlesOnly;
    private final TextView chipTranscribeOnly;
    private final TextView chipClearSelect;
    private final LinearLayout selectionList;
    private final View selectionMoreDivider;
    private final TextView selectionMore;

    // Queue / Results card (Active / Resumable / Completed)
    private final TextView resultsHeading;
    private final MaterialCardView resultsCard;
    private final LinearLayout resultsList;
    private final TextView resultsMore;

    // FAQ
    private final MaterialCardView faqCard;

    // Sticky footer actions
    private final LinearLayout footer;
    private final MaterialButton generate;
    private final MaterialButton cancel;
    private final MaterialButton discard;

    private boolean pauseBased;
    private List<String> selectedFiles = Collections.emptyList();
    private Set<String> checkedPaths = new LinkedHashSet<>();
    private List<TaskSpec> plannedTasks = Collections.emptyList();
    private Set<String> checkedTaskIds = new LinkedHashSet<>();
    private boolean llmReady;
    private CharSequence targetLangLabel = "";
    private boolean currentResumable;
    private int defaultButtonBg;
    private int defaultButtonText;
    private List<Result> renderedResults = Collections.emptyList();
    private boolean renderedResumable;
    private boolean renderedActive;
    private String lastLayoutKey;
    private int lastScanNoticeRes;
    private int lastMessageNoticeRes;
    private boolean inputPathExpanded;
    private boolean outputPathExpanded;
    private final Set<String> collapsedFolders = new HashSet<>();
    private String lastFolderTreeKey = "";
    private SelectionTreeView inlineTreeView;
    private String inlineTreeSignature = "";

    FileSubtitlePage(Context context, MainScreen.FileActions actions, Runnable onModel, Runnable onOptions) {
        super(context);
        this.actions = actions;
        this.onModel = onModel;
        this.onOptions = onOptions;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        pageHeading = label(28, colorOnSurface());
        pageHeading.setText(R.string.tab_files);
        pageHeading.setTypeface(null, Typeface.BOLD);
        pageHeading.setAccessibilityHeading(true);
        add(pageHeading, 0);

        // ── Summary / Progress Card (Active / Resumable / Completed) ─────────
        summaryCard = AppCards.hero(context, AppCards.RADIUS_HERO_SUB,
                com.google.android.material.R.attr.colorSurfaceContainerHigh, false);
        summaryBody = new LinearLayout(context);
        summaryBody.setOrientation(VERTICAL);
        int cardPad = dp(context, 18);
        summaryBody.setPadding(cardPad, dp(context, 16), cardPad, dp(context, 16));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout primaryWrap = new LinearLayout(context);
        primaryWrap.setOrientation(HORIZONTAL);
        primaryWrap.setGravity(Gravity.CENTER_VERTICAL);

        summaryPrimary = label(28, colorOnSurface());
        summaryPrimary.setFontFeatureSettings("tnum");
        summaryPrimary.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        primaryWrap.addView(summaryPrimary, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        summaryMorph = new MorphingLoadingView(context);
        summaryMorph.setVisibility(View.GONE);
        LayoutParams morphLp = new LayoutParams(dp(context, 20), dp(context, 20));
        morphLp.setMarginStart(dp(context, 10));
        primaryWrap.addView(summaryMorph, morphLp);

        topRow.addView(primaryWrap, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout rightStats = new LinearLayout(context);
        rightStats.setOrientation(VERTICAL);
        rightStats.setGravity(Gravity.END);
        summaryFraction = label(14, colorOnSurface());
        summaryFraction.setFontFeatureSettings("tnum");
        summaryFraction.setGravity(Gravity.END);
        rightStats.addView(summaryFraction);
        summaryEta = label(13, colorOnSurfaceVariant());
        summaryEta.setFontFeatureSettings("tnum");
        summaryEta.setGravity(Gravity.END);
        rightStats.addView(summaryEta);
        topRow.addView(rightStats, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        summaryBody.addView(topRow, matchWrap());

        segmentedBar = new SegmentedProgressBar(context);
        LayoutParams barParams = matchWrap();
        barParams.height = dp(context, 8);
        barParams.topMargin = dp(context, 14);
        summaryBody.addView(segmentedBar, barParams);

        indeterminateBar = new LinearProgressIndicator(context);
        indeterminateBar.setIndeterminate(true);
        indeterminateBar.setTrackCornerRadius(dp(context, 4));
        indeterminateBar.setTrackThickness(dp(context, 8));
        LayoutParams indParams = matchWrap();
        indParams.topMargin = dp(context, 14);
        summaryBody.addView(indeterminateBar, indParams);

        summarySubtitle = label(13, colorOnSurfaceVariant());
        summarySubtitle.setMaxLines(2);
        summarySubtitle.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams subParams = matchWrap();
        subParams.topMargin = dp(context, 10);
        summaryBody.addView(summarySubtitle, subParams);

        failureSummaryBox = AppCards.errorCallout(context);
        failureTitle = label(13,
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnErrorContainer, colorError()));
        failureTitle.setTypeface(null, Typeface.BOLD);
        failureTitle.setFontFeatureSettings("tnum");
        failureSummaryBox.addView(failureTitle, matchWrap());
        failureRows = new LinearLayout(context);
        failureRows.setOrientation(VERTICAL);
        LayoutParams rowsLp = matchWrap();
        rowsLp.topMargin = dp(context, 8);
        failureSummaryBox.addView(failureRows, rowsLp);
        failureSummaryBox.setVisibility(View.GONE);
        LayoutParams failBoxLp = matchWrap();
        failBoxLp.topMargin = dp(context, 12);
        summaryBody.addView(failureSummaryBox, failBoxLp);

        retryFailed = primaryButton(R.string.file_new_task, actions.retryFailed());
        retryFailed.setVisibility(View.GONE);
        LayoutParams retryParams = matchWrap();
        retryParams.topMargin = dp(context, 14);
        summaryBody.addView(retryFailed, retryParams);

        newTask = secondaryButton(R.string.file_new_task, actions.dismissResults());
        newTask.setVisibility(View.GONE);
        LayoutParams newTaskParams = matchWrap();
        newTaskParams.topMargin = dp(context, 10);
        summaryBody.addView(newTask, newTaskParams);

        summaryCard.addView(summaryBody);
        summaryCard.setVisibility(View.GONE);
        add(summaryCard, 16);

        // ── Hero Input → Output Cards (Idle / Ready / Completed) ─────────────
        sourceIcon = new ImageView(context);
        sourceTitle = label(16, colorOnSurface());
        sourceValue = label(13, colorOnSurfaceVariant());
        sourceCard = heroConfigCard(AppIcons.INPUT, R.string.file_source,
                sourceIcon, sourceTitle, sourceValue, true, this::showSourcePicker);
        sourceCard.setId(R.id.file_input_folder);

        folderIcon = new ImageView(context);
        folderTitle = label(16, colorOnSurface());
        folderValue = label(13, colorOnSurfaceVariant());
        folderCard = heroConfigCard(AppIcons.OUTPUT, R.string.file_folder,
                folderIcon, folderTitle, folderValue, false, actions.pickOutputFolder());
        folderCard.setId(R.id.file_destination);

        flowArrow = new ImageView(context);
        flowArrow.setImageResource(R.drawable.ic_arrow_forward);
        flowArrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int arrowPad = dp(context, 7);
        flowArrow.setPadding(arrowPad, arrowPad, arrowPad, arrowPad);
        flowArrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ViewCompat.setTranslationZ(flowArrow, dp(context, 1));

        flowRow = new ViewGroup(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int totalWidth = MeasureSpec.getSize(widthMeasureSpec);
                int gap = dp(context, 12);
                int available = Math.max(0, totalWidth - gap);
                int leftWidth = available / 2;
                int rightWidth = available - leftWidth;
                int heightMode = MeasureSpec.getMode(heightMeasureSpec);
                int childHeightSpec = heightMode == MeasureSpec.UNSPECIFIED
                        ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                        : MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.AT_MOST);

                sourceCard.measure(MeasureSpec.makeMeasureSpec(leftWidth, MeasureSpec.EXACTLY), childHeightSpec);
                folderCard.measure(MeasureSpec.makeMeasureSpec(rightWidth, MeasureSpec.EXACTLY), childHeightSpec);

                int minHeroHeight = dp(context, 140);
                int rowHeight = Math.max(minHeroHeight,
                        Math.max(sourceCard.getMeasuredHeight(), folderCard.getMeasuredHeight()));
                if (heightMode == MeasureSpec.EXACTLY) {
                    rowHeight = MeasureSpec.getSize(heightMeasureSpec);
                }
                sourceCard.measure(
                        MeasureSpec.makeMeasureSpec(leftWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                folderCard.measure(
                        MeasureSpec.makeMeasureSpec(rightWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));

                int arrowSize = dp(context, 32);
                flowArrow.measure(
                        MeasureSpec.makeMeasureSpec(arrowSize, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(arrowSize, MeasureSpec.EXACTLY));
                setMeasuredDimension(totalWidth, rowHeight);
            }

            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                View first = rtl ? folderCard : sourceCard;
                View second = rtl ? sourceCard : folderCard;
                int h = b - t;
                int gap = dp(context, 12);
                int firstW = first.getMeasuredWidth();
                first.layout(0, 0, firstW, h);
                second.layout(firstW + gap, 0, firstW + gap + second.getMeasuredWidth(), h);

                int arrowW = flowArrow.getMeasuredWidth();
                int arrowH = flowArrow.getMeasuredHeight();
                int centerX = firstW + gap / 2;
                int arrowLeft = centerX - arrowW / 2;
                int arrowTop = (h - arrowH) / 2;
                flowArrow.setScaleX(rtl ? -1f : 1f);
                flowArrow.layout(arrowLeft, arrowTop, arrowLeft + arrowW, arrowTop + arrowH);
            }
        };
        flowRow.addView(sourceCard);
        flowRow.addView(folderCard);
        flowRow.addView(flowArrow);
        add(flowRow, 16);

        // ── Unified Model + File Subtitle Settings Card (UC1) ────────────────
        configCard = AppCards.standard(context);
        LinearLayout configBody = new LinearLayout(context);
        configBody.setOrientation(VERTICAL);
        modelValueView = label(13, colorOnSurfaceVariant());
        modelRow = configRow(AppIcons.TAB_PLUGINS, R.string.current_model, modelValueView, null);
        modelRow.setId(R.id.file_model);
        ((ImageView) modelRow.getChildAt(0)).setColorFilter(colorPrimary());
        modelRow.setClickable(true);
        modelRow.setFocusable(true);
        modelRow.setOnClickListener(view -> onModel.run());
        Views.applyCardRowRipple(modelRow, 20, 0);
        configBody.addView(modelRow, matchWrap());
        configModelDivider = divider(16);
        configBody.addView(configModelDivider, matchWrap());
        options = new StatusCard(context, R.string.file_settings_entry, R.drawable.ic_action_style, onOptions);
        options.embedInGroup(0, 20);
        configBody.addView(options, matchWrap());
        configCard.addView(configBody, matchWrap());
        add(configCard, 12);

        // ── Compact Read-Only Path Summary (Active / Resumable) ──────────────
        pathSummaryCard = containerCard(20);
        LinearLayout pathBody = new LinearLayout(context);
        pathBody.setOrientation(VERTICAL);
        pathBody.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));

        pathInputValue = label(13, colorOnSurface());
        pathBody.addView(expandableKvRow(R.string.file_input_short, pathInputValue, true), matchWrap());
        pathBody.addView(pathDivider());

        pathOutputValue = label(13, colorOnSurface());
        pathBody.addView(expandableKvRow(R.string.file_output_short, pathOutputValue, false), matchWrap());

        pathModelDivider = pathDivider();
        pathBody.addView(pathModelDivider);
        pathModelValue = label(13, colorOnSurface());
        pathModelRow = kvRow(R.string.file_model_short, pathModelValue);
        pathBody.addView(pathModelRow, matchWrap());

        pathSummaryCard.addView(pathBody);
        pathSummaryCard.setVisibility(View.GONE);
        add(pathSummaryCard, 12);

        // ── Status / Scan / Live Notice Cards ────────────────────────────────
        scanStatus = createNoticeCard();
        scanStatus.card().setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(scanStatus.card(), 12);

        message = createNoticeCard();
        message.card().setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(message.card(), 12);

        liveNotice = createNoticeCard();
        updateNotice(liveNotice, R.string.file_stop_live);
        add(liveNotice.card(), 12);

        stopLive = secondaryButton(R.string.stop, actions.stopLive());
        stopLive.setVisibility(View.GONE);
        add(stopLive, 8);

        // ── Selected Files Card with Quick-Select Chips (Ready) ──────────────
        selectionHeaderRow = new LinearLayout(context);
        selectionHeaderRow.setOrientation(HORIZONTAL);
        selectionHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        selectionHeading = sectionHeading();
        selectionHeading.setText(R.string.file_section_tasks);
        selectionHeaderRow.addView(selectionHeading, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        selectionRatio = label(13, colorOnSurfaceVariant());
        selectionRatio.setFontFeatureSettings("tnum");
        selectionHeaderRow.addView(selectionRatio);
        selectionHeaderRow.setVisibility(View.GONE);
        add(selectionHeaderRow, 20);

        selectionCard = containerCard(20);
        LinearLayout selWrap = new LinearLayout(context);
        selWrap.setOrientation(VERTICAL);

        HorizontalScrollView quickScroll = new HorizontalScrollView(context);
        quickScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(context);
        quickRow.setOrientation(HORIZONTAL);
        quickRow.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 10));
        chipAllSelect = quickChip(context, R.string.file_select_all, () -> applyQuickSelect("all"));
        chipMediaOnly = quickChip(context, R.string.file_filter_media, () -> applyQuickSelect("media"));
        chipSubtitlesOnly = quickChip(context, R.string.file_filter_subtitles, () -> applyQuickSelect("subtitles"));
        chipTranscribeOnly = quickChip(context, R.string.file_select_transcribe_only, () -> applyQuickSelect("transcribe"));
        chipClearSelect = quickChip(context, R.string.file_select_clear, () -> applyQuickSelect("clear"));
        for (TextView chip : new TextView[] {chipAllSelect, chipMediaOnly, chipSubtitlesOnly, chipTranscribeOnly, chipClearSelect}) {
            LayoutParams cp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (chip != chipClearSelect) cp.setMarginEnd(dp(context, 6));
            quickRow.addView(chip, cp);
        }
        quickScroll.addView(quickRow);
        selWrap.addView(quickScroll, matchWrap());
        selWrap.addView(divider(16));

        selectionList = new LinearLayout(context);
        selectionList.setOrientation(VERTICAL);
        selWrap.addView(selectionList, matchWrap());

        selectionMoreDivider = divider(16);
        selectionMoreDivider.setVisibility(View.GONE);
        selWrap.addView(selectionMoreDivider, matchWrap());

        selectionMore = label(13, colorPrimary());
        selectionMore.setGravity(Gravity.CENTER);
        selectionMore.setTypeface(null, Typeface.BOLD);
        selectionMore.setMinimumHeight(dp(context, 44));
        selectionMore.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        selectionMore.setClickable(true);
        selectionMore.setFocusable(true);
        Views.applyCardRowRipple(selectionMore, 0, 20);
        selectionMore.setOnClickListener(view -> showSelection());
        selWrap.addView(selectionMore, matchWrap());
        selectionCard.addView(selWrap);
        selectionCard.setVisibility(View.GONE);
        add(selectionCard, 8);

        // ── Queue / Results Card (Active / Resumable / Completed) ────────────
        resultsHeading = sectionHeading();
        resultsHeading.setVisibility(View.GONE);
        add(resultsHeading, 20);

        resultsCard = containerCard(20);
        resultsList = new LinearLayout(context);
        resultsList.setOrientation(VERTICAL);
        resultsMore = label(13, colorPrimary());
        resultsMore.setGravity(Gravity.CENTER);
        resultsMore.setTypeface(null, Typeface.BOLD);
        resultsMore.setMinimumHeight(dp(context, 44));
        resultsMore.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        resultsMore.setClickable(true);
        resultsMore.setFocusable(true);
        Views.applyCardRowRipple(resultsMore, 0, 20);
        resultsMore.setOnClickListener(view -> showAllResults());
        LinearLayout resWrap = new LinearLayout(context);
        resWrap.setOrientation(VERTICAL);
        resWrap.addView(resultsList, matchWrap());
        resWrap.addView(resultsMore, matchWrap());
        resultsCard.addView(resWrap);
        resultsCard.setVisibility(View.GONE);
        add(resultsCard, 8);

        faqCard = buildFileQuestions();
        add(faqCard, 16);

        // ── Sticky Action Footer ─────────────────────────────────────────────
        footer = new LinearLayout(context);
        footer.setOrientation(VERTICAL);
        footer.setPadding(padding, dp(context, 6), padding, dp(context, 10));

        generate = primaryButton(R.string.file_generate, this::handlePrimaryAction);
        generate.setId(R.id.file_generate_action);
        defaultButtonBg = colorPrimary();
        defaultButtonText = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE);
        footer.addView(generate, matchWrap());

        cancel = secondaryButton(R.string.file_pause, actions.cancel());
        footer.addView(cancel, matchWrap());

        discard = textButton(R.string.file_discard, () -> new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.file_discard).setMessage(R.string.file_discard_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.file_discard, (dialog, which) -> actions.discard().run()).show());
        LayoutParams discardParams = matchWrap();
        discardParams.topMargin = dp(context, 2);
        footer.addView(discard, discardParams);
    }

    private void showSourcePicker() {
        Context context = getContext();
        BottomSheetDialog sheet = new BottomSheetDialog(context);
        LinearLayout root = createSheetRoot(context, context.getString(R.string.file_source));
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(context, 12), 0, dp(context, 12), dp(context, 20));
        list.addView(sourceOption(context, R.drawable.ic_file_video, R.string.file_pick,
                R.string.file_pick_desc, () -> {
                    sheet.dismiss();
                    actions.pickFiles().run();
                }), matchWrap());
        list.addView(sourceOption(context, R.drawable.ic_file_srt, R.string.file_pick_srt,
                R.string.file_pick_srt_desc, () -> {
                    sheet.dismiss();
                    actions.pickSubtitles().run();
                }), matchWrap());
        list.addView(sourceOption(context, R.drawable.ic_action_folder, R.string.file_input_folder,
                R.string.file_input_folder_desc, () -> {
                    sheet.dismiss();
                    actions.pickInputFolder().run();
                }), matchWrap());
        root.addView(list, matchWrap());
        sheet.setContentView(root);
        Views.configureBottomSheet(sheet, context);
        sheet.show();
    }

    private LinearLayout sourceOption(Context context, int iconRes, int titleRes, int descRes, Runnable onClick) {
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
        iconBox.setBackground(Views.rounded(context, MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorPrimaryContainer, 0xFFEADDFF), 20));
        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnPrimaryContainer, colorPrimary()));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iconBox.addView(icon, new LayoutParams(dp(context, 20), dp(context, 20)));
        LayoutParams boxParams = new LayoutParams(dp(context, 40), dp(context, 40));
        boxParams.setMarginEnd(dp(context, 14));
        row.addView(iconBox, boxParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        TextView title = label(15, colorOnSurface());
        title.setText(titleRes);
        texts.addView(title, matchWrap());
        TextView desc = label(13, colorOnSurfaceVariant());
        desc.setText(descRes);
        LayoutParams descParams = matchWrap();
        descParams.topMargin = dp(context, 2);
        texts.addView(desc, descParams);
        row.addView(texts, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private void handlePrimaryAction() {
        actions.generate().run();
    }

    private void showSelection() {
        Context context = getContext();
        BottomSheetDialog sheet = new BottomSheetDialog(context);
        List<TaskSpec> snapshot = new ArrayList<>(plannedTasks);
        Set<String> draft = new LinkedHashSet<>(checkedTaskIds);

        LinearLayout root = createSheetRoot(context, context.getString(R.string.file_tasks_picker_title));

        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(VERTICAL);
        controls.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 8));

        TextInputEditText searchInput = new TextInputEditText(context);
        searchInput.setHint(R.string.file_picker_search_hint);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(14);
        searchInput.setBackground(Views.rounded(context,
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFFE6E0E9), 24));
        searchInput.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        controls.addView(searchInput, matchWrap());

        HorizontalScrollView filterScroll = new HorizontalScrollView(context);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filterRow = new LinearLayout(context);
        filterRow.setOrientation(HORIZONTAL);
        filterRow.setPadding(0, dp(context, 10), 0, dp(context, 2));

        int totalAll = snapshot.size();
        int totalMedia = countUniqueMediaPaths(snapshot);
        int totalExtSub = countUniqueSubtitlePaths(snapshot);
        boolean hasMixedSources = totalMedia > 0 && totalExtSub > 0;
        int totalTr = (int) snapshot.stream().filter(t -> t.kind() == TaskKind.TRANSCRIBE).count();
        int totalFmt = (int) snapshot.stream().filter(t -> t.kind() == TaskKind.FORMAT).count();
        int totalTl = (int) snapshot.stream().filter(t -> t.kind() == TaskKind.TRANSLATE).count();
        final String[] filter = {"all"};
        final String[] query = {""};

        TextView fAll = filterChip(context, context.getString(R.string.file_chip_all, totalAll));
        TextView fMedia = filterChip(context, context.getString(R.string.file_filter_media, totalMedia));
        TextView fExtSub = filterChip(context, context.getString(R.string.file_filter_subtitles, totalExtSub));
        TextView fTr = filterChip(context, context.getString(R.string.file_filter_transcribe, totalTr));
        TextView fFmt = filterChip(context, context.getString(R.string.file_filter_format, totalFmt));
        TextView fTl = filterChip(context, context.getString(R.string.file_filter_translate, totalTl));
        TextView fSelectAll = filterChip(context, context.getString(R.string.file_select_all));
        TextView fClear = filterChip(context, context.getString(R.string.file_select_clear));
        fMedia.setVisibility(hasMixedSources ? View.VISIBLE : View.GONE);
        fExtSub.setVisibility(hasMixedSources ? View.VISIBLE : View.GONE);
        fTr.setVisibility(totalTr > 0 && (totalFmt > 0 || totalTl > 0) ? View.VISIBLE : View.GONE);
        fFmt.setVisibility(totalFmt > 0 && (totalTr > 0 || totalTl > 0) ? View.VISIBLE : View.GONE);
        fTl.setVisibility(totalTl > 0 && (totalTr > 0 || totalFmt > 0) ? View.VISIBLE : View.GONE);
        for (TextView c : new TextView[] {fAll, fMedia, fExtSub, fTr, fFmt, fTl, fSelectAll, fClear}) {
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (c != fClear) lp.setMarginEnd(dp(context, 6));
            filterRow.addView(c, lp);
        }
        filterScroll.addView(filterRow);
        controls.addView(filterScroll, matchWrap());
        root.addView(controls, matchWrap());

        NestedScrollView scroll = new NestedScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 12));
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxH = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.52f);
        root.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        LinearLayout footerWrap = new LinearLayout(context);
        footerWrap.setPadding(dp(context, 16), dp(context, 6), dp(context, 16), dp(context, 20));
        MaterialButton doneBtn = primaryButton(R.string.file_picker_tasks_done, () -> {
            actions.setCheckedTaskIds().accept(draft);
            sheet.dismiss();
        });
        footerWrap.addView(doneBtn, matchWrap());
        root.addView(footerWrap, matchWrap());

        TaskFolderTree.FolderNode snapshotTree = TaskFolderTree.build(snapshot);
        Set<String> sheetCollapsed = new HashSet<>();
        if (snapshotTree.subfolders().size() >= 2 && snapshot.size() > 12) {
            for (TaskFolderTree.FolderNode sub : snapshotTree.subfolders()) {
                sheetCollapsed.add(sub.path());
            }
        }

        TextView emptyView = label(14, colorOnSurfaceVariant());
        emptyView.setText(R.string.file_filter_empty);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(0, dp(context, 28), 0, dp(context, 28));
        emptyView.setVisibility(View.GONE);

        SelectionTreeView[] treeHolder = new SelectionTreeView[1];
        Runnable updateSelectionUi = () -> {
            if (treeHolder[0] != null) {
                treeHolder[0].syncCheckedState(draft);
            }
            doneBtn.setText(context.getString(R.string.file_picker_tasks_done, draft.size()));
        };
        SelectionTreeView treeView = new SelectionTreeView(
                context, snapshotTree, sheetCollapsed, false, false,
                Integer.MAX_VALUE, Integer.MAX_VALUE, scroll,
                (task, checked) -> {
                    Set<String> updated = FileSubtitleService.toggleTaskChecked(snapshot, draft, task.id(), checked);
                    draft.clear();
                    draft.addAll(updated);
                    updateSelectionUi.run();
                },
                (targetTasks, checkAll) -> {
                    Set<String> updated = TaskFolderTree.toggleTasksChecked(snapshot, draft, targetTasks, checkAll);
                    draft.clear();
                    draft.addAll(updated);
                    updateSelectionUi.run();
                },
                null);
        treeHolder[0] = treeView;
        list.addView(treeView.root(), matchWrap());
        list.addView(emptyView, matchWrap());

        java.util.function.Consumer<Boolean> applyFilter = animate -> {
            styleChip(fAll, "all".equals(filter[0]));
            styleChip(fMedia, "media".equals(filter[0]));
            styleChip(fExtSub, "subtitles".equals(filter[0]));
            styleChip(fTr, "transcribe".equals(filter[0]));
            styleChip(fFmt, "format".equals(filter[0]));
            styleChip(fTl, "translate".equals(filter[0]));
            styleChip(fSelectAll, false);
            styleChip(fClear, false);
            doneBtn.setText(context.getString(R.string.file_picker_tasks_done, draft.size()));

            String q = query[0].toLowerCase(Locale.ROOT).trim();
            boolean forceExpand = !"all".equals(filter[0]) || !q.isEmpty();
            int matchedCount = treeView.applyFilter(
                    task -> matchesSelectionFilter(task, filter[0])
                            && (q.isEmpty() || task.displayPath().toLowerCase(Locale.ROOT).contains(q)),
                    forceExpand, animate);
            treeView.syncCheckedState(draft);
            if (animate) {
                AppExpandable.setExpanded(emptyView, matchedCount == 0, true);
            } else {
                AppExpandable.setImmediate(emptyView, matchedCount == 0, null, 0f, 0f);
            }
        };

        fAll.setOnClickListener(v -> {
            if ("all".equals(filter[0])) return;
            filter[0] = "all";
            applyFilter.accept(true);
        });
        fMedia.setOnClickListener(v -> {
            if ("media".equals(filter[0])) return;
            filter[0] = "media";
            applyFilter.accept(true);
        });
        fExtSub.setOnClickListener(v -> {
            if ("subtitles".equals(filter[0])) return;
            filter[0] = "subtitles";
            applyFilter.accept(true);
        });
        fTr.setOnClickListener(v -> {
            if ("transcribe".equals(filter[0])) return;
            filter[0] = "transcribe";
            applyFilter.accept(true);
        });
        fFmt.setOnClickListener(v -> {
            if ("format".equals(filter[0])) return;
            filter[0] = "format";
            applyFilter.accept(true);
        });
        fTl.setOnClickListener(v -> {
            if ("translate".equals(filter[0])) return;
            filter[0] = "translate";
            applyFilter.accept(true);
        });
        fSelectAll.setOnClickListener(v -> {
            for (TaskSpec task : snapshot) {
                if (!matchesSelectionFilter(task, filter[0])) continue;
                Set<String> updated = FileSubtitleService.toggleTaskChecked(snapshot, draft, task.id(), true);
                draft.clear();
                draft.addAll(updated);
            }
            updateSelectionUi.run();
        });
        fClear.setOnClickListener(v -> {
            if ("all".equals(filter[0])) {
                draft.clear();
            } else {
                for (TaskSpec task : snapshot) {
                    if (matchesSelectionFilter(task, filter[0])) {
                        Set<String> updated = FileSubtitleService.toggleTaskChecked(snapshot, draft, task.id(), false);
                        draft.clear();
                        draft.addAll(updated);
                    }
                }
            }
            updateSelectionUi.run();
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                query[0] = s == null ? "" : s.toString();
                applyFilter.accept(true);
            }
        });

        applyFilter.accept(false);
        sheet.setContentView(root);
        Views.configureBottomSheet(sheet, context);
        sheet.show();
    }

    private void showAllResults() {
        Context context = getContext();
        List<Result> snapshot = new java.util.ArrayList<>(renderedResults);
        boolean activeNow = renderedActive;
        boolean resumableNow = renderedResumable;

        long doneCount = snapshot.stream().filter(r -> r.step() == Step.EXPORTED).count();
        long failedCount = snapshot.stream().filter(r -> r.step() == Step.FAILED).count();
        long waitingCount = snapshot.stream().filter(r -> r.step() == Step.WAITING).count();
        long transcribeCount = snapshot.stream().filter(r -> r.kind() == TaskKind.TRANSCRIBE).count();
        long formatCount = snapshot.stream().filter(r -> r.kind() == TaskKind.FORMAT).count();
        long translateCount = snapshot.stream().filter(r -> r.kind() == TaskKind.TRANSLATE).count();

        BottomSheetDialog sheet = new BottomSheetDialog(context);
        LinearLayout root = createSheetRoot(context, context.getString(
                activeNow || resumableNow ? R.string.file_queue_title : R.string.file_results_title,
                snapshot.size()));

        HorizontalScrollView filterScroll = new HorizontalScrollView(context);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 8));
        LinearLayout filterRow = new LinearLayout(context);
        filterRow.setOrientation(HORIZONTAL);
        filterScroll.addView(filterRow);
        root.addView(filterScroll, matchWrap());

        int presentKinds = (transcribeCount > 0 ? 1 : 0) + (formatCount > 0 ? 1 : 0) + (translateCount > 0 ? 1 : 0);
        boolean showTypeRow = presentKinds >= 2;
        LinearLayout typeRow = new LinearLayout(context);
        typeRow.setOrientation(HORIZONTAL);
        if (showTypeRow) {
            HorizontalScrollView typeScroll = new HorizontalScrollView(context);
            typeScroll.setHorizontalScrollBarEnabled(false);
            typeScroll.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 12));
            typeScroll.addView(typeRow);
            root.addView(typeScroll, matchWrap());
        } else {
            filterScroll.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 12));
        }

        NestedScrollView scroll = new NestedScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(context, 8), 0, dp(context, 8), dp(context, 24));
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxH = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.62f);
        root.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        int count = snapshot.size();
        LinearLayout[] rowWrappers = new LinearLayout[count];
        View[] rowDividers = new View[count];
        for (int i = 0; i < count; i++) {
            LinearLayout wrapper = new LinearLayout(context);
            wrapper.setOrientation(VERTICAL);
            wrapper.setClipChildren(true);
            View topDivider = divider(48);
            topDivider.setVisibility(i > 0 ? View.VISIBLE : View.GONE);
            wrapper.addView(topDivider, matchWrap());
            wrapper.addView(buildResultRow(snapshot.get(i), activeNow, resumableNow, i + 1), matchWrap());
            list.addView(wrapper, matchWrap());
            rowWrappers[i] = wrapper;
            rowDividers[i] = topDivider;
        }
        TextView emptyView = label(14, colorOnSurfaceVariant());
        emptyView.setText(R.string.file_filter_empty);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(context, 24), dp(context, 36), dp(context, 24), dp(context, 36));
        emptyView.setVisibility(View.GONE);
        list.addView(emptyView, matchWrap());

        final int[] selectedFilter = {0}; // 0=All, 1=Done, 2=Failed, 3=Waiting
        final int[] selectedType = {0}; // 0=All, 1=Transcribe, 2=Format, 3=Translate
        List<TextView> chips = new java.util.ArrayList<>();
        List<TextView> typeChips = new java.util.ArrayList<>();
        java.util.function.Consumer<Boolean> populate = animate -> {
            int filter = selectedFilter[0];
            int kindFilter = selectedType[0];
            boolean[] matches = new boolean[count];
            int changeCount = 0;
            for (int i = 0; i < count; i++) {
                Result r = snapshot.get(i);
                boolean matchStatus = filter == 0
                        || (filter == 1 && r.step() == Step.EXPORTED)
                        || (filter == 2 && r.step() == Step.FAILED)
                        || (filter == 3 && (r.step() == Step.WAITING || r.step() == Step.PROCESSING));
                boolean matchType = kindFilter == 0
                        || (kindFilter == 1 && r.kind() == TaskKind.TRANSCRIBE)
                        || (kindFilter == 2 && r.kind() == TaskKind.FORMAT)
                        || (kindFilter == 3 && r.kind() == TaskKind.TRANSLATE);
                matches[i] = matchStatus && matchType;
                if (matches[i] != AppExpandable.isExpandedOrExpanding(rowWrappers[i])) {
                    changeCount++;
                }
            }
            boolean limitToViewport = animate && changeCount > 24;
            int viewTop = Math.max(0, scroll.getScrollY() - 200);
            int viewBottom = scroll.getScrollY() + scroll.getHeight() + 200;
            int appearBudget = 24;
            int shown = 0;
            for (int i = 0; i < count; i++) {
                if (matches[i]) {
                    rowDividers[i].setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
                    shown++;
                }
                boolean shouldAnimate;
                if (!animate) {
                    shouldAnimate = false;
                } else if (!limitToViewport) {
                    shouldAnimate = true;
                } else if (rowWrappers[i].getVisibility() == View.VISIBLE) {
                    shouldAnimate = isViewNearViewport(rowWrappers[i], list, viewTop, viewBottom);
                } else if (appearBudget > 0) {
                    appearBudget--;
                    shouldAnimate = true;
                } else {
                    shouldAnimate = false;
                }
                if (shouldAnimate) {
                    AppExpandable.setExpanded(rowWrappers[i], matches[i], true);
                } else {
                    AppExpandable.setImmediate(rowWrappers[i], matches[i], null, 0f, 0f);
                }
            }
            if (animate) {
                AppExpandable.setExpanded(emptyView, shown == 0, true);
            } else {
                AppExpandable.setImmediate(emptyView, shown == 0, null, 0f, 0f);
            }
        };

        Runnable refreshChipStyles = () -> {
            int primary = colorPrimary();
            int onPrimary = MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnPrimary, Color.WHITE);
            int error = colorError();
            int onError = MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnError, Color.WHITE);
            int surfaceHigh = MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
            int onSurfaceVar = colorOnSurfaceVariant();
            for (TextView c : chips) {
                int tag = (int) c.getTag();
                boolean selected = tag == selectedFilter[0];
                int bg = selected ? (tag == 2 ? error : primary) : surfaceHigh;
                int fg = selected ? (tag == 2 ? onError : onPrimary)
                        : (tag == 2 ? error : onSurfaceVar);
                AppExpandable.animateChipColors(c, bg, fg, 16);
                c.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            }
            for (TextView c : typeChips) {
                int tag = (int) c.getTag();
                styleChip(c, tag == selectedType[0]);
            }
        };

        int[][] defs = new int[][] {
                {0, R.string.file_chip_all, snapshot.size()},
                {1, R.string.file_chip_done, (int) doneCount},
                {2, R.string.file_chip_failed, (int) failedCount},
                {3, R.string.file_chip_waiting, (int) waitingCount}
        };
        for (int[] def : defs) {
            if (def[0] == 2 && def[2] == 0) continue;
            if (def[0] == 3 && def[2] == 0 && !activeNow && !resumableNow) continue;
            TextView chip = label(13, colorOnSurfaceVariant());
            chip.setTag(def[0]);
            chip.setText(context.getString(def[1], def[2]));
            chip.setPadding(dp(context, 14), dp(context, 7), dp(context, 14), dp(context, 7));
            chip.setFontFeatureSettings("tnum");
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> {
                if (selectedFilter[0] == def[0]) return;
                selectedFilter[0] = def[0];
                refreshChipStyles.run();
                populate.accept(true);
            });
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(context, 8);
            filterRow.addView(chip, lp);
            chips.add(chip);
        }
        if (showTypeRow) {
            int[][] typeDefs = new int[][] {
                    {0, R.string.file_filter_all_types, 0},
                    {1, R.string.file_filter_transcribe, (int) transcribeCount},
                    {2, R.string.file_filter_format, (int) formatCount},
                    {3, R.string.file_filter_translate, (int) translateCount}
            };
            for (int[] def : typeDefs) {
                if (def[0] != 0 && def[2] == 0) continue;
                TextView chip = filterChip(context, def[0] == 0
                        ? context.getString(def[1]) : context.getString(def[1], def[2]));
                chip.setTag(def[0]);
                chip.setOnClickListener(v -> {
                    if (selectedType[0] == def[0]) return;
                    selectedType[0] = def[0];
                    refreshChipStyles.run();
                    populate.accept(true);
                });
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(context, 8);
                typeRow.addView(chip, lp);
                typeChips.add(chip);
            }
        }
        refreshChipStyles.run();
        populate.accept(false);
        sheet.setContentView(root);
        Views.configureBottomSheet(sheet, context);
        sheet.show();
    }

    private LinearLayout createSheetRoot(Context context, CharSequence title) {
        return Views.createSheetRoot(context, title);
    }

    void setPauseBased(boolean enabled) {
        pauseBased = enabled;
    }

    void setSettingsBadges(List<StatusCard.Badge> badges) {
        options.setBadges(badges);
    }

    void setSettingsBadges(List<StatusCard.Badge> badges, CharSequence fallbackSummary) {
        options.setBadges(badges, fallbackSummary);
    }

    TextView headingView() {
        return pageHeading;
    }

    MaterialCardView summaryCard() {
        return summaryCard;
    }

    View footer() {
        return footer;
    }

    void render(List<String> files, String source, String destination, State batch, boolean canGenerate,
                boolean liveRunning, int scanMessage, CharSequence modelValue,
                Set<String> checked,
                boolean llmConfigured, CharSequence targetLanguage, int blockMessage,
                boolean hasJobModel, boolean translateEnabled,
                List<TaskSpec> tasks, Set<String> checkedTasks) {
        Context context = getContext();
        selectedFiles = files;
        checkedPaths = new LinkedHashSet<>(checked == null ? Collections.emptySet() : checked);
        plannedTasks = tasks == null ? Collections.emptyList() : tasks;
        checkedTaskIds = new LinkedHashSet<>(checkedTasks == null ? Collections.emptySet() : checkedTasks);
        llmReady = llmConfigured;
        targetLangLabel = targetLanguage == null ? "" : targetLanguage;

        boolean active = batch.active();
        boolean resumable = batch.resumable();
        currentResumable = resumable;
        boolean completed = !active && !resumable && !batch.results().isEmpty();
        int stage = active ? 2 : resumable ? 3 : completed ? 4 : (!files.isEmpty() ? 1 : 0);

        int totalTrTasks = 0;
        int totalFmtTasks = 0;
        int totalTlTasks = 0;
        int totalMediaTasks = 0;
        int totalExtSubTasks = 0;
        int checkedMediaTasks = 0;
        int checkedExtSubTasks = 0;
        int checkedTrTasks = 0;
        int checkedFmtTasks = 0;
        int checkedTlTasks = 0;
        int checkedTaskCount = 0;
        for (TaskSpec task : plannedTasks) {
            boolean isChecked = checkedTaskIds.contains(task.id());
            if (task.externalSubtitle()) {
                totalExtSubTasks++;
                if (isChecked) checkedExtSubTasks++;
            } else {
                totalMediaTasks++;
                if (isChecked) checkedMediaTasks++;
            }
            if (task.kind() == TaskKind.TRANSCRIBE) {
                totalTrTasks++;
                if (isChecked) checkedTrTasks++;
            } else if (task.kind() == TaskKind.FORMAT) {
                totalFmtTasks++;
                if (isChecked) checkedFmtTasks++;
            } else if (task.kind() == TaskKind.TRANSLATE) {
                totalTlTasks++;
                if (isChecked) checkedTlTasks++;
            }
            if (isChecked) checkedTaskCount++;
        }
        int uniqueMediaCount = countUniqueMediaPaths(plannedTasks);
        int uniqueSubCount = countUniqueSubtitlePaths(plannedTasks);
        boolean hasMixedSources = uniqueMediaCount > 0 && uniqueSubCount > 0;
        boolean hasMixedKinds = totalTrTasks > 0 && totalTlTasks > 0;
        boolean hasMediaInput = plannedTasks.isEmpty() || totalTrTasks > 0;

        boolean hasSource = !files.isEmpty();
        boolean showFolder = true;
        boolean showModel = files.isEmpty() || hasMediaInput;
        boolean showScan = !active && !resumable && !completed && scanMessage != 0;
        int activeScanRes = showScan ? scanMessage : 0;

        boolean hideRedundantMessage = batch.message() == 0
                || (resumable && batch.message() == R.string.file_resume_ready)
                || (active && batch.cancelling() && (batch.message() == R.string.file_pausing
                || batch.message() == R.string.file_cancelling));
        boolean showBlock = !active && !resumable && !completed && !liveRunning && blockMessage != 0;
        int displayMessage = showBlock ? blockMessage
                : !hideRedundantMessage ? batch.message() : 0;
        boolean showLive = liveRunning && !active;
        boolean showSelection = !active && !resumable && !completed && !plannedTasks.isEmpty();
        boolean showResults = (active || resumable || completed) && !batch.results().isEmpty();

        long failedTotal = completed
                ? batch.results().stream().filter(r -> r.step() == Step.FAILED).count() : 0;
        boolean showRetry = completed && failedTotal > 0 && FileSubtitleService.canRetryFailed();
        String layoutKey = stage
                + ":" + (showModel ? 1 : 0)
                + ":" + activeScanRes
                + ":" + displayMessage
                + ":" + (showLive ? 1 : 0)
                + ":" + (showSelection ? 1 : 0)
                + ":" + (showResults ? 1 : 0)
                + ":" + (completed ? 1 : 0)
                + ":" + failedTotal
                + ":" + (showRetry ? 1 : 0);
        boolean reflowed = false;
        if (lastLayoutKey != null && !lastLayoutKey.equals(layoutKey)) {
            UiMotion.beginReflow(this, scanStatus.card(), message.card(), liveNotice.card());
            reflowed = true;
        }
        boolean scanSwapped = lastScanNoticeRes != 0 && activeScanRes != 0
                && lastScanNoticeRes != activeScanRes;
        boolean msgSwapped = lastMessageNoticeRes != 0 && displayMessage != 0
                && lastMessageNoticeRes != displayMessage;
        lastLayoutKey = layoutKey;
        lastScanNoticeRes = activeScanRes;
        lastMessageNoticeRes = displayMessage;

        String effectiveSource = !source.isEmpty() ? source
                : !batch.sourceName().isEmpty() ? batch.sourceName() : "";
        String effectiveDest = !destination.isEmpty() ? destination
                : !batch.destinationName().isEmpty() ? batch.destinationName() : "";

        String sourceDisplay = !effectiveSource.isEmpty()
                ? (!files.isEmpty() ? context.getString(R.string.label_and_value, effectiveSource, selectionTitle()) : effectiveSource)
                : (!files.isEmpty() ? selectionTitle() : context.getString(R.string.file_choose_source));
        String destDisplay = effectiveDest.isEmpty()
                ? context.getString(R.string.file_pick_folder) : effectiveDest;

        // 1. Update hero Input/Output cards and Model card (Idle / Ready / Completed)
        sourceValue.setText(sourceDisplay);
        modelValueView.setText(modelValue);
        boolean destSelected = showFolder && !effectiveDest.isEmpty();

        styleHeroFlowCard(sourceCard, sourceIcon, sourceTitle, sourceValue, true, hasSource);

        folderValue.setText(showFolder ? destDisplay : context.getString(R.string.file_folder_not_needed));
        styleHeroFlowCard(folderCard, folderIcon, folderTitle, folderValue, showFolder, destSelected);

        android.graphics.drawable.GradientDrawable arrowBg = Views.rounded(context,
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, Color.WHITE), 16);
        arrowBg.setStroke(dp(context, 1), MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOutlineVariant, Color.LTGRAY));
        flowArrow.setBackground(arrowBg);
        flowArrow.setColorFilter(MaterialColors.getColor(context,
                showFolder && (hasSource || destSelected)
                        ? androidx.appcompat.R.attr.colorPrimary
                        : com.google.android.material.R.attr.colorOnSurfaceVariant,
                colorOnSurface()));
        flowArrow.setAlpha(showFolder ? 1f : 0.55f);

        boolean editable = !active && !resumable;
        sourceCard.setEnabled(editable);
        folderCard.setEnabled(editable && showFolder);
        modelRow.setEnabled(editable);
        options.setEnabled(editable);
        flowRow.setVisibility(active || resumable ? View.GONE : View.VISIBLE);
        boolean showConfig = !active && !resumable;
        configCard.setVisibility(showConfig ? View.VISIBLE : View.GONE);
        modelRow.setVisibility(showModel ? View.VISIBLE : View.GONE);
        configModelDivider.setVisibility(showModel ? View.VISIBLE : View.GONE);
        options.updateGroupCorners(showModel ? 0 : 20, 20);
        faqCard.setVisibility(active || resumable ? View.GONE : View.VISIBLE);

        // 2. Compact read-only path summary card (Active / Resumable)
        pathSummaryCard.setVisibility(active || resumable ? View.VISIBLE : View.GONE);
        if (active || resumable) {
            pathInputValue.setText(!effectiveSource.isEmpty()
                    ? (!files.isEmpty() ? context.getString(R.string.label_and_value, effectiveSource, selectionTitle()) : effectiveSource)
                    : (!batch.results().isEmpty()
                    ? context.getString(R.string.file_batch_total_tasks, batch.results().size())
                    : context.getString(R.string.file_choose_source)));
            pathOutputValue.setText(effectiveDest.isEmpty()
                    ? context.getString(R.string.file_folder_not_needed) : effectiveDest);
            boolean showPathModel = hasJobModel && modelValue != null && modelValue.length() > 0;
            pathModelDivider.setVisibility(showPathModel ? View.VISIBLE : View.GONE);
            pathModelRow.setVisibility(showPathModel ? View.VISIBLE : View.GONE);
            if (showPathModel) pathModelValue.setText(modelValue);
        }

        // 3. Summary / Progress Hero Card
        summaryCard.setVisibility(active || resumable || completed ? View.VISIBLE : View.GONE);
        if (active) {
            failureSummaryBox.setVisibility(View.GONE);
            retryFailed.setVisibility(View.GONE);
            renderActiveSummary(batch, hasJobModel, reflowed);
        } else if (resumable) {
            failureSummaryBox.setVisibility(View.GONE);
            retryFailed.setVisibility(View.GONE);
            renderPausedSummary(batch, reflowed);
        } else if (completed) {
            renderCompletedSummary(batch, effectiveDest, showRetry, !liveRunning, reflowed);
        } else {
            failureSummaryBox.setVisibility(View.GONE);
            retryFailed.setVisibility(View.GONE);
        }

        newTask.setVisibility(completed ? View.VISIBLE : View.GONE);
        LayoutParams newTaskLp = (LayoutParams) newTask.getLayoutParams();
        int desiredTopMargin = dp(context, showRetry ? 8 : 14);
        if (newTaskLp.topMargin != desiredTopMargin) {
            newTaskLp.topMargin = desiredTopMargin;
            newTask.setLayoutParams(newTaskLp);
        }

        // 4. Inline status & scan notice cards
        scanStatus.card().setVisibility(showScan ? View.VISIBLE : View.GONE);
        if (showScan) {
            updateNotice(scanStatus, scanMessage);
            if (scanSwapped) UiMotion.animateContentSwap(scanStatus.card().getChildAt(0));
        }

        if (displayMessage != 0) {
            message.card().setVisibility(View.VISIBLE);
            updateNotice(message, displayMessage);
            if (msgSwapped) UiMotion.animateContentSwap(message.card().getChildAt(0));
        } else {
            message.card().setVisibility(View.GONE);
        }

        liveNotice.card().setVisibility(showLive ? View.VISIBLE : View.GONE);
        stopLive.setVisibility(showLive ? View.VISIBLE : View.GONE);

        // 5. Planned tasks card (Ready state)
        selectionHeaderRow.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        selectionCard.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        if (showSelection) {
            selectionRatio.setText(checkedTaskCount == 0
                    ? context.getString(R.string.file_selected_none)
                    : checkedTaskCount == plannedTasks.size()
                    ? context.getString(R.string.file_selected_all)
                    : context.getString(R.string.file_selected_tasks_ratio, checkedTaskCount));
            styleChip(chipAllSelect, checkedTaskCount == plannedTasks.size());
            chipMediaOnly.setText(context.getString(R.string.file_filter_media, uniqueMediaCount));
            chipSubtitlesOnly.setText(context.getString(R.string.file_filter_subtitles, uniqueSubCount));
            chipMediaOnly.setVisibility(hasMixedSources ? View.VISIBLE : View.GONE);
            chipSubtitlesOnly.setVisibility(hasMixedSources ? View.VISIBLE : View.GONE);
            chipTranscribeOnly.setVisibility(hasMixedKinds ? View.VISIBLE : View.GONE);
            styleChip(chipMediaOnly, hasMixedSources && checkedMediaTasks == totalMediaTasks
                    && checkedExtSubTasks == 0);
            styleChip(chipSubtitlesOnly, hasMixedSources && checkedExtSubTasks == totalExtSubTasks
                    && checkedMediaTasks == 0);
            styleChip(chipTranscribeOnly, hasMixedKinds && checkedTrTasks == totalTrTasks
                    && checkedFmtTasks == 0 && checkedTlTasks == 0);
            styleChip(chipClearSelect, false);
            renderSelectionRows();
        }

        // 6. Queue / Results Card (Active / Resumable / Completed)
        resultsHeading.setVisibility(showResults ? View.VISIBLE : View.GONE);
        resultsCard.setVisibility(showResults ? View.VISIBLE : View.GONE);
        if (showResults) {
            resultsHeading.setText(completed
                    ? context.getString(R.string.file_results_title, batch.results().size())
                    : context.getString(R.string.file_queue_title));
            if (!batch.results().equals(renderedResults)
                    || renderedResumable != resumable || renderedActive != active) {
                renderResultRows(batch.results(), active, resumable);
            }
            boolean hasMore = batch.results().size() > PREVIEW_ROWS;
            resultsMore.setVisibility(hasMore ? View.VISIBLE : View.GONE);
            if (hasMore) {
                long failedCount = batch.results().stream().filter(r -> r.step() == Step.FAILED).count();
                resultsMore.setText(failedCount > 0
                        ? context.getString(R.string.file_view_all_results_with_failed, batch.results().size(), failedCount)
                        : context.getString(R.string.file_view_all_results_count, batch.results().size()));
            }
        } else {
            renderedResults = Collections.emptyList();
        }

        // 7. Sticky footer buttons
        generate.setVisibility(active || completed ? View.GONE : View.VISIBLE);
        generate.setEnabled(canGenerate);
        if (resumable) {
            generate.setText(R.string.file_resume);
            tintPrimary(generate, defaultButtonBg, defaultButtonText);
        } else if (!plannedTasks.isEmpty() && checkedTaskCount > 0) {
            generate.setText(context.getString(R.string.file_start_tasks, checkedTaskCount));
            tintPrimary(generate, defaultButtonBg, defaultButtonText);
        } else {
            generate.setText(R.string.file_generate);
            tintPrimary(generate, defaultButtonBg, defaultButtonText);
        }

        cancel.setVisibility(active ? View.VISIBLE : View.GONE);
        cancel.setText(batch.cancelling() ? R.string.file_pausing
                : FileSubtitleService.supportsResume() ? R.string.file_pause : R.string.file_cancel);
        cancel.setEnabled(!batch.cancelling());

        discard.setVisibility(resumable ? View.VISIBLE : View.GONE);
    }

    /** Tints the primary button with state-aware colors so the disabled state reads as greyed out. */
    private void tintPrimary(MaterialButton button, int enabledBg, int enabledText) {
        int onSurface = colorOnSurface();
        int[][] states = {new int[] {-android.R.attr.state_enabled}, new int[] {}};
        button.setBackgroundTintList(new ColorStateList(states,
                new int[] {androidx.core.graphics.ColorUtils.setAlphaComponent(onSurface, 31), enabledBg}));
        button.setTextColor(new ColorStateList(states,
                new int[] {androidx.core.graphics.ColorUtils.setAlphaComponent(onSurface, 97), enabledText}));
        button.setRippleColor(ColorStateList.valueOf(
                androidx.core.graphics.ColorUtils.setAlphaComponent(enabledText, 38)));
    }

    private void styleSummaryCard(boolean active) {
        Context context = getContext();
        int bgAttr = active
                ? com.google.android.material.R.attr.colorPrimaryContainer
                : com.google.android.material.R.attr.colorSurfaceContainerHigh;
        UiMotion.animateCardColor(summaryCard, MaterialColors.getColor(context, bgAttr, Color.TRANSPARENT));
        int primaryFg = active
                ? MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimaryContainer, colorOnSurface())
                : colorOnSurface();
        int mutedFg = active
                ? androidx.core.graphics.ColorUtils.setAlphaComponent(primaryFg, 210)
                : colorOnSurfaceVariant();
        summaryPrimary.setTextColor(primaryFg);
        summaryFraction.setTextColor(primaryFg);
        summaryEta.setTextColor(mutedFg);
        summarySubtitle.setTextColor(mutedFg);
        int track = active
                ? androidx.core.graphics.ColorUtils.setAlphaComponent(primaryFg, 56)
                : colorTrack();
        indeterminateBar.setIndicatorColor(colorPrimary());
        indeterminateBar.setTrackColor(track);
    }

    private void renderActiveSummary(State batch, boolean hasJobModel, boolean alreadyReflowed) {
        Context context = getContext();
        styleSummaryCard(true);
        int total = batch.results().size();
        boolean known = batch.percent() >= 0;

        summaryPrimary.setTextSize(28);
        summaryPrimary.setText(known ? batch.percent() + "%" : context.getString(R.string.file_state_running_short));
        summaryMorph.setVisibility(View.VISIBLE);
        summaryMorph.setActive(true, colorPrimary());

        if (batch.cancelling()) {
            summaryEta.setVisibility(View.VISIBLE);
            summaryEta.setText(context.getString(FileSubtitleService.supportsResume()
                    ? R.string.file_pausing : R.string.file_cancelling));
        } else if (batch.etaSeconds() > 0) {
            summaryEta.setVisibility(View.VISIBLE);
            summaryEta.setText(context.getString(R.string.file_eta, DateUtils.formatElapsedTime(batch.etaSeconds())));
        } else if (batch.etaSeconds() == 0) {
            summaryEta.setVisibility(View.VISIBLE);
            summaryEta.setText(context.getString(R.string.file_eta_estimating));
        } else {
            summaryEta.setVisibility(View.GONE);
        }

        if (known || total > 0) {
            indeterminateBar.setVisibility(View.GONE);
            segmentedBar.setVisibility(View.VISIBLE);
            int onPrimaryContainer = MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnPrimaryContainer, colorOnSurface());
            int activeTrack = androidx.core.graphics.ColorUtils.setAlphaComponent(onPrimaryContainer, 56);
            segmentedBar.setSegments(batch.results(), batch.percent(), colorPrimary(), colorPrimary(), colorError(), activeTrack);
        } else {
            segmentedBar.setVisibility(View.GONE);
            indeterminateBar.setVisibility(View.VISIBLE);
        }

        if (total <= 1) {
            summaryFraction.setVisibility(View.GONE);
        } else {
            summaryFraction.setVisibility(View.VISIBLE);
            summaryFraction.setText(context.getString(R.string.file_batch_total_tasks, total));
        }

        Result activeTr = null;
        Result activeFmt = null;
        Result activeTl = null;
        Result activeOther = null;
        for (Result r : batch.results()) {
            if (r.step() != Step.PROCESSING) continue;
            if (r.kind() == TaskKind.TRANSCRIBE && activeTr == null) activeTr = r;
            else if (r.kind() == TaskKind.FORMAT && activeFmt == null) activeFmt = r;
            else if (r.kind() == TaskKind.TRANSLATE && activeTl == null) activeTl = r;
            else if (activeOther == null) activeOther = r;
        }
        summarySubtitle.setVisibility(View.VISIBLE);
        List<String> parts = new ArrayList<>();
        if (activeTr != null) {
            parts.add(context.getString(R.string.file_recognizing_item, shortName(activeTr.name())));
        }
        if (activeFmt != null) {
            parts.add(context.getString(R.string.file_formatting_item, shortName(activeFmt.name())));
        }
        if (activeTl != null) {
            String tlName = shortName(activeTl.name());
            if (activeTl.detail() != null && !activeTl.detail().isEmpty()) {
                parts.add(context.getString(R.string.file_translating_batch, tlName, activeTl.detail()));
            } else {
                parts.add(context.getString(R.string.file_translating_item, tlName));
            }
        }
        if (parts.isEmpty() && activeOther != null) {
            parts.add(context.getString(R.string.file_processing_item, shortName(activeOther.name())));
        }
        CharSequence subtitleText = !parts.isEmpty()
                ? TextUtils.join("\n", parts)
                : context.getString(hasJobModel ? R.string.status_preparing : R.string.file_preparing);
        updateSummarySubtitle(subtitleText, alreadyReflowed);
    }

    private void renderPausedSummary(State batch, boolean alreadyReflowed) {
        Context context = getContext();
        styleSummaryCard(false);
        int total = batch.results().size();
        long exported = batch.results().stream().filter(r -> r.step() == Step.EXPORTED).count();
        long failed = batch.results().stream().filter(r -> r.step() == Step.FAILED).count();
        long remaining = Math.max(0, total - exported - failed);

        summaryPrimary.setTextSize(22);
        summaryPrimary.setText(R.string.file_state_paused);
        summaryMorph.setActive(false, colorPrimary());
        summaryMorph.setVisibility(View.GONE);
        if (total <= 1) {
            summaryFraction.setVisibility(View.GONE);
        } else {
            summaryFraction.setVisibility(View.VISIBLE);
            summaryFraction.setText(context.getString(R.string.file_summary_remaining, remaining));
        }
        summaryEta.setVisibility(View.GONE);

        indeterminateBar.setVisibility(View.GONE);
        segmentedBar.setVisibility(View.VISIBLE);
        segmentedBar.setSegments(batch.results(), -1, colorPrimary(), colorPrimary(), colorError(), colorTrack());

        summarySubtitle.setVisibility(View.VISIBLE);
        updateSummarySubtitle(context.getString(R.string.file_resume_ready), alreadyReflowed);
    }

    private void renderCompletedSummary(State batch, String destination, boolean showRetry,
                                        boolean retryEnabled, boolean alreadyReflowed) {
        Context context = getContext();
        styleSummaryCard(false);
        long succeeded = batch.results().stream().filter(r -> r.step() == Step.EXPORTED).count();
        long failed = batch.results().stream().filter(r -> r.step() == Step.FAILED).count();

        summaryPrimary.setTextSize(22);
        summaryPrimary.setText(context.getString(R.string.file_summary_completed_count, succeeded));
        summaryMorph.setActive(false, colorPrimary());
        summaryMorph.setVisibility(View.GONE);
        summaryFraction.setVisibility(View.GONE);
        summaryEta.setVisibility(View.GONE);

        indeterminateBar.setVisibility(View.GONE);
        segmentedBar.setVisibility(View.VISIBLE);
        segmentedBar.setSegments(batch.results(), -1, colorPrimary(), colorPrimary(), colorError(), colorTrack());

        summarySubtitle.setVisibility(destination.isEmpty() ? View.GONE : View.VISIBLE);
        if (!destination.isEmpty()) {
            updateSummarySubtitle(context.getString(R.string.file_saved_to_folder, destination), alreadyReflowed);
        }

        if (failed > 0) {
            failureSummaryBox.setVisibility(View.VISIBLE);
            failureTitle.setText(context.getString(R.string.file_fail_summary_count, failed));
            failureRows.removeAllViews();
            int onErrorContainer = MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnErrorContainer, colorError());
            int hairline = androidx.core.graphics.ColorUtils.setAlphaComponent(onErrorContainer, 36);
            var counts = org.offlinecaptions.files.FileFailureClassifier.countFailuresByCode(batch.results());
            int idx = 0;
            for (var entry : counts.entrySet()) {
                if (idx++ > 0) {
                    failureRows.addView(AppCards.divider(context, 0, hairline));
                }
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(context, 8), 0, dp(context, 8));

                TextView name = label(14, onErrorContainer);
                String catLabel = context.getString(
                        org.offlinecaptions.files.FileFailureClassifier.categoryLabelRes(entry.getKey().kind()));
                String code = entry.getKey().code();
                name.setText(code == null || code.isEmpty()
                        ? catLabel : context.getString(R.string.file_fail_with_code, catLabel, code));
                row.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                int count = entry.getValue();
                TextView qty = label(14, onErrorContainer);
                qty.setFontFeatureSettings("tnum");
                qty.setText(getResources().getQuantityString(R.plurals.file_fail_item_count, count, count));
                LayoutParams qtyLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                qtyLp.setMarginStart(dp(context, 12));
                row.addView(qty, qtyLp);

                failureRows.addView(row, matchWrap());
            }
        } else {
            failureSummaryBox.setVisibility(View.GONE);
        }

        retryFailed.setVisibility(showRetry ? View.VISIBLE : View.GONE);
        if (showRetry) {
            retryFailed.setText(context.getString(R.string.file_retry_failed, failed));
            retryFailed.setEnabled(retryEnabled);
            tintPrimary(retryFailed, defaultButtonBg, defaultButtonText);
        }
    }

    private void updateSummarySubtitle(CharSequence nextText, boolean alreadyReflowed) {
        CharSequence safeText = nextText == null ? "" : nextText;
        if (TextUtils.equals(summarySubtitle.getText(), safeText)) {
            return;
        }
        if (!alreadyReflowed && summarySubtitle.getVisibility() == View.VISIBLE
                && summarySubtitle.isLaidOut() && summaryCard.isShown()) {
            int availWidth = summarySubtitle.getWidth()
                    - summarySubtitle.getPaddingLeft() - summarySubtitle.getPaddingRight();
            if (availWidth > 0) {
                android.text.StaticLayout predicted = android.text.StaticLayout.Builder
                        .obtain(safeText, 0, safeText.length(), summarySubtitle.getPaint(), availWidth)
                        .setMaxLines(2)
                        .setEllipsize(TextUtils.TruncateAt.END)
                        .build();
                int targetHeight = predicted.getHeight()
                        + summarySubtitle.getPaddingTop() + summarySubtitle.getPaddingBottom();
                if (targetHeight != summarySubtitle.getHeight()) {
                    UiMotion.beginBoundsReflow(this, summaryBody, summarySubtitle);
                }
            }
        }
        summarySubtitle.setText(safeText);
    }

    private void renderSelectionRows() {
        Context context = getContext();
        TaskFolderTree.FolderNode tree = TaskFolderTree.build(plannedTasks);
        boolean hasSubfolders = !tree.subfolders().isEmpty();
        boolean hasMore = plannedTasks.size() > PREVIEW_ROWS;
        String signature = taskPlanSignature(plannedTasks);
        if (hasSubfolders) {
            syncFolderCollapseDefaults(tree, plannedTasks);
        }

        if (inlineTreeView == null || !signature.equals(inlineTreeSignature)) {
            inlineTreeSignature = signature;
            selectionList.removeAllViews();
            selectionList.setPadding(0, hasSubfolders ? dp(context, 4) : 0,
                    0, (hasSubfolders && !hasMore) ? dp(context, 4) : 0);
            int maxTopFolders = hasSubfolders && plannedTasks.size() > 30 ? 6 : Integer.MAX_VALUE;
            int maxChildTasks = hasSubfolders
                    ? (plannedTasks.size() > 30 ? 24 : Integer.MAX_VALUE)
                    : PREVIEW_ROWS;
            inlineTreeView = new SelectionTreeView(
                    context, tree, collapsedFolders, true, hasMore,
                    maxTopFolders, maxChildTasks, null,
                    (task, checked) -> actions.toggleTask().accept(task.id(), checked),
                    (targetTasks, checkAll) -> actions.setCheckedTaskIds().accept(
                            TaskFolderTree.toggleTasksChecked(plannedTasks, checkedTaskIds,
                                    targetTasks, checkAll)),
                    this::showSelection);
            selectionList.addView(inlineTreeView.root(), matchWrap());
        }
        inlineTreeView.syncCheckedState(checkedTaskIds);

        selectionMoreDivider.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        selectionMore.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        if (hasMore) {
            selectionMore.setText(context.getString(R.string.file_expand_all_tasks, plannedTasks.size()));
        }
    }

    private static String taskPlanSignature(List<TaskSpec> tasks) {
        StringBuilder sb = new StringBuilder();
        sb.append(tasks.size()).append(';');
        for (TaskSpec task : tasks) {
            sb.append(task.id()).append(',')
                    .append(task.displayPath()).append(',')
                    .append(task.kind().name()).append(',')
                    .append(task.bilingual() ? '1' : '0').append(';');
        }
        return sb.toString();
    }

    private static boolean isViewNearViewport(View target, View listRoot, int viewTop, int viewBottom) {
        int top = 0;
        View current = target;
        while (current != null && current != listRoot) {
            top += current.getTop();
            if (current.getParent() instanceof View parentView) {
                current = parentView;
            } else {
                break;
            }
        }
        int bottom = top + target.getHeight();
        return bottom >= viewTop && top <= viewBottom;
    }

    private void syncFolderCollapseDefaults(TaskFolderTree.FolderNode tree, List<TaskSpec> tasks) {
        StringBuilder keyBuilder = new StringBuilder();
        keyBuilder.append(tasks.size()).append(':');
        if (!tasks.isEmpty()) {
            keyBuilder.append(tasks.get(0).id()).append(':')
                    .append(tasks.get(tasks.size() - 1).id()).append(':');
        }
        for (TaskFolderTree.FolderNode sub : tree.subfolders()) {
            keyBuilder.append(sub.path()).append('|');
        }
        String key = keyBuilder.toString();
        if (!key.equals(lastFolderTreeKey)) {
            lastFolderTreeKey = key;
            collapsedFolders.clear();
            if (tree.subfolders().size() >= 2 && tasks.size() > 10) {
                for (TaskFolderTree.FolderNode sub : tree.subfolders()) {
                    collapsedFolders.add(sub.path());
                }
            }
        }
    }

    private static int taskDividerInset(int depth) {
        int visDepth = Math.min(Math.max(depth, 0), 2);
        return switch (visDepth) {
            case 1 -> 80;
            case 2 -> 104;
            default -> 56;
        };
    }

    private final class SelectionTreeView {
        private final Context context;
        private final Set<String> collapsedPaths;
        private final boolean inlineCard;
        private final boolean hasMoreInline;
        private final boolean hasSubfolders;
        private final NestedScrollView scrollView;
        private final java.util.function.BiConsumer<TaskSpec, Boolean> onToggleTask;
        private final java.util.function.BiConsumer<List<TaskSpec>, Boolean> onToggleFolder;
        private final Runnable onOpenAll;

        private final LinearLayout rootContainer;
        private final List<TaskRowHolder> rootDirectTasks = new ArrayList<>();
        private final List<FolderGroupHolder> rootFolders = new ArrayList<>();
        private final List<TaskRowHolder> allTasks = new ArrayList<>();
        private final List<FolderGroupHolder> allFolders = new ArrayList<>();

        private boolean binding;
        private boolean forceExpanded;

        SelectionTreeView(
                Context context,
                TaskFolderTree.FolderNode rootNode,
                Set<String> collapsedPaths,
                boolean inlineCard,
                boolean hasMoreInline,
                int maxTopFolders,
                int maxChildTasks,
                NestedScrollView scrollView,
                java.util.function.BiConsumer<TaskSpec, Boolean> onToggleTask,
                java.util.function.BiConsumer<List<TaskSpec>, Boolean> onToggleFolder,
                Runnable onOpenAll) {
            this.context = context;
            this.collapsedPaths = collapsedPaths;
            this.inlineCard = inlineCard;
            this.hasMoreInline = hasMoreInline;
            this.hasSubfolders = !rootNode.subfolders().isEmpty();
            this.scrollView = scrollView;
            this.onToggleTask = onToggleTask;
            this.onToggleFolder = onToggleFolder;
            this.onOpenAll = onOpenAll;

            rootContainer = new LinearLayout(context);
            rootContainer.setOrientation(VERTICAL);
            rootContainer.setClipChildren(true);

            int[] remainingTasks = {maxChildTasks};
            int directLimit = Math.min(rootNode.directTasks().size(), remainingTasks[0]);
            for (int i = 0; i < directLimit; i++) {
                TaskSpec task = rootNode.directTasks().get(i);
                boolean roundBottom = inlineCard && !hasSubfolders && !hasMoreInline && i == directLimit - 1;
                String labelText = hasSubfolders ? TaskFolderTree.fileName(task.displayPath()) : shortName(task.displayPath());
                TaskRowHolder holder = buildTaskRowHolder(task, labelText, 0, roundBottom);
                holder.topDivider.setVisibility(i > 0 ? View.VISIBLE : View.GONE);
                rootDirectTasks.add(holder);
                allTasks.add(holder);
                rootContainer.addView(holder.wrapper, matchWrap());
                remainingTasks[0]--;
            }

            int folderLimit = Math.min(rootNode.subfolders().size(), maxTopFolders);
            for (int i = 0; i < folderLimit; i++) {
                FolderGroupHolder fg = buildFolderGroupHolder(rootNode.subfolders().get(i), 0, remainingTasks);
                rootFolders.add(fg);
                rootContainer.addView(fg.rootView, matchWrap());
            }
        }

        View root() {
            return rootContainer;
        }

        private FolderGroupHolder buildFolderGroupHolder(TaskFolderTree.FolderNode node, int depth,
                                                         int[] remainingTasks) {
            int visDepth = Math.min(Math.max(depth, 0), 2);
            LinearLayout groupRoot = new LinearLayout(context);
            groupRoot.setOrientation(VERTICAL);
            groupRoot.setClipChildren(true);

            android.widget.FrameLayout headerFrame = new android.widget.FrameLayout(context);
            LinearLayout pill = new LinearLayout(context);
            pill.setOrientation(HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setMinimumHeight(dp(context, 48));

            int bgColor = MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFFECE6F0);
            int highlight = MaterialColors.getColor(context,
                    androidx.appcompat.R.attr.colorControlHighlight, 0x1F000000);
            float radius = dp(context, AppCards.RADIUS_CALLOUT);
            android.graphics.drawable.GradientDrawable bgShape = new android.graphics.drawable.GradientDrawable();
            bgShape.setColor(bgColor);
            bgShape.setCornerRadius(radius);
            android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
            mask.setColor(Color.WHITE);
            mask.setCornerRadius(radius);
            pill.setBackground(new android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(highlight), bgShape, mask));

            int padStartDp = visDepth == 0 ? (inlineCard ? 4 : 12) : 0;
            pill.setPaddingRelative(dp(context, padStartDp), dp(context, 6),
                    dp(context, 12), dp(context, 6));

            MaterialCheckBox cb = createActionCheckbox(context, colorPrimary());
            cb.setContentDescription(context.getString(R.string.file_folder_select_desc, node.displayName()));
            pill.addView(cb);

            ImageView icon = AppIcons.create(context, AppIcons.FOLDER, colorOnSurfaceVariant());
            LayoutParams iconLp = new LayoutParams(dp(context, 18), dp(context, 18));
            iconLp.setMarginStart(dp(context, 4));
            iconLp.setMarginEnd(dp(context, 8));
            pill.addView(icon, iconLp);

            TextView title = label(14, colorOnSurfaceVariant());
            title.setText(node.displayName());
            title.setTypeface(null, Typeface.BOLD);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            pill.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView ratio = label(12, colorOnSurfaceVariant());
            ratio.setFontFeatureSettings("tnum");
            LayoutParams rLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.setMarginStart(dp(context, 8));
            pill.addView(ratio, rLp);

            ImageView chevron = AppIcons.chevron(context);
            LayoutParams cLp = new LayoutParams(dp(context, 18), dp(context, 18));
            cLp.setMarginStart(dp(context, 4));
            pill.addView(chevron, cLp);

            android.widget.FrameLayout.LayoutParams pillLp = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            int marginStartDp = visDepth == 0 ? (inlineCard ? 8 : 0) : (12 + visDepth * 24);
            int marginEndDp = inlineCard ? 8 : 0;
            pillLp.setMarginStart(dp(context, marginStartDp));
            pillLp.setMarginEnd(dp(context, marginEndDp));
            pillLp.topMargin = dp(context, 4);
            pillLp.bottomMargin = dp(context, 4);
            headerFrame.addView(pill, pillLp);
            addTreeGuides(context, headerFrame, visDepth);
            groupRoot.addView(headerFrame, matchWrap());

            LinearLayout childrenContainer = new LinearLayout(context);
            childrenContainer.setOrientation(VERTICAL);
            childrenContainer.setClipChildren(true);
            groupRoot.addView(childrenContainer, matchWrap());

            FolderGroupHolder holder = new FolderGroupHolder(
                    node, groupRoot, cb, icon, title, ratio, chevron, childrenContainer);
            allFolders.add(holder);

            int directCount = Math.min(node.directTasks().size(), Math.max(0, remainingTasks[0]));
            for (int i = 0; i < directCount; i++) {
                TaskSpec task = node.directTasks().get(i);
                TaskRowHolder th = buildTaskRowHolder(
                        task, TaskFolderTree.fileName(task.displayPath()), depth + 1, false);
                th.topDivider.setVisibility(i > 0 ? View.VISIBLE : View.GONE);
                holder.directTasks.add(th);
                allTasks.add(th);
                childrenContainer.addView(th.wrapper, matchWrap());
                remainingTasks[0]--;
            }

            if (remainingTasks[0] > 0) {
                for (TaskFolderTree.FolderNode sub : node.subfolders()) {
                    if (remainingTasks[0] <= 0) break;
                    FolderGroupHolder subHolder = buildFolderGroupHolder(sub, depth + 1, remainingTasks);
                    holder.subfolders.add(subHolder);
                    childrenContainer.addView(subHolder.rootView, matchWrap());
                }
            }

            boolean hasMountedChildren = !holder.directTasks.isEmpty() || !holder.subfolders.isEmpty();
            boolean expanded = hasMountedChildren && !collapsedPaths.contains(node.path());
            AppExpandable.setImmediate(childrenContainer, expanded, chevron,
                    AppExpandable.CHEVRON_TREE_CLOSED, AppExpandable.CHEVRON_TREE_OPEN);

            cb.addOnCheckedStateChangedListener((box, newState) -> {
                if (binding) return;
                onToggleFolder.accept(holder.effectiveTasks(), newState == MaterialCheckBox.STATE_CHECKED);
            });
            pill.setClickable(true);
            pill.setFocusable(true);
            pill.setOnClickListener(v -> {
                if (!hasMountedChildren) {
                    if (onOpenAll != null) onOpenAll.run();
                    return;
                }
                boolean nextExpanded = !AppExpandable.isExpandedOrExpanding(childrenContainer);
                if (!forceExpanded) {
                    if (nextExpanded) {
                        collapsedPaths.remove(node.path());
                    } else {
                        collapsedPaths.add(node.path());
                    }
                }
                AppExpandable.setExpanded(childrenContainer, nextExpanded, chevron,
                        AppExpandable.CHEVRON_TREE_CLOSED, AppExpandable.CHEVRON_TREE_OPEN,
                        true, null);
            });
            return holder;
        }

        private TaskRowHolder buildTaskRowHolder(TaskSpec task, String labelText, int depth,
                                                 boolean roundBottom) {
            int visDepth = Math.min(Math.max(depth, 0), 2);
            LinearLayout wrapper = new LinearLayout(context);
            wrapper.setOrientation(VERTICAL);
            wrapper.setClipChildren(true);

            View topDivider = divider(taskDividerInset(depth));
            wrapper.addView(topDivider, matchWrap());

            android.widget.FrameLayout rowContainer = new android.widget.FrameLayout(context);
            if (inlineCard && !hasSubfolders) {
                Views.applyCardRowRipple(rowContainer, 0, roundBottom ? 20 : 0);
            } else {
                Views.applyPillRipple(rowContainer, 10);
            }

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(HORIZONTAL);
            content.setGravity(Gravity.CENTER_VERTICAL);
            content.setMinimumHeight(dp(context, 48));
            content.setPaddingRelative(dp(context, 12 + visDepth * 24), dp(context, 6),
                    dp(context, 16), dp(context, 6));

            MaterialCheckBox cb = createActionCheckbox(context, colorPrimary());
            cb.setContentDescription(labelText);
            content.addView(cb);

            TextView name = label(14, colorOnSurfaceVariant());
            name.setText(labelText);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            LayoutParams nameLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.setMarginStart(dp(context, 4));
            content.addView(name, nameLp);

            TextView badge = taskTypeBadge(context, task.kind(), task.bilingual());
            LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.setMarginStart(dp(context, 8));
            content.addView(badge, bLp);

            rowContainer.addView(content, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addTreeGuides(context, rowContainer, visDepth);
            wrapper.addView(rowContainer, matchWrap());

            TaskRowHolder holder = new TaskRowHolder(task, wrapper, topDivider, cb, name);
            cb.setOnCheckedChangeListener((button, isChecked) -> {
                if (binding) return;
                name.setTextColor(isChecked ? colorOnSurface() : colorOnSurfaceVariant());
                onToggleTask.accept(task, isChecked);
            });
            rowContainer.setClickable(true);
            rowContainer.setFocusable(true);
            rowContainer.setOnClickListener(v -> cb.toggle());
            return holder;
        }

        void syncCheckedState(Set<String> checkedIds) {
            binding = true;
            try {
                int onSurface = colorOnSurface();
                int onVariant = colorOnSurfaceVariant();
                int primary = colorPrimary();
                for (TaskRowHolder th : allTasks) {
                    boolean isChecked = checkedIds.contains(th.task.id());
                    if (th.checkbox.isChecked() != isChecked) {
                        th.checkbox.setChecked(isChecked);
                    }
                    th.nameView.setTextColor(isChecked ? onSurface : onVariant);
                }
                for (FolderGroupHolder fg : allFolders) {
                    List<TaskSpec> scope = fg.effectiveTasks();
                    int checkedCount = 0;
                    for (TaskSpec task : scope) {
                        if (checkedIds.contains(task.id())) checkedCount++;
                    }
                    int desiredState = checkedCount == 0
                            ? MaterialCheckBox.STATE_UNCHECKED
                            : (!scope.isEmpty() && checkedCount == scope.size())
                            ? MaterialCheckBox.STATE_CHECKED
                            : MaterialCheckBox.STATE_INDETERMINATE;
                    if (fg.checkbox.getCheckedState() != desiredState) {
                        fg.checkbox.setCheckedState(desiredState);
                    }
                    boolean active = desiredState != MaterialCheckBox.STATE_UNCHECKED;
                    fg.folderIcon.setColorFilter(active ? primary : onVariant);
                    fg.titleView.setTextColor(active ? onSurface : onVariant);
                    fg.ratioView.setText(context.getString(R.string.file_folder_ratio,
                            checkedCount, scope.size()));
                }
            } finally {
                binding = false;
            }
        }

        int applyFilter(java.util.function.Predicate<TaskSpec> predicate, boolean forceExpand, boolean animate) {
            this.forceExpanded = forceExpand;
            int totalMatches = 0;
            for (TaskRowHolder th : rootDirectTasks) {
                th.matches = predicate.test(th.task);
                if (th.matches) totalMatches++;
            }
            for (FolderGroupHolder fg : rootFolders) {
                computeFolderMatches(fg, predicate);
                totalMatches += fg.visibleTasks.size();
            }

            int changeCount = 0;
            if (animate) {
                for (TaskRowHolder th : rootDirectTasks) {
                    if (th.matches != AppExpandable.isExpandedOrExpanding(th.wrapper)) changeCount++;
                }
                for (FolderGroupHolder fg : rootFolders) {
                    changeCount += countFolderChanges(fg);
                }
            }
            boolean limitToViewport = animate && scrollView != null && changeCount > 24;
            int viewTop = scrollView != null ? Math.max(0, scrollView.getScrollY() - 200) : 0;
            int viewBottom = scrollView != null ? scrollView.getScrollY() + scrollView.getHeight() + 200 : Integer.MAX_VALUE;
            int[] appearBudget = {24};

            updateTaskDividers(rootDirectTasks);
            for (TaskRowHolder th : rootDirectTasks) {
                applyAnimatedVisibility(th.wrapper, th.matches, animate, limitToViewport,
                        viewTop, viewBottom, appearBudget);
            }
            for (FolderGroupHolder fg : rootFolders) {
                applyFolderFilter(fg, animate, limitToViewport, viewTop, viewBottom, appearBudget);
            }
            return totalMatches;
        }

        private void computeFolderMatches(FolderGroupHolder fg,
                                          java.util.function.Predicate<TaskSpec> predicate) {
            fg.visibleTasks.clear();
            for (TaskRowHolder th : fg.directTasks) {
                th.matches = predicate.test(th.task);
                if (th.matches) {
                    fg.visibleTasks.add(th.task);
                }
            }
            for (FolderGroupHolder sub : fg.subfolders) {
                computeFolderMatches(sub, predicate);
                fg.visibleTasks.addAll(sub.visibleTasks);
            }
            fg.visible = !fg.visibleTasks.isEmpty();
        }

        private int countFolderChanges(FolderGroupHolder fg) {
            int changes = 0;
            boolean wasVisible = AppExpandable.isExpandedOrExpanding(fg.rootView);
            if (fg.visible != wasVisible) {
                changes++;
                return changes;
            }
            if (!fg.visible) return 0;
            boolean targetExpanded = forceExpanded || !collapsedPaths.contains(fg.node.path());
            boolean wasExpanded = AppExpandable.isExpandedOrExpanding(fg.childrenContainer);
            if (targetExpanded != wasExpanded) {
                changes++;
                return changes;
            }
            if (!targetExpanded) return 0;
            for (TaskRowHolder th : fg.directTasks) {
                if (th.matches != AppExpandable.isExpandedOrExpanding(th.wrapper)) changes++;
            }
            for (FolderGroupHolder sub : fg.subfolders) {
                changes += countFolderChanges(sub);
            }
            return changes;
        }

        private void applyFolderFilter(FolderGroupHolder fg, boolean animate, boolean limitToViewport,
                                       int viewTop, int viewBottom, int[] appearBudget) {
            boolean nowVisible = fg.visible;
            boolean targetExpanded = nowVisible && (forceExpanded || !collapsedPaths.contains(fg.node.path()));
            boolean wasVisible = AppExpandable.isExpandedOrExpanding(fg.rootView);
            boolean shouldAnimRoot = shouldAnimateView(fg.rootView, animate, limitToViewport,
                    viewTop, viewBottom, appearBudget);

            if (!nowVisible) {
                if (shouldAnimRoot) {
                    AppExpandable.setExpanded(fg.rootView, false, true);
                } else {
                    AppExpandable.setImmediate(fg.rootView, false, null, 0f, 0f);
                }
                return;
            }

            if (!wasVisible) {
                snapFolderSubtree(fg, targetExpanded);
                if (shouldAnimRoot) {
                    AppExpandable.setExpanded(fg.rootView, true, true);
                } else {
                    AppExpandable.setImmediate(fg.rootView, true, null, 0f, 0f);
                }
                return;
            }

            boolean wasExpanded = AppExpandable.isExpandedOrExpanding(fg.childrenContainer);
            if (targetExpanded && wasExpanded) {
                updateTaskDividers(fg.directTasks);
                for (TaskRowHolder th : fg.directTasks) {
                    applyAnimatedVisibility(th.wrapper, th.matches, animate, limitToViewport,
                            viewTop, viewBottom, appearBudget);
                }
                for (FolderGroupHolder sub : fg.subfolders) {
                    applyFolderFilter(sub, animate, limitToViewport, viewTop, viewBottom, appearBudget);
                }
            } else if (targetExpanded) {
                snapFolderChildren(fg);
                boolean shouldAnimChildren = shouldAnimateView(fg.childrenContainer, animate,
                        limitToViewport, viewTop, viewBottom, appearBudget);
                AppExpandable.setExpanded(fg.childrenContainer, true, fg.chevron,
                        AppExpandable.CHEVRON_TREE_CLOSED, AppExpandable.CHEVRON_TREE_OPEN,
                        shouldAnimChildren, null);
            } else if (wasExpanded) {
                boolean shouldAnimChildren = shouldAnimateView(fg.childrenContainer, animate,
                        limitToViewport, viewTop, viewBottom, appearBudget);
                AppExpandable.setExpanded(fg.childrenContainer, false, fg.chevron,
                        AppExpandable.CHEVRON_TREE_CLOSED, AppExpandable.CHEVRON_TREE_OPEN,
                        shouldAnimChildren,
                        () -> {
                            if (!AppExpandable.isExpandedOrExpanding(fg.childrenContainer)) {
                                snapFolderChildren(fg);
                            }
                        });
            } else {
                snapFolderChildren(fg);
            }
        }

        private void snapFolderSubtree(FolderGroupHolder fg, boolean expanded) {
            snapFolderChildren(fg);
            AppExpandable.setImmediate(fg.childrenContainer, expanded, fg.chevron,
                    AppExpandable.CHEVRON_TREE_CLOSED, AppExpandable.CHEVRON_TREE_OPEN);
        }

        private void snapFolderChildren(FolderGroupHolder fg) {
            updateTaskDividers(fg.directTasks);
            for (TaskRowHolder th : fg.directTasks) {
                AppExpandable.setImmediate(th.wrapper, th.matches, null, 0f, 0f);
            }
            for (FolderGroupHolder sub : fg.subfolders) {
                boolean subExpanded = sub.visible && (forceExpanded || !collapsedPaths.contains(sub.node.path()));
                if (sub.visible) {
                    snapFolderSubtree(sub, subExpanded);
                }
                AppExpandable.setImmediate(sub.rootView, sub.visible, null, 0f, 0f);
            }
        }

        private void updateTaskDividers(List<TaskRowHolder> tasks) {
            int shown = 0;
            for (TaskRowHolder th : tasks) {
                if (th.matches) {
                    th.topDivider.setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
                    shown++;
                }
            }
        }

        private void applyAnimatedVisibility(View target, boolean visible, boolean animate,
                                             boolean limitToViewport, int viewTop, int viewBottom,
                                             int[] appearBudget) {
            if (shouldAnimateView(target, animate, limitToViewport, viewTop, viewBottom, appearBudget)) {
                AppExpandable.setExpanded(target, visible, true);
            } else {
                AppExpandable.setImmediate(target, visible, null, 0f, 0f);
            }
        }

        private boolean shouldAnimateView(View target, boolean animate, boolean limitToViewport,
                                          int viewTop, int viewBottom, int[] appearBudget) {
            if (!animate) return false;
            if (!limitToViewport) return true;
            if (target.getVisibility() == View.VISIBLE) {
                return isViewNearViewport(target, rootContainer, viewTop, viewBottom);
            }
            if (appearBudget[0] > 0) {
                appearBudget[0]--;
                return true;
            }
            return false;
        }
    }

    private static final class TaskRowHolder {
        final TaskSpec task;
        final LinearLayout wrapper;
        final View topDivider;
        final MaterialCheckBox checkbox;
        final TextView nameView;
        boolean matches = true;

        TaskRowHolder(TaskSpec task, LinearLayout wrapper, View topDivider,
                      MaterialCheckBox checkbox, TextView nameView) {
            this.task = task;
            this.wrapper = wrapper;
            this.topDivider = topDivider;
            this.checkbox = checkbox;
            this.nameView = nameView;
        }
    }

    private static final class FolderGroupHolder {
        final TaskFolderTree.FolderNode node;
        final LinearLayout rootView;
        final MaterialCheckBox checkbox;
        final ImageView folderIcon;
        final TextView titleView;
        final TextView ratioView;
        final ImageView chevron;
        final LinearLayout childrenContainer;
        final List<TaskRowHolder> directTasks = new ArrayList<>();
        final List<FolderGroupHolder> subfolders = new ArrayList<>();
        final List<TaskSpec> visibleTasks = new ArrayList<>();
        boolean visible = true;

        FolderGroupHolder(TaskFolderTree.FolderNode node, LinearLayout rootView,
                          MaterialCheckBox checkbox, ImageView folderIcon,
                          TextView titleView, TextView ratioView, ImageView chevron,
                          LinearLayout childrenContainer) {
            this.node = node;
            this.rootView = rootView;
            this.checkbox = checkbox;
            this.folderIcon = folderIcon;
            this.titleView = titleView;
            this.ratioView = ratioView;
            this.chevron = chevron;
            this.childrenContainer = childrenContainer;
            this.visibleTasks.addAll(node.allTasks());
        }

        List<TaskSpec> effectiveTasks() {
            return visibleTasks.size() == node.allTasks().size() ? node.allTasks() : visibleTasks;
        }
    }

    private void addTreeGuides(Context context, android.widget.FrameLayout container, int visDepth) {
        if (visDepth <= 0) return;
        int guideColor = androidx.core.graphics.ColorUtils.setAlphaComponent(
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, Color.LTGRAY),
                140);
        for (int lvl = 0; lvl < visDepth; lvl++) {
            View guide = new View(context);
            guide.setBackgroundColor(guideColor);
            guide.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            android.widget.FrameLayout.LayoutParams glp = new android.widget.FrameLayout.LayoutParams(
                    dp(context, 2), ViewGroup.LayoutParams.MATCH_PARENT);
            glp.setMarginStart(dp(context, 31 + lvl * 24));
            container.addView(guide, glp);
        }
    }

    private TextView taskTypeBadge(Context context, TaskKind kind, boolean bilingual) {
        int bgColor = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFFE6E0E9);
        TextView badge = label(12, colorOnSurfaceVariant());
        String text = switch (kind) {
            case FORMAT -> context.getString(R.string.file_task_format);
            case TRANSLATE -> context.getString(bilingual ? R.string.file_task_bilingual : R.string.file_task_translate);
            default -> context.getString(R.string.file_task_transcribe);
        };
        badge.setText(text);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(dp(context, 44));
        badge.setTypeface(null, Typeface.NORMAL);
        badge.setBackground(Views.rounded(context, bgColor, 6));
        badge.setPadding(dp(context, 8), dp(context, 2), dp(context, 8), dp(context, 2));
        return badge;
    }

    private static String shortName(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private TextView quickChip(Context context, int textRes, Runnable onClick) {
        TextView chip = filterChip(context, context.getString(textRes));
        chip.setOnClickListener(v -> onClick.run());
        return chip;
    }

    private TextView filterChip(Context context, CharSequence labelText) {
        TextView chip = label(12, colorOnSurfaceVariant());
        chip.setText(labelText);
        chip.setTypeface(null, Typeface.BOLD);
        chip.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        chip.setClickable(true);
        chip.setFocusable(true);
        styleChip(chip, false);
        return chip;
    }

    private void styleChip(TextView chip, boolean selected) {
        Context context = getContext();
        int bg = MaterialColors.getColor(context, selected
                ? com.google.android.material.R.attr.colorSecondaryContainer
                : com.google.android.material.R.attr.colorSurfaceContainerHighest, 0xFFE6E0E9);
        int fg = MaterialColors.getColor(context, selected
                ? com.google.android.material.R.attr.colorOnSecondaryContainer
                : com.google.android.material.R.attr.colorOnSurfaceVariant, colorOnSurfaceVariant());
        AppExpandable.animateChipColors(chip, bg, fg, 16);
    }

    private MaterialCheckBox createActionCheckbox(Context context, int checkedColor) {
        MaterialCheckBox cb = new MaterialCheckBox(context);
        int unchecked = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, colorOnSurfaceVariant());
        cb.setButtonTintList(new ColorStateList(
                new int[][] {
                        new int[] {android.R.attr.state_checked},
                        new int[] {com.google.android.material.R.attr.state_indeterminate},
                        new int[] {}
                },
                new int[] {checkedColor, checkedColor, unchecked}));
        cb.setMinimumWidth(dp(context, 40));
        cb.setMinimumHeight(dp(context, 40));
        return cb;
    }

    private void applyQuickSelect(String mode) {
        Set<String> next = new LinkedHashSet<>();
        if ("all".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                next.add(task.id());
            }
        } else if ("media".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                if (!task.externalSubtitle()) next.add(task.id());
            }
        } else if ("subtitles".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                if (task.externalSubtitle()) next.add(task.id());
            }
        } else if ("transcribe".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                if (task.kind() == TaskKind.TRANSCRIBE) next.add(task.id());
            }
        }
        actions.setCheckedTaskIds().accept(next);
    }

    private static boolean matchesSelectionFilter(TaskSpec task, String filter) {
        return switch (filter) {
            case "media" -> !task.externalSubtitle();
            case "subtitles" -> task.externalSubtitle();
            case "transcribe" -> task.kind() == TaskKind.TRANSCRIBE;
            case "format" -> task.kind() == TaskKind.FORMAT;
            case "translate" -> task.kind() == TaskKind.TRANSLATE;
            default -> true;
        };
    }

    private static int countUniqueMediaPaths(List<TaskSpec> tasks) {
        Set<String> mediaPaths = new LinkedHashSet<>();
        for (TaskSpec task : tasks) {
            if (!task.externalSubtitle()) {
                mediaPaths.add(task.displayPath());
            }
        }
        return mediaPaths.size();
    }

    private static int countUniqueSubtitlePaths(List<TaskSpec> tasks) {
        Set<String> subPaths = new LinkedHashSet<>();
        for (TaskSpec task : tasks) {
            if (task.externalSubtitle()) {
                subPaths.add(task.displayPath());
            }
        }
        return subPaths.size();
    }

    private void renderResultRows(List<Result> files, boolean active, boolean resumable) {
        resultsList.removeAllViews();
        int start = 0;
        for (int index = PREVIEW_ROWS; index < files.size(); index++) {
            if (files.get(index).step() == Step.PROCESSING) {
                start = index - PREVIEW_ROWS + 1;
                break;
            }
        }
        int end = Math.min(files.size(), start + PREVIEW_ROWS);
        for (int i = start; i < end; i++) {
            if (i > start) resultsList.addView(divider(48));
            resultsList.addView(buildResultRow(files.get(i), active, resumable, 0), matchWrap());
        }
        renderedResults = files;
        renderedActive = active;
        renderedResumable = resumable;
    }

    private LinearLayout buildResultRow(Result result, boolean active, boolean resumable, int indexOneBased) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));

        android.widget.FrameLayout indicatorSlot = new android.widget.FrameLayout(context);
        if (result.step() == Step.PROCESSING) {
            CircularProgressIndicator spinner = new CircularProgressIndicator(context);
            spinner.setIndeterminate(true);
            spinner.setIndicatorSize(dp(context, 16));
            spinner.setIndicatorInset(0);
            spinner.setTrackThickness(dp(context, 2));
            spinner.setTrackCornerRadius(dp(context, 2));
            spinner.setIndicatorColor(colorPrimary());
            spinner.setTrackColor(colorTrack());
            indicatorSlot.addView(spinner, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        } else {
            View dot = new View(context);
            int dotSize = dp(context, result.step() == Step.WAITING ? 8 : 9);
            int dotColor = switch (result.step()) {
                case EXPORTED -> colorPrimary();
                case FAILED -> colorError();
                default -> colorTrack();
            };
            dot.setBackground(Views.rounded(context, dotColor, 9));
            indicatorSlot.addView(dot, new android.widget.FrameLayout.LayoutParams(
                    dotSize, dotSize, Gravity.CENTER));
        }
        LayoutParams slotParams = new LayoutParams(dp(context, 20), dp(context, 20));
        slotParams.setMarginEnd(dp(context, 12));
        row.addView(indicatorSlot, slotParams);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(VERTICAL);

        LinearLayout titleLine = new LinearLayout(context);
        titleLine.setOrientation(HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView typePill = taskTypeBadge(context, result.kind(), result.bilingual());
        LayoutParams typeLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        typeLp.setMarginEnd(dp(context, 8));
        titleLine.addView(typePill, typeLp);

        TextView name = label(15, result.step() == Step.WAITING ? colorOnSurfaceVariant() : colorOnSurface());
        name.setText(indexOneBased > 0 ? indexOneBased + ". " + shortName(result.name()) : shortName(result.name()));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        if (result.step() == Step.PROCESSING) {
            name.setTypeface(null, Typeface.BOLD);
        }
        titleLine.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        textCol.addView(titleLine, matchWrap());

        String folder = TaskFolderTree.folderPath(result.name());
        if (!folder.isEmpty()) {
            LinearLayout folderLine = new LinearLayout(context);
            folderLine.setOrientation(HORIZONTAL);
            folderLine.setGravity(Gravity.CENTER_VERTICAL);
            ImageView folderIcon = AppIcons.create(context, AppIcons.FOLDER, colorOnSurfaceVariant());
            LayoutParams fiLp = new LayoutParams(dp(context, 12), dp(context, 12));
            fiLp.setMarginEnd(dp(context, 4));
            folderLine.addView(folderIcon, fiLp);
            TextView folderText = label(12, colorOnSurfaceVariant());
            folderText.setSingleLine(true);
            folderText.setEllipsize(TextUtils.TruncateAt.START);
            folderText.setText(folder);
            folderLine.addView(folderText, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LayoutParams flLp = matchWrap();
            flLp.topMargin = dp(context, 2);
            textCol.addView(folderLine, flLp);
        }

        if (result.step() == Step.PROCESSING && result.kind() == TaskKind.TRANSLATE
                && result.detail() != null && !result.detail().isEmpty()) {
            TextView progress = label(12, colorOnSurfaceVariant());
            progress.setFontFeatureSettings("tnum");
            progress.setText(result.detail());
            LayoutParams prLp = matchWrap();
            prLp.topMargin = dp(context, 2);
            textCol.addView(progress, prLp);
        } else if (result.step() == Step.FAILED) {
            TextView reason = label(13, colorError());
            String baseReason = context.getString(result.message() == 0 ? R.string.file_failed : result.message());
            String code = result.errorCode();
            reason.setText(code == null || code.isEmpty()
                    ? baseReason : context.getString(R.string.file_fail_with_code, baseReason, code));
            LayoutParams reLp = matchWrap();
            reLp.topMargin = dp(context, 2);
            textCol.addView(reason, reLp);
            row.setClickable(true);
            row.setFocusable(true);
            Views.applyPillRipple(row, 12);
            row.setOnClickListener(v -> showErrorDetailDialog(result));
        } else if (result.step() == Step.EXPORTED && result.output() != null && !result.output().isEmpty()) {
            TextView output = label(12, colorOnSurfaceVariant());
            output.setSingleLine(true);
            output.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            output.setText(result.output());
            LayoutParams outLp = matchWrap();
            outLp.topMargin = dp(context, 2);
            textCol.addView(output, outLp);
        }
        row.addView(textCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        boolean isProcessing = result.step() == Step.PROCESSING;
        TextView badge = label(13, switch (result.step()) {
            case EXPORTED -> colorPrimary();
            case PROCESSING -> colorPrimary();
            case FAILED -> colorError();
            default -> colorOnSurfaceVariant();
        });
        badge.setText(switch (result.step()) {
            case EXPORTED -> context.getString(R.string.file_state_done_short);
            case PROCESSING -> context.getString(R.string.file_state_running_short);
            case FAILED -> context.getString(R.string.file_state_failed_short);
            case CANCELLED -> context.getString(R.string.file_state_cancelled_short);
            case WAITING -> context.getString(resumable ? R.string.file_state_resume_short : R.string.file_state_waiting_short);
        });
        if (isProcessing || result.step() == Step.FAILED) {
            badge.setTypeface(null, Typeface.BOLD);
        }
        LayoutParams badgeParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeParams.leftMargin = dp(context, 12);
        row.addView(badge, badgeParams);

        if (isProcessing) {
            MorphingLoadingView rowMorph = new MorphingLoadingView(context);
            rowMorph.setActive(true, colorPrimary());
            LayoutParams rmLp = new LayoutParams(dp(context, 14), dp(context, 14));
            rmLp.setMarginStart(dp(context, 6));
            row.addView(rowMorph, rmLp);
        } else if (result.step() == Step.FAILED) {
            ImageView chevron = AppIcons.create(context, AppIcons.CHEVRON, colorError());
            LayoutParams chLp = new LayoutParams(dp(context, 16), dp(context, 16));
            chLp.setMarginStart(dp(context, 2));
            row.addView(chevron, chLp);
        }

        return row;
    }

    private void showErrorDetailDialog(Result result) {
        Context context = getContext();
        String taskLabel = context.getString(switch (result.kind()) {
            case FORMAT -> R.string.file_task_format;
            case TRANSLATE -> R.string.file_task_translate;
            default -> R.string.file_task_transcribe;
        });
        String code = (result.errorCode() == null || result.errorCode().isEmpty())
                ? org.offlinecaptions.files.FileFailureClassifier.defaultCode(result.failureKind())
                : result.errorCode();
        String reason = context.getString(result.message() == 0 ? R.string.file_failed : result.message());
        String detail = result.detail() == null ? "" : result.detail().trim();
        String body = detail.isEmpty()
                ? context.getString(R.string.file_error_dialog_body, taskLabel, result.name(), code, reason)
                : context.getString(R.string.file_error_dialog_body_detail, taskLabel, result.name(), code, reason, detail);
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.file_error_dialog_title)
                .setMessage(body)
                .setNegativeButton(android.R.string.ok, null)
                .setPositiveButton(R.string.file_error_copy, (dialog, which) -> {
                    ClipboardManager cm = context.getSystemService(ClipboardManager.class);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("LocalCap error", body));
                        Toast.makeText(context, R.string.file_error_copied, Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private record NoticeCard(MaterialCardView card, ImageView icon,
                              CircularProgressIndicator spinner, TextView text) {}

    private NoticeCard createNoticeCard() {
        Context context = getContext();
        MaterialCardView card = AppCards.notice(context,
                com.google.android.material.R.attr.colorSurfaceContainerHigh, false);
        card.setVisibility(View.GONE);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));

        ImageView icon = new ImageView(context);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconParams = new LayoutParams(dp(context, 20), dp(context, 20));
        iconParams.setMarginEnd(dp(context, 10));
        row.addView(icon, iconParams);

        CircularProgressIndicator spinner = new CircularProgressIndicator(context);
        spinner.setIndeterminate(true);
        spinner.setIndicatorSize(dp(context, 16));
        spinner.setTrackThickness(dp(context, 2));
        spinner.setTrackCornerRadius(dp(context, 2));
        spinner.setIndicatorColor(colorPrimary());
        spinner.setTrackColor(colorTrack());
        spinner.setVisibility(View.GONE);
        LayoutParams spinParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        spinParams.setMarginEnd(dp(context, 10));
        row.addView(spinner, spinParams);

        TextView text = label(13, colorOnSurface());
        text.setLineSpacing(dp(context, 2), 1.0f);
        row.addView(text, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        card.addView(row);
        return new NoticeCard(card, icon, spinner, text);
    }

    private enum NoticeTone { NORMAL, ACCENT, ERROR }

    private record NoticeStyle(int iconRes, boolean spinner, NoticeTone tone) {}

    private void updateNotice(NoticeCard notice, int messageRes) {
        Context context = getContext();
        NoticeStyle style = noticeStyle(messageRes);
        int bgAttr = switch (style.tone()) {
            case ERROR -> com.google.android.material.R.attr.colorErrorContainer;
            case ACCENT -> com.google.android.material.R.attr.colorSecondaryContainer;
            case NORMAL -> com.google.android.material.R.attr.colorSurfaceContainerHigh;
        };
        int fgAttr = switch (style.tone()) {
            case ERROR -> com.google.android.material.R.attr.colorOnErrorContainer;
            case ACCENT -> com.google.android.material.R.attr.colorOnSecondaryContainer;
            case NORMAL -> com.google.android.material.R.attr.colorOnSurface;
        };
        int iconColor = switch (style.tone()) {
            case ERROR -> colorError();
            case ACCENT -> colorPrimary();
            case NORMAL -> MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnSurfaceVariant, colorOnSurface());
        };
        notice.card().setCardBackgroundColor(MaterialColors.getColor(context, bgAttr, Color.TRANSPARENT));
        notice.text().setTextColor(MaterialColors.getColor(context, fgAttr, colorOnSurface()));
        notice.text().setText(messageRes);
        if (style.spinner()) {
            notice.icon().setVisibility(View.GONE);
            notice.spinner().setVisibility(View.VISIBLE);
        } else {
            notice.spinner().setVisibility(View.GONE);
            notice.icon().setVisibility(View.VISIBLE);
            notice.icon().setImageResource(style.iconRes());
            notice.icon().setColorFilter(iconColor);
        }
    }

    private static NoticeStyle noticeStyle(int messageRes) {
        if (AppIcons.isWaitingMessage(messageRes)) {
            return new NoticeStyle(0, true, NoticeTone.NORMAL);
        }
        if (isErrorNotice(messageRes)) {
            return new NoticeStyle(AppIcons.ERROR, false, NoticeTone.ERROR);
        }
        if (messageRes == R.string.file_resume_ready) {
            return new NoticeStyle(AppIcons.CHECK, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_cancelled) {
            return new NoticeStyle(AppIcons.STOP, false, NoticeTone.NORMAL);
        }
        if (messageRes == R.string.file_block_no_output) {
            return new NoticeStyle(AppIcons.FOLDER, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_block_no_model) {
            return new NoticeStyle(AppIcons.TAB_PLUGINS, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_srt_needs_llm) {
            return new NoticeStyle(AppIcons.TRANSLATE, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_stop_live) {
            return new NoticeStyle(AppIcons.TAB_CAPTIONS, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_block_none_checked) {
            return new NoticeStyle(AppIcons.TAB_FILES, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_block_nothing) {
            return new NoticeStyle(AppIcons.INFO, false, NoticeTone.NORMAL);
        }
        return new NoticeStyle(AppIcons.WARNING, false, NoticeTone.NORMAL);
    }

    private static boolean isErrorNotice(int messageRes) {
        return messageRes == R.string.file_scan_failed
                || messageRes == R.string.file_start_failed
                || messageRes == R.string.file_folder_failed
                || messageRes == R.string.file_export_failed
                || messageRes == R.string.model_failed
                || messageRes == R.string.model_no_space;
    }

    /** Prominent half-width hero card with 48dp expressive icon badge, 16sp bold title, and 13sp value. */
    private MaterialCardView heroConfigCard(int iconRes, int titleRes, ImageView iconView,
                                            TextView titleView, TextView valueView,
                                            boolean isStart, Runnable onClick) {
        Context context = getContext();
        MaterialCardView card = AppCards.hero(context, AppCards.RADIUS_HERO_SUB,
                com.google.android.material.R.attr.colorSurfaceContainerHigh, true);
        card.setOnClickListener(view -> onClick.run());

        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.TOP);
        cell.setMinimumHeight(dp(context, 140));
        cell.setPaddingRelative(
                dp(context, isStart ? 16 : 22), dp(context, 16),
                dp(context, isStart ? 22 : 16), dp(context, 16));

        iconView.setImageResource(iconRes);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int iconPad = dp(context, 12);
        iconView.setPadding(iconPad, iconPad, iconPad, iconPad);
        iconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(iconView, new LayoutParams(dp(context, 48), dp(context, 48)));

        titleView.setText(titleRes);
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams titleParams = matchWrap();
        titleParams.topMargin = dp(context, 16);
        cell.addView(titleView, titleParams);

        valueView.setMaxLines(2);
        valueView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LayoutParams valParams = matchWrap();
        valParams.topMargin = dp(context, 4);
        cell.addView(valueView, valParams);

        card.addView(cell, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return card;
    }

    /**
     * Symmetric Material You state styling for required Input / Output hero cards driven by color
     * and expressive icon shape (no corner checkmark icons):
     * unselected -> neutral surfaceContainerHigh + Circle; selected -> primaryContainer + primary 8-sided Cookie.
     */
    private void styleHeroFlowCard(MaterialCardView card, ImageView iconView, TextView titleView,
                                   TextView valueView, boolean enabled, boolean selected) {
        Context context = getContext();
        int cardBg;
        int iconBg;
        int iconFg;
        int titleFg;
        int valueFg;
        if (!enabled) {
            cardBg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainer, Color.LTGRAY);
            iconBg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
            iconFg = colorOnSurfaceVariant();
            titleFg = colorOnSurface();
            valueFg = colorOnSurfaceVariant();
        } else if (selected) {
            cardBg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimaryContainer, Color.LTGRAY);
            iconBg = colorPrimary();
            iconFg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE);
            titleFg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimaryContainer, colorOnSurface());
            valueFg = androidx.core.graphics.ColorUtils.setAlphaComponent(titleFg, 217);
        } else {
            cardBg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.LTGRAY);
            iconBg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
            iconFg = colorOnSurfaceVariant();
            titleFg = colorOnSurface();
            valueFg = colorOnSurfaceVariant();
        }
        UiMotion.animateCardColor(card, cardBg);
        UiMotion.animateExpressiveBadge(iconView, iconBg, enabled && selected);
        iconView.setColorFilter(iconFg);
        titleView.setTextColor(titleFg);
        valueView.setTextColor(valueFg);
        card.setAlpha(enabled ? 1f : 0.45f);
    }

    /** Single-column grouped list row with leading icon, 15sp title, 13sp value, and trailing chevron. */
    private LinearLayout configRow(int iconRes, int titleRes, TextView valueView, Runnable onClick) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 60));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        if (onClick != null) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(view -> onClick.run());
        }

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(colorOnSurfaceVariant());
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconParams = new LayoutParams(dp(context, 22), dp(context, 22));
        iconParams.setMarginEnd(dp(context, 14));
        row.addView(icon, iconParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        TextView title = label(15, colorOnSurface());
        title.setText(titleRes);
        texts.addView(title, matchWrap());
        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LayoutParams valParams = matchWrap();
        valParams.topMargin = dp(context, 2);
        texts.addView(valueView, valParams);
        row.addView(texts, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(colorOnSurfaceVariant());
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams chevronParams = new LayoutParams(dp(context, 18), dp(context, 18));
        chevronParams.setMarginStart(dp(context, 8));
        row.addView(chevron, chevronParams);
        return row;
    }

    private static final int PATH_KEY_WIDTH_DP = 52;
    private static final int PATH_KEY_GAP_DP = 8;
    private static final int PATH_ROW_H_PAD_DP = 6;
    private static final int PATH_ROW_V_PAD_DP = 8;
    private static final int PATH_CHEVRON_DP = 18;
    private static final int PATH_CHEVRON_GAP_DP = 6;

    private LinearLayout kvRow(int keyRes, TextView valueView) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 48));
        row.setPaddingRelative(dp(context, PATH_ROW_H_PAD_DP), dp(context, PATH_ROW_V_PAD_DP),
                dp(context, PATH_ROW_H_PAD_DP), dp(context, PATH_ROW_V_PAD_DP));
        TextView key = label(13, colorOnSurfaceVariant());
        key.setText(keyRes);
        key.setMaxLines(1);
        LayoutParams keyParams = new LayoutParams(dp(context, PATH_KEY_WIDTH_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
        keyParams.setMarginEnd(dp(context, PATH_KEY_GAP_DP));
        row.addView(key, keyParams);
        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LayoutParams valParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        valParams.setMarginEnd(dp(context, PATH_CHEVRON_DP + PATH_CHEVRON_GAP_DP));
        row.addView(valueView, valParams);
        return row;
    }

    private MaterialDivider pathDivider() {
        return AppCards.divider(getContext(), PATH_ROW_H_PAD_DP);
    }

    private MaterialCardView buildFileQuestions() {
        Context context = getContext();
        MaterialCardView card = AppCards.standard(context);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(VERTICAL);

        LinearLayout answers = new LinearLayout(context);
        answers.setOrientation(VERTICAL);
        answers.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 16));
        answers.setVisibility(View.GONE);
        answers.addView(AppCards.divider(context, 0), matchWrap());
        LinearLayout qaBody = new LinearLayout(context);
        qaBody.setOrientation(VERTICAL);
        qaBody.setPadding(0, dp(context, 14), 0, 0);
        Views.addQaItem(qaBody, R.drawable.ic_tab_files, R.string.file_faq_overview,
                R.string.file_faq_overview_answer, true);
        Views.addQaItem(qaBody, R.drawable.ic_file_srt, R.string.file_faq_formats,
                R.string.file_faq_formats_answer, false);
        Views.addQaItem(qaBody, R.drawable.ic_tab_captions, R.string.file_faq_audio_track,
                R.string.file_faq_audio_track_answer, false);
        Views.addQaItem(qaBody, R.drawable.ic_state_time, R.string.file_faq_lock_screen,
                R.string.file_faq_lock_screen_answer, false);
        Views.addQaItem(qaBody, R.drawable.ic_state_pause, R.string.file_faq_resume,
                R.string.file_faq_resume_answer, false);
        answers.addView(qaBody, matchWrap());

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 48));
        header.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        header.setFocusable(true);
        header.setClickable(true);
        Views.applyCardRowRipple(header, 20, 20);
        header.setContentDescription(context.getString(R.string.file_faq_show));

        TextView title = label(15, colorOnSurface());
        title.setText(R.string.file_faq_title);
        header.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(colorOnSurfaceVariant());
        chevron.setRotation(90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LayoutParams(dp(context, 22), dp(context, 22)));

        header.setOnClickListener(view -> {
            boolean expanding = !AppExpandable.isExpandedOrExpanding(answers);
            if (expanding) {
                Views.updateCardRowRipple(header, 20, 0);
            }
            AppExpandable.setExpanded(answers, expanding, chevron,
                    AppExpandable.CHEVRON_ACCORDION_CLOSED, AppExpandable.CHEVRON_ACCORDION_OPEN,
                    true,
                    expanding ? () -> AppExpandable.keepVisibleInScrollView(card) : null,
                    expanding
                            ? () -> {
                                if (!UiMotion.animationsEnabled(context)) {
                                    card.post(() -> scrollFaqIntoView(card));
                                }
                            }
                            : () -> Views.updateCardRowRipple(header, 20, 20));
            header.setContentDescription(context.getString(
                    expanding ? R.string.file_faq_hide : R.string.file_faq_show));
            ViewCompat.setStateDescription(header, context.getString(
                    expanding ? R.string.file_faq_hide : R.string.file_faq_show));
        });

        container.addView(header, matchWrap());
        container.addView(answers, matchWrap());
        card.addView(container);
        return card;
    }

    private void scrollFaqIntoView(View card) {
        if (!card.isAttachedToWindow() || !card.isShown()) return;
        android.view.ViewParent parent = card.getParent();
        while (parent != null && !(parent instanceof android.widget.ScrollView)) {
            parent = parent.getParent();
        }
        if (!(parent instanceof android.widget.ScrollView scroll)) return;
        android.graphics.Rect cardRect = new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight());
        scroll.offsetDescendantRectToMyCoords(card, cardRect);
        int visibleBottom = scroll.getScrollY() + scroll.getHeight() - scroll.getPaddingBottom();
        int overflow = cardRect.bottom + dp(getContext(), 16) - visibleBottom;
        if (overflow <= 0) return;
        int maxScroll = Math.max(0, cardRect.top - dp(getContext(), 12) - scroll.getScrollY());
        int delta = Math.min(overflow, maxScroll);
        if (delta > 0) {
            scroll.smoothScrollBy(0, delta);
        }
    }

    private int currentProcessingIndex(List<Result> list) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).step() == Step.PROCESSING) return i;
        }
        return -1;
    }

    private LinearLayout expandableKvRow(int keyRes, TextView valueView, boolean isInput) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 48));
        row.setPaddingRelative(dp(context, PATH_ROW_H_PAD_DP), dp(context, PATH_ROW_V_PAD_DP),
                dp(context, PATH_ROW_H_PAD_DP), dp(context, PATH_ROW_V_PAD_DP));
        row.setClickable(true);
        row.setFocusable(true);
        Views.applyPillRipple(row, 10);

        TextView key = label(13, colorOnSurfaceVariant());
        key.setText(keyRes);
        key.setMaxLines(1);
        LayoutParams keyParams = new LayoutParams(dp(context, PATH_KEY_WIDTH_DP), ViewGroup.LayoutParams.WRAP_CONTENT);
        keyParams.setMarginEnd(dp(context, PATH_KEY_GAP_DP));
        row.addView(key, keyParams);

        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(valueView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(colorOnSurfaceVariant());
        chevron.setRotation(90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams chevLp = new LayoutParams(dp(context, PATH_CHEVRON_DP), dp(context, PATH_CHEVRON_DP));
        chevLp.setMarginStart(dp(context, PATH_CHEVRON_GAP_DP));
        row.addView(chevron, chevLp);

        row.setOnClickListener(view -> {
            boolean expanded;
            if (isInput) {
                inputPathExpanded = !inputPathExpanded;
                expanded = inputPathExpanded;
            } else {
                outputPathExpanded = !outputPathExpanded;
                expanded = outputPathExpanded;
            }
            AppExpandable.animateTextExpand(pathSummaryCard, chevron, expanded, () -> {
                valueView.setSingleLine(!expanded);
                valueView.setEllipsize(expanded ? null : TextUtils.TruncateAt.MIDDLE);
            });
        });
        return row;
    }

    private String selectionTitle() {
        int count = selectedFiles.size();
        return getResources().getQuantityString(R.plurals.file_count, count, count);
    }

    private MaterialCardView containerCard(int radiusDp) {
        return containerCard(radiusDp, com.google.android.material.R.attr.colorSurfaceContainer);
    }

    private MaterialCardView containerCard(int radiusDp, int bgAttr) {
        if (radiusDp == AppCards.RADIUS_STANDARD) {
            return AppCards.standard(getContext(), bgAttr);
        }
        return AppCards.hero(getContext(), radiusDp, bgAttr, false);
    }

    private MaterialDivider divider(int insetStartDp) {
        MaterialDivider d = AppCards.divider(getContext(), insetStartDp > 0 ? 16 : 0);
        if (insetStartDp > 0) {
            d.setDividerInsetStart(dp(getContext(), insetStartDp));
        }
        return d;
    }

    private TextView sectionHeading() {
        TextView view = label(14, colorPrimary());
        view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    private MaterialButton primaryButton(int label, Runnable action) {
        return configureButton(new MaterialButton(getContext()), label, action);
    }

    private MaterialButton secondaryButton(int label, Runnable action) {
        return configureButton(new MaterialButton(getContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle), label, action);
    }

    private MaterialButton textButton(int label, Runnable action) {
        return configureButton(new MaterialButton(getContext(), null,
                androidx.appcompat.R.attr.borderlessButtonStyle), label, action);
    }

    private MaterialButton configureButton(MaterialButton button, int label, Runnable action) {
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(getContext(), 50));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private TextView label(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private int colorOnSurface() {
        return MaterialColors.getColor(getContext(), com.google.android.material.R.attr.colorOnSurface, Color.BLACK);
    }

    private int colorOnSurfaceVariant() {
        return MaterialColors.getColor(getContext(), com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY);
    }

    private int colorPrimary() {
        return MaterialColors.getColor(getContext(), androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY);
    }

    private int colorError() {
        return MaterialColors.getColor(getContext(), androidx.appcompat.R.attr.colorError, Color.RED);
    }

    private int colorTrack() {
        return MaterialColors.getColor(getContext(), com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
    }

    private static LayoutParams matchWrap() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void add(View view, int gapDp) {
        LayoutParams params = matchWrap();
        params.topMargin = dp(getContext(), gapDp);
        addView(view, params);
    }

    /** Material 3 segmented progress bar with smooth traveling shimmer while processing. */
    private static final class SegmentedProgressBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shimmerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix shimmerMatrix = new android.graphics.Matrix();
        private final RectF rect = new RectF();
        private android.graphics.LinearGradient shimmerShader;
        private int lastShimmerColor;
        private List<Result> items = Collections.emptyList();
        private int overallPercent = -1;
        private float animatedPercent = -1f;
        private int activeColor;
        private int doneColor;
        private int errorColor;
        private int trackColor;
        private android.animation.ValueAnimator shimmerAnimator;
        private android.animation.ValueAnimator fillAnimator;
        private float shimmerPhase;
        private boolean hasActive;

        SegmentedProgressBar(Context context) {
            super(context);
        }

        void setSegments(List<Result> items, int overallPercent, int activeColor, int doneColor,
                         int errorColor, int trackColor) {
            this.items = items == null ? Collections.emptyList() : items;
            int prevTarget = this.overallPercent;
            this.overallPercent = overallPercent;
            this.activeColor = activeColor;
            this.doneColor = doneColor;
            this.errorColor = errorColor;
            this.trackColor = trackColor;

            boolean nowActive = false;
            for (Result r : this.items) {
                if (r.step() == Step.PROCESSING) {
                    nowActive = true;
                    break;
                }
            }
            this.hasActive = nowActive;

            if (overallPercent < 0) {
                cancelFillAnimator();
                animatedPercent = -1f;
            } else if (animatedPercent < 0f || !UiMotion.animationsEnabled(getContext())
                    || Math.abs(overallPercent - animatedPercent) > 35f) {
                cancelFillAnimator();
                animatedPercent = overallPercent;
            } else if (prevTarget != overallPercent) {
                cancelFillAnimator();
                fillAnimator = android.animation.ValueAnimator.ofFloat(animatedPercent, overallPercent);
                fillAnimator.setDuration(380L);
                fillAnimator.setInterpolator(UiMotion.EMPHASIZED_DECELERATE);
                fillAnimator.addUpdateListener(anim -> {
                    animatedPercent = (float) anim.getAnimatedValue();
                    invalidate();
                });
                fillAnimator.start();
            }

            updateShimmerState();
            invalidate();
        }

        private void updateShimmerState() {
            if (hasActive && isAttachedToWindow() && getWindowVisibility() == VISIBLE
                    && getVisibility() == VISIBLE && UiMotion.animationsEnabled(getContext())) {
                startShimmer();
            } else {
                stopShimmer();
            }
        }

        private void startShimmer() {
            if (shimmerAnimator != null) return;
            shimmerAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
            shimmerAnimator.setDuration(1450L);
            shimmerAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            shimmerAnimator.setInterpolator(new android.view.animation.LinearInterpolator());
            shimmerAnimator.addUpdateListener(anim -> {
                shimmerPhase = (float) anim.getAnimatedValue();
                invalidate();
            });
            shimmerAnimator.start();
        }

        private void stopShimmer() {
            if (shimmerAnimator != null) {
                shimmerAnimator.cancel();
                shimmerAnimator = null;
                shimmerPhase = 0f;
            }
        }

        private void cancelFillAnimator() {
            if (fillAnimator != null) {
                fillAnimator.cancel();
                fillAnimator = null;
            }
        }

        private void ensureShimmerShader(float span) {
            int highlight = Color.argb(120, 255, 255, 255);
            if (shimmerShader == null || lastShimmerColor != highlight) {
                lastShimmerColor = highlight;
                shimmerShader = new android.graphics.LinearGradient(
                        0f, 0f, Math.max(1f, span), 0f,
                        new int[] { Color.TRANSPARENT, highlight, Color.TRANSPARENT },
                        new float[] { 0f, 0.5f, 1f },
                        android.graphics.Shader.TileMode.CLAMP);
                shimmerPaint.setShader(shimmerShader);
            }
        }

        private void drawShimmerClipped(Canvas canvas, float left, float top, float right, float bottom, float radius) {
            if (!hasActive || shimmerAnimator == null || right - left <= 2f) return;
            float segW = right - left;
            float bandW = Math.max(dp(getContext(), 28), segW * 0.55f);
            ensureShimmerShader(bandW);
            float tx = left - bandW + (segW + bandW * 2f) * shimmerPhase;
            shimmerMatrix.setTranslate(tx, 0f);
            shimmerShader.setLocalMatrix(shimmerMatrix);
            rect.set(left, top, right, bottom);
            canvas.drawRoundRect(rect, radius, radius, shimmerPaint);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            updateShimmerState();
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            updateShimmerState();
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, visibility);
            updateShimmerState();
        }

        @Override
        protected void onDetachedFromWindow() {
            stopShimmer();
            cancelFillAnimator();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float radius = h / 2f;
            int count = items.size();
            float shownPercent = animatedPercent >= 0f ? animatedPercent : overallPercent;

            // For large batches (>12 videos), draw a smooth continuous proportional stacked bar.
            if (count == 0 || count > 12) {
                android.graphics.Path clip = new android.graphics.Path();
                rect.set(0, 0, w, h);
                clip.addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW);
                int save = canvas.save();
                canvas.clipPath(clip);
                paint.setColor(trackColor);
                canvas.drawRect(0, 0, w, h, paint);
                if (count > 0) {
                    int exported = 0, failed = 0, active = 0;
                    for (Result r : items) {
                        if (r.step() == Step.EXPORTED) exported++;
                        else if (r.step() == Step.FAILED) failed++;
                        else if (r.step() == Step.PROCESSING) active++;
                    }
                    float x = 0f;
                    if (exported > 0) {
                        float sw = w * (exported / (float) count);
                        paint.setColor(doneColor);
                        canvas.drawRect(x, 0, x + sw, h, paint);
                        x += sw;
                    }
                    if (failed > 0) {
                        float sw = w * (failed / (float) count);
                        paint.setColor(errorColor);
                        canvas.drawRect(x, 0, x + sw, h, paint);
                        x += sw;
                    }
                    if (active > 0) {
                        float sw = Math.max(h * 2.5f, w * (active / (float) count));
                        float activeRight = Math.min(w, x + sw);
                        paint.setColor(activeColor);
                        paint.setAlpha(180);
                        canvas.drawRect(x, 0, activeRight, h, paint);
                        paint.setAlpha(255);
                        drawShimmerClipped(canvas, x, 0f, activeRight, h, radius);
                    }
                }
                canvas.restoreToCount(save);
                return;
            }

            float gap = dp(getContext(), 4);
            float segW = (w - gap * (count - 1)) / count;
            if (segW < h * 0.6f) {
                paint.setColor(trackColor);
                rect.set(0, 0, w, h);
                canvas.drawRoundRect(rect, radius, radius, paint);
                return;
            }

            for (int i = 0; i < count; i++) {
                float left = i * (segW + gap);
                float right = left + segW;
                rect.set(left, 0, right, h);
                Step step = items.get(i).step();
                switch (step) {
                    case EXPORTED -> {
                        paint.setColor(doneColor);
                        canvas.drawRoundRect(rect, radius, radius, paint);
                    }
                    case FAILED -> {
                        paint.setColor(errorColor);
                        canvas.drawRoundRect(rect, radius, radius, paint);
                    }
                    case PROCESSING -> {
                        paint.setColor(trackColor);
                        canvas.drawRoundRect(rect, radius, radius, paint);
                        float fill = 0.45f;
                        if (shownPercent >= 0f) {
                            float completedWeight = countExportedOrFailed();
                            float expected = (shownPercent / 100f) * count - completedWeight;
                            fill = Math.max(0.18f, Math.min(0.96f, expected));
                        }
                        float fillRight = left + Math.max(h, segW * fill);
                        paint.setColor(activeColor);
                        rect.set(left, 0, fillRight, h);
                        canvas.drawRoundRect(rect, radius, radius, paint);
                        drawShimmerClipped(canvas, left, 0f, fillRight, h, radius);
                    }
                    default -> {
                        paint.setColor(trackColor);
                        canvas.drawRoundRect(rect, radius, radius, paint);
                    }
                }
            }
        }

        private int countExportedOrFailed() {
            int n = 0;
            for (Result r : items) {
                if (r.step() == Step.EXPORTED || r.step() == Step.FAILED) n++;
            }
            return n;
        }
    }
}
