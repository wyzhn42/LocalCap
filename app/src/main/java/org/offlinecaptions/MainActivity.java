package org.offlinecaptions;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.format.Formatter;
import android.util.Log;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.files.FileSubtitleService.Input;
import org.offlinecaptions.files.FolderVideos;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.SpeechPluginAdapters;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.AccelerationStatus;
import org.offlinecaptions.settings.HardwareAcceleration;
import org.offlinecaptions.settings.ModelImports;
import org.offlinecaptions.session.InferenceDiagnostics;
import org.offlinecaptions.session.ProcessUsage;
import org.offlinecaptions.session.RecognitionStatus;
import org.offlinecaptions.ui.MainScreen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public final class MainActivity extends AppCompatActivity {
    public static final String EXTRA_OPEN_FILES = "open_files";
    public static final String EXTRA_START_CAPTIONS = "start_captions";
    private static final int REQUEST_OVERLAY = 1;
    private static final int REQUEST_PERMISSIONS = 2;
    private static final int REQUEST_PROJECTION = 3;
    private static final int REQUEST_APP_SETTINGS = 4;
    private static final int REQUEST_MODEL = 5;
    private static final int REQUEST_FILES = 6;
    private static final int REQUEST_FILE_FOLDER = 7;
    private static final int REQUEST_INPUT_FOLDER = 8;
    private static final int REQUEST_FILE_NOTIFICATIONS = 9;
    private static final int REQUEST_DIAGNOSTICS_EXPORT = 10;
    private static final int REQUEST_SUBTITLES = 11;
    private static final String PROJECT_PAGE = "https://github.com/wyzhn42/LocalCap";
    private static final String RELEASE_PAGE = PROJECT_PAGE + "/releases";
    private static final String ASKED_AUDIO = "asked_audio";
    private static final String ASKED_NOTIFICATIONS = "asked_notifications";

    private final Runnable statusListener = () -> {
        localStatus = 0;
        updateStatus();
    };
    private final Runnable modelListener = this::updateStatus;
    private final Runnable fileListener = this::updateStatus;
    private ModelImports models;
    private SharedPreferences preferences;
    private MainScreen screen;
    private int localStatus;
    private List<Input> selectedFiles = Collections.emptyList();
    private List<String> filePaths = Collections.emptyList();
    private java.util.Set<String> checkedPaths = new java.util.LinkedHashSet<>();
    private List<FileSubtitleService.TaskSpec> plannedTasks = Collections.emptyList();
    private java.util.Set<String> checkedTaskIds = new java.util.LinkedHashSet<>();
    private String lastTaskPlanSignature = "";
    private java.util.Set<String> pendingRestoreTaskIds;
    private FileSubtitleService.BatchOptions batchOptions = FileSubtitleService.BatchOptions.DEFAULT;
    private Uri inputFolder;
    private boolean inputFolderWritable;
    private String inputName = "";
    private CancellationSignal inputScan;
    private int scanMessage;
    private Uri outputFolder;
    private String outputName = "";
    private ScheduledExecutorService statusSampler;
    private long lastImportEventId;
    private java.util.Set<String> pendingRestoreChecked;
    private boolean pendingRestoreRemove;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        DynamicColors.applyToActivityIfAvailable(this);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        super.onCreate(savedInstanceState);
        preferences = CaptionSettings.preferences(this);
        FileSubtitleService.restore(this);
        if (savedInstanceState != null) {
            localStatus = savedInstanceState.getInt("local_status");
            inputFolder = savedInstanceState.getParcelable("input_folder");
            inputFolderWritable = savedInstanceState.getBoolean("input_folder_writable", false);
            inputName = savedInstanceState.getString("input_name", "");
            outputFolder = savedInstanceState.getParcelable("output_folder");
            outputName = savedInstanceState.getString("output_name", "");
            boolean savedRemove = savedInstanceState.getBoolean("opt_remove_srt", false);
            if (inputFolder != null) {
                pendingRestoreRemove = savedRemove;
            }
            batchOptions = FileSubtitleService.BatchOptions.DEFAULT.withRemoveSubtitles(savedRemove);
            ArrayList<String> savedTaskIds = savedInstanceState.getStringArrayList("checked_task_ids");
            if (savedTaskIds != null) {
                pendingRestoreTaskIds = new java.util.LinkedHashSet<>(savedTaskIds);
            }
            ArrayList<Uri> fileUris = savedInstanceState.getParcelableArrayList("file_uris");
            ArrayList<String> fileNames = savedInstanceState.getStringArrayList("file_names");
            if (inputFolder == null && fileUris != null && fileNames != null) {
                List<Input> restored = new ArrayList<>();
                for (int index = 0; index < fileUris.size(); index++) {
                    restored.add(new Input(fileUris.get(index), fileNames.get(index)));
                }
                setSelectedFiles(disambiguateDisplayPaths(restored));
            }
            ArrayList<String> savedChecked = savedInstanceState.getStringArrayList("checked_paths");
            if (savedChecked != null) {
                checkedPaths = new java.util.LinkedHashSet<>(savedChecked);
                if (inputFolder != null) {
                    pendingRestoreChecked = new java.util.LinkedHashSet<>(savedChecked);
                }
            }
        }
        models = ModelImports.get(this);
        screen = new MainScreen(this, preferences, this::toggleCaptions, this::importModel,
                () -> openReleasePage(PROJECT_PAGE + "/releases"), () -> checkForUpdates(true),
                () -> openReleasePage(PROJECT_PAGE), () -> openReleasePage(PROJECT_PAGE + "/issues"),
                this::chooseModel, this::downloadPlugin, new MainScreen.FileActions(this::pickFiles, this::pickInputFolder,
                        this::pickSubtitleFiles, this::pickOutputFolder, this::generateFiles,
                        () -> FileSubtitleService.cancel(this), this::stopCaptions,
                        () -> FileSubtitleService.discard(this),
                        paths -> {
                            checkedPaths = new java.util.LinkedHashSet<>(paths);
                            if (checkedInputs().stream().noneMatch(i -> FileSubtitleService.isSubtitleFile(i.name()))) {
                                batchOptions = batchOptions.withRemoveSubtitles(false);
                            }
                            syncTaskPlan(true);
                            updateStatus();
                        },
                        ids -> {
                            checkedTaskIds = new java.util.LinkedHashSet<>(ids);
                            if (checkedTasks().stream().noneMatch(t -> t.kind() == FileSubtitleService.TaskKind.DELETE_SUBTITLE)) {
                                // Only disarm removal when user explicitly cleared all delete tasks.
                                boolean hasSubTask = checkedTasks().stream().anyMatch(t -> t.externalSubtitle());
                                if (!hasSubTask && batchOptions.removeSubtitles()) {
                                    batchOptions = batchOptions.withRemoveSubtitles(false);
                                }
                            }
                            syncCheckedPathsFromTasks();
                            updateStatus();
                        },
                        (taskId, checked) -> {
                            checkedTaskIds = FileSubtitleService.toggleTaskChecked(plannedTasks, checkedTaskIds, taskId, checked);
                            syncCheckedPathsFromTasks();
                            updateStatus();
                        },
                        opts -> {
                            batchOptions = opts;
                            syncTaskPlan(true);
                            updateStatus();
                        },
                        () -> {
                            batchOptions = batchOptions.withRemoveSubtitles(false);
                            FileSubtitleService.clearCompleted();
                            updateStatus();
                        },
                        this::retryFailedFiles),
                BuildConfig.VERSION_NAME, edition(), HardwareAcceleration.supported(),
                HardwareAcceleration.enabled(this), enabled -> {
                    HardwareAcceleration.setEnabled(this, enabled);
                    renderRecognitionStatus();
                }, this::pickDiagnosticsDestination, this::updateStatus);
        setContentView(screen.view());
        boolean quickStartRequested = false;
        if (savedInstanceState != null) {
            screen.restoreTab(savedInstanceState.getInt("selected_tab", R.id.nav_captions));
            String updateTag = savedInstanceState.getString("update_tag");
            if (updateTag != null && !updateTag.isEmpty()) {
                presentHomeUpdateCard(new org.offlinecaptions.settings.UpdateChecker.CheckResult(
                        true, true, updateTag,
                        savedInstanceState.getString("update_url", ""),
                        savedInstanceState.getString("update_notes", ""), false, ""));
            }
        } else {
            openFilesFromNotification(getIntent());
            quickStartRequested = consumeStartCaptionsExtra(getIntent());
            maybeAutoCheckForUpdates();
        }
        if (inputFolder != null) {
            scanInputFolder(inputFolder, true);
        } else {
            updateStatus();
        }
        if (savedInstanceState != null) {
            screen.openSheet(savedInstanceState.getInt("selected_sheet"));
        } else if (quickStartRequested) {
            handleQuickStartIntent();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        CaptionService.addStatusListener(statusListener);
        models.addListener(modelListener);
        FileSubtitleService.addListener(fileListener);
        updateStatus();
        startStatusSampler();
    }

    @Override
    protected void onStop() {
        if (statusSampler != null) {
            statusSampler.shutdownNow();
            statusSampler = null;
        }
        CaptionService.removeStatusListener(statusListener);
        models.removeListener(modelListener);
        FileSubtitleService.removeListener(fileListener);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("local_status", localStatus);
        state.putInt("selected_tab", screen.currentTab());
        state.putInt("selected_sheet", screen.currentSheet());
        state.putParcelable("input_folder", inputFolder);
        state.putBoolean("input_folder_writable", inputFolderWritable);
        state.putString("input_name", inputName);
        state.putStringArrayList("checked_paths", new ArrayList<>(checkedPaths));
        state.putStringArrayList("checked_task_ids", new ArrayList<>(checkedTaskIds));
        state.putBoolean("opt_remove_srt", batchOptions.removeSubtitles());
        if (pendingUpdate != null && pendingUpdate.updateAvailable()) {
            state.putString("update_tag", pendingUpdate.latestTag());
            state.putString("update_url", pendingUpdate.htmlUrl());
            state.putString("update_notes", pendingUpdate.notes());
        }
        if (inputFolder == null) {
            ArrayList<Uri> fileUris = new ArrayList<>();
            ArrayList<String> fileNames = new ArrayList<>();
            for (Input file : selectedFiles) {
                fileUris.add(file.uri());
                fileNames.add(file.name());
            }
            state.putParcelableArrayList("file_uris", fileUris);
            state.putStringArrayList("file_names", fileNames);
        }
        state.putParcelable("output_folder", outputFolder);
        state.putString("output_name", outputName);
    }

    @Override
    protected void onDestroy() {
        cancelInputScan();
        screen.closeSheet();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openFilesFromNotification(intent);
        if (consumeStartCaptionsExtra(intent)) {
            handleQuickStartIntent();
        }
    }

    private void openFilesFromNotification(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_FILES, false)) {
            screen.closeSheet();
            screen.navigateTo(R.id.nav_files);
        }
    }

    private boolean consumeStartCaptionsExtra(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_START_CAPTIONS, false)) {
            return false;
        }
        intent.removeExtra(EXTRA_START_CAPTIONS);
        return true;
    }

    private void handleQuickStartIntent() {
        screen.closeSheet();
        screen.navigateTo(R.id.nav_captions);
        if (!CaptionService.isRunning() && !FileSubtitleService.state().active()) {
            startCaptions();
        }
    }

    private void updateStatus() {
        if (screen == null) return;
        boolean running = CaptionService.isRunning();
        boolean openSettings = !running && localStatus == R.string.audio_required && audioPermanentlyDenied();
        ModelPack selected = selectedModel();
        ModelImports.State modelState = models.state();
        FileSubtitleService.State fileState = FileSubtitleService.state();
        int action = running ? R.string.stop : openSettings ? R.string.audio_settings : R.string.start;
        int message = localStatus != 0 ? localStatus : CaptionService.status();
        if (!running && fileState.active()) {
            message = R.string.file_running;
        }
        CharSequence modelFeedback = modelState.busy()
                ? getString(R.string.model_import_progress, modelState.percent())
                : modelState.message() != 0
                        ? (modelState.importedName() != null
                                ? getString(modelState.message(), modelState.importedName())
                                : getText(modelState.message()))
                        : "";
        if (!modelState.busy() && modelState.message() != 0 && modelState.eventId() != lastImportEventId) {
            lastImportEventId = modelState.eventId();
            Toast.makeText(this, modelFeedback, Toast.LENGTH_LONG).show();
        }
        CharSequence modelSheetMessage = running ? getText(R.string.model_stop_to_change)
                : fileState.active() ? getText(R.string.file_model_busy) : modelFeedback;
        boolean canRunLive = running || (!fileState.active() && !modelState.busy() && selected != null);
        boolean canChangeModel = !running && !modelState.busy() && !fileState.active();
        screen.renderModels(models.library().options(), selected, canChangeModel, modelSheetMessage,
                modelState.busy(), modelState.error());
        screen.renderCaption(message, action, canRunLive, fileState.active(), selected, modelFeedback);
        boolean useJobPaths = fileState.active() || fileState.resumable();
        String shownSource = useJobPaths && !fileState.sourceName().isEmpty() ? fileState.sourceName() : inputName;
        String shownDestination = useJobPaths && !fileState.destinationName().isEmpty() ? fileState.destinationName() : outputName;
        List<String> shownFiles = filePaths;
        if (useJobPaths && shownFiles.isEmpty() && !fileState.results().isEmpty()) {
            shownFiles = fileState.results().stream().map(FileSubtitleService.Result::name).collect(Collectors.toList());
        }
        boolean hasJobModel = useJobPaths && fileState.modelId() != null && !fileState.modelId().isEmpty();
        ModelPack shownModel = selected;
        if (hasJobModel) {
            ModelPack jobModel = models.library().available(fileState.modelId());
            if (jobModel != null) shownModel = jobModel;
        }
        boolean llmReady = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileLlmConfigured(
                models.library(), preferences);
        CharSequence targetLangLabel = org.offlinecaptions.ai.SubtitleLanguages.label(this,
                org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveTargetLanguage(preferences, true));
        String exportLanguage = org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveExportLanguage(preferences);
        boolean translateEnabled = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileTranslateEnabled(preferences);
        boolean canRemove = inputFolder != null && inputFolderWritable;
        syncTaskPlan(false);
        screen.renderFiles(shownFiles, shownSource, shownDestination, fileState, canGenerateFiles(selected), running,
                scanMessage, shownModel, modelFeedback, checkedPaths,
                FileSubtitleService.BatchOptions.forInputs(exportLanguage, translateEnabled,
                        canRemove && batchOptions.removeSubtitles()),
                canRemove, llmReady, targetLangLabel,
                Math.max(0, startBlock(selected)), hasJobModel, translateEnabled,
                plannedTasks, checkedTaskIds);
        renderRecognitionStatus();
    }

    private void startStatusSampler() {
        var sampler = Executors.newSingleThreadScheduledExecutor();
        statusSampler = sampler;
        var usage = new ProcessUsage();
        sampler.scheduleWithFixedDelay(() -> {
            ProcessUsage.Sample sample = usage.sample();
            runOnUiThread(() -> {
                if (statusSampler != sampler) return;
                String memory = Formatter.formatShortFileSize(this, sample.memoryBytes());
                String cpu = Double.isNaN(sample.cpuShare()) ? ""
                        : NumberFormat.getPercentInstance().format(sample.cpuShare());
                screen.renderResourceUsage(sample.memoryBytes(), memory, cpu, sample.cpuShare());
                renderRecognitionStatus();
            });
        }, 0, 1, TimeUnit.SECONDS);
    }

    private void renderRecognitionStatus() {
        var active = RecognitionStatus.snapshot();
        screen.renderActiveModel(active.stream().map(RecognitionStatus.Active::model)
                .distinct().collect(Collectors.joining(getString(R.string.file_list_separator))));
        ModelPack selected = selectedModel();
        boolean runtimeSupported = HardwareAcceleration.supported();
        boolean modelSupports = selected != null && SpeechPluginAdapters.supportsNnapi(selected.engine());
        CharSequence modelName = selected == null
                ? getText(R.string.accel_model_none)
                : selected.name();
        CharSequence supportText = getText(!runtimeSupported ? R.string.accel_support_missing
                : modelSupports ? R.string.accel_support_nnapi : R.string.accel_support_cpu);

        if (active.stream().anyMatch(w -> SherpaSpeechRecognizer.CPU_TUNED.equals(w.executionDevice())
                || SherpaSpeechRecognizer.CPU_TUNING_FALLBACK.equals(w.executionDevice()))) {
            screen.renderAcceleration(getText(R.string.acceleration_state_cpu),
                    getText(R.string.acceleration_detail_cpu), modelName, supportText);
            return;
        }
        boolean recovered = HardwareAcceleration.recovered(this);
        var reason = AccelerationStatus.assess(runtimeSupported, modelSupports, recovered, active);
        int label = switch (reason) {
            case OBSERVED, REQUESTED -> R.string.acceleration_state_nnapi;
            case IDLE -> R.string.accel_status_idle;
            default -> R.string.acceleration_state_cpu;
        };
        int explanation = switch (reason) {
            case RUNTIME -> R.string.acceleration_detail_runtime;
            case MODEL -> R.string.acceleration_detail_model;
            case OBSERVED -> R.string.acceleration_detail_observed;
            case RECOVERY -> R.string.acceleration_detail_recovery;
            case FALLBACK -> R.string.acceleration_detail_fallback;
            case REQUESTED -> R.string.acceleration_detail_requested;
            case CPU -> R.string.acceleration_detail_cpu;
            case IDLE -> R.string.acceleration_detail_idle;
        };
        screen.renderAcceleration(getText(label), getText(explanation), modelName, supportText);
    }

    private List<Input> checkedInputs() {
        if (selectedFiles.isEmpty() || checkedPaths.isEmpty()) return Collections.emptyList();
        List<Input> active = new ArrayList<>();
        for (Input input : selectedFiles) {
            if (checkedPaths.contains(input.displayPath())) active.add(input);
        }
        return active;
    }

    private void syncTaskPlan(boolean force) {
        String exportLanguage = org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveExportLanguage(preferences);
        boolean translateEnabled = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileTranslateEnabled(preferences);
        String targetCode = org.offlinecaptions.ai.SubtitleCorrectorFactory.resolveTargetLanguage(preferences, true);
        String targetTag = org.offlinecaptions.ai.SubtitleLanguages.bcp47Tag(targetCode);
        boolean canRemove = inputFolder != null && inputFolderWritable;
        boolean removeArmed = canRemove && batchOptions.removeSubtitles();
        String filePrefix = filePaths.hashCode() + ":" + filePaths.size() + ":";
        String signature = filePrefix + exportLanguage + ":" + translateEnabled + ":" + targetCode + ":" + removeArmed;
        if (!force && signature.equals(lastTaskPlanSignature)) {
            return;
        }
        FileSubtitleService.BatchOptions opts = FileSubtitleService.BatchOptions.forInputs(
                exportLanguage, translateEnabled, removeArmed);
        List<FileSubtitleService.TaskSpec> nextPlan = FileSubtitleService.buildTaskPlan(
                selectedFiles, opts, targetCode, targetTag);
        java.util.Set<String> validIds = new java.util.LinkedHashSet<>();
        for (FileSubtitleService.TaskSpec task : nextPlan) {
            validIds.add(task.id());
        }
        java.util.Set<String> previousValidIds = new java.util.LinkedHashSet<>();
        java.util.Set<String> previousPlanPaths = new java.util.LinkedHashSet<>();
        for (FileSubtitleService.TaskSpec task : plannedTasks) {
            previousValidIds.add(task.id());
            previousPlanPaths.add(task.displayPath());
        }
        boolean filesChanged = lastTaskPlanSignature.isEmpty() || !lastTaskPlanSignature.startsWith(filePrefix);
        java.util.Set<String> nextChecked = new java.util.LinkedHashSet<>();
        if (pendingRestoreTaskIds != null && !nextPlan.isEmpty()) {
            for (String id : pendingRestoreTaskIds) {
                if (validIds.contains(id)) {
                    nextChecked.add(id);
                }
            }
            pendingRestoreTaskIds = null;
        } else if (filesChanged) {
            nextChecked.addAll(FileSubtitleService.defaultCheckedTaskIds(nextPlan));
        } else {
            java.util.Set<String> defaults = FileSubtitleService.defaultCheckedTaskIds(nextPlan);
            for (FileSubtitleService.TaskSpec task : nextPlan) {
                if (checkedTaskIds.contains(task.id())
                        || (!previousPlanPaths.contains(task.displayPath()) && defaults.contains(task.id()))
                        || (!previousValidIds.contains(task.id())
                        && checkedPaths.contains(task.displayPath()) && defaults.contains(task.id()))) {
                    nextChecked.add(task.id());
                }
            }
        }
        // Enforce upstream TRANSCRIBE dependency for any checked dependent TRANSLATE task.
        for (FileSubtitleService.TaskSpec task : nextPlan) {
            if (nextChecked.contains(task.id()) && task.hasDependency() && validIds.contains(task.dependsOnId())) {
                nextChecked.add(task.dependsOnId());
            }
        }
        plannedTasks = nextPlan;
        checkedTaskIds = nextChecked;
        lastTaskPlanSignature = signature;
        syncCheckedPathsFromTasks();
    }

    private List<FileSubtitleService.TaskSpec> checkedTasks() {
        if (plannedTasks.isEmpty() || checkedTaskIds.isEmpty()) return Collections.emptyList();
        List<FileSubtitleService.TaskSpec> active = new ArrayList<>();
        for (FileSubtitleService.TaskSpec task : plannedTasks) {
            if (checkedTaskIds.contains(task.id())) {
                active.add(task);
            }
        }
        return active;
    }

    private void syncCheckedPathsFromTasks() {
        java.util.Set<String> nextPaths = new java.util.LinkedHashSet<>();
        for (FileSubtitleService.TaskSpec task : plannedTasks) {
            if (checkedTaskIds.contains(task.id())) {
                nextPaths.add(task.displayPath());
            }
        }
        checkedPaths = nextPaths;
    }

    private static final int BLOCK_SILENT = -1;

    /** Why the start button is disabled: 0 when it can start, -1 when nothing needs explaining, else a hint string. */
    private int startBlock(ModelPack model) {
        if (models.state().busy()) {
            return R.string.file_block_model_importing;
        }
        if (CaptionService.isRunning() || FileSubtitleService.state().active()) {
            return BLOCK_SILENT;
        }
        FileSubtitleService.State fileState = FileSubtitleService.state();
        if (fileState.resumable()) {
            if (fileState.modelId() != null && !fileState.modelId().isEmpty()
                    && models.library().available(fileState.modelId()) == null) {
                return R.string.file_block_no_model;
            }
            return 0;
        }
        if (inputScan != null || selectedFiles.isEmpty()) return BLOCK_SILENT;
        if (plannedTasks.isEmpty()) {
            if (org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileTranslateEnabled(preferences)) {
                return R.string.file_block_nothing;
            }
            boolean canRemove = inputFolder != null && inputFolderWritable;
            boolean hasSubtitles = selectedFiles.stream().anyMatch(i -> FileSubtitleService.isSubtitleFile(i.name()));
            return hasSubtitles && canRemove
                    ? R.string.file_subtitles_need_action
                    : R.string.file_subtitles_need_translation;
        }
        List<FileSubtitleService.TaskSpec> activeTasks = checkedTasks();
        if (activeTasks.isEmpty()) return R.string.file_block_none_checked;
        boolean hasTranscribe = activeTasks.stream()
                .anyMatch(t -> t.kind() == FileSubtitleService.TaskKind.TRANSCRIBE);
        boolean hasTranslate = activeTasks.stream()
                .anyMatch(t -> t.kind() == FileSubtitleService.TaskKind.TRANSLATE);
        boolean needsOutputFolder = hasTranscribe || hasTranslate;
        if (needsOutputFolder && outputFolder == null) return R.string.file_block_no_output;
        if (hasTranscribe && model == null) return R.string.file_block_no_model;
        if (hasTranslate && !org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileLlmConfigured(
                models.library(), preferences)) {
            return R.string.file_srt_needs_llm;
        }
        return 0;
    }

    private boolean canGenerateFiles(ModelPack model) {
        return startBlock(model) == 0;
    }

    private ModelPack selectedModel() {
        return models.library().selected(preferences.getString(CaptionSettings.MODEL_PACK, ""));
    }

    private int edition() {
        long bundled = models.library().options().stream().filter(ModelLibrary.Option::bundled).count();
        if (bundled == 0) {
            return R.string.edition_lite;
        }
        return bundled == 1 ? R.string.edition_standard : R.string.edition_large;
    }

    private void chooseModel(ModelPack pack) {
        if (!CaptionService.isRunning() && !models.state().busy() && !FileSubtitleService.state().active()) {
            preferences.edit().putString(CaptionSettings.MODEL_PACK, pack.id()).apply();
            localStatus = 0;
            CaptionTileService.requestSync(this);
            updateStatus();
        }
    }

    private void downloadPlugin(ModelPack pack) {
        String tag = "v" + BuildConfig.VERSION_NAME;
        openReleasePage(PROJECT_PAGE + "/releases/download/" + Uri.encode(tag)
                + "/LocalCap-model-" + Uri.encode(pack.id()) + ".zip");
    }

    private void openReleasePage(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException error) {
            showMessage(R.string.release_open_failed);
        }
    }

    private void showMessage(int message) {
        new MaterialAlertDialogBuilder(this)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void importModel() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(picker, REQUEST_MODEL);
        } catch (ActivityNotFoundException error) {
            showMessage(R.string.model_picker_failed);
        }
    }

    private void toggleCaptions() {
        if (CaptionService.isRunning()) {
            stopCaptions();
        } else if (!FileSubtitleService.state().active()) {
            startCaptions();
        }
    }

    private void stopCaptions() {
        stopService(new Intent(this, CaptionService.class));
    }

    private void pickFiles() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        openFilePicker(picker, REQUEST_FILES);
    }

    private void pickSubtitleFiles() {
        // Subtitle formats share no common MIME type, so the picker lists everything and the
        // result is filtered by file extension.
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        openFilePicker(picker, REQUEST_SUBTITLES);
    }

    private void pickOutputFolder() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        openFilePicker(picker, REQUEST_FILE_FOLDER);
    }

    private void pickInputFolder() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        openFilePicker(picker, REQUEST_INPUT_FOLDER);
    }

    private void openFilePicker(Intent picker, int request) {
        try {
            startActivityForResult(picker, request);
        } catch (ActivityNotFoundException error) {
            showMessage(R.string.model_picker_failed);
        }
    }

    private void generateFiles() {
        if (!canGenerateFiles(selectedModel())) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !preferences.getBoolean(ASKED_NOTIFICATIONS, false)) {
            preferences.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply();
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_FILE_NOTIFICATIONS);
            return;
        }
        startOrResumeFiles();
    }

    private void startOrResumeFiles() {
        ModelPack model = selectedModel();
        syncTaskPlan(false);
        if (!canGenerateFiles(model)) return;
        if (FileSubtitleService.state().resumable()) {
            FileSubtitleService.resume(this);
            return;
        }
        List<FileSubtitleService.TaskSpec> activeTasks = checkedTasks();
        boolean hasTranscribe = activeTasks.stream()
                .anyMatch(t -> t.kind() == FileSubtitleService.TaskKind.TRANSCRIBE);
        boolean hasTranslate = activeTasks.stream()
                .anyMatch(t -> t.kind() == FileSubtitleService.TaskKind.TRANSLATE);
        boolean needsOutputFolder = hasTranscribe || hasTranslate;
        Uri targetFolder = needsOutputFolder ? outputFolder : null;
        String targetName = needsOutputFolder ? outputName : "";
        FileSubtitleService.startTasks(this, activeTasks, inputFolder, inputName, targetFolder, targetName,
                hasTranscribe ? model : null,
                preferences.getBoolean(CaptionSettings.PAUSE_BASED_EXPORT, CaptionSettings.DEFAULT_PAUSE_BASED_EXPORT));
    }

    private void retryFailedFiles() {
        if (CaptionService.isRunning() || FileSubtitleService.state().active()) return;
        if (!FileSubtitleService.retryFailed(this, selectedModel())) {
            Toast.makeText(this, R.string.file_retry_unavailable, Toast.LENGTH_LONG).show();
            updateStatus();
        }
    }

    private void receiveFiles(Intent data, boolean subtitlesOnly) {
        LinkedHashSet<Uri> selected = new LinkedHashSet<>();
        ClipData clips = data.getClipData();
        if (clips != null) {
            for (int index = 0; index < clips.getItemCount(); index++) {
                Uri uri = clips.getItemAt(index).getUri();
                if (uri != null) {
                    selected.add(uri);
                }
            }
        }
        if (data.getData() != null) {
            selected.add(data.getData());
        }
        if (!selected.isEmpty()) {
            List<Input> files = new ArrayList<>();
            for (Uri uri : selected) {
                String name = FileSubtitleService.documentName(this, uri,
                        getString(R.string.file_default_name, files.size() + 1));
                if (subtitlesOnly && !FileSubtitleService.isSubtitleFile(name)) continue;
                files.add(new Input(uri, name));
            }
            if (files.isEmpty()) {
                Toast.makeText(this, R.string.file_pick_subtitles_unsupported, Toast.LENGTH_LONG).show();
                return;
            }
            cancelInputScan();
            pendingRestoreChecked = null;
            pendingRestoreTaskIds = null;
            pendingRestoreRemove = false;
            lastTaskPlanSignature = "";
            inputFolder = null;
            inputFolderWritable = false;
            inputName = "";
            scanMessage = 0;
            setSelectedFiles(disambiguateDisplayPaths(files));
            FileSubtitleService.clearCompleted();
            updateStatus();
        }
    }

    private static List<Input> disambiguateDisplayPaths(List<Input> files) {
        java.util.Map<String, Integer> seen = new java.util.HashMap<>();
        List<Input> unique = new ArrayList<>(files.size());
        for (Input file : files) {
            String key = file.displayPath();
            int count = seen.getOrDefault(key, 0) + 1;
            seen.put(key, count);
            if (count == 1) {
                unique.add(file);
            } else {
                unique.add(new Input(file.uri(), file.name(), key + " (" + count + ")"));
            }
        }
        return unique;
    }

    private void setSelectedFiles(List<Input> files) {
        selectedFiles = files;
        filePaths = files.stream().map(Input::displayPath).collect(Collectors.toList());
        boolean hasMedia = files.stream().anyMatch(i -> !FileSubtitleService.isSubtitleFile(i.name()));
        boolean hasSubtitles = files.stream().anyMatch(i -> FileSubtitleService.isSubtitleFile(i.name()));
        boolean translateOn = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileTranslateEnabled(preferences);
        if (hasMedia && hasSubtitles && !translateOn) {
            checkedPaths = files.stream()
                    .filter(i -> !FileSubtitleService.isSubtitleFile(i.name()))
                    .map(Input::displayPath)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        } else {
            checkedPaths = new LinkedHashSet<>(filePaths);
        }
        // Never keep destructive removal armed when switching to a new file set.
        batchOptions = batchOptions.withRemoveSubtitles(false);
        lastTaskPlanSignature = "";
    }

    private void scanInputFolder(Uri tree, boolean preserveSelection) {
        cancelInputScan();
        inputFolder = tree;
        if (!preserveSelection) {
            pendingRestoreChecked = null;
            pendingRestoreTaskIds = null;
            pendingRestoreRemove = false;
            lastTaskPlanSignature = "";
            setSelectedFiles(Collections.emptyList());
        } else {
            selectedFiles = Collections.emptyList();
            filePaths = Collections.emptyList();
        }
        scanMessage = R.string.file_scanning;
        CancellationSignal scan = new CancellationSignal();
        inputScan = scan;
        updateStatus();
        new Thread(() -> {
            try {
                String name = FileSubtitleService.treeDisplayPath(this, tree, getString(R.string.file_folder_selected));
                List<Input> items = FolderVideos.scan(getContentResolver(), tree, scan);
                int message = items.isEmpty() ? R.string.file_scan_empty_any : 0;
                runOnUiThread(() -> finishInputScan(scan, name, items, message));
            } catch (OperationCanceledException ignored) {
                // A new source or a recreated activity owns the next scan.
            } catch (IOException | RuntimeException error) {
                Log.w("LocalCapFiles", "Could not scan the selected folder", error);
                runOnUiThread(() -> finishInputScan(scan, inputName, Collections.emptyList(), R.string.file_scan_failed));
            }
        }, "file-folder-scan").start();
    }

    private void finishInputScan(CancellationSignal scan, String name, List<Input> files, int message) {
        if (inputScan == scan) {
            inputScan = null;
            inputName = name;
            scanMessage = message;
            java.util.Set<String> restoredChecked = pendingRestoreChecked;
            boolean restoredRemove = pendingRestoreRemove;
            pendingRestoreChecked = null;
            pendingRestoreRemove = false;
            setSelectedFiles(files);
            if (restoredChecked != null) {
                java.util.Set<String> intersection = new java.util.LinkedHashSet<>(filePaths);
                intersection.retainAll(restoredChecked);
                if (!intersection.isEmpty()) {
                    checkedPaths = intersection;
                }
            }
            if (restoredRemove && inputFolderWritable
                    && checkedInputs().stream().anyMatch(i -> FileSubtitleService.isSubtitleFile(i.name()))) {
                batchOptions = batchOptions.withRemoveSubtitles(true);
            }
            updateStatus();
        }
    }

    private void cancelInputScan() {
        if (inputScan != null) {
            inputScan.cancel();
            inputScan = null;
        }
    }

    private void showStatus(int status) {
        localStatus = status;
        updateStatus();
    }

    private void startCaptions() {
        if (selectedModel() == null || models.state().busy()) {
            screen.openModels();
            return;
        }
        showStatus(0);
        if (!Settings.canDrawOverlays(this)) {
            showStatus(R.string.overlay_required);
            launchSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, REQUEST_OVERLAY);
            return;
        }
        requestPermissionsForCapture();
    }

    private void launchSettings(String action, int request) {
        Intent intent = new Intent(action, Uri.fromParts("package", getPackageName(), null));
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            showStatus(request == REQUEST_OVERLAY ? R.string.overlay_required : R.string.audio_required);
        }
    }

    private boolean hasAudioPermission() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean audioPermanentlyDenied() {
        return !hasAudioPermission() && preferences.getBoolean(ASKED_AUDIO, false)
                && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
    }

    private void requestPermissionsForCapture() {
        if (audioPermanentlyDenied()) {
            showStatus(R.string.audio_required);
            launchSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, REQUEST_APP_SETTINGS);
            return;
        }
        List<String> missing = new ArrayList<>();
        if (!hasAudioPermission()) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !preferences.getBoolean(ASKED_NOTIFICATIONS, false)) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
            preferences.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply();
        }
        if (missing.isEmpty()) {
            requestProjection();
        } else {
            requestPermissions(missing.toArray(new String[0]), REQUEST_PERMISSIONS);
        }
    }

    private void requestProjection() {
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        Intent request = Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
        try {
            startActivityForResult(request, REQUEST_PROJECTION);
        } catch (ActivityNotFoundException e) {
            showStatus(R.string.start_failed);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == REQUEST_FILE_NOTIFICATIONS) {
            startOrResumeFiles(); // A denied notification does not block a user-initiated export.
            return;
        }
        if (request != REQUEST_PERMISSIONS) {
            return;
        }
        if (hasAudioPermission()) {
            requestProjection();
        } else {
            if (grants.length > 0) {
                preferences.edit().putBoolean(ASKED_AUDIO, true).apply();
            }
            showStatus(R.string.audio_required);
        }
    }

    private void pickDiagnosticsDestination() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "LocalCap-diagnostics.txt");
        try {
            startActivityForResult(intent, REQUEST_DIAGNOSTICS_EXPORT);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.model_picker_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void writeDiagnostics(Uri destination) {
        // A document provider can be slow even when the report itself is short.
        new Thread(() -> {
            int result;
            try (var output = getContentResolver().openOutputStream(destination, "wt")) {
                if (output == null) throw new IOException("Diagnostics document unavailable");
                output.write(InferenceDiagnostics.report(this).getBytes(StandardCharsets.UTF_8));
                result = R.string.diagnostics_saved;
            } catch (IOException | RuntimeException error) {
                result = R.string.diagnostics_save_failed;
            }
            int message = result;
            runOnUiThread(() -> Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show());
        }, "diagnostics-export").start();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        switch (request) {
            case REQUEST_DIAGNOSTICS_EXPORT:
                if (result == RESULT_OK && data != null && data.getData() != null) {
                    writeDiagnostics(data.getData());
                }
                break;
            case REQUEST_INPUT_FOLDER:
                if (result == RESULT_OK && data != null && data.getData() != null) {
                    Uri tree = data.getData();
                    int granted = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    boolean writable = (granted & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0;
                    try {
                        getContentResolver().takePersistableUriPermission(tree,
                                writable ? (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                                        : Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (SecurityException ignored) {
                        if (writable) {
                            try {
                                getContentResolver().takePersistableUriPermission(tree,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            } catch (SecurityException ignoredAgain) {
                                // Keep temporary read/write grant for this session if provider allows it.
                            }
                            writable = false;
                        }
                    }
                    inputFolderWritable = writable;
                    inputName = getString(R.string.file_folder_selected);
                    FileSubtitleService.clearCompleted();
                    scanInputFolder(tree, false);
                }
                break;
            case REQUEST_FILES:
            case REQUEST_SUBTITLES:
                if (result == RESULT_OK && data != null) {
                    receiveFiles(data, request == REQUEST_SUBTITLES);
                }
                break;
            case REQUEST_FILE_FOLDER:
                if (result == RESULT_OK && data != null && data.getData() != null) {
                    outputFolder = data.getData();
                    outputName = FileSubtitleService.treeDisplayPath(this, outputFolder,
                            getString(R.string.file_folder_selected));
                    FileSubtitleService.clearCompleted();
                    updateStatus();
                }
                break;
            case REQUEST_MODEL:
                if (result == RESULT_OK && data != null && data.getData() != null) {
                    models.start(data.getData());
                }
                break;
            case REQUEST_OVERLAY:
                if (Settings.canDrawOverlays(this)) {
                    requestPermissionsForCapture();
                } else {
                    showStatus(R.string.overlay_required);
                }
                break;
            case REQUEST_APP_SETTINGS:
                if (hasAudioPermission()) {
                    requestPermissionsForCapture();
                } else {
                    showStatus(R.string.audio_required);
                }
                break;
            case REQUEST_PROJECTION:
                if (result != RESULT_OK || data == null) {
                    showStatus(R.string.projection_required);
                    return;
                }
                ModelPack selected = selectedModel();
                if (FileSubtitleService.state().active()) {
                    screen.navigateTo(R.id.nav_files);
                    return;
                }
                if (selected == null || models.state().busy()) {
                    screen.openModels();
                    return;
                }
                showStatus(0);
                try {
                    startForegroundService(new Intent(this, CaptionService.class)
                            .setAction(CaptionService.ACTION_START)
                            .putExtra(CaptionService.EXTRA_CONSENT, data)
                            .putExtra(CaptionService.EXTRA_MODEL_PACK, selected.id()));
                } catch (IllegalStateException | SecurityException e) {
                    showStatus(R.string.start_failed);
                }
                break;
            default:
                break;
        }
    }

    private org.offlinecaptions.settings.UpdateChecker.CheckResult pendingUpdate;

    private void maybeAutoCheckForUpdates() {
        org.offlinecaptions.settings.UpdateChecker.checkStableAsync(BuildConfig.VERSION_NAME, result ->
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (result.ok() && result.updateAvailable()) {
                        presentHomeUpdateCard(result);
                    }
                }));
    }

    private void presentHomeUpdateCard(org.offlinecaptions.settings.UpdateChecker.CheckResult result) {
        pendingUpdate = result;
        screen.showUpdateCard(result.latestTag(),
                () -> showUpdateDialog(result),
                () -> {
                    pendingUpdate = null;
                    screen.hideUpdateCard();
                });
    }

    private void showUpdateDialog(org.offlinecaptions.settings.UpdateChecker.CheckResult result) {
        String targetUrl = result.htmlUrl().isEmpty() ? RELEASE_PAGE : result.htmlUrl();
        int padH = Math.round(24 * getResources().getDisplayMetrics().density);
        int padTop = Math.round(12 * getResources().getDisplayMetrics().density);
        int padBottom = Math.round(8 * getResources().getDisplayMetrics().density);

        androidx.core.widget.NestedScrollView scroll = new androidx.core.widget.NestedScrollView(this);
        android.widget.LinearLayout body = new android.widget.LinearLayout(this);
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        body.setPadding(padH, padTop, padH, padBottom);

        android.widget.TextView versions = new android.widget.TextView(this);
        versions.setText(getString(R.string.update_dialog_versions,
                "v" + BuildConfig.VERSION_NAME, result.latestTag()));
        versions.setTextSize(13.5f);
        versions.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                this, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF43493E));
        body.addView(versions);

        if (result.notes() != null && !result.notes().isBlank()) {
            android.widget.TextView notesView = new android.widget.TextView(this);
            notesView.setText(org.offlinecaptions.settings.ReleaseMarkdown.render(this, result.notes()));
            notesView.setTextSize(14f);
            notesView.setLineSpacing(Math.round(3 * getResources().getDisplayMetrics().density), 1f);
            notesView.setTextColor(com.google.android.material.color.MaterialColors.getColor(
                    this, com.google.android.material.R.attr.colorOnSurface, 0xFF191D16));
            notesView.setLinkTextColor(com.google.android.material.color.MaterialColors.getColor(
                    this, androidx.appcompat.R.attr.colorPrimary, 0xFF3D6938));
            notesView.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            notesView.setTextIsSelectable(true);
            android.widget.LinearLayout.LayoutParams notesLp = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            notesLp.topMargin = Math.round(12 * getResources().getDisplayMetrics().density);
            body.addView(notesView, notesLp);
        }

        scroll.addView(body);
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.update_available_title, result.latestTag()))
                .setView(scroll)
                .setPositiveButton(R.string.update_download, (d, w) -> openReleasePage(targetUrl))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void checkForUpdates(boolean userInitiated) {
        if (userInitiated) {
            Toast.makeText(this, R.string.update_checking, Toast.LENGTH_SHORT).show();
        }
        org.offlinecaptions.settings.UpdateChecker.checkAsync(BuildConfig.VERSION_NAME, result ->
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (result.ok() && result.updateAvailable()) {
                        if (!result.prerelease() && !org.offlinecaptions.settings.UpdateChecker.isPrereleaseTag(result.latestTag())) {
                            presentHomeUpdateCard(result);
                        }
                        showUpdateDialog(result);
                    } else if (userInitiated) {
                        if (result.ok()) {
                            new MaterialAlertDialogBuilder(this)
                                    .setTitle(R.string.check_updates)
                                    .setMessage(getString(R.string.update_latest, "v" + BuildConfig.VERSION_NAME))
                                    .setPositiveButton(android.R.string.ok, null)
                                    .setNeutralButton(R.string.update_open_releases, (d, w) -> openReleasePage(RELEASE_PAGE))
                                    .show();
                        } else {
                            new MaterialAlertDialogBuilder(this)
                                    .setTitle(R.string.check_updates)
                                    .setMessage(getString(R.string.update_check_failed, result.error()))
                                    .setPositiveButton(R.string.update_open_releases, (d, w) -> openReleasePage(RELEASE_PAGE))
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .show();
                        }
                    }
                }));
    }
}
