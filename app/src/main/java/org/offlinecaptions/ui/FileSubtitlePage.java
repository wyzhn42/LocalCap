package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import org.offlinecaptions.R;
import org.offlinecaptions.files.FileSubtitleService.Result;
import org.offlinecaptions.files.FileSubtitleService.State;
import org.offlinecaptions.files.FileSubtitleService.Step;

import java.util.Collections;
import java.util.List;

@SuppressLint("ViewConstructor") // Created with the file actions in code.
final class FileSubtitlePage extends LinearLayout {
    private static final int PREVIEW_ROWS = 8;
    private final StatusCard inputFolder;
    private final MaterialButton pickFiles;
    private final StatusCard folder;
    private final MaterialButton generate;
    private final MaterialButton cancel;
    private final TextView message;
    private final TextView scanStatus;
    private final TextView selection;
    private final MaterialButton seeSelection;
    private final LinearLayout results;
    private final MaterialButton seeResults;
    private final LinearProgressIndicator progress;
    private List<String> selectedFiles = Collections.emptyList();
    private List<Result> renderedResults = Collections.emptyList();
    private int renderedProgress = -1;

    FileSubtitlePage(Context context, MainScreen.FileActions actions) {
        super(context);
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);
        TextView heading = label(28);
        heading.setText(R.string.tab_files);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        add(heading, 0);

        inputFolder = new StatusCard(context, R.string.file_input_folder, actions.pickInputFolder());
        inputFolder.setId(R.id.file_input_folder);
        add(inputFolder, 16);
        pickFiles = secondaryButton(R.string.file_pick, actions.pickFiles());
        pickFiles.setId(R.id.file_pick);
        add(pickFiles, 4);
        scanStatus = label(14);
        scanStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(scanStatus, 6);
        selection = label(14);
        add(selection, 6);
        seeSelection = secondaryButton(R.string.file_show_all, this::showSelection);
        add(seeSelection, 0);
        folder = new StatusCard(context, R.string.file_folder, actions.pickOutputFolder());
        folder.setId(R.id.file_destination);
        add(folder, 8);
        generate = button(R.string.file_generate, actions.generate());
        generate.setId(R.id.file_generate_action);
        add(generate, 12);
        cancel = button(R.string.file_cancel, actions.cancel());
        add(cancel, 8);

        message = label(14);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(message, 8);
        progress = new LinearProgressIndicator(context);
        add(progress, 8);
        results = new LinearLayout(context);
        results.setOrientation(VERTICAL);
        add(results, 8);
        seeResults = secondaryButton(R.string.file_show_results, () -> new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.file_show_results)
                .setItems(renderedResults.stream().map(this::resultText).toArray(String[]::new), null)
                .setPositiveButton(android.R.string.ok, null).show());
        add(seeResults, 0);
    }

    void render(List<String> files, String source, String destination, State batch, int action, int notice,
                int scanMessage) {
        Context context = getContext();
        selectedFiles = files;
        inputFolder.setValue(source.isEmpty() ? context.getText(R.string.file_pick_folder) : source);
        folder.setValue(destination.isEmpty() ? context.getText(R.string.file_pick_folder) : destination);
        inputFolder.setEnabled(!batch.active());
        pickFiles.setEnabled(!batch.active());
        folder.setEnabled(!batch.active());
        scanStatus.setVisibility(!batch.active() && scanMessage != 0 ? View.VISIBLE : View.GONE);
        if (scanMessage != 0) {
            scanStatus.setText(scanMessage);
        }
        if (action != 0) {
            generate.setText(action);
        }
        generate.setVisibility(batch.active() || action == 0 ? View.GONE : View.VISIBLE);
        cancel.setVisibility(batch.active() ? View.VISIBLE : View.GONE);
        cancel.setEnabled(!batch.cancelling());
        message.setVisibility(notice == 0 ? View.GONE : View.VISIBLE);
        if (notice != 0) {
            message.setText(notice);
        }
        // A provider may omit duration. In that case the current file status remains visible.
        progress.setVisibility(batch.active() && batch.percent() >= 0 ? View.VISIBLE : View.GONE);
        if (batch.percent() >= 0 && batch.percent() != renderedProgress) {
            progress.setProgressCompat(batch.percent(), false);
        }
        renderedProgress = batch.percent();
        boolean showSelection = !files.isEmpty() && batch.results().isEmpty();
        selection.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        seeSelection.setVisibility(showSelection && files.size() > PREVIEW_ROWS ? View.VISIBLE : View.GONE);
        if (showSelection) {
            selection.setText(context.getString(R.string.label_and_value, selectionTitle(),
                    TextUtils.join("\n", files.subList(0, Math.min(files.size(), PREVIEW_ROWS)))));
        }
        seeResults.setVisibility(batch.results().size() > PREVIEW_ROWS ? View.VISIBLE : View.GONE);
        if (!batch.results().equals(renderedResults)) {
            renderResults(batch.results());
        }
    }

    private String selectionTitle() {
        int count = selectedFiles.size();
        return getResources().getQuantityString(R.plurals.file_count, count, count);
    }

    private void showSelection() {
        new MaterialAlertDialogBuilder(getContext()).setTitle(selectionTitle())
                .setItems(selectedFiles.toArray(new String[0]), null)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private void renderResults(List<Result> files) {
        Context context = getContext();
        results.removeAllViews();
        int start = 0;
        for (int index = PREVIEW_ROWS; index < files.size(); index++) {
            if (files.get(index).step() == Step.PROCESSING) {
                start = index - PREVIEW_ROWS + 1;
                break;
            }
        }
        for (Result result : files.subList(start, Math.min(files.size(), start + PREVIEW_ROWS))) {
            TextView row = label(14);
            row.setText(resultText(result));
            row.setPadding(0, dp(context, 8), 0, dp(context, 8));
            results.addView(row);
        }
        renderedResults = files;
    }

    private String resultText(Result result) {
        Context context = getContext();
        String detail = switch (result.step()) {
            case WAITING -> context.getString(R.string.file_queued);
            case PROCESSING -> context.getString(R.string.file_running);
            case EXPORTED -> context.getString(R.string.file_saved, result.output());
            case FAILED -> context.getString(result.message() == 0 ? R.string.file_failed : result.message());
            case CANCELLED -> context.getString(R.string.file_cancelled);
        };
        return context.getString(R.string.label_and_value, result.name(), detail);
    }

    private MaterialButton button(int label, Runnable action) {
        return configureButton(new MaterialButton(getContext()), label, action);
    }

    private MaterialButton secondaryButton(int label, Runnable action) {
        return configureButton(new MaterialButton(getContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle), label, action);
    }

    private MaterialButton configureButton(MaterialButton button, int label, Runnable action) {
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(getContext(), 52));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private TextView label(int size) {
        TextView label = new TextView(getContext());
        label.setTextSize(size);
        return label;
    }

    private void add(View view, int gap) {
        LayoutParams params = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(getContext(), gap);
        addView(view, params);
    }
}
