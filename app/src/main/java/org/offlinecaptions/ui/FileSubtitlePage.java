package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
    private static final int PREVIEW_ROWS = 8;
    private final StatusCard sourceCard;
    private final StatusCard model;
    private final StatusCard options;
    private boolean pauseBased;
    private final MaterialButton stopLive;
    private final TextView liveNotice;
    private final LinearLayout footer;
    private final StatusCard folder;
    private final MaterialButton generate;
    private final MaterialButton cancel;
    private final MaterialButton discard;
    private final TextView estimate;
    private final TextView backgroundHint;
    private final TextView message;
    private final TextView scanStatus;
    private final TextView selection;
    private final MaterialButton seeSelection;
    private final LinearLayout results;
    private final MaterialButton seeResults;
    private final LinearProgressIndicator progress;
    private List<String> selectedFiles = Collections.emptyList();
    private List<Result> renderedResults = Collections.emptyList();


    FileSubtitlePage(Context context, MainScreen.FileActions actions, Runnable onModel, Runnable onOptions) {
        super(context);
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);
        TextView heading = label(28);
        heading.setText(R.string.tab_files);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        add(heading, 0);

        sourceCard = new StatusCard(context, R.string.file_source, R.drawable.ic_tab_files, () ->
                new MaterialAlertDialogBuilder(context).setTitle(R.string.file_source)
                        .setItems(new CharSequence[] {context.getText(R.string.file_pick),
                                context.getText(R.string.file_input_folder)}, (dialog, which) -> {
                            if (which == 0) actions.pickFiles().run();
                            else actions.pickInputFolder().run();
                        }).show());
        sourceCard.setId(R.id.file_input_folder);
        add(sourceCard, 16);
        scanStatus = label(14);
        scanStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(scanStatus, 6);
        selection = label(14);
        add(selection, 6);
        seeSelection = secondaryButton(R.string.file_show_all, this::showSelection);
        add(seeSelection, 0);
        folder = new StatusCard(context, R.string.file_folder, R.drawable.ic_action_folder, actions.pickOutputFolder());
        folder.setId(R.id.file_destination);
        add(folder, 8);
        model = new StatusCard(context, R.string.current_model, R.drawable.ic_tab_plugins, onModel);
        model.setId(R.id.file_model);
        add(model, 8);
        options = new StatusCard(context, R.string.export_options, R.drawable.ic_action_style, onOptions);
        add(options, 8);
        addFileQuestions();

        liveNotice = label(14);
        liveNotice.setText(R.string.file_stop_live);
        add(liveNotice, 12);
        stopLive = secondaryButton(R.string.stop, actions.stopLive());
        add(stopLive, 4);

        footer = new LinearLayout(context);
        footer.setOrientation(VERTICAL);
        footer.setPadding(padding, dp(context, 4), padding, dp(context, 8));
        generate = button(R.string.file_generate, actions.generate());
        generate.setId(R.id.file_generate_action);
        generate.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        footer.addView(generate, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cancel = secondaryButton(R.string.file_pause, actions.cancel());
        cancel.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        footer.addView(cancel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        discard = secondaryButton(R.string.file_discard, () -> new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.file_discard).setMessage(R.string.file_discard_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.file_discard, (dialog, which) -> actions.discard().run()).show());
        footer.addView(discard, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        message = label(14);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(message, 8);
        progress = new LinearProgressIndicator(context);
        add(progress, 8);
        estimate = label(15);
        add(estimate, 8);
        backgroundHint = label(14);
        add(backgroundHint, 8);
        results = new LinearLayout(context);
        results.setOrientation(VERTICAL);
        add(results, 8);
        seeResults = secondaryButton(R.string.file_show_results, () -> new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.file_show_results)
                .setItems(renderedResults.stream().map(this::resultText).toArray(String[]::new), null)
                .setPositiveButton(android.R.string.ok, null).show());
        add(seeResults, 0);
    }

    private void addFileQuestions() {
        Context context = getContext();
        MaterialCardView card = new MaterialCardView(context);
        card.setCardBackgroundColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceContainer, Color.TRANSPARENT));
        card.setStrokeWidth(0);
        card.setCardElevation(0);
        card.setRadius(dp(context, 20));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(VERTICAL);

        LinearLayout answers = new LinearLayout(context);
        answers.setOrientation(VERTICAL);
        answers.setPadding(dp(context, 16), 0, dp(context, 16), dp(context, 14));
        answers.setVisibility(View.GONE);
        addAnswer(answers, R.string.file_faq_audio_track, R.string.file_faq_audio_track_answer);
        addAnswer(answers, R.string.file_faq_lock_screen, R.string.file_faq_lock_screen_answer);
        addAnswer(answers, R.string.file_faq_resume, R.string.file_faq_resume_answer);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 48));
        header.setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12));
        header.setFocusable(true);
        header.setClickable(true);
        header.setContentDescription(context.getString(R.string.file_faq_show));

        TextView title = label(15);
        title.setText(R.string.file_faq_title);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY));
        chevron.setRotation(90f);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(chevron, new LayoutParams(dp(context, 24), dp(context, 24)));

        header.setOnClickListener(view -> {
            boolean expanding = answers.getVisibility() != View.VISIBLE;
            answers.setVisibility(expanding ? View.VISIBLE : View.GONE);
            chevron.animate().rotation(expanding ? 270f : 90f).setDuration(180).start();
            header.setContentDescription(context.getString(
                    expanding ? R.string.file_faq_hide : R.string.file_faq_show));
            ViewCompat.setStateDescription(header, context.getString(
                    expanding ? R.string.file_faq_hide : R.string.file_faq_show));
        });

        container.addView(header, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(answers, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(container);
        add(card, 8);
    }

    private void addAnswer(LinearLayout parent, int question, int answer) {
        TextView title = label(16);
        title.setText(question);
        title.setTypeface(null, Typeface.BOLD);
        title.setAccessibilityHeading(true);
        LinearLayout.LayoutParams questionLayout = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        questionLayout.topMargin = dp(getContext(), 10);
        parent.addView(title, questionLayout);
        TextView body = label(15);
        body.setText(answer);
        LinearLayout.LayoutParams answerLayout = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        answerLayout.topMargin = dp(getContext(), 4);
        parent.addView(body, answerLayout);
    }

    void setPauseBased(boolean enabled) {
        pauseBased = enabled;
        updateExportSetting();
    }

    private void updateExportSetting() {
        options.setValue(getContext().getText(pauseBased
                ? R.string.export_pause_enabled : R.string.export_pause_disabled));
    }

    View footer() {
        return footer;
    }

    void render(List<String> files, String source, String destination, State batch, boolean canGenerate,
                boolean liveRunning, int scanMessage, CharSequence modelValue) {
        Context context = getContext();
        selectedFiles = files;
        sourceCard.setValue(!source.isEmpty() ? source : !files.isEmpty()
                ? selectionTitle() : context.getText(R.string.file_choose_source));
        folder.setValue(destination.isEmpty() ? context.getText(R.string.file_pick_folder) : destination);
        model.setValue(modelValue);
        sourceCard.setEnabled(!batch.active() && !batch.resumable());
        folder.setEnabled(!batch.active() && !batch.resumable());
        scanStatus.setVisibility(!batch.active() && scanMessage != 0 ? View.VISIBLE : View.GONE);
        if (scanMessage != 0) {
            scanStatus.setText(scanMessage);
        }
        generate.setEnabled(canGenerate);
        generate.setIconResource(batch.resumable() ? R.drawable.ic_state_play : R.drawable.ic_tab_files);
        generate.setText(batch.resumable() ? R.string.file_resume : R.string.file_generate);
        discard.setVisibility(batch.resumable() ? View.VISIBLE : View.GONE);
        cancel.setVisibility(batch.active() ? View.VISIBLE : View.GONE);
        cancel.setText(batch.cancelling() ? R.string.file_pausing
                : FileSubtitleService.supportsResume() ? R.string.file_pause : R.string.file_cancel);
        cancel.setIconResource(FileSubtitleService.supportsResume() ? R.drawable.ic_state_pause : R.drawable.ic_state_stop);
        cancel.setEnabled(!batch.cancelling());
        liveNotice.setVisibility(liveRunning && !batch.active() ? View.VISIBLE : View.GONE);
        stopLive.setVisibility(liveNotice.getVisibility());
        message.setVisibility(batch.message() == 0 ? View.GONE : View.VISIBLE);
        if (batch.message() != 0) {
            message.setText(batch.message());
        }
        boolean knownProgress = batch.percent() >= 0;
        if (!batch.active()) {
            progress.setVisibility(View.GONE);
        } else {
            if (progress.isIndeterminate() == knownProgress) {
                progress.setVisibility(View.GONE);
                progress.setIndeterminate(!knownProgress);
            }
            if (knownProgress) progress.setProgressCompat(batch.percent(), false);
            progress.setVisibility(View.VISIBLE);
        }
        boolean showProgressDetail = batch.active() && !batch.cancelling();
        estimate.setVisibility(showProgressDetail ? View.VISIBLE : View.GONE);
        backgroundHint.setVisibility(showProgressDetail ? View.VISIBLE : View.GONE);
        if (showProgressDetail) {
            long completed = batch.results().stream().filter(r -> r.step() == Step.EXPORTED
                    || r.step() == Step.FAILED).count();
            String time = batch.etaSeconds() > 0
                    ? context.getString(R.string.file_eta, DateUtils.formatElapsedTime(batch.etaSeconds()))
                    : context.getString(R.string.file_eta_estimating);
            String total = knownProgress
                    ? context.getString(R.string.file_batch_fraction, completed, batch.results().size(), batch.percent())
                    : context.getString(R.string.file_batch_count, completed, batch.results().size());
            estimate.setText(context.getString(R.string.label_and_value, total, time));
            backgroundHint.setText(FileSubtitleService.supportsResume()
                    ? R.string.file_background : R.string.file_background_no_resume);
        }
        boolean showSelection = !files.isEmpty() && batch.results().isEmpty();
        selection.setVisibility(showSelection ? View.VISIBLE : View.GONE);
        seeSelection.setVisibility(showSelection && files.size() > PREVIEW_ROWS ? View.VISIBLE : View.GONE);
        if (showSelection) {
            String preview = TextUtils.join("\n", files.subList(0, Math.min(files.size(), PREVIEW_ROWS)));
            selection.setText(source.isEmpty() ? preview
                    : context.getString(R.string.label_and_value, selectionTitle(), preview));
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
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(VERTICAL);
            row.setPadding(0, dp(context, 8), 0, dp(context, 8));
            TextView name = label(16);
            name.setText(result.name());
            row.addView(name);
            TextView state = label(14);
            state.setText(resultDetail(result));
            int icon = switch (result.step()) {
                case WAITING -> R.drawable.ic_state_time;
                case PROCESSING -> R.drawable.ic_state_play;
                case EXPORTED -> R.drawable.ic_state_check;
                case FAILED -> R.drawable.ic_state_error;
                case CANCELLED -> R.drawable.ic_state_stop;
            };
            int tone = switch (result.step()) {
                case EXPORTED, PROCESSING -> androidx.appcompat.R.attr.colorPrimary;
                case FAILED -> androidx.appcompat.R.attr.colorError;
                default -> com.google.android.material.R.attr.colorOnSurfaceVariant;
            };
            StatusMark.show(state, icon, tone);
            row.addView(state);
            results.addView(row);
        }
        renderedResults = files;
    }

    private String resultText(Result result) {
        Context context = getContext();
        return context.getString(R.string.label_and_value, result.name(), resultDetail(result));
    }

    private String resultDetail(Result result) {
        Context context = getContext();
        return switch (result.step()) {
            case WAITING -> context.getString(R.string.file_queued);
            case PROCESSING -> context.getString(R.string.file_running);
            case EXPORTED -> context.getString(R.string.file_saved, result.output());
            case FAILED -> context.getString(result.message() == 0 ? R.string.file_failed : result.message());
            case CANCELLED -> context.getString(R.string.file_cancelled);
        };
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
        label.setTextColor(MaterialColors.getColor(getContext(), com.google.android.material.R.attr.colorOnSurface,
                Color.BLACK));
        return label;
    }

    private void add(View view, int gap) {
        LayoutParams params = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(getContext(), gap);
        addView(view, params);
    }
}
