package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.offlinecaptions.R;
import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.State;
import org.offlinecaptions.files.FileSubtitleService.Step;

import java.util.Collections;
import java.util.List;

@SuppressLint("ViewConstructor") // Created with the file actions in code.
final class FileSubtitlePage extends LinearLayout {
    private static final int PREVIEW_ROWS = 6;

    private final MainScreen.FileActions actions;
    private final Runnable onModel;

    // Hero summary card (shown in Active / Resumable / Completed)
    private final MaterialCardView summaryCard;
    private final TextView summaryPrimary;
    private final TextView summaryFraction;
    private final TextView summaryEta;
    private final SegmentedProgressBar segmentedBar;
    private final LinearProgressIndicator indeterminateBar;
    private final TextView summarySubtitle;

    // Grouped configuration card (Idle / Ready)
    private final MaterialCardView configCard;
    private final LinearLayout sourceRow;
    private final TextView sourceValue;
    private final LinearLayout folderRow;
    private final TextView folderValue;
    private final View modelDivider;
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
    private final TextView scanStatus;
    private final TextView message;
    private final TextView liveNotice;
    private final MaterialButton stopLive;

    // Selected file preview (Ready)
    private final TextView selectionHeading;
    private final MaterialCardView selectionCard;
    private final LinearLayout selectionList;
    private final TextView selectionMore;

    // Queue / Results card (Active / Resumable / Completed)
    private final TextView resultsHeading;
    private final MaterialCardView resultsCard;
    private final LinearLayout resultsList;
    private final TextView resultsMore;

    // Footer hint & FAQ
    private final TextView backgroundHint;
    private final MaterialCardView faqCard;

    // Sticky footer actions
    private final LinearLayout footer;
    private final MaterialButton generate;
    private final MaterialButton cancel;
    private final MaterialButton discard;

    private boolean pauseBased;
    private List<String> selectedFiles = Collections.emptyList();
    private List<Result> renderedResults = Collections.emptyList();
    private boolean renderedResumable;
    private boolean renderedActive;
    private int lastStage = -1;
    private LinearLayout chipsRow;
    private TextView chipDone;
    private TextView chipFailed;
    private TextView chipWaiting;
    private boolean inputPathExpanded;
    private boolean outputPathExpanded;

