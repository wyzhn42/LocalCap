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
import org.offlinecaptions.files.FileSubtitleService.BatchOptions;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.State;
import org.offlinecaptions.files.FileSubtitleService.Step;
import org.offlinecaptions.files.FileSubtitleService.TaskKind;
import org.offlinecaptions.files.FileSubtitleService.TaskSpec;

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
    private final ImageView sourceCheck;
    private final MaterialCardView folderCard;
    private final ImageView folderIcon;
    private final TextView folderTitle;
    private final TextView folderValue;
    private final ImageView folderCheck;
    private final ImageView flowArrow;
    private final MaterialCardView configCard;
    private final LinearLayout modelRow;
    private final TextView modelValueView;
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
    private final TextView chipVideosOnly;
    private final TextView chipSubtitlesOnly;
    private final TextView chipClearSelect;
    private final LinearLayout selectionList;
    private final TextView selectionMore;

    // Batch actions card (Ready)
    private final LinearLayout actionsHeaderRow;
    private final TextView actionsHeading;
    private final MaterialCardView actionsCard;
    private final LinearLayout rowRemoveSrt;
    private final MaterialCheckBox cbRemoveSrt;
    private final TextView countRemoveSrt;
    private final TextView removePermHint;
    private final TextView removeSkipHint;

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
    private BatchOptions batchOptions = BatchOptions.DEFAULT;
    private boolean canRemoveSubtitles;
    private boolean llmReady;
    private CharSequence targetLangLabel = "";
    private boolean bindingActions;
    private boolean currentResumable;
    private int defaultButtonBg;
    private int defaultButtonText;
    private List<Result> renderedResults = Collections.emptyList();
    private boolean renderedResumable;
    private boolean renderedActive;
    private String lastLayoutKey;
    private int lastScanNoticeRes;
    private int lastMessageNoticeRes;
    private int lastActionsHintKey = -1;
    private StatusCard.BadgeFlowLayout chipsRow;
    private TextView chipTranscribeProgress;
    private TextView chipTranslateProgress;
    private TextView chipDone;
    private TextView chipFailed;
    private TextView chipWaiting;
    private boolean inputPathExpanded;
    private boolean outputPathExpanded;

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
        LinearLayout summaryBody = new LinearLayout(context);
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

        chipsRow = new StatusCard.BadgeFlowLayout(context, dp(context, 6), dp(context, 6));
        chipsRow.setVisibility(View.GONE);
        chipTranscribeProgress = batchChip(com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer);
        chipTranslateProgress = batchChip(com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        chipDone = batchChip(com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer);
        chipFailed = batchChip(com.google.android.material.R.attr.colorErrorContainer,
                com.google.android.material.R.attr.colorOnErrorContainer);
        chipWaiting = batchChip(com.google.android.material.R.attr.colorSurfaceContainerHighest,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        chipsRow.addView(chipTranscribeProgress);
        chipsRow.addView(chipTranslateProgress);
        chipsRow.addView(chipDone);
        chipsRow.addView(chipFailed);
        chipsRow.addView(chipWaiting);
        LayoutParams chipsParams = matchWrap();
        chipsParams.topMargin = dp(context, 10);
        summaryBody.addView(chipsRow, chipsParams);

        summarySubtitle = label(13, colorOnSurfaceVariant());
        summarySubtitle.setSingleLine(true);
        summarySubtitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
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
        sourceCheck = new ImageView(context);
        sourceCard = heroConfigCard(R.drawable.ic_tab_files, R.string.file_source,
                sourceIcon, sourceTitle, sourceValue, sourceCheck, true, this::showSourcePicker);
        sourceCard.setId(R.id.file_input_folder);

        folderIcon = new ImageView(context);
        folderTitle = label(16, colorOnSurface());
        folderValue = label(13, colorOnSurfaceVariant());
        folderCheck = new ImageView(context);
        folderCard = heroConfigCard(R.drawable.ic_action_folder, R.string.file_folder,
                folderIcon, folderTitle, folderValue, folderCheck, false, actions.pickOutputFolder());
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

        // ── Model Card (Idle / Ready / Completed when media work applies) ────
        configCard = AppCards.clickableStandard(context);
        configCard.setOnClickListener(view -> onModel.run());
        modelValueView = label(13, colorOnSurfaceVariant());
        modelRow = configRow(AppIcons.TAB_PLUGINS, R.string.current_model, modelValueView, null);
        modelRow.setId(R.id.file_model);
        ((ImageView) modelRow.getChildAt(0)).setColorFilter(colorPrimary());
        configCard.addView(modelRow, matchWrap());
        add(configCard, 14);

        options = new StatusCard(context, R.string.file_settings_entry, R.drawable.ic_action_style, onOptions);
        add(options, 14);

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
        chipVideosOnly = quickChip(context, R.string.file_task_transcribe, () -> applyQuickSelect("transcribe"));
        chipSubtitlesOnly = quickChip(context, R.string.file_task_translate, () -> applyQuickSelect("translate"));
        chipClearSelect = quickChip(context, R.string.file_select_clear, () -> applyQuickSelect("clear"));
        for (TextView chip : new TextView[] {chipAllSelect, chipVideosOnly, chipSubtitlesOnly, chipClearSelect}) {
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

        // ── Batch Actions Multi-Select Card (Ready) ──────────────────────────
        actionsHeaderRow = new LinearLayout(context);
        actionsHeaderRow.setOrientation(HORIZONTAL);
        actionsHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        actionsHeading = sectionHeading();
        actionsHeading.setText(R.string.file_section_actions);
        actionsHeaderRow.addView(actionsHeading, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        actionsHeaderRow.setVisibility(View.GONE);
        add(actionsHeaderRow, 18);

        actionsCard = containerCard(20);
        LinearLayout actBody = new LinearLayout(context);
        actBody.setOrientation(VERTICAL);

        cbRemoveSrt = createActionCheckbox(context, colorError());
        countRemoveSrt = label(13, colorOnSurfaceVariant());
        countRemoveSrt.setFontFeatureSettings("tnum");
        rowRemoveSrt = actionRow(context, cbRemoveSrt, R.drawable.ic_action_delete, colorError(),
                R.string.file_action_remove_srt, colorError(), countRemoveSrt, null);
        Views.applyCardRowRipple(rowRemoveSrt, 20, 20);
        cbRemoveSrt.setOnCheckedChangeListener((b, checked) -> emitOptions());
        actBody.addView(rowRemoveSrt, matchWrap());

        removePermHint = label(12, colorOnSurfaceVariant());
        removePermHint.setText(R.string.file_remove_needs_folder);
        removePermHint.setPadding(dp(context, 52), 0, dp(context, 16), dp(context, 12));
        removePermHint.setVisibility(View.GONE);
        actBody.addView(removePermHint, matchWrap());

        removeSkipHint = label(12, colorError());
        removeSkipHint.setText(R.string.file_remove_skip_translate_hint);
        removeSkipHint.setPadding(dp(context, 52), 0, dp(context, 16), dp(context, 12));
        removeSkipHint.setVisibility(View.GONE);
        actBody.addView(removeSkipHint, matchWrap());

        actionsCard.addView(actBody);
        actionsCard.setVisibility(View.GONE);
        add(actionsCard, 8);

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
        if (currentResumable) {
            actions.generate().run();
            return;
        }
        List<String> srtToRemove = new ArrayList<>();
        if (canRemoveSubtitles) {
            for (TaskSpec task : plannedTasks) {
                if (task.kind() == TaskKind.DELETE_SUBTITLE && checkedTaskIds.contains(task.id())) {
                    srtToRemove.add(task.displayPath());
                }
            }
        }
        if (!srtToRemove.isEmpty()) {
            showRemoveConfirmStep(1, srtToRemove, actions.generate());
        } else {
            actions.generate().run();
        }
    }

    /** Progressive 3-step confirmation dialog before permanently deleting .srt files. */
    private void showRemoveConfirmStep(int step, List<String> srtPaths, Runnable onConfirmed) {
        Context context = getContext();
        int count = srtPaths.size();

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(VERTICAL);
        header.setPadding(dp(context, 24), dp(context, 20), dp(context, 24), dp(context, 4));

        LinearLayout dotsRow = new LinearLayout(context);
        dotsRow.setOrientation(HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER_VERTICAL);
        dotsRow.setContentDescription(context.getString(R.string.file_remove_step_label, step));
        int activeDot = colorError();
        int idleDot = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0xFFCAC4D0);
        for (int i = 1; i <= 3; i++) {
            View dot = new View(context);
            boolean current = i == step;
            dot.setBackground(Views.rounded(context, i <= step ? activeDot : idleDot, 4));
            LayoutParams dpLp = new LayoutParams(dp(context, current ? 20 : 8), dp(context, 8));
            if (i < 3) dpLp.setMarginEnd(dp(context, 6));
            dotsRow.addView(dot, dpLp);
        }
        header.addView(dotsRow);

        TextView titleView = label(19, step >= 2 ? activeDot : colorOnSurface());
        titleView.setTypeface(null, Typeface.BOLD);
        titleView.setText(switch (step) {
            case 1 -> context.getString(R.string.file_remove_step1_title, count);
            case 2 -> context.getString(R.string.file_remove_step2_title);
            default -> context.getString(R.string.file_remove_step3_title, count);
        });
        LayoutParams tLp = matchWrap();
        tLp.topMargin = dp(context, 10);
        header.addView(titleView, tLp);

        String body;
        if (step == 1) {
            int previewCount = Math.min(3, count);
            String separator = context.getString(R.string.file_list_separator);
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < previewCount; i++) {
                if (i > 0) names.append(separator);
                String p = srtPaths.get(i);
                int slash = p.lastIndexOf('/');
                names.append(slash >= 0 ? p.substring(slash + 1) : p);
            }
            body = count > 3
                    ? context.getString(R.string.file_remove_step1_more, names.toString(), count - previewCount)
                    : names.toString();
        } else if (step == 2) {
            body = context.getString(R.string.file_remove_step2_body);
        } else {
            body = context.getString(R.string.file_remove_step3_body);
        }

        var builder = new MaterialAlertDialogBuilder(context)
                .setCustomTitle(header)
                .setMessage(body)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(step < 3 ? R.string.file_remove_continue : R.string.file_remove_confirm,
                        (dialog, which) -> {
                            if (step < 3) {
                                showRemoveConfirmStep(step + 1, srtPaths, onConfirmed);
                            } else {
                                onConfirmed.run();
                            }
                        });
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            android.widget.Button pos = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE);
            if (pos != null) {
                if (step == 3) {
                    Views.applyRoundedRipple(pos, activeDot, 20);
                    pos.setPadding(dp(context, 18), dp(context, 8), dp(context, 18), dp(context, 8));
                    pos.setTextColor(MaterialColors.getColor(context,
                            com.google.android.material.R.attr.colorOnError, Color.WHITE));
                } else {
                    pos.setTextColor(activeDot);
                }
            }
        });
        dialog.show();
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
        int totalTr = (int) snapshot.stream().filter(t -> t.kind() == TaskKind.TRANSCRIBE).count();
        int totalTl = (int) snapshot.stream().filter(t -> t.kind() == TaskKind.TRANSLATE).count();
        final String[] filter = {"all"};
        final String[] query = {""};

        TextView fAll = filterChip(context, context.getString(R.string.file_chip_all, totalAll));
        TextView fTr = filterChip(context, context.getString(R.string.file_filter_transcribe, totalTr));
        TextView fTl = filterChip(context, context.getString(R.string.file_filter_translate, totalTl));
        TextView fSelectAll = filterChip(context, context.getString(R.string.file_select_all));
        TextView fClear = filterChip(context, context.getString(R.string.file_select_clear));
        fTr.setVisibility(totalTr > 0 ? View.VISIBLE : View.GONE);
        fTl.setVisibility(totalTl > 0 ? View.VISIBLE : View.GONE);
        for (TextView c : new TextView[] {fAll, fTr, fTl, fSelectAll, fClear}) {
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

        Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = () -> {
            styleChip(fAll, "all".equals(filter[0]));
            styleChip(fTr, "transcribe".equals(filter[0]));
            styleChip(fTl, "translate".equals(filter[0]));
            styleChip(fSelectAll, false);
            styleChip(fClear, false);
            doneBtn.setText(context.getString(R.string.file_picker_tasks_done, draft.size()));

            list.removeAllViews();
            String q = query[0].toLowerCase(Locale.ROOT).trim();
            int shown = 0;
            for (TaskSpec task : snapshot) {
                if ("transcribe".equals(filter[0]) && task.kind() != TaskKind.TRANSCRIBE) continue;
                if ("translate".equals(filter[0]) && task.kind() != TaskKind.TRANSLATE) continue;
                if (!q.isEmpty() && !task.displayPath().toLowerCase(Locale.ROOT).contains(q)) continue;
                if (shown > 0) list.addView(divider(48));
                list.addView(buildCheckableTaskRow(context, task, task.displayPath(), draft.contains(task.id()),
                        checked -> {
                            Set<String> updated = FileSubtitleService.toggleTaskChecked(snapshot, draft, task.id(), checked);
                            draft.clear();
                            draft.addAll(updated);
                            refreshRef[0].run();
                        }), matchWrap());
                shown++;
            }
            if (shown == 0) {
                TextView empty = label(14, colorOnSurfaceVariant());
                empty.setText(R.string.file_filter_empty);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, dp(context, 28), 0, dp(context, 28));
                list.addView(empty, matchWrap());
            }
        };

        fAll.setOnClickListener(v -> { filter[0] = "all"; refreshRef[0].run(); });
        fTr.setOnClickListener(v -> { filter[0] = "transcribe"; refreshRef[0].run(); });
        fTl.setOnClickListener(v -> { filter[0] = "translate"; refreshRef[0].run(); });
        fSelectAll.setOnClickListener(v -> {
            for (TaskSpec task : snapshot) {
                if ("transcribe".equals(filter[0]) && task.kind() != TaskKind.TRANSCRIBE) continue;
                if ("translate".equals(filter[0]) && task.kind() != TaskKind.TRANSLATE) continue;
                Set<String> updated = FileSubtitleService.toggleTaskChecked(snapshot, draft, task.id(), true);
                draft.clear();
                draft.addAll(updated);
            }
            refreshRef[0].run();
        });
        fClear.setOnClickListener(v -> {
            if ("all".equals(filter[0])) {
                draft.clear();
            } else {
                for (TaskSpec task : snapshot) {
                    boolean match = ("transcribe".equals(filter[0]) && task.kind() == TaskKind.TRANSCRIBE)
                            || ("translate".equals(filter[0]) && task.kind() == TaskKind.TRANSLATE);
                    if (match) {
                        Set<String> updated = FileSubtitleService.toggleTaskChecked(snapshot, draft, task.id(), false);
                        draft.clear();
                        draft.addAll(updated);
                    }
                }
            }
            refreshRef[0].run();
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                query[0] = s == null ? "" : s.toString();
                refreshRef[0].run();
            }
        });

        refreshRef[0].run();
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

        boolean showTypeRow = transcribeCount > 0 && translateCount > 0;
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

        final int[] selectedFilter = {0}; // 0=All, 1=Done, 2=Failed, 3=Waiting
        final int[] selectedType = {0}; // 0=All, 1=Transcribe, 2=Translate
        List<TextView> chips = new java.util.ArrayList<>();
        List<TextView> typeChips = new java.util.ArrayList<>();
        Runnable populate = () -> {
            UiMotion.beginTransition(list);
            list.removeAllViews();
            int filter = selectedFilter[0];
            int kindFilter = selectedType[0];
            int shown = 0;
            for (int i = 0; i < snapshot.size(); i++) {
                Result r = snapshot.get(i);
                boolean matchStatus = filter == 0
                        || (filter == 1 && r.step() == Step.EXPORTED)
                        || (filter == 2 && r.step() == Step.FAILED)
                        || (filter == 3 && (r.step() == Step.WAITING || r.step() == Step.PROCESSING));
                boolean matchType = kindFilter == 0
                        || (kindFilter == 1 && r.kind() == TaskKind.TRANSCRIBE)
                        || (kindFilter == 2 && r.kind() == TaskKind.TRANSLATE);
                if (!matchStatus || !matchType) continue;
                if (shown > 0) list.addView(divider(44));
                list.addView(buildResultRow(r, activeNow, resumableNow, i + 1), matchWrap());
                shown++;
            }
            if (shown == 0) {
                TextView empty = label(14, colorOnSurfaceVariant());
                empty.setText(R.string.file_filter_empty);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(context, 24), dp(context, 36), dp(context, 24), dp(context, 36));
                list.addView(empty, matchWrap());
            }
            scroll.scrollTo(0, 0);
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
                Views.applyRoundedRipple(c, bg, 16);
                c.setTextColor(fg);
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
                populate.run();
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
                    {2, R.string.file_filter_translate, (int) translateCount}
            };
            for (int[] def : typeDefs) {
                TextView chip = filterChip(context, def[0] == 0
                        ? context.getString(def[1]) : context.getString(def[1], def[2]));
                chip.setTag(def[0]);
                chip.setOnClickListener(v -> {
                    if (selectedType[0] == def[0]) return;
                    selectedType[0] = def[0];
                    refreshChipStyles.run();
                    populate.run();
                });
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = dp(context, 8);
                typeRow.addView(chip, lp);
                typeChips.add(chip);
            }
        }
        refreshChipStyles.run();
        populate.run();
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
                Set<String> checked, BatchOptions opts, boolean canRemove,
                boolean llmConfigured, CharSequence targetLanguage, int blockMessage,
                boolean hasJobModel, boolean translateEnabled,
                List<TaskSpec> tasks, Set<String> checkedTasks) {
        Context context = getContext();
        selectedFiles = files;
        checkedPaths = new LinkedHashSet<>(checked == null ? Collections.emptySet() : checked);
        plannedTasks = tasks == null ? Collections.emptyList() : tasks;
        checkedTaskIds = new LinkedHashSet<>(checkedTasks == null ? Collections.emptySet() : checkedTasks);
        batchOptions = opts == null ? BatchOptions.DEFAULT : opts;
        canRemoveSubtitles = canRemove;
        llmReady = llmConfigured;
        targetLangLabel = targetLanguage == null ? "" : targetLanguage;

        boolean active = batch.active();
        boolean resumable = batch.resumable();
        currentResumable = resumable;
        boolean completed = !active && !resumable && !batch.results().isEmpty();
        int stage = active ? 2 : resumable ? 3 : completed ? 4 : (!files.isEmpty() ? 1 : 0);

        int checkedSrt = 0;
        int totalVid = 0;
        int totalSrt = 0;
        for (String p : files) {
            boolean isSrt = FileSubtitleService.isSubtitleFile(p);
            if (isSrt) totalSrt++;
            else totalVid++;
            if (isSrt && checkedPaths.contains(p)) {
                checkedSrt++;
            }
        }
        int totalTrTasks = 0;
        int totalTlTasks = 0;
        int checkedTrTasks = 0;
        int checkedTlTasks = 0;
        int checkedDelTasks = 0;
        int checkedTaskCount = 0;
        for (TaskSpec task : plannedTasks) {
            boolean isChecked = checkedTaskIds.contains(task.id());
            if (task.kind() == TaskKind.TRANSCRIBE) {
                totalTrTasks++;
                if (isChecked) checkedTrTasks++;
            } else if (task.kind() == TaskKind.TRANSLATE) {
                totalTlTasks++;
                if (isChecked) checkedTlTasks++;
            } else if (task.kind() == TaskKind.DELETE_SUBTITLE && isChecked) {
                checkedDelTasks++;
            }
            if (isChecked) checkedTaskCount++;
        }
        boolean hasMediaWork = checkedTrTasks > 0;
        boolean hasRemoveWork = checkedDelTasks > 0 && canRemoveSubtitles && batchOptions.removeSubtitles();
        boolean hasSubtitleWork = (checkedTlTasks > 0 && batchOptions.translateExisting()) || hasRemoveWork;
        boolean onlyRemove = hasRemoveWork && checkedTrTasks == 0 && checkedTlTasks == 0;
        boolean subtitlesOnlyNoTranslate = totalVid == 0 && totalSrt > 0 && !translateEnabled;
        boolean mixedSubtitlesSkipped = totalVid > 0 && totalSrt > 0 && !batchOptions.translateExisting() && !hasRemoveWork;

        boolean hasSource = !files.isEmpty();
        boolean showFolder = !onlyRemove && !subtitlesOnlyNoTranslate;
        boolean showModel = files.isEmpty() || hasMediaWork;
        boolean showScan = !active && !resumable && !completed && scanMessage != 0;
        int activeScanRes = showScan ? scanMessage : 0;

        boolean hideRedundantMessage = batch.message() == 0
                || (resumable && batch.message() == R.string.file_resume_ready)
                || (active && batch.cancelling() && (batch.message() == R.string.file_pausing
                || batch.message() == R.string.file_cancelling));
        boolean showBlock = !active && !resumable && !completed && !liveRunning && blockMessage != 0;
        boolean showMixedSkip = !active && !resumable && !completed && !liveRunning && !showBlock && mixedSubtitlesSkipped;
        int displayMessage = showBlock ? blockMessage
                : !hideRedundantMessage ? batch.message()
                : showMixedSkip ? R.string.file_mixed_subtitles_skipped : 0;
        boolean showLive = liveRunning && !active;
        boolean showSelection = !active && !resumable && !completed && !plannedTasks.isEmpty();
        boolean showActions = !active && !resumable && !completed && totalSrt > 0;
        boolean showResults = (active || resumable || completed) && !batch.results().isEmpty();
        boolean showPermHint = showActions && checkedSrt > 0 && !canRemoveSubtitles;
        boolean showSkipHint = showActions && checkedSrt > 0 && canRemoveSubtitles
                && batchOptions.removeSubtitles() && translateEnabled;
        int actionsHintKey = (showPermHint ? 1 : 0) | (showSkipHint ? 2 : 0);

        long failedTotal = completed
                ? batch.results().stream().filter(r -> r.step() == Step.FAILED).count() : 0;
        boolean showRetry = completed && failedTotal > 0 && FileSubtitleService.canRetryFailed();
        String layoutKey = stage
                + ":" + (showModel ? 1 : 0)
                + ":" + activeScanRes
                + ":" + displayMessage
                + ":" + (showLive ? 1 : 0)
                + ":" + (showSelection ? 1 : 0)
                + ":" + (showActions ? 1 : 0)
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

        styleHeroFlowCard(sourceCard, sourceIcon, sourceTitle, sourceValue, sourceCheck,
                true, hasSource);

        folderValue.setText(showFolder ? destDisplay : context.getString(R.string.file_folder_not_needed));
        styleHeroFlowCard(folderCard, folderIcon, folderTitle, folderValue, folderCheck,
                showFolder, destSelected);

        android.graphics.drawable.GradientDrawable arrowBg = Views.rounded(context,
                MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, Color.WHITE), 16);
        arrowBg.setStroke(dp(context, 1), MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOutlineVariant, Color.LTGRAY));
        flowArrow.setBackground(arrowBg);
        flowArrow.setColorFilter(MaterialColors.getColor(context, showFolder
                ? androidx.appcompat.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOnSurfaceVariant, colorOnSurface()));
        flowArrow.setAlpha(showFolder ? 1f : 0.55f);

        boolean editable = !active && !resumable;
        sourceCard.setEnabled(editable);
        folderCard.setEnabled(editable && showFolder);
        modelRow.setEnabled(editable);
        flowRow.setVisibility(active || resumable ? View.GONE : View.VISIBLE);
        configCard.setVisibility(!active && !resumable && showModel ? View.VISIBLE : View.GONE);
        options.setVisibility(active || resumable ? View.GONE : View.VISIBLE);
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
            renderActiveSummary(batch, hasJobModel);
        } else if (resumable) {
            failureSummaryBox.setVisibility(View.GONE);
            retryFailed.setVisibility(View.GONE);
            renderPausedSummary(batch);
        } else if (completed) {
            renderCompletedSummary(batch, effectiveDest, showRetry, !liveRunning);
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

        // 5. Planned tasks card & multi-select subtitle actions card (Ready state)
        selectionHeaderRow.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        selectionCard.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        actionsHeaderRow.setVisibility(showActions ? View.VISIBLE : View.GONE);
        actionsCard.setVisibility(showActions ? View.VISIBLE : View.GONE);
        if (showSelection) {
            selectionRatio.setText(checkedTaskCount == 0
                    ? context.getString(R.string.file_selected_none)
                    : checkedTaskCount == plannedTasks.size()
                    ? context.getString(R.string.file_selected_all)
                    : context.getString(R.string.file_selected_tasks_ratio, checkedTaskCount));
            styleChip(chipAllSelect, checkedTaskCount == plannedTasks.size());
            styleChip(chipVideosOnly, totalTrTasks > 0 && checkedTrTasks == totalTrTasks && checkedTlTasks == 0);
            styleChip(chipSubtitlesOnly, totalTlTasks > 0 && checkedTlTasks == totalTlTasks
                    && checkedTrTasks == 0);
            styleChip(chipClearSelect, false);
            chipVideosOnly.setText(context.getString(R.string.file_filter_transcribe, totalTrTasks));
            chipSubtitlesOnly.setText(context.getString(R.string.file_filter_translate, totalTlTasks));
            chipVideosOnly.setVisibility(totalTrTasks > 0 ? View.VISIBLE : View.GONE);
            chipSubtitlesOnly.setVisibility(totalTlTasks > 0 ? View.VISIBLE : View.GONE);
            renderSelectionRows();
        }
        if (showActions) {
            bindingActions = true;
            try {
                int srtSelectableCount = checkedSrt > 0 ? checkedSrt : totalSrt;
                countRemoveSrt.setText(String.valueOf(srtSelectableCount));
                cbRemoveSrt.setChecked(canRemoveSubtitles && batchOptions.removeSubtitles());

                boolean removeEnabled = srtSelectableCount > 0 && canRemoveSubtitles;
                setActionRowEnabled(rowRemoveSrt, cbRemoveSrt, removeEnabled);
                if (!reflowed && lastActionsHintKey != -1 && lastActionsHintKey != actionsHintKey) {
                    UiMotion.beginExpand(actionsCard);
                }
                removePermHint.setVisibility(showPermHint ? View.VISIBLE : View.GONE);
                removeSkipHint.setVisibility(showSkipHint ? View.VISIBLE : View.GONE);
                Views.applyCardRowRipple(rowRemoveSrt, 20, (showPermHint || showSkipHint) ? 0 : 20);
            } finally {
                bindingActions = false;
            }
        }
        lastActionsHintKey = actionsHintKey;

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
        } else if (onlyRemove) {
            generate.setText(context.getString(R.string.file_remove_batch, checkedDelTasks));
            tintPrimary(generate, colorError(), MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnError, Color.WHITE));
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

    private void updateProgressChips(List<Result> results) {
        Context context = getContext();
        int total = results.size();
        long exported = 0, failed = 0, waiting = 0;
        int trTotal = 0, trDone = 0;
        int tlTotal = 0, tlDone = 0;
        for (Result r : results) {
            if (r.step() == Step.EXPORTED) exported++;
            else if (r.step() == Step.FAILED) failed++;
            else if (r.step() == Step.WAITING) waiting++;
            if (r.kind() == TaskKind.TRANSCRIBE) {
                trTotal++;
                if (r.step() == Step.EXPORTED || r.step() == Step.FAILED) trDone++;
            } else if (r.kind() == TaskKind.TRANSLATE) {
                tlTotal++;
                if (r.step() == Step.EXPORTED || r.step() == Step.FAILED) tlDone++;
            }
        }
        boolean showTypePills = trTotal > 0 && tlTotal > 0;
        boolean showChips = total > 12 || failed > 0 || showTypePills;
        if (showChips) {
            chipsRow.setVisibility(View.VISIBLE);
            chipTranscribeProgress.setVisibility(trTotal > 0 ? View.VISIBLE : View.GONE);
            if (trTotal > 0) {
                chipTranscribeProgress.setText(context.getString(R.string.file_progress_transcribe, trDone, trTotal));
            }
            chipTranslateProgress.setVisibility(tlTotal > 0 ? View.VISIBLE : View.GONE);
            if (tlTotal > 0) {
                chipTranslateProgress.setText(context.getString(R.string.file_progress_translate, tlDone, tlTotal));
            }
            chipDone.setText(context.getString(R.string.file_chip_done, exported));
            chipFailed.setVisibility(failed > 0 ? View.VISIBLE : View.GONE);
            if (failed > 0) chipFailed.setText(context.getString(R.string.file_chip_failed, failed));
            chipWaiting.setText(context.getString(R.string.file_chip_waiting, waiting));
        } else {
            chipsRow.setVisibility(View.GONE);
        }
    }

    private void renderActiveSummary(State batch, boolean hasJobModel) {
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

        updateProgressChips(batch.results());
        if (total <= 1) {
            summaryFraction.setVisibility(View.GONE);
        } else {
            summaryFraction.setVisibility(View.VISIBLE);
            summaryFraction.setText(context.getString(R.string.file_batch_total_tasks, total));
        }

        Result activeTr = null;
        Result activeTl = null;
        Result activeOther = null;
        for (Result r : batch.results()) {
            if (r.step() != Step.PROCESSING) continue;
            if (r.kind() == TaskKind.TRANSCRIBE && activeTr == null) activeTr = r;
            else if (r.kind() == TaskKind.TRANSLATE && activeTl == null) activeTl = r;
            else if (activeOther == null) activeOther = r;
        }
        summarySubtitle.setVisibility(View.VISIBLE);
        List<String> parts = new ArrayList<>();
        if (activeTr != null) {
            parts.add(context.getString(R.string.file_recognizing_item, shortName(activeTr.name())));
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
        if (!parts.isEmpty()) {
            summarySubtitle.setText(TextUtils.join("  ", parts));
        } else {
            summarySubtitle.setText(context.getString(hasJobModel ? R.string.status_preparing : R.string.file_preparing));
        }
    }

    private void renderPausedSummary(State batch) {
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
        updateProgressChips(batch.results());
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
        summarySubtitle.setText(R.string.file_resume_ready);
    }

    private void renderCompletedSummary(State batch, String destination, boolean showRetry, boolean retryEnabled) {
        Context context = getContext();
        styleSummaryCard(false);
        long succeeded = batch.results().stream().filter(r -> r.step() == Step.EXPORTED).count();
        long failed = batch.results().stream().filter(r -> r.step() == Step.FAILED).count();

        summaryPrimary.setTextSize(22);
        chipsRow.setVisibility(View.GONE);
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
            summarySubtitle.setText(context.getString(R.string.file_saved_to_folder, destination));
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

    private void renderSelectionRows() {
        Context context = getContext();
        selectionList.removeAllViews();
        int shown = Math.min(plannedTasks.size(), 6);
        boolean hasMore = plannedTasks.size() > shown;
        for (int i = 0; i < shown; i++) {
            if (i > 0) selectionList.addView(divider(48));
            TaskSpec task = plannedTasks.get(i);
            String labelText = shortName(task.displayPath());
            LinearLayout row = buildCheckableTaskRow(context, task, labelText, checkedTaskIds.contains(task.id()),
                    checked -> actions.toggleTask().accept(task.id(), checked));
            Views.applyCardRowRipple(row, 0, (!hasMore && i == shown - 1) ? 20 : 0);
            selectionList.addView(row, matchWrap());
        }
        selectionMore.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        if (hasMore) {
            selectionList.addView(divider(16));
            selectionMore.setText(context.getString(R.string.file_expand_all_tasks, plannedTasks.size()));
        }
    }

    private LinearLayout buildCheckableTaskRow(Context context, TaskSpec task, String labelText,
                                               boolean checked, java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 48));
        row.setPadding(dp(context, 12), dp(context, 6), dp(context, 16), dp(context, 6));

        int tintColor = switch (task.kind()) {
            case DELETE_SUBTITLE -> colorError();
            default -> colorPrimary();
        };
        MaterialCheckBox cb = createActionCheckbox(context, tintColor);
        cb.setChecked(checked);
        cb.setContentDescription(labelText);
        row.addView(cb);

        LinearLayout iconBox = new LinearLayout(context);
        iconBox.setGravity(Gravity.CENTER);
        int bgAttr = switch (task.kind()) {
            case TRANSLATE -> com.google.android.material.R.attr.colorSecondaryContainer;
            case DELETE_SUBTITLE -> com.google.android.material.R.attr.colorErrorContainer;
            default -> com.google.android.material.R.attr.colorPrimaryContainer;
        };
        int fgAttr = switch (task.kind()) {
            case TRANSLATE -> com.google.android.material.R.attr.colorOnSecondaryContainer;
            case DELETE_SUBTITLE -> com.google.android.material.R.attr.colorOnErrorContainer;
            default -> com.google.android.material.R.attr.colorOnPrimaryContainer;
        };
        int iconRes = switch (task.kind()) {
            case TRANSLATE -> AppIcons.TRANSLATE;
            case DELETE_SUBTITLE -> AppIcons.DELETE;
            default -> AppIcons.FILE_VIDEO;
        };
        iconBox.setBackground(Views.rounded(context, MaterialColors.getColor(context, bgAttr, 0xFFEADDFF), 9));
        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(MaterialColors.getColor(context, fgAttr, colorPrimary()));
        iconBox.addView(icon, new LayoutParams(dp(context, 16), dp(context, 16)));
        LayoutParams boxLp = new LayoutParams(dp(context, 30), dp(context, 30));
        boxLp.setMarginStart(dp(context, 4));
        boxLp.setMarginEnd(dp(context, 10));
        row.addView(iconBox, boxLp);

        TextView name = label(14, checked ? colorOnSurface() : colorOnSurfaceVariant());
        name.setText(labelText);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = taskTypeBadge(context, task.kind(), task.targetLangTag(), task.bilingual());
        LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.setMarginStart(dp(context, 8));
        row.addView(badge, bLp);

        cb.setOnCheckedChangeListener((button, isChecked) -> {
            name.setTextColor(isChecked ? colorOnSurface() : colorOnSurfaceVariant());
            onToggle.accept(isChecked);
        });
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> cb.toggle());
        return row;
    }

    private TextView taskTypeBadge(Context context, TaskKind kind, String targetTag, boolean bilingual) {
        int bgAttr = switch (kind) {
            case TRANSLATE -> com.google.android.material.R.attr.colorSecondaryContainer;
            case DELETE_SUBTITLE -> com.google.android.material.R.attr.colorErrorContainer;
            default -> com.google.android.material.R.attr.colorPrimaryContainer;
        };
        int fgAttr = switch (kind) {
            case TRANSLATE -> com.google.android.material.R.attr.colorOnSecondaryContainer;
            case DELETE_SUBTITLE -> com.google.android.material.R.attr.colorOnErrorContainer;
            default -> com.google.android.material.R.attr.colorOnPrimaryContainer;
        };
        TextView badge = label(11, MaterialColors.getColor(context, fgAttr, colorOnSurface()));
        String text = switch (kind) {
            case TRANSCRIBE -> context.getString(R.string.file_task_transcribe);
            case DELETE_SUBTITLE -> context.getString(R.string.file_task_delete);
            case TRANSLATE -> {
                boolean hasTag = targetTag != null && !targetTag.isBlank();
                if (bilingual) {
                    yield hasTag ? context.getString(R.string.file_task_bilingual_lang, targetTag)
                            : context.getString(R.string.file_task_bilingual);
                }
                yield hasTag ? context.getString(R.string.file_task_translate_lang, targetTag)
                        : context.getString(R.string.file_task_translate);
            }
        };
        badge.setText(text);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setBackground(Views.rounded(context, MaterialColors.getColor(context, bgAttr, 0xFFE8DEF8), 8));
        badge.setPadding(dp(context, 7), dp(context, 2), dp(context, 7), dp(context, 2));
        return badge;
    }

    private static String shortName(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private LinearLayout buildCheckableFileRow(Context context, String labelText, String fullPath,
                                               boolean isSrt, boolean hasSiblingSrt, boolean checked,
                                               java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 48));
        row.setPadding(dp(context, 12), dp(context, 6), dp(context, 16), dp(context, 6));

        MaterialCheckBox cb = createActionCheckbox(context, colorPrimary());
        cb.setChecked(checked);
        cb.setContentDescription(fullPath);
        row.addView(cb);

        LinearLayout iconBox = new LinearLayout(context);
        iconBox.setGravity(Gravity.CENTER);
        int bgAttr = isSrt
                ? com.google.android.material.R.attr.colorSecondaryContainer
                : com.google.android.material.R.attr.colorPrimaryContainer;
        int fgAttr = isSrt
                ? com.google.android.material.R.attr.colorOnSecondaryContainer
                : com.google.android.material.R.attr.colorOnPrimaryContainer;
        iconBox.setBackground(Views.rounded(context, MaterialColors.getColor(context, bgAttr, 0xFFEADDFF), 9));
        ImageView icon = new ImageView(context);
        icon.setImageResource(isSrt ? R.drawable.ic_file_srt : R.drawable.ic_file_video);
        icon.setColorFilter(MaterialColors.getColor(context, fgAttr, colorPrimary()));
        iconBox.addView(icon, new LayoutParams(dp(context, 16), dp(context, 16)));
        LayoutParams boxLp = new LayoutParams(dp(context, 30), dp(context, 30));
        boxLp.setMarginStart(dp(context, 4));
        boxLp.setMarginEnd(dp(context, 10));
        row.addView(iconBox, boxLp);

        TextView name = label(14, checked ? colorOnSurface() : colorOnSurfaceVariant());
        name.setText(labelText);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (hasSiblingSrt) {
            TextView badge = label(11, MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorOnSecondaryContainer, colorOnSurface()));
            badge.setText(R.string.file_badge_has_srt);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setBackground(Views.rounded(context, MaterialColors.getColor(context,
                    com.google.android.material.R.attr.colorSecondaryContainer, 0xFFE8DEF8), 6));
            badge.setPadding(dp(context, 6), dp(context, 2), dp(context, 6), dp(context, 2));
            LayoutParams bLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.setMarginStart(dp(context, 8));
            row.addView(badge, bLp);
        }

        cb.setOnCheckedChangeListener((button, isChecked) -> {
            name.setTextColor(isChecked ? colorOnSurface() : colorOnSurfaceVariant());
            onToggle.accept(isChecked);
        });
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> cb.toggle());
        return row;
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
        chip.setTextColor(fg);
        Views.applyRoundedRipple(chip, bg, 16);
    }

    private MaterialCheckBox createActionCheckbox(Context context, int checkedColor) {
        MaterialCheckBox cb = new MaterialCheckBox(context);
        int unchecked = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutline, colorOnSurfaceVariant());
        cb.setButtonTintList(new ColorStateList(
                new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
                new int[] {checkedColor, unchecked}));
        cb.setMinimumWidth(dp(context, 40));
        cb.setMinimumHeight(dp(context, 40));
        return cb;
    }

    private LinearLayout actionRow(Context context, MaterialCheckBox cb, int iconRes, int iconTint,
                                   int titleRes, int titleColor, TextView trailingCount, TextView trailingChip) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 48));
        row.setPadding(dp(context, 12), dp(context, 4), dp(context, 16), dp(context, 4));
        row.addView(cb);

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(iconTint);
        LayoutParams iconLp = new LayoutParams(dp(context, 18), dp(context, 18));
        iconLp.setMarginStart(dp(context, 4));
        iconLp.setMarginEnd(dp(context, 10));
        row.addView(icon, iconLp);

        TextView title = label(15, titleColor);
        title.setText(titleRes);
        row.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (trailingCount != null) {
            row.addView(trailingCount);
        }
        if (trailingChip != null) {
            row.addView(trailingChip);
        }

        row.setClickable(true);
        row.setFocusable(true);
        Views.applyCardRowRipple(row, 0, 0);
        row.setOnClickListener(v -> {
            if (cb.isEnabled()) cb.toggle();
        });
        return row;
    }

    private void setActionRowEnabled(LinearLayout row, MaterialCheckBox cb, boolean enabled) {
        row.setEnabled(enabled);
        cb.setEnabled(enabled);
        row.setAlpha(enabled ? 1f : 0.42f);
    }

    private void applyQuickSelect(String mode) {
        Set<String> next = new LinkedHashSet<>();
        if ("all".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                next.add(task.id());
            }
        } else if ("transcribe".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                if (task.kind() == TaskKind.TRANSCRIBE) next.add(task.id());
            }
        } else if ("translate".equals(mode)) {
            for (TaskSpec task : plannedTasks) {
                if (task.kind() == TaskKind.TRANSLATE) {
                    next = FileSubtitleService.toggleTaskChecked(plannedTasks, next, task.id(), true);
                }
            }
        }
        actions.setCheckedTaskIds().accept(next);
    }

    private void emitOptions() {
        if (bindingActions) return;
        actions.setBatchOptions().accept(BatchOptions.DEFAULT
                .withRemoveSubtitles(canRemoveSubtitles && cbRemoveSrt.isChecked()));
    }

    private static Set<String> subtitleBaseSet(List<String> files) {
        Set<String> bases = new HashSet<>();
        for (String p : files) {
            if (FileSubtitleService.isSubtitleFile(p)) {
                bases.add(baseKey(p));
            }
        }
        return bases;
    }

    private static String baseKey(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        int slash = lower.lastIndexOf('/');
        return dot > slash ? lower.substring(0, dot) : lower;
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
            if (i > start) resultsList.addView(divider(36));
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

        if (result.step() == Step.PROCESSING) {
            CircularProgressIndicator spinner = new CircularProgressIndicator(context);
            spinner.setIndeterminate(true);
            spinner.setIndicatorSize(dp(context, 16));
            spinner.setTrackThickness(dp(context, 2));
            spinner.setTrackCornerRadius(dp(context, 2));
            spinner.setIndicatorColor(colorPrimary());
            spinner.setTrackColor(colorTrack());
            LayoutParams spinParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            spinParams.rightMargin = dp(context, 10);
            row.addView(spinner, spinParams);
        } else {
            View dot = new View(context);
            int dotSize = dp(context, result.step() == Step.WAITING ? 8 : 9);
            int dotColor = switch (result.step()) {
                case EXPORTED -> colorPrimary();
                case FAILED -> colorError();
                default -> colorTrack();
            };
            dot.setBackground(Views.rounded(context, dotColor, 9));
            LayoutParams dotParams = new LayoutParams(dotSize, dotSize);
            dotParams.leftMargin = dp(context, 4);
            dotParams.rightMargin = dp(context, 14);
            row.addView(dot, dotParams);
        }

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(VERTICAL);

        LinearLayout titleLine = new LinearLayout(context);
        titleLine.setOrientation(HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView typePill = taskTypeBadge(context, result.kind(), result.targetLangTag(), result.bilingual());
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
        if (result.step() == Step.PROCESSING) badge.setTypeface(null, Typeface.BOLD);
        LayoutParams badgeParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeParams.leftMargin = dp(context, 12);
        row.addView(badge, badgeParams);

        if (result.step() == Step.PROCESSING) {
            MorphingLoadingView rowMorph = new MorphingLoadingView(context);
            rowMorph.setActive(true, colorPrimary());
            LayoutParams rmLp = new LayoutParams(dp(context, 14), dp(context, 14));
            rmLp.setMarginStart(dp(context, 6));
            row.addView(rowMorph, rmLp);
        }

        return row;
    }

    private void showErrorDetailDialog(Result result) {
        Context context = getContext();
        String taskLabel = switch (result.kind()) {
            case TRANSLATE -> context.getString(R.string.file_task_translate);
            case DELETE_SUBTITLE -> context.getString(R.string.file_task_delete);
            default -> context.getString(R.string.file_task_transcribe);
        };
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
        if (messageRes == R.string.file_srt_needs_llm
                || messageRes == R.string.file_subtitles_need_translation) {
            return new NoticeStyle(AppIcons.TRANSLATE, false, NoticeTone.ACCENT);
        }
        if (messageRes == R.string.file_subtitles_need_action) {
            return new NoticeStyle(AppIcons.FILE_SRT, false, NoticeTone.ACCENT);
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
                || messageRes == R.string.file_remove_failed
                || messageRes == R.string.model_failed
                || messageRes == R.string.model_no_space;
    }

    /** Prominent half-width hero card with 44dp tonal icon badge, optional completion check, 16sp bold title, and 13sp value. */
    private MaterialCardView heroConfigCard(int iconRes, int titleRes, ImageView iconView,
                                            TextView titleView, TextView valueView, ImageView checkView,
                                            boolean isStart, Runnable onClick) {
        Context context = getContext();
        MaterialCardView card = AppCards.hero(context, AppCards.RADIUS_HERO_SUB,
                com.google.android.material.R.attr.colorSecondaryContainer, true);
        card.setOnClickListener(view -> onClick.run());

        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.TOP);
        cell.setMinimumHeight(dp(context, 140));
        cell.setPaddingRelative(
                dp(context, isStart ? 16 : 22), dp(context, 16),
                dp(context, isStart ? 22 : 16), dp(context, 16));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.TOP);

        iconView.setImageResource(iconRes);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int iconPad = dp(context, 10);
        iconView.setPadding(iconPad, iconPad, iconPad, iconPad);
        iconView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        topRow.addView(iconView, new LayoutParams(dp(context, 44), dp(context, 44)));

        topRow.addView(new View(context), new LayoutParams(0, 1, 1f));

        checkView.setImageResource(R.drawable.ic_state_check);
        checkView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        checkView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        checkView.setVisibility(View.GONE);
        topRow.addView(checkView, new LayoutParams(dp(context, 18), dp(context, 18)));

        cell.addView(topRow, matchWrap());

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
     * Symmetric Material You state styling for required Input / Output hero cards:
     * unselected -> soft secondaryContainer; selected -> lit primaryContainer + solid primary icon + check badge.
     */
    private void styleHeroFlowCard(MaterialCardView card, ImageView iconView, TextView titleView,
                                   TextView valueView, ImageView checkView, boolean enabled, boolean selected) {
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
            valueFg = androidx.core.graphics.ColorUtils.setAlphaComponent(titleFg, 204);
        } else {
            cardBg = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondaryContainer, Color.LTGRAY);
            int onSec = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSecondaryContainer, colorOnSurface());
            iconBg = androidx.core.graphics.ColorUtils.blendARGB(cardBg, onSec, 0.12f);
            iconFg = onSec;
            titleFg = onSec;
            valueFg = androidx.core.graphics.ColorUtils.setAlphaComponent(onSec, 204);
        }
        UiMotion.animateCardColor(card, cardBg);
        UiMotion.animateRoundedColor(iconView, iconBg, 14);
        iconView.setColorFilter(iconFg);
        titleView.setTextColor(titleFg);
        valueView.setTextColor(valueFg);
        checkView.setColorFilter(colorPrimary());
        UiMotion.animateInlineVisibility(checkView, enabled && selected);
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

        final boolean[] expanded = { false };
        header.setOnClickListener(view -> {
            expanded[0] = !expanded[0];
            boolean expanding = expanded[0];
            if (expanding) {
                Views.updateCardRowRipple(header, 20, 0);
            }
            UiMotion.animateExpandCollapse(answers, expanding, chevron,
                    () -> Views.updateCardRowRipple(header, 20, 20));
            header.setContentDescription(context.getString(
                    expanding ? R.string.file_faq_hide : R.string.file_faq_show));
            ViewCompat.setStateDescription(header, context.getString(
                    expanding ? R.string.file_faq_hide : R.string.file_faq_show));
            if (expanding) {
                card.postDelayed(() -> {
                    if (expanded[0]) scrollFaqIntoView(card);
                }, 260L);
            }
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

    private TextView batchChip(int bgAttr, int fgAttr) {
        Context context = getContext();
        TextView chip = new TextView(context);
        chip.setTextSize(12);
        chip.setTextColor(MaterialColors.getColor(context, fgAttr, Color.BLACK));
        chip.setFontFeatureSettings("tnum");
        chip.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3));
        chip.setBackground(Views.rounded(context,
                MaterialColors.getColor(context, bgAttr, Color.LTGRAY), 8));
        return chip;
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
            UiMotion.beginExpand(pathSummaryCard);
            boolean expanded;
            if (isInput) {
                inputPathExpanded = !inputPathExpanded;
                expanded = inputPathExpanded;
            } else {
                outputPathExpanded = !outputPathExpanded;
                expanded = outputPathExpanded;
            }
            valueView.setSingleLine(!expanded);
            valueView.setEllipsize(expanded ? null : TextUtils.TruncateAt.MIDDLE);
            chevron.animate().rotation(expanded ? 270f : 90f).setDuration(180L).start();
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