    FileSubtitlePage(Context context, MainScreen.FileActions actions, Runnable onModel, Runnable onOptions) {
        super(context);
        this.actions = actions;
        this.onModel = onModel;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        TextView heading = label(28, colorOnSurface());
        heading.setText(R.string.tab_files);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        add(heading, 0);

        // ── Summary / Progress Card (Active / Resumable / Completed) ─────────
        summaryCard = containerCard(20);
        LinearLayout summaryBody = new LinearLayout(context);
        summaryBody.setOrientation(VERTICAL);
        int cardPad = dp(context, 18);
        summaryBody.setPadding(cardPad, dp(context, 16), cardPad, dp(context, 16));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        summaryPrimary = label(28, colorOnSurface());
        summaryPrimary.setFontFeatureSettings("tnum");
        summaryPrimary.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        topRow.addView(summaryPrimary, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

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

        chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(HORIZONTAL);
        chipsRow.setVisibility(View.GONE);
        chipDone = batchChip(com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer);
        chipFailed = batchChip(com.google.android.material.R.attr.colorErrorContainer,
                com.google.android.material.R.attr.colorOnErrorContainer);
        chipWaiting = batchChip(com.google.android.material.R.attr.colorSurfaceContainerHighest,
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        LayoutParams chipLp1 = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp1.setMarginEnd(dp(context, 6));
        chipsRow.addView(chipDone, chipLp1);
        LayoutParams chipLp2 = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp2.setMarginEnd(dp(context, 6));
        chipsRow.addView(chipFailed, chipLp2);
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

        summaryCard.addView(summaryBody);
        summaryCard.setVisibility(View.GONE);
        add(summaryCard, 16);

        // ── Grouped Configuration Card (Idle / Ready / Completed) ────────────
        configCard = containerCard(20);
        LinearLayout configBody = new LinearLayout(context);
        configBody.setOrientation(VERTICAL);

        sourceValue = label(13, colorOnSurfaceVariant());
        sourceRow = configRow(R.drawable.ic_tab_files, R.string.file_source, sourceValue, this::showSourcePicker);
        sourceRow.setId(R.id.file_input_folder);
        Views.applyCardRowRipple(sourceRow, 20, 0);
        configBody.addView(sourceRow, matchWrap());
        configBody.addView(divider(16));

        folderValue = label(13, colorOnSurfaceVariant());
        folderRow = configRow(R.drawable.ic_action_folder, R.string.file_folder, folderValue, actions.pickOutputFolder());
        folderRow.setId(R.id.file_destination);
        Views.applyCardRowRipple(folderRow, 0, 0);
        configBody.addView(folderRow, matchWrap());
        modelDivider = divider(16);
        configBody.addView(modelDivider);

        modelValueView = label(13, colorOnSurfaceVariant());
        modelRow = configRow(R.drawable.ic_tab_plugins, R.string.current_model, modelValueView, onModel);
        modelRow.setId(R.id.file_model);
        Views.applyCardRowRipple(modelRow, 0, 20);
        configBody.addView(modelRow, matchWrap());

        configCard.addView(configBody);
        add(configCard, 16);

        options = new StatusCard(context, R.string.file_settings_entry, R.drawable.ic_action_style, onOptions);
        add(options, 12);

        // ── Compact Read-Only Path Summary (Active / Resumable) ──────────────
        pathSummaryCard = containerCard(20);
        LinearLayout pathBody = new LinearLayout(context);
        pathBody.setOrientation(VERTICAL);
        pathBody.setPadding(dp(context, 16), dp(context, 6), dp(context, 16), dp(context, 6));

        pathInputValue = label(13, colorOnSurface());
        pathBody.addView(expandableKvRow(R.string.file_input_short, pathInputValue, true), matchWrap());
        pathBody.addView(divider(0));

        pathOutputValue = label(13, colorOnSurface());
        pathBody.addView(expandableKvRow(R.string.file_output_short, pathOutputValue, false), matchWrap());

        pathModelDivider = divider(0);
        pathBody.addView(pathModelDivider);
        pathModelValue = label(13, colorOnSurface());
        pathModelRow = kvRow(R.string.file_model_short, pathModelValue);
        pathBody.addView(pathModelRow, matchWrap());

        pathSummaryCard.addView(pathBody);
        pathSummaryCard.setVisibility(View.GONE);
        add(pathSummaryCard, 12);

        // ── Status / Scan / Live Notice ──────────────────────────────────────
        scanStatus = label(13, colorOnSurfaceVariant());
        scanStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        scanStatus.setVisibility(View.GONE);
        add(scanStatus, 10);

        message = label(13, colorOnSurfaceVariant());
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setVisibility(View.GONE);
        add(message, 10);

        liveNotice = label(13, colorOnSurfaceVariant());
        liveNotice.setText(R.string.file_stop_live);
        liveNotice.setVisibility(View.GONE);
        add(liveNotice, 12);

        stopLive = secondaryButton(R.string.stop, actions.stopLive());
        stopLive.setVisibility(View.GONE);
        add(stopLive, 6);

        // ── Selected Files Preview Card (Ready) ──────────────────────────────
        selectionHeading = sectionHeading();
        selectionHeading.setVisibility(View.GONE);
        add(selectionHeading, 20);

        selectionCard = containerCard(20);
        selectionList = new LinearLayout(context);
        selectionList.setOrientation(VERTICAL);
        selectionMore = label(13, colorPrimary());
        selectionMore.setGravity(Gravity.CENTER);
        selectionMore.setTypeface(null, Typeface.BOLD);
        selectionMore.setMinimumHeight(dp(context, 44));
        selectionMore.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10));
        selectionMore.setClickable(true);
        selectionMore.setFocusable(true);
        Views.applyCardRowRipple(selectionMore, 0, 20);
        selectionMore.setOnClickListener(view -> showSelection());
        LinearLayout selWrap = new LinearLayout(context);
        selWrap.setOrientation(VERTICAL);
        selWrap.addView(selectionList, matchWrap());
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

        backgroundHint = label(13, colorOnSurfaceVariant());
        backgroundHint.setGravity(Gravity.CENTER_HORIZONTAL);
        backgroundHint.setVisibility(View.GONE);
        add(backgroundHint, 16);

        faqCard = buildFileQuestions();
        add(faqCard, 16);

        // ── Sticky Action Footer ─────────────────────────────────────────────
        footer = new LinearLayout(context);
        footer.setOrientation(VERTICAL);
        footer.setPadding(padding, dp(context, 6), padding, dp(context, 10));

        generate = primaryButton(R.string.file_generate, actions.generate());
        generate.setId(R.id.file_generate_action);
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
        new MaterialAlertDialogBuilder(context).setTitle(R.string.file_source)
                .setItems(new CharSequence[] {
                        context.getText(R.string.file_pick),
                        context.getText(R.string.file_input_folder),
                        context.getText(R.string.file_pick_srt)
                }, (dialog, which) -> {
                    if (which == 0) actions.pickFiles().run();
                    else if (which == 1) actions.pickInputFolder().run();
                    else actions.pickSubtitles().run();
                }).show();
    }

    private void showSelection() {
        Context context = getContext();
        BottomSheetDialog sheet = new BottomSheetDialog(context);
        LinearLayout root = createSheetRoot(context, selectionTitle());

        NestedScrollView scroll = new NestedScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 24));
        for (int i = 0; i < selectedFiles.size(); i++) {
            if (i > 0) list.addView(divider(40));
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(context, 8), dp(context, 12), dp(context, 8), dp(context, 12));

            TextView idx = label(13, colorOnSurfaceVariant());
            idx.setText(String.valueOf(i + 1));
            idx.setFontFeatureSettings("tnum");
            idx.setMinWidth(dp(context, 24));
            idx.setGravity(Gravity.CENTER_HORIZONTAL);
            LayoutParams idxLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            idxLp.rightMargin = dp(context, 10);
            row.addView(idx, idxLp);

            TextView item = label(15, colorOnSurface());
            item.setText(selectedFiles.get(i));
            item.setSingleLine(true);
            item.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(item, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            list.addView(row, matchWrap());
        }
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxH = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.65f);
        root.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));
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

        BottomSheetDialog sheet = new BottomSheetDialog(context);
        LinearLayout root = createSheetRoot(context, context.getString(
                activeNow || resumableNow ? R.string.file_queue_title : R.string.file_results_title,
                snapshot.size()));

        HorizontalScrollView filterScroll = new HorizontalScrollView(context);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 12));
        LinearLayout filterRow = new LinearLayout(context);
        filterRow.setOrientation(HORIZONTAL);
        filterScroll.addView(filterRow);
        root.addView(filterScroll, matchWrap());

        NestedScrollView scroll = new NestedScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        list.setPadding(dp(context, 8), 0, dp(context, 8), dp(context, 24));
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxH = Math.round(context.getResources().getDisplayMetrics().heightPixels * 0.65f);
        root.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        final int[] selectedFilter = {0}; // 0=All, 1=Done, 2=Failed, 3=Waiting
        List<TextView> chips = new java.util.ArrayList<>();
        Runnable populate = () -> {
            UiMotion.beginTransition(list);
            list.removeAllViews();
            int filter = selectedFilter[0];
            int shown = 0;
            for (int i = 0; i < snapshot.size(); i++) {
                Result r = snapshot.get(i);
                boolean match = filter == 0
                        || (filter == 1 && r.step() == Step.EXPORTED)
                        || (filter == 2 && r.step() == Step.FAILED)
                        || (filter == 3 && (r.step() == Step.WAITING || r.step() == Step.PROCESSING));
                if (!match) continue;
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

    View footer() {
        return footer;
    }

    void render(List<String> files, String source, String destination, State batch, boolean canGenerate,
                boolean liveRunning, int scanMessage, CharSequence modelValue) {
        Context context = getContext();
        selectedFiles = files;

        boolean active = batch.active();
        boolean resumable = batch.resumable();
        boolean completed = !active && !resumable && !batch.results().isEmpty();
        int stage = active ? 2 : resumable ? 3 : completed ? 4 : (!files.isEmpty() ? 1 : 0);
        if (lastStage != -1 && lastStage != stage) {
            UiMotion.beginTransition(this);
        }
        lastStage = stage;

        // Fallback to saved destination when activity was recreated right after completion.
        String effectiveSource = !source.isEmpty() ? source
                : !batch.sourceName().isEmpty() ? batch.sourceName() : "";
        String effectiveDest = !destination.isEmpty() ? destination
                : !batch.destinationName().isEmpty() ? batch.destinationName() : "";

        String sourceDisplay = !effectiveSource.isEmpty()
                ? (!files.isEmpty() ? context.getString(R.string.label_and_value, effectiveSource, selectionTitle()) : effectiveSource)
                : (!files.isEmpty() ? selectionTitle() : context.getString(R.string.file_choose_source));
        String destDisplay = effectiveDest.isEmpty()
                ? context.getString(R.string.file_pick_folder) : effectiveDest;

        // 1. Update configuration card values (Idle / Ready / Completed)
        sourceValue.setText(sourceDisplay);
        folderValue.setText(destDisplay);
        modelValueView.setText(modelValue);
        boolean srtOnly = !active && !resumable && !files.isEmpty()
                && files.stream().allMatch(FileSubtitleService::isSubtitleFile);
        modelDivider.setVisibility(srtOnly ? View.GONE : View.VISIBLE);
        modelRow.setVisibility(srtOnly ? View.GONE : View.VISIBLE);
        Views.applyCardRowRipple(folderRow, 0, srtOnly ? 20 : 0);

        boolean editable = !active && !resumable;
        sourceRow.setEnabled(editable);
        folderRow.setEnabled(editable);
        modelRow.setEnabled(editable);
        configCard.setVisibility(active || resumable ? View.GONE : View.VISIBLE);
        options.setVisibility(active || resumable ? View.GONE : View.VISIBLE);
        faqCard.setVisibility(active || resumable ? View.GONE : View.VISIBLE);

        // 2. Compact read-only path summary card (Active / Resumable)
        pathSummaryCard.setVisibility(active || resumable ? View.VISIBLE : View.GONE);
        if (active || resumable) {
            pathInputValue.setText(!effectiveSource.isEmpty()
                    ? (!files.isEmpty() ? context.getString(R.string.label_and_value, effectiveSource, selectionTitle()) : effectiveSource)
                    : (!batch.results().isEmpty()
                    ? getResources().getQuantityString(R.plurals.file_count, batch.results().size(), batch.results().size())
                    : context.getString(R.string.file_choose_source)));
            pathOutputValue.setText(effectiveDest.isEmpty()
                    ? context.getString(R.string.file_folder_selected) : effectiveDest);
            boolean showModel = resumable && modelValue != null && modelValue.length() > 0;
            pathModelDivider.setVisibility(showModel ? View.VISIBLE : View.GONE);
            pathModelRow.setVisibility(showModel ? View.VISIBLE : View.GONE);
            if (showModel) pathModelValue.setText(modelValue);
        }

        // 3. Summary / Progress Hero Card
        summaryCard.setVisibility(active || resumable || completed ? View.VISIBLE : View.GONE);
        if (active) {
            renderActiveSummary(batch);
        } else if (resumable) {
            renderPausedSummary(batch);
        } else if (completed) {
            renderCompletedSummary(batch, effectiveDest);
        }

        // 4. Inline status & scan messages
        scanStatus.setVisibility(!active && !resumable && scanMessage != 0 ? View.VISIBLE : View.GONE);
        if (scanMessage != 0) scanStatus.setText(scanMessage);

        boolean hideRedundantMessage = batch.message() == 0
                || (resumable && batch.message() == R.string.file_resume_ready)
                || (active && batch.cancelling() && (batch.message() == R.string.file_pausing
                || batch.message() == R.string.file_cancelling));
        boolean showSrtHint = srtOnly && !canGenerate && !destination.isEmpty() && !liveRunning;
        if (showSrtHint) {
            message.setVisibility(View.VISIBLE);
            message.setText(R.string.file_srt_needs_llm);
        } else {
            message.setVisibility(hideRedundantMessage ? View.GONE : View.VISIBLE);
            if (!hideRedundantMessage) message.setText(batch.message());
        }

        liveNotice.setVisibility(liveRunning && !active ? View.VISIBLE : View.GONE);
        stopLive.setVisibility(liveNotice.getVisibility());

        // 5. Selected files preview (Ready state only)
        boolean showSelection = !active && !resumable && !completed && !files.isEmpty();
        selectionHeading.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        selectionCard.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        if (showSelection) {
            selectionHeading.setText(context.getString(R.string.file_selected_title, files.size()));
            renderSelectionRows(files);
        }

        // 6. Queue / Results Card (Active / Resumable / Completed)
        boolean showResults = (active || resumable || completed) && !batch.results().isEmpty();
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

        // 7. Background note (Active only)
        boolean showBgHint = active && !batch.cancelling();
        backgroundHint.setVisibility(showBgHint ? View.VISIBLE : View.GONE);
        if (showBgHint) {
            backgroundHint.setText(FileSubtitleService.supportsResume()
                    ? R.string.file_background : R.string.file_background_no_resume);
        }

        // 8. Sticky footer buttons
        generate.setVisibility(active ? View.GONE : View.VISIBLE);
        generate.setEnabled(canGenerate);
        generate.setText(resumable ? R.string.file_resume
                : srtOnly ? R.string.file_translate_action : R.string.file_generate);

        cancel.setVisibility(active ? View.VISIBLE : View.GONE);
        cancel.setText(batch.cancelling() ? R.string.file_pausing
                : FileSubtitleService.supportsResume() ? R.string.file_pause : R.string.file_cancel);
        cancel.setEnabled(!batch.cancelling());

        discard.setVisibility(resumable ? View.VISIBLE : View.GONE);
    }

    private void renderActiveSummary(State batch) {
        Context context = getContext();
        int total = batch.results().size();
        long done = countDone(batch.results());
        boolean known = batch.percent() >= 0;

        summaryPrimary.setTextSize(28);
        summaryPrimary.setText(known ? batch.percent() + "%" : context.getString(R.string.file_batch_count, done, total));
        summaryFraction.setText(context.getString(R.string.file_batch_count, done, total));
        summaryEta.setVisibility(View.VISIBLE);
        summaryEta.setText(batch.cancelling()
                ? context.getString(FileSubtitleService.supportsResume() ? R.string.file_pausing : R.string.file_cancelling)
                : batch.etaSeconds() > 0
                ? context.getString(R.string.file_eta, DateUtils.formatElapsedTime(batch.etaSeconds()))
                : context.getString(R.string.file_eta_estimating));

        if (known || total > 0) {
            indeterminateBar.setVisibility(View.GONE);
            segmentedBar.setVisibility(View.VISIBLE);
            segmentedBar.setSegments(batch.results(), batch.percent(), colorPrimary(), colorPrimary(), colorError(), colorTrack());
        } else {
            segmentedBar.setVisibility(View.GONE);
            indeterminateBar.setVisibility(View.VISIBLE);
        }

        long exported = batch.results().stream().filter(r -> r.step() == Step.EXPORTED).count();
        long failed = batch.results().stream().filter(r -> r.step() == Step.FAILED).count();
        long waiting = batch.results().stream().filter(r -> r.step() == Step.WAITING).count();
        if (total > 12) {
            chipsRow.setVisibility(View.VISIBLE);
            chipDone.setText(context.getString(R.string.file_chip_done, exported));
            chipFailed.setVisibility(failed > 0 ? View.VISIBLE : View.GONE);
            if (failed > 0) chipFailed.setText(context.getString(R.string.file_chip_failed, failed));
            chipWaiting.setText(context.getString(R.string.file_chip_waiting, waiting));
            summaryFraction.setText(context.getString(R.string.file_batch_total_videos, total));
        } else {
            chipsRow.setVisibility(View.GONE);
        }
        int currentIdx = currentProcessingIndex(batch.results());
        summarySubtitle.setVisibility(View.VISIBLE);
        if (currentIdx >= 0) {
            String currentName = batch.results().get(currentIdx).name();
            summarySubtitle.setText(total > 12
                    ? context.getString(R.string.file_processing_nth, currentIdx + 1, currentName)
                    : context.getString(R.string.file_processing_item, currentName));
        } else {
            summarySubtitle.setText(context.getString(R.string.status_preparing));
        }
    }

    private void renderPausedSummary(State batch) {
        Context context = getContext();
        int total = batch.results().size();
        long done = batch.results().stream().filter(r -> r.step() == Step.EXPORTED).count();

        summaryPrimary.setTextSize(22);
        chipsRow.setVisibility(View.GONE);
        summaryPrimary.setText(R.string.file_state_paused);
        summaryFraction.setText(context.getString(R.string.file_summary_done, done, total));
        summaryEta.setVisibility(View.GONE);

        indeterminateBar.setVisibility(View.GONE);
        segmentedBar.setVisibility(View.VISIBLE);
        segmentedBar.setSegments(batch.results(), -1, colorPrimary(), colorPrimary(), colorError(), colorTrack());

        summarySubtitle.setVisibility(View.VISIBLE);
        summarySubtitle.setText(R.string.file_resume_ready);
    }

    private void renderCompletedSummary(State batch, String destination) {
        Context context = getContext();
        long succeeded = batch.results().stream().filter(r -> r.step() == Step.EXPORTED).count();
        long failed = batch.results().stream().filter(r -> r.step() == Step.FAILED).count();

        summaryPrimary.setTextSize(22);
        chipsRow.setVisibility(View.GONE);
        summaryPrimary.setText(R.string.file_state_finished);
        summaryFraction.setText(failed > 0
                ? context.getString(R.string.file_summary_outcome_fail, succeeded, failed)
                : context.getString(R.string.file_summary_outcome_ok, succeeded));
        summaryEta.setVisibility(View.GONE);

        indeterminateBar.setVisibility(View.GONE);
        segmentedBar.setVisibility(View.VISIBLE);
        segmentedBar.setSegments(batch.results(), -1, colorPrimary(), colorPrimary(), colorError(), colorTrack());

        summarySubtitle.setVisibility(destination.isEmpty() ? View.GONE : View.VISIBLE);
        if (!destination.isEmpty()) {
            summarySubtitle.setText(context.getString(R.string.file_saved_to_folder, destination));
        }
    }

    private void renderSelectionRows(List<String> files) {
        Context context = getContext();
        selectionList.removeAllViews();
        int shown = Math.min(files.size(), PREVIEW_ROWS);
        for (int i = 0; i < shown; i++) {
            if (i > 0) selectionList.addView(divider(16));
            TextView item = label(15, colorOnSurface());
            item.setText(files.get(i));
            item.setSingleLine(true);
            item.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            item.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
            selectionList.addView(item, matchWrap());
        }
        boolean hasMore = files.size() > PREVIEW_ROWS;
        selectionMore.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        if (hasMore) {
            selectionList.addView(divider(16));
            selectionMore.setText(context.getString(R.string.file_view_all_count, files.size()));
        }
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
        TextView name = label(15, result.step() == Step.WAITING ? colorOnSurfaceVariant() : colorOnSurface());
        name.setText(indexOneBased > 0 ? indexOneBased + ". " + result.name() : result.name());
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        if (result.step() == Step.PROCESSING) {
            name.setTypeface(null, Typeface.BOLD);
        }
        textCol.addView(name, matchWrap());

        if (result.step() == Step.FAILED) {
            TextView reason = label(13, colorError());
            reason.setText(result.message() == 0 ? R.string.file_failed : result.message());
            textCol.addView(reason, matchWrap());
        }
        row.addView(textCol, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView badge = label(13, switch (result.step()) {
            case EXPORTED -> colorPrimary();
            case PROCESSING -> colorPrimary();
            case FAILED -> colorError();
            default -> colorOnSurfaceVariant();
        });
        badge.setText(switch (result.step()) {
            case EXPORTED -> (!active && !resumable) ? ".srt" : context.getString(R.string.file_state_done_short);
            case PROCESSING -> context.getString(R.string.file_state_running_short);
            case FAILED -> context.getString(R.string.file_state_failed_short);
            case CANCELLED -> context.getString(R.string.file_state_cancelled_short);
            case WAITING -> context.getString(resumable ? R.string.file_state_resume_short : R.string.file_state_waiting_short);
        });
        if (result.step() == Step.PROCESSING) badge.setTypeface(null, Typeface.BOLD);
        LayoutParams badgeParams = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeParams.leftMargin = dp(context, 12);
        row.addView(badge, badgeParams);

        return row;
    }

    private LinearLayout configRow(int iconRes, int titleRes, TextView valueView, Runnable onClick) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, 60));
        row.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(view -> onClick.run());

        ImageView icon = new ImageView(context);
        icon.setImageResource(iconRes);
        icon.setColorFilter(colorOnSurfaceVariant());
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams iconParams = new LayoutParams(dp(context, 22), dp(context, 22));
        iconParams.rightMargin = dp(context, 14);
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
        LayoutParams chevParams = new LayoutParams(dp(context, 22), dp(context, 22));
        chevParams.leftMargin = dp(context, 8);
        row.addView(chevron, chevParams);
        return row;
    }

    private LinearLayout kvRow(int keyRes, TextView valueView) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(context, 10), 0, dp(context, 10));
        TextView key = label(13, colorOnSurfaceVariant());
        key.setText(keyRes);
        LayoutParams keyParams = new LayoutParams(dp(context, 48), ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(key, keyParams);
        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(valueView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private MaterialCardView buildFileQuestions() {
        Context context = getContext();
        MaterialCardView card = containerCard(20);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(VERTICAL);

        LinearLayout answers = new LinearLayout(context);
        answers.setOrientation(VERTICAL);
        answers.setPadding(dp(context, 16), dp(context, 4), dp(context, 16), dp(context, 16));
        answers.setVisibility(View.GONE);
        Views.addQaItem(answers, R.drawable.ic_tab_captions, R.string.file_faq_audio_track,
                R.string.file_faq_audio_track_answer, true);
        Views.addQaItem(answers, R.drawable.ic_state_time, R.string.file_faq_lock_screen,
                R.string.file_faq_lock_screen_answer, false);
        Views.addQaItem(answers, R.drawable.ic_action_folder, R.string.file_faq_resume,
                R.string.file_faq_resume_answer, false);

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
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(colorOnSurfaceVariant());
        chevron.setRotation(90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LayoutParams(dp(context, 22), dp(context, 22)));

        header.setOnClickListener(view -> {
            UiMotion.beginExpand(container);
            boolean expanding = answers.getVisibility() != View.VISIBLE;
            answers.setVisibility(expanding ? View.VISIBLE : View.GONE);
            Views.applyCardRowRipple(header, 20, expanding ? 0 : 20);
            chevron.animate().rotation(expanding ? 270f : 90f).setDuration(180).start();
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

    private long countDone(List<Result> list) {
        return list.stream().filter(r -> r.step() == Step.EXPORTED || r.step() == Step.FAILED).count();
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
        row.setPadding(dp(context, 6), dp(context, 8), dp(context, 6), dp(context, 8));
        row.setClickable(true);
        row.setFocusable(true);
        Views.applyPillRipple(row, 10);

        TextView key = label(13, colorOnSurfaceVariant());
        key.setText(keyRes);
        row.addView(key, new LayoutParams(dp(context, 48), ViewGroup.LayoutParams.WRAP_CONTENT));

        valueView.setSingleLine(true);
        valueView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(valueView, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(colorOnSurfaceVariant());
        chevron.setRotation(90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams chevLp = new LayoutParams(dp(context, 18), dp(context, 18));
        chevLp.leftMargin = dp(context, 6);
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
        Context context = getContext();
        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceContainer, Color.TRANSPARENT));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setRadius(dp(context, radiusDp));
        return card;
    }

    private MaterialDivider divider(int insetStartDp) {
        MaterialDivider d = new MaterialDivider(getContext());
        d.setDividerThickness(dp(getContext(), 1));
        if (insetStartDp > 0) {
            d.setDividerInsetStart(dp(getContext(), insetStartDp));
            d.setDividerInsetEnd(dp(getContext(), 16));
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
