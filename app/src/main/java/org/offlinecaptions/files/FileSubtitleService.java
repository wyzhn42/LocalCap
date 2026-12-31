package org.offlinecaptions.files;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.offlinecaptions.MainActivity;
import org.offlinecaptions.R;
import org.offlinecaptions.ai.SubtitleCorrectorFactory;
import org.offlinecaptions.ai.SubtitleLanguages;
import org.offlinecaptions.core.SubtitleCorrector;
import org.offlinecaptions.core.SubtitleFormats;
import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.core.TranslationException;
import org.offlinecaptions.core.TranslationException.ErrorCode;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.ModelPackStore;
import org.offlinecaptions.recognition.models.SpeechPluginAdapters;
import org.offlinecaptions.session.InferenceDiagnostics;
import org.offlinecaptions.session.RecognitionSlot;
import org.offlinecaptions.session.RecognitionStatus;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.HardwareAcceleration;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Runs decoupled speech recognition, subtitle translation, and deletion tasks in the background. */
public final class FileSubtitleService extends Service {
    private static final String CHANNEL = "file_subtitles";
    private static final String CANCEL = "org.offlinecaptions.CANCEL_EXPORT";
    private static final int NOTIFICATION_ID = 2;

    public enum Step { WAITING, PROCESSING, EXPORTED, FAILED, CANCELLED }

    public enum TaskKind { TRANSCRIBE, FORMAT, TRANSLATE }

    public record Input(Uri uri, String name, String displayPath) {
        public Input(Uri uri, String name) {
            this(uri, name, name);
        }
    }

    public record TaskSpec(
            String id,
            TaskKind kind,
            String dependsOnId,
            Uri sourceUri,
            String sourceName,
            String displayPath,
            String sourceMediaName,
            boolean externalSubtitle,
            boolean bilingual,
            boolean deleteSourceAfter,
            String targetLangCode,
            String targetLangTag,
            String resolvedSourceLang,
            String resolvedSpeechModel,
            String resolvedExecDevice,
            long resolvedGeneratedAtMs,
            int checkpointIndex,
            boolean useLanguageSubfolder
    ) {
        public boolean isSourceStage() {
            return kind == TaskKind.TRANSCRIBE || kind == TaskKind.FORMAT;
        }

        public TaskSpec withResolvedSource(Uri uri, String displayName, String sourceLang,
                                           String mediaName, String speechModel, String execDevice,
                                           long generatedAtMs) {
            String resolvedMedia = (sourceMediaName != null && !sourceMediaName.isBlank())
                    ? sourceMediaName : (mediaName == null ? "" : mediaName);
            return new TaskSpec(id, kind, dependsOnId, uri, displayName, displayPath, resolvedMedia,
                    externalSubtitle, bilingual, deleteSourceAfter, targetLangCode, targetLangTag,
                    sourceLang == null ? "" : sourceLang,
                    speechModel == null ? "" : speechModel,
                    execDevice == null ? "" : execDevice,
                    generatedAtMs, checkpointIndex, useLanguageSubfolder);
        }

        public TaskSpec withCheckpointIndex(int index) {
            return new TaskSpec(id, kind, dependsOnId, sourceUri, sourceName, displayPath, sourceMediaName,
                    externalSubtitle, bilingual, deleteSourceAfter, targetLangCode, targetLangTag,
                    resolvedSourceLang, resolvedSpeechModel, resolvedExecDevice, resolvedGeneratedAtMs,
                    index, useLanguageSubfolder);
        }

        public TaskSpec withLanguageSubfolder(boolean use) {
            return new TaskSpec(id, kind, dependsOnId, sourceUri, sourceName, displayPath, sourceMediaName,
                    externalSubtitle, bilingual, deleteSourceAfter, targetLangCode, targetLangTag,
                    resolvedSourceLang, resolvedSpeechModel, resolvedExecDevice, resolvedGeneratedAtMs,
                    checkpointIndex, use);
        }

        public TaskSpec clearedDependencySource() {
            String resetSourceName = externalSubtitle
                    ? (sourceName == null ? "" : sourceName)
                    : sourceMediaName;
            return new TaskSpec(id, kind, dependsOnId, null, resetSourceName, displayPath, sourceMediaName,
                    externalSubtitle, bilingual, deleteSourceAfter, targetLangCode, targetLangTag,
                    "", "", "", 0L, checkpointIndex, useLanguageSubfolder);
        }

        public boolean hasDependency() {
            return dependsOnId != null && !dependsOnId.isEmpty();
        }
    }

    public record Result(String taskId, TaskKind kind, String name, Step step, String output, int message,
                         FileFailureClassifier.Kind failureKind, String errorCode, String detail,
                         String targetLangTag, boolean bilingual) {
        public Result(String name, Step step, String output, int message,
                      FileFailureClassifier.Kind failureKind) {
            this("", TaskKind.TRANSCRIBE, name, step, output, message, failureKind,
                    failureKind == FileFailureClassifier.Kind.NONE ? "" : FileFailureClassifier.defaultCode(failureKind),
                    "", "", false);
        }

        public Result(String name, Step step, String output, int message) {
            this(name, step, output, message, FileFailureClassifier.Kind.NONE);
        }
    }

    public record State(boolean active, boolean cancelling, boolean resumable, List<Result> results,
                        int percent, long etaSeconds, int message,
                        String sourceName, String destinationName, String modelId) {
        State(boolean active, boolean cancelling, boolean resumable, List<Result> results,
              int percent, long etaSeconds, int message) {
            this(active, cancelling, resumable, results, percent, etaSeconds, message, "", "", "");
        }

        State(boolean active, boolean cancelling, List<Result> results, int percent, int message) {
            this(active, cancelling, false, results, percent, -1, message, "", "", "");
        }
    }

    /**
     * Shared export options for both media and subtitle inputs: Stage 1 writes the source SRT
     * (transcribe or format), and Stage 2 optionally translates/merges it and cleans up Stage 1's
     * temporary output when {@code generateOriginal} is false.
     *
     * @param bilingual when translated subtitles are written, merge source and translation into one file
     */
    public record BatchOptions(boolean generateOriginal, boolean generateTranslated, boolean bilingual) {
        public static final BatchOptions DEFAULT = new BatchOptions(true, false, false);

        /** Maps the export language setting uniformly for media and subtitle inputs. */
        public static BatchOptions forExport(String exportLanguage) {
            return switch (exportLanguage == null ? "" : exportLanguage) {
                case SubtitleLanguages.EXPORT_TARGET ->
                        new BatchOptions(false, true, false);
                case SubtitleLanguages.EXPORT_BOTH ->
                        new BatchOptions(true, true, false);
                case SubtitleLanguages.EXPORT_MERGED ->
                        new BatchOptions(false, true, true);
                default -> new BatchOptions(true, false, false);
            };
        }

        public boolean hasAction() { return generateOriginal || generateTranslated; }
        public boolean needsTranslation() { return generateTranslated; }
        public boolean needsOutputFolder() { return hasAction(); }
        public String suffix() { return bilingual ? "bilingual" : "translated"; }
    }

    private record Grant(Uri uri, int flags) {}
    private record Request(List<TaskSpec> tasks, Uri inputFolder, Uri directory, String sourceName,
                           String destinationName, String modelId, List<Grant> grants, String id,
                           List<Result> results, boolean persistent, boolean pauseBased,
                           boolean includeIntro) {}
    private record RetrySnapshot(List<TaskSpec> tasks, Uri inputFolder, Uri directory,
                                 String sourceName, String destinationName, String modelId,
                                 List<Grant> grants, boolean pauseBased, boolean includeIntro,
                                 String jobId) {}
    private record CorrectorKey(String targetLangCode, boolean bilingual, boolean allowCorrection) {}

    private static final String JOURNAL = "file-export";
    private static final String ACTIVE = "active";
    private static boolean loaded;

    private static final Set<Runnable> listeners = new HashSet<>();
    private static State state = new State(false, false, Collections.emptyList(), -1, 0);
    private static Request request;
    private static RetrySnapshot lastRetry;
    private static Context appContext;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;
    private volatile Thread translatorThread;
    private volatile boolean stopping;
    private PowerManager.WakeLock wakeLock;

    public static boolean supportsResume() { return request != null && request.persistent(); }

    public static boolean canRetryFailed() {
        return !state.active() && !state.resumable() && lastRetry != null && !lastRetry.tasks().isEmpty();
    }

    public static State state() {
        return state;
    }

    public static void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public static void clearCompleted() {
        if (!state.active() && !state.resumable()) {
            discardLastRetry(appContext);
            update(new State(false, false, Collections.emptyList(), -1, 0));
        }
    }

    private static void discardLastRetry(Context context) {
        RetrySnapshot old = lastRetry;
        lastRetry = null;
        if (old == null || context == null) return;
        releaseGrantsList(context.getContentResolver(), old.grants());
        deleteJobDir(context, old.jobId());
    }

    private static void deleteJobDir(Context context, String jobId) {
        if (context == null || jobId == null || jobId.isEmpty()) return;
        Path dir = context.getNoBackupFilesDir().toPath().resolve("file-export").resolve(jobId);
        if (!Files.exists(dir)) return;
        try (var paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) {
                Files.deleteIfExists(path);
            }
        } catch (IOException error) {
            Log.w("LocalCapFiles", "Unable to remove checkpoints", error);
        }
    }

    public static String documentName(Context context, Uri uri, String fallback) {
        return FileSubtitleExporter.displayName(context.getContentResolver(), uri, fallback);
    }

    /** Extract a human-readable relative path from a SAF tree URI when supported by the provider. */
    public static String treeDisplayPath(Context context, Uri tree, String fallback) {
        if (tree == null) return fallback;
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
            if ("com.android.externalstorage.documents".equals(tree.getAuthority()) && docId != null) {
                int colon = docId.indexOf(':');
                if (colon >= 0) {
                    String volume = docId.substring(0, colon);
                    String path = docId.substring(colon + 1).replaceAll("^/+", "").replaceAll("/+$", "");
                    if (!path.isEmpty()) {
                        return "primary".equalsIgnoreCase(volume) ? path : volume + "/" + path;
                    }
                }
            }
            Uri root = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
            return documentName(context, root, fallback);
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    public static boolean isSubtitleFile(String name) {
        return SubtitleFormats.isSubtitleName(name);
    }

    public static boolean allSubtitles(List<Input> inputs) {
        return inputs != null && !inputs.isEmpty()
                && inputs.stream().allMatch(input -> isSubtitleFile(input.name()));
    }

    /** Keeps only inputs that have a configured action so skipped files are never marked failed. */
    public static List<Input> filterActionable(List<Input> inputs, BatchOptions options) {
        if (inputs == null || inputs.isEmpty() || options == null || !options.hasAction()) {
            return Collections.emptyList();
        }
        return new ArrayList<>(inputs);
    }

    /**
     * Expands selected media and subtitle files into a unified two-stage task plan:
     * Stage 1 exports the source SRT ({@link TaskKind#TRANSCRIBE} for media, {@link TaskKind#FORMAT}
     * for external subtitles); Stage 2 ({@link TaskKind#TRANSLATE}) optionally translates/merges it
     * and deletes Stage 1's temporary output when {@code generateOriginal} is false.
     */
    public static List<TaskSpec> buildTaskPlan(List<Input> inputs, BatchOptions options,
                                               String targetLangCode, String targetLangTag) {
        if (inputs == null || inputs.isEmpty() || options == null || !options.hasAction()) {
            return Collections.emptyList();
        }
        String safeCode = targetLangCode == null ? "" : targetLangCode.trim();
        String safeTag = (targetLangTag == null || targetLangTag.isBlank())
                ? SubtitleLanguages.bcp47Tag(safeCode) : targetLangTag.trim();
        List<TaskSpec> tasks = new ArrayList<>();
        int cp = 0;
        for (Input input : inputs) {
            boolean isSub = isSubtitleFile(input.name());
            String stage1Id = (isSub ? "fmt:" : "tr:") + input.displayPath();
            TaskKind stage1Kind = isSub ? TaskKind.FORMAT : TaskKind.TRANSCRIBE;
            String mediaName = isSub ? "" : input.name();
            tasks.add(new TaskSpec(stage1Id, stage1Kind, "", input.uri(), input.name(),
                    input.displayPath(), mediaName, isSub, false, false,
                    "", "", "", "", "", 0L, cp++, false));
            if (options.generateTranslated()) {
                String tlId = "tl:" + input.displayPath();
                tasks.add(new TaskSpec(tlId, TaskKind.TRANSLATE, stage1Id, null, input.name(),
                        input.displayPath(), mediaName, isSub, options.bilingual(),
                        !options.generateOriginal(), safeCode, safeTag,
                        "", "", "", 0L, cp++, false));
            }
        }
        return assignLanguageSubfolders(tasks);
    }

    /**
     * Enables language-named output subfolders only when a job keeps multiple distinct language
     * outputs (e.g. kept source + translation, or multiple translation targets/modes).
     * Intermediate source SRTs marked for deletion never get their own subfolder.
     */
    public static List<TaskSpec> assignLanguageSubfolders(List<TaskSpec> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> deletedSourceIds = new HashSet<>();
        for (TaskSpec task : tasks) {
            if (task.kind() == TaskKind.TRANSLATE && task.hasDependency() && task.deleteSourceAfter()) {
                deletedSourceIds.add(task.dependsOnId());
            }
        }
        boolean hasKeptSource = false;
        boolean hasTranslate = false;
        Set<String> translateOutputs = new HashSet<>();
        for (TaskSpec task : tasks) {
            if (task.isSourceStage() && !deletedSourceIds.contains(task.id())) {
                hasKeptSource = true;
            } else if (task.kind() == TaskKind.TRANSLATE) {
                hasTranslate = true;
                String rawTag = (task.targetLangTag() == null || task.targetLangTag().isBlank())
                        ? task.targetLangCode() : task.targetLangTag();
                String normalized = SubtitleLanguages.bcp47Tag(rawTag).toLowerCase(java.util.Locale.ROOT);
                translateOutputs.add((task.bilingual() ? "bi:" : "tl:") + normalized);
            }
        }
        boolean multiLanguage = (hasKeptSource && hasTranslate) || translateOutputs.size() > 1;
        List<TaskSpec> assigned = new ArrayList<>(tasks.size());
        for (TaskSpec task : tasks) {
            boolean use = multiLanguage
                    && !(task.isSourceStage() && deletedSourceIds.contains(task.id()));
            assigned.add(task.withLanguageSubfolder(use));
        }
        return assigned;
    }

    /** Computes default checked task IDs, skipping external subtitles already in the target language when translating. */
    public static Set<String> defaultCheckedTaskIds(List<TaskSpec> plan) {
        Set<String> checked = new LinkedHashSet<>();
        if (plan == null) return checked;
        Set<String> skippedIds = new HashSet<>();
        for (TaskSpec task : plan) {
            if (task.kind() == TaskKind.TRANSLATE && task.externalSubtitle()
                    && SubtitleLanguages.isAlreadyTargetLanguage(task.sourceName(), task.targetLangTag())) {
                skippedIds.add(task.id());
                if (task.hasDependency()) {
                    skippedIds.add(task.dependsOnId());
                }
            }
        }
        for (TaskSpec task : plan) {
            if (!skippedIds.contains(task.id())) {
                checked.add(task.id());
            }
        }
        return checked;
    }

    /** Dependency-aware toggle: checking TRANSLATE checks upstream Stage 1; unchecking Stage 1 unchecks dependent TRANSLATE. */
    public static Set<String> toggleTaskChecked(List<TaskSpec> plan, Set<String> currentChecked,
                                                String taskId, boolean checked) {
        Set<String> next = new LinkedHashSet<>(currentChecked == null ? Collections.emptySet() : currentChecked);
        if (plan == null || taskId == null) return next;
        TaskSpec target = null;
        for (TaskSpec spec : plan) {
            if (spec.id().equals(taskId)) {
                target = spec;
                break;
            }
        }
        if (target == null) return next;
        if (checked) {
            next.add(taskId);
            if (target.hasDependency()) {
                next.add(target.dependsOnId());
            }
        } else {
            next.remove(taskId);
            for (TaskSpec spec : plan) {
                if (taskId.equals(spec.dependsOnId())) {
                    next.remove(spec.id());
                }
            }
        }
        return next;
    }

    /**
     * Builds a targeted retry list from finished tasks:
     * failed TRANSLATE whose upstream Stage 1 already succeeded retries ONLY TRANSLATE (preserving its
     * resolved source URI and checkpoint index); failed Stage 1 re-queues its dependent TRANSLATE too.
     */
    public static List<TaskSpec> buildRetryTasks(List<TaskSpec> allTasks, List<Result> results) {
        if (allTasks == null || results == null) return Collections.emptyList();
        Map<String, TaskSpec> byId = new LinkedHashMap<>();
        Map<String, Result> resultById = new HashMap<>();
        for (int i = 0; i < allTasks.size() && i < results.size(); i++) {
            TaskSpec spec = allTasks.get(i);
            byId.put(spec.id(), spec);
            resultById.put(spec.id(), results.get(i));
        }
        LinkedHashMap<String, TaskSpec> queued = new LinkedHashMap<>();
        for (int i = 0; i < allTasks.size() && i < results.size(); i++) {
            if (results.get(i).step() != Step.FAILED) continue;
            TaskSpec spec = allTasks.get(i);
            if (spec.kind() == TaskKind.TRANSLATE && spec.hasDependency()) {
                Result upstream = resultById.get(spec.dependsOnId());
                if (upstream != null && upstream.step() == Step.EXPORTED && spec.sourceUri() != null) {
                    // Upstream Stage 1 already saved cleanly: retry ONLY translation.
                    queued.put(spec.id(), spec);
                } else {
                    TaskSpec upstreamSpec = byId.get(spec.dependsOnId());
                    if (upstreamSpec != null) {
                        queued.putIfAbsent(upstreamSpec.id(), upstreamSpec);
                    }
                    queued.put(spec.id(), spec.clearedDependencySource());
                }
            } else {
                queued.put(spec.id(), spec);
            }
        }
        // Preserve original topological order (upstream Stage 1 before dependent TRANSLATE).
        List<TaskSpec> ordered = new ArrayList<>();
        for (TaskSpec spec : allTasks) {
            TaskSpec chosen = queued.get(spec.id());
            if (chosen != null) ordered.add(chosen);
        }
        return ordered;
    }

    /** Restore metadata only; a user gesture is required to start a foreground service. */
    public static void restore(Context context) {
        if (loaded) return;
        loaded = true;
        String saved = context.getSharedPreferences(JOURNAL, MODE_PRIVATE).getString(ACTIVE, null);
        if (saved == null) return;
        try {
            JSONObject json = new JSONObject(saved);
            String id = UUID.fromString(json.getString("id")).toString();
            List<TaskSpec> tasks = new ArrayList<>();
            List<Result> results = new ArrayList<>();
            if (json.has("tasks")) {
                JSONArray items = json.getJSONArray("tasks");
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    String rawKind = item.optString("kind", "TRANSCRIBE");
                    if ("DELETE_SUBTITLE".equals(rawKind)) {
                        continue;
                    }
                    TaskKind kind = parseKind(rawKind);
                    String srcUriText = item.optString("source_uri", "");
                    Uri srcUri = srcUriText.isEmpty() ? null : Uri.parse(srcUriText);
                    TaskSpec spec = new TaskSpec(
                            item.getString("id"),
                            kind,
                            item.optString("depends_on", ""),
                            srcUri,
                            item.getString("source_name"),
                            item.getString("display"),
                            item.optString("media_name", ""),
                            item.optBoolean("external_sub", false),
                            item.optBoolean("bilingual", false),
                            item.optBoolean("delete_source_after", false),
                            item.optString("target_lang_code", ""),
                            item.optString("target_lang_tag", ""),
                            item.optString("resolved_src_lang", ""),
                            item.optString("resolved_model", ""),
                            item.optString("resolved_device", ""),
                            item.optLong("resolved_generated_ms", 0L),
                            item.optInt("checkpoint_index", i),
                            item.optBoolean("use_lang_subfolder", false));
                    tasks.add(spec);
                    Step step = item.optBoolean("exported") ? Step.EXPORTED : Step.WAITING;
                    results.add(new Result(spec.id(), spec.kind(), spec.displayPath(), step,
                            item.optString("output"), 0, FileFailureClassifier.Kind.NONE, "", "",
                            spec.targetLangTag(), spec.bilingual()));
                }
            } else if (json.has("items")) {
                // Backward compatibility for jobs persisted before task decoupling.
                JSONArray items = json.getJSONArray("items");
                List<Input> legacyInputs = new ArrayList<>();
                Map<String, JSONObject> legacyMap = new HashMap<>();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.getJSONObject(i);
                    String display = item.getString("display");
                    legacyInputs.add(new Input(Uri.parse(item.getString("uri")), item.getString("name"), display));
                    legacyMap.put(display, item);
                }
                BatchOptions options = new BatchOptions(
                        json.optBoolean("opt_gen_orig", true),
                        json.optBoolean("opt_gen_trans", false),
                        json.optBoolean("opt_bilingual", false));
                tasks = buildTaskPlan(legacyInputs, options, "Simplified Chinese", "zh-CN");
                for (TaskSpec spec : tasks) {
                    JSONObject legacy = legacyMap.get(spec.displayPath());
                    boolean exported = legacy != null && legacy.optBoolean("exported");
                    results.add(new Result(spec.id(), spec.kind(), spec.displayPath(),
                            exported ? Step.EXPORTED : Step.WAITING,
                            exported ? legacy.optString("output") : "", 0,
                            FileFailureClassifier.Kind.NONE, "", "",
                            spec.targetLangTag(), spec.bilingual()));
                }
            }
            if (tasks.isEmpty()) {
                context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().remove(ACTIVE).apply();
                return;
            }
            List<Grant> grants = new ArrayList<>();
            JSONArray permissions = json.getJSONArray("grants");
            for (int i = 0; i < permissions.length(); i++) {
                JSONObject permission = permissions.getJSONObject(i);
                grants.add(new Grant(Uri.parse(permission.getString("uri")), permission.getInt("flags")));
            }
            String dirText = json.optString("directory", "");
            Uri directory = dirText.isEmpty() ? null : Uri.parse(dirText);
            String modelId = json.optString("model", "");
            String sourceName = json.optString("source_name", "");
            String destinationName = json.optString("destination_name", "");
            if (destinationName.isEmpty() && directory != null) {
                destinationName = treeDisplayPath(context, directory, context.getString(R.string.file_folder_selected));
            }
            request = new Request(Collections.synchronizedList(new ArrayList<>(tasks)),
                    null, directory, sourceName, destinationName, modelId,
                    grants, id, Collections.synchronizedList(new ArrayList<>(results)),
                    true, json.optBoolean("pause_based", false),
                    json.optBoolean("include_intro", CaptionSettings.DEFAULT_EXPORT_INCLUDE_INTRO));
            update(new State(false, false, true, List.copyOf(results), -1, -1, R.string.file_resume_ready,
                    request.sourceName(), request.destinationName(), request.modelId()));
        } catch (IllegalArgumentException | JSONException error) {
            Log.w("LocalCapFiles", "Invalid saved job", error);
            context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().remove(ACTIVE).apply();
        }
    }

    private static TaskKind parseKind(String value) {
        return switch (value == null ? "" : value) {
            case "TRANSLATE" -> TaskKind.TRANSLATE;
            case "FORMAT" -> TaskKind.FORMAT;
            default -> TaskKind.TRANSCRIBE;
        };
    }

    public static void start(Context context, List<Input> inputs, Uri inputFolder, String sourceName,
                             Uri folder, String destinationName, ModelPack model, boolean pauseBased) {
        start(context, inputs, inputFolder, sourceName, folder, destinationName, model, pauseBased,
                BatchOptions.DEFAULT);
    }

    public static void start(Context context, List<Input> inputs, Uri inputFolder, String sourceName,
                             Uri folder, String destinationName, ModelPack model, boolean pauseBased,
                             BatchOptions options) {
        var prefs = CaptionSettings.preferences(context);
        String targetCode = SubtitleCorrectorFactory.resolveTargetLanguage(prefs, true);
        String targetTag = SubtitleLanguages.bcp47Tag(targetCode);
        boolean includeIntro = prefs.getBoolean(CaptionSettings.EXPORT_INCLUDE_INTRO,
                CaptionSettings.DEFAULT_EXPORT_INCLUDE_INTRO);
        List<TaskSpec> plan = buildTaskPlan(inputs, options, targetCode, targetTag);
        startTasks(context, plan, inputFolder, sourceName, folder, destinationName, model, pauseBased, includeIntro);
    }

    public static void startTasks(Context context, List<TaskSpec> tasks, Uri inputFolder, String sourceName,
                                  Uri folder, String destinationName, ModelPack model, boolean pauseBased) {
        boolean includeIntro = CaptionSettings.preferences(context).getBoolean(
                CaptionSettings.EXPORT_INCLUDE_INTRO, CaptionSettings.DEFAULT_EXPORT_INCLUDE_INTRO);
        startTasks(context, tasks, inputFolder, sourceName, folder, destinationName, model, pauseBased, includeIntro);
    }

    public static void startTasks(Context context, List<TaskSpec> tasks, Uri inputFolder, String sourceName,
                                  Uri folder, String destinationName, ModelPack model, boolean pauseBased,
                                  boolean includeIntro) {
        restore(context);
        if (state.active() || request != null || tasks == null || tasks.isEmpty()) return;
        discardLastRetry(context);
        List<TaskSpec> planned = assignLanguageSubfolders(tasks);
        List<TaskSpec> indexed = new ArrayList<>(planned.size());
        for (int i = 0; i < planned.size(); i++) {
            indexed.add(planned.get(i).withCheckpointIndex(i));
        }
        startInternal(context, indexed, inputFolder, sourceName, folder, destinationName,
                model, pauseBased, includeIntro, Collections.emptyList(), UUID.randomUUID().toString());
    }

    public static boolean retryFailed(Context context, ModelPack fallbackModel) {
        restore(context);
        if (!canRetryFailed()) return false;
        RetrySnapshot retry = lastRetry;
        boolean hasTranscribe = retry.tasks().stream().anyMatch(t -> t.kind() == TaskKind.TRANSCRIBE);
        ModelPack model = null;
        if (hasTranscribe) {
            model = new ModelLibrary(context).available(retry.modelId());
            if (model == null) model = fallbackModel;
            if (model == null) return false;
        }
        lastRetry = null;
        String jobId = (retry.jobId() == null || retry.jobId().isEmpty())
                ? UUID.randomUUID().toString() : retry.jobId();
        startInternal(context, retry.tasks(), retry.inputFolder(), retry.sourceName(), retry.directory(),
                retry.destinationName(), model, retry.pauseBased(), retry.includeIntro(), retry.grants(), jobId);
        return state.active();
    }

    private static void startInternal(Context context, List<TaskSpec> tasks, Uri inputFolder,
                                      String sourceName, Uri folder, String destinationName,
                                      ModelPack model, boolean pauseBased, boolean includeIntro,
                                      List<Grant> carriedGrants, String jobId) {
        if (tasks == null || tasks.isEmpty()) {
            releaseGrantsList(context.getContentResolver(), carriedGrants);
            deleteJobDir(context, jobId);
            return;
        }
        boolean hasTranscribe = tasks.stream().anyMatch(t -> t.kind() == TaskKind.TRANSCRIBE);
        if (hasTranscribe && model == null) {
            releaseGrantsList(context.getContentResolver(), carriedGrants);
            deleteJobDir(context, jobId);
            return;
        }
        if (folder == null) {
            releaseGrantsList(context.getContentResolver(), carriedGrants);
            deleteJobDir(context, jobId);
            return;
        }
        List<Grant> grants = new ArrayList<>(carriedGrants);
        ContentResolver resolver = context.getContentResolver();
        int read = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        int readWrite = read | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        boolean persistent = true;
        if (inputFolder != null) {
            persistent = holdGrant(resolver, inputFolder, read, grants);
        } else {
            for (TaskSpec task : tasks) {
                if (task.sourceUri() != null && !task.hasDependency()) {
                    persistent &= holdGrant(resolver, task.sourceUri(), read, grants);
                }
            }
        }
        persistent &= holdGrant(resolver, folder, readWrite, grants);
        List<Result> pending = new ArrayList<>(tasks.size());
        for (TaskSpec task : tasks) {
            pending.add(new Result(task.id(), task.kind(), task.displayPath(), Step.WAITING,
                    "", 0, FileFailureClassifier.Kind.NONE, "", "",
                    task.targetLangTag(), task.bilingual()));
        }
        String safeSource = sourceName == null ? "" : sourceName;
        String safeDestination = destinationName == null ? "" : destinationName;
        String modelId = model == null ? "" : model.id();
        request = new Request(Collections.synchronizedList(new ArrayList<>(tasks)),
                inputFolder, folder, safeSource, safeDestination, modelId, grants,
                jobId, Collections.synchronizedList(pending), persistent, pauseBased, includeIntro);
        if (persistent && !save(context, request)) {
            releaseGrants(resolver, request);
            deleteJobDir(context, jobId);
            request = null;
            update(new State(false, false, List.copyOf(pending), -1, R.string.file_start_failed));
            return;
        }
        launch(context);
    }

    public static void resume(Context context) {
        if (state.resumable() && request != null) launch(context);
    }

    public static void discard(Context context) {
        if (!state.active() && request != null) {
            discardLastRetry(context);
            cleanup(context, request, true, true);
            request = null;
            update(new State(false, false, Collections.emptyList(), -1, 0));
        }
    }

    private static void launch(Context context) {
        appContext = context.getApplicationContext();
        Request job = request;
        List<Result> pending = results(job);
        boolean hasTranscribe = tasksCopy(job).stream().anyMatch(t -> t.kind() == TaskKind.TRANSCRIBE);
        update(new State(true, false, false, pending, -1, -1,
                hasTranscribe ? R.string.status_preparing : R.string.file_preparing,
                job.sourceName(), job.destinationName(), job.modelId()));
        try {
            context.startForegroundService(new Intent(context, FileSubtitleService.class));
        } catch (RuntimeException error) {
            Log.w("LocalCapFiles", "Unable to start file export", error);
            if (!job.persistent()) {
                cleanup(context, job, true, true);
                request = null;
            }
            update(new State(false, false, job.persistent(), pending, -1, -1, R.string.file_start_failed,
                    job.persistent() ? job.sourceName() : "",
                    job.persistent() ? job.destinationName() : "",
                    job.persistent() ? job.modelId() : ""));
        }
    }

    private static boolean save(Context context, Request job) {
        if (!job.persistent()) return true;
        try {
            JSONObject json = new JSONObject().put("id", job.id())
                    .put("directory", job.directory() == null ? "" : job.directory().toString())
                    .put("source_name", job.sourceName())
                    .put("destination_name", job.destinationName())
                    .put("model", job.modelId())
                    .put("pause_based", job.pauseBased())
                    .put("include_intro", job.includeIntro());
            JSONArray items = new JSONArray();
            synchronized (job.results()) {
                List<TaskSpec> specs = tasksCopy(job);
                for (int i = 0; i < specs.size() && i < job.results().size(); i++) {
                    TaskSpec spec = specs.get(i);
                    Result result = job.results().get(i);
                    items.put(new JSONObject()
                            .put("id", spec.id())
                            .put("kind", spec.kind().name())
                            .put("depends_on", spec.dependsOnId() == null ? "" : spec.dependsOnId())
                            .put("source_uri", spec.sourceUri() == null ? "" : spec.sourceUri().toString())
                            .put("source_name", spec.sourceName())
                            .put("display", spec.displayPath())
                            .put("media_name", spec.sourceMediaName() == null ? "" : spec.sourceMediaName())
                            .put("external_sub", spec.externalSubtitle())
                            .put("bilingual", spec.bilingual())
                            .put("delete_source_after", spec.deleteSourceAfter())
                            .put("target_lang_code", spec.targetLangCode() == null ? "" : spec.targetLangCode())
                            .put("target_lang_tag", spec.targetLangTag() == null ? "" : spec.targetLangTag())
                            .put("resolved_src_lang", spec.resolvedSourceLang() == null ? "" : spec.resolvedSourceLang())
                            .put("resolved_model", spec.resolvedSpeechModel() == null ? "" : spec.resolvedSpeechModel())
                            .put("resolved_device", spec.resolvedExecDevice() == null ? "" : spec.resolvedExecDevice())
                            .put("resolved_generated_ms", spec.resolvedGeneratedAtMs())
                            .put("checkpoint_index", spec.checkpointIndex())
                            .put("use_lang_subfolder", spec.useLanguageSubfolder())
                            .put("exported", result.step() == Step.EXPORTED)
                            .put("output", result.output()));
                }
                JSONArray grants = new JSONArray();
                for (Grant grant : job.grants()) {
                    grants.put(new JSONObject().put("uri", grant.uri().toString()).put("flags", grant.flags()));
                }
                json.put("tasks", items).put("grants", grants);
                return context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().putString(ACTIVE, json.toString()).commit();
            }
        } catch (JSONException error) {
            return false;
        }
    }

    private static Path jobDir(Context context, Request job) {
        return context.getNoBackupFilesDir().toPath().resolve("file-export").resolve(job.id());
    }

    private static void cleanup(Context context, Request job, boolean shouldReleaseGrants, boolean deleteCheckpoints) {
        context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().remove(ACTIVE).commit();
        Path directory = jobDir(context, job);
        if (!Files.exists(directory)) {
            if (shouldReleaseGrants) releaseGrants(context.getContentResolver(), job);
            return;
        }
        if (deleteCheckpoints) {
            // Remove unpublished placeholder documents for unfinished tasks only.
            List<TaskSpec> specs = tasksCopy(job);
            List<Result> res = results(job);
            for (int i = 0; i < specs.size() && i < res.size(); i++) {
                if (res.get(i).step() == Step.EXPORTED) continue;
                try {
                    ExportCheckpoint cp = new ExportCheckpoint(directory, specs.get(i).checkpointIndex());
                    if (cp.target != null) {
                        android.provider.DocumentsContract.deleteDocument(context.getContentResolver(), cp.target);
                    }
                    if (cp.translatedTarget != null) {
                        android.provider.DocumentsContract.deleteDocument(context.getContentResolver(), cp.translatedTarget);
                    }
                } catch (IOException | RuntimeException error) {
                    Log.w("LocalCapFiles", "Unable to remove incomplete SRT", error);
                }
            }
            deleteJobDir(context, job.id());
        }
        if (shouldReleaseGrants) {
            releaseGrants(context.getContentResolver(), job);
        }
    }

    public static void cancel(Context context) {
        if (state.active() && !state.cancelling()) {
            context.startService(new Intent(context, FileSubtitleService.class).setAction(CANCEL));
        }
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && CANCEL.equals(intent.getAction())) {
            cancelWorker();
            return START_NOT_STICKY;
        }
        restore(this);
        if (request == null || !state.active()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (worker != null) {
            return START_NOT_STICKY;
        }
        Request job = request;
        try {
            int type = Build.VERSION.SDK_INT >= 35 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                    : ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
            startForeground(NOTIFICATION_ID, notification(), type);
            PowerManager power = getSystemService(PowerManager.class);
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocalCap:file-export");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(6 * 60 * 60 * 1000L);
            stopping = false;
            worker = new Thread(() -> runBatch(job), "file-subtitles");
            worker.start();
        } catch (RuntimeException error) {
            Log.w("LocalCapFiles", "Unable to start file service", error);
            done(job, R.string.file_start_failed, false);
        }
        return START_NOT_STICKY;
    }

    private void runBatch(Request job) {
        List<TaskSpec> initialTasks = tasksCopy(job);
        List<Result> initialResults = results(job);
        int size = initialTasks.size();

        List<Integer> formatIndices = new ArrayList<>();
        List<Integer> transcribeIndices = new ArrayList<>();
        List<Integer> translateIndices = new ArrayList<>();
        Set<String> deletedSourceIds = new HashSet<>();
        Map<String, List<Integer>> dependentsByUpstream = new HashMap<>();
        Map<String, Integer> indexById = new HashMap<>();

        for (int i = 0; i < size; i++) {
            TaskSpec spec = initialTasks.get(i);
            indexById.put(spec.id(), i);
            if (spec.hasDependency()) {
                dependentsByUpstream.computeIfAbsent(spec.dependsOnId(), k -> new ArrayList<>()).add(i);
                if (spec.kind() == TaskKind.TRANSLATE && spec.deleteSourceAfter()) {
                    deletedSourceIds.add(spec.dependsOnId());
                }
            }
            if (initialResults.get(i).step() == Step.EXPORTED) continue;
            switch (spec.kind()) {
                case FORMAT -> formatIndices.add(i);
                case TRANSCRIBE -> transcribeIndices.add(i);
                case TRANSLATE -> translateIndices.add(i);
            }
        }

        double[] taskFractions = new double[size];
        double[] taskWeights = new double[size];
        for (int i = 0; i < size; i++) {
            TaskKind kind = initialTasks.get(i).kind();
            taskWeights[i] = switch (kind) {
                case TRANSCRIBE -> 2.0;
                case TRANSLATE -> 1.0;
                case FORMAT -> 0.25;
            };
            taskFractions[i] = initialResults.get(i).step() == Step.EXPORTED ? 1.0 : 0.0;
        }
        AtomicLong lastProgressPost = new AtomicLong();
        AtomicLong lastEta = new AtomicLong(-1L);

        int problem = 0;
        ModelLibrary library = new ModelLibrary(this);
        var prefs = CaptionSettings.preferences(this);
        boolean localLlm = "local".equals(prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online"));
        boolean hasStage1 = !formatIndices.isEmpty() || !transcribeIndices.isEmpty();
        boolean needsExporter = hasStage1 || !translateIndices.isEmpty();

        try {
            Path directory = jobDir(this, job);
            Files.createDirectories(directory);
            FileSubtitleExporter exporter = needsExporter ? new FileSubtitleExporter(this, job.directory()) : null;

            boolean pipelineOnline = hasStage1 && !translateIndices.isEmpty() && !localLlm;
            BlockingQueue<Integer> translateQueue = new LinkedBlockingQueue<>();
            AtomicBoolean translatorStarted = new AtomicBoolean();
            Thread tlThread = null;

            if (pipelineOnline && exporter != null) {
                // Seed independent and already-resolved dependent translations immediately.
                for (int idx : translateIndices) {
                    TaskSpec spec = initialTasks.get(idx);
                    if (!spec.hasDependency() || spec.sourceUri() != null) {
                        translateQueue.offer(idx);
                    }
                }
                tlThread = startTranslatorThread(job, exporter, library, directory, translateQueue,
                        taskFractions, taskWeights, lastProgressPost, lastEta);
                translatorThread = tlThread;
                translatorStarted.set(true);
            }

            if (!stopping && !formatIndices.isEmpty() && exporter != null) {
                runFormatPhase(job, exporter, library, directory, formatIndices, deletedSourceIds,
                        dependentsByUpstream, pipelineOnline ? translateQueue : null,
                        taskFractions, taskWeights, lastProgressPost, lastEta);
            }

            if (!stopping && !transcribeIndices.isEmpty() && exporter != null) {
                problem = runTranscribePhase(job, exporter, library, directory, transcribeIndices,
                        deletedSourceIds, dependentsByUpstream, indexById,
                        pipelineOnline ? translateQueue : null,
                        taskFractions, taskWeights, lastProgressPost, lastEta);
            }

            if (pipelineOnline && tlThread != null) {
                if (stopping) {
                    tlThread.interrupt();
                }
                translateQueue.offer(-1);
                boolean interrupted = false;
                while (true) {
                    try {
                        tlThread.join();
                        break;
                    } catch (InterruptedException error) {
                        interrupted = true;
                        tlThread.interrupt();
                    }
                }
                translatorThread = null;
                if (interrupted) Thread.currentThread().interrupt();
            } else if (!stopping && !translateIndices.isEmpty() && exporter != null && !translatorStarted.get()) {
                // Serial mode (local LLM or translation-only batch): enqueue all ready tasks and run on this thread.
                for (int idx : translateIndices) {
                    TaskSpec spec = getTask(job, idx);
                    Result current = getResult(job, idx);
                    if (current.step() == Step.EXPORTED || current.step() == Step.FAILED) {
                        continue;
                    }
                    if (spec.hasDependency() && spec.sourceUri() == null) {
                        markDependencyFailed(job, idx, taskFractions, taskWeights, lastProgressPost, lastEta);
                        continue;
                    }
                    translateQueue.offer(idx);
                }
                translateQueue.offer(-1);
                runTranslatorLoop(job, exporter, library, directory, translateQueue,
                        taskFractions, taskWeights, lastProgressPost, lastEta);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (ModelPackStore.ImportException error) {
            problem = error.problem == ModelPackStore.ImportProblem.NOT_ENOUGH_SPACE
                    ? R.string.model_no_space : R.string.model_failed;
        } catch (IOException | RuntimeException | LinkageError error) {
            Log.w("LocalCapFiles", "Unable to run file export", error);
            if (problem == 0) problem = R.string.file_folder_failed;
        } finally {
            translatorThread = null;
            int message = problem;
            boolean interrupted = stopping || Thread.currentThread().isInterrupted();
            main.post(() -> done(job, message, interrupted));
        }
    }

    private void runFormatPhase(Request job, FileSubtitleExporter exporter, ModelLibrary library,
                                Path directory, List<Integer> formatIndices, Set<String> deletedSourceIds,
                                Map<String, List<Integer>> dependentsByUpstream,
                                BlockingQueue<Integer> liveTranslateQueue,
                                double[] taskFractions, double[] taskWeights,
                                AtomicLong lastProgressPost, AtomicLong lastEta)
            throws InterruptedException {
        var prefs = CaptionSettings.preferences(this);
        boolean allowCorrection = SubtitleCorrectorFactory.isFileCorrectionEnabled(prefs);
        boolean localLlm = "local".equals(prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online"));
        var trace = InferenceDiagnostics.open(this, "srt", "format", 1);
        trace.ready("format");
        String stopReason = "completed";
        try {
            for (int taskIdx : formatIndices) {
                if (stopping || Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }
                TaskSpec spec = getTask(job, taskIdx);
                setResult(job, taskIdx, new Result(spec.id(), spec.kind(), spec.displayPath(),
                        Step.PROCESSING, "", 0, FileFailureClassifier.Kind.NONE, "", "", "", false));
                AtomicBoolean llmActive = new AtomicBoolean();
                Result result;
                SubtitleCorrector rawProofreader = null;
                try {
                    String raw = readSubtitle(getContentResolver(), spec.sourceUri());
                    boolean shouldProofread = allowCorrection && !deletedSourceIds.contains(spec.id());
                    if (shouldProofread) {
                        rawProofreader = SubtitleCorrectorFactory.openForFile(this, library, true, false);
                    }
                    SubtitleCorrector proofreader = rawProofreader == null ? null
                            : new PhaseAwareCorrector(rawProofreader, llmActive);
                    FileSubtitleExporter.SourceExportResult exported = exporter.exportSubtitleSource(
                            raw, spec.sourceName(), new ExportCheckpoint(directory, spec.checkpointIndex()),
                            proofreader, spec.useLanguageSubfolder(), job.includeIntro());
                    result = new Result(spec.id(), spec.kind(), spec.displayPath(), Step.EXPORTED,
                            exported.outputPath(), 0, FileFailureClassifier.Kind.NONE, "",
                            exported.sourceLangTag(), exported.sourceLangTag(), false);
                    resolveDependents(job, spec.id(), exported, dependentsByUpstream, liveTranslateQueue);
                } catch (InterruptedException error) {
                    throw error;
                } catch (IOException | RuntimeException error) {
                    if (stopping || Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    Log.w("LocalCapFiles", "Format task failed", error);
                    FileFailureClassifier.Kind kind = FileFailureClassifier.classify(error, llmActive.get());
                    String code = FileFailureClassifier.errorCode(error, kind, llmActive.get());
                    String detail = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                    result = new Result(spec.id(), spec.kind(), spec.displayPath(), Step.FAILED, "",
                            FileFailureClassifier.rowMessageRes(code, kind), kind, code, detail, "", false);
                    failDependents(job, spec.id(), dependentsByUpstream, taskFractions, taskWeights, lastProgressPost, lastEta);
                } finally {
                    if (rawProofreader instanceof Closeable closeable) {
                        try { closeable.close(); } catch (IOException ignored) {}
                    }
                }
                setResult(job, taskIdx, result);
                if (result.step() == Step.EXPORTED && !save(this, job)) {
                    Log.w("LocalCapFiles", "Could not commit completed format task");
                }
                synchronized (taskFractions) {
                    taskFractions[taskIdx] = 1.0;
                }
                postUnifiedProgress(job, taskFractions, taskWeights, lastProgressPost, lastEta, true);
            }
            if (stopping) stopReason = "cancelled";
        } catch (InterruptedException error) {
            stopReason = "cancelled";
            throw error;
        } finally {
            trace.summary("end", 0, localLlm ? "local-llm" : "format", stopReason, true);
        }
    }

    private Thread startTranslatorThread(Request job, FileSubtitleExporter exporter, ModelLibrary library,
                                         Path directory, BlockingQueue<Integer> queue,
                                         double[] taskFractions, double[] taskWeights,
                                         AtomicLong lastProgressPost, AtomicLong lastEta) {
        Thread thread = new Thread(() -> runTranslatorLoop(job, exporter, library, directory, queue,
                taskFractions, taskWeights, lastProgressPost, lastEta), "file-translations");
        thread.start();
        return thread;
    }

    private int runTranscribePhase(Request job, FileSubtitleExporter exporter, ModelLibrary library,
                                   Path directory, List<Integer> transcribeIndices,
                                   Set<String> deletedSourceIds,
                                   Map<String, List<Integer>> dependentsByUpstream,
                                   Map<String, Integer> indexById,
                                   BlockingQueue<Integer> liveTranslateQueue,
                                   double[] taskFractions, double[] taskWeights,
                                   AtomicLong lastProgressPost, AtomicLong lastEta)
            throws InterruptedException, IOException {
        boolean nnapiEnabled = HardwareAcceleration.enabled(this);
        try (var slot = RecognitionSlot.acquire()) {
            ModelPack model = library.available(job.modelId());
            if (model == null) throw new IOException("Saved recognition plugin missing");
            Path location = library.prepare(model);

            int n = transcribeIndices.size();
            long[] durations = new long[n];
            long[] starts = new long[n];
            boolean[] completed = new boolean[n];
            Map<Integer, Integer> localSlotByTask = new HashMap<>();
            for (int i = 0; i < n; i++) {
                if (stopping) throw new InterruptedException();
                int taskIdx = transcribeIndices.get(i);
                localSlotByTask.put(taskIdx, i);
                TaskSpec spec = getTask(job, taskIdx);
                try {
                    durations[i] = FileAudioDecoder.durationUs(this, spec.sourceUri());
                } catch (IOException | RuntimeException ignored) {
                    // Unknown duration uses indeterminate ETA.
                }
                try {
                    starts[i] = new ExportCheckpoint(directory, spec.checkpointIndex()).nextUs;
                } catch (IOException ignored) {
                    // Reported as an individual task failure.
                }
            }
            int workers = workerCount(model, n);
            String fgsType = Build.VERSION.SDK_INT >= 35 ? "mediaProcessing" : "dataSync";
            boolean tryNnapi = nnapiEnabled && SpeechPluginAdapters.supportsNnapi(model.engine());
            boolean nnapiFp16 = tryNnapi && HardwareAcceleration.fp16Enabled(this);
            BatchProgress asrProgress = new BatchProgress(durations, starts, completed, SystemClock.elapsedRealtime());
            AtomicInteger cursor = new AtomicInteger();
            AtomicInteger healthy = new AtomicInteger();
            ExecutorService pool = Executors.newFixedThreadPool(workers);
            for (int w = 0; w < workers && !stopping; w++) {
                pool.execute(() -> {
                    int threadBudget = Math.min(workers == 2 ? 2 : 3, Runtime.getRuntime().availableProcessors());
                    var trace = InferenceDiagnostics.open(this, "file", model.engine(), threadBudget);
                    trace.stage("initializing nnapi_requested=" + tryNnapi
                            + " nnapi_fp16=" + nnapiFp16
                            + " workers=" + workers
                            + " transcribe_tasks=" + n
                            + " fgs_type=" + fgsType
                            + " pause_based=" + job.pauseBased());
                    try (var attempt = HardwareAcceleration.open(this, tryNnapi);
                         var recognizer = SpeechPluginAdapters.openWithOptions(location, model,
                                 FileSubtitleExporter.SAMPLE_RATE, threadBudget, attempt.active(), nnapiFp16, null,
                                 trace::stage, trace::whisperFallback);
                         var active = RecognitionStatus.open(model.name(), recognizer::executionDevice,
                                 attempt.active(), SpeechPluginAdapters.supportsNnapi(model.engine()))) {
                        healthy.incrementAndGet();
                        trace.ready(recognizer.executionDevice());
                        HardwareAcceleration.recordLastBackend(this, model.engine(),
                                HardwareAcceleration.effectiveDevice(recognizer.executionDevice(), attempt.active()));
                        String stopReason = "completed";
                        try {
                            for (int pos; !stopping && (pos = cursor.getAndIncrement()) < n; ) {
                                int taskIdx = transcribeIndices.get(pos);
                                int localIdx = localSlotByTask.get(taskIdx);
                                TaskSpec spec = getTask(job, taskIdx);
                                long durMs = Math.max(0L, durations[localIdx] / 1000L);
                                long resumeMs = Math.max(0L, starts[localIdx] / 1000L);
                                trace.stage("transcribe_started task=" + (pos + 1) + "/" + n
                                        + " media_dur_ms=" + durMs + " resume_ms=" + resumeMs);
                                long startWall = SystemClock.elapsedRealtime();
                                long startCpu = android.os.Process.getElapsedCpuTime();
                                FileOutcome outcome = runTranscribeTask(job, exporter, recognizer, directory,
                                        model, library, asrProgress, localIdx, taskIdx, spec, durMs,
                                        deletedSourceIds, dependentsByUpstream, liveTranslateQueue,
                                        taskFractions, taskWeights, lastProgressPost, lastEta, trace);
                                long wallMs = SystemClock.elapsedRealtime() - startWall;
                                long cpuMs = android.os.Process.getElapsedCpuTime() - startCpu;
                                trace.stage("transcribe_returned task=" + (pos + 1) + "/" + n
                                        + " outcome=" + outcome.status()
                                        + " code=" + outcome.errorCode()
                                        + " error=" + outcome.errorClass()
                                        + " wall_ms=" + wallMs
                                        + " cpu_ms=" + cpuMs
                                        + " backend=" + recognizer.executionDevice());
                            }
                            if (stopping) stopReason = "cancelled";
                        } catch (InterruptedException error) {
                            stopReason = "cancelled";
                            throw error;
                        } catch (RuntimeException | LinkageError error) {
                            stopReason = "worker_error:" + error.getClass().getSimpleName();
                            throw error;
                        } finally {
                            HardwareAcceleration.recordLastBackend(this, model.engine(),
                                    HardwareAcceleration.effectiveDevice(recognizer.executionDevice(), attempt.active()));
                            trace.summary("end", 0, recognizer.executionDevice(), stopReason, true);
                        }
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    } catch (RuntimeException | LinkageError error) {
                        trace.stage("worker_error=" + error.getClass().getSimpleName());
                        Log.w("LocalCapFiles", "Recognition worker failed", error);
                    }
                });
            }
            pool.shutdown();
            boolean interrupted = false;
            while (!pool.isTerminated()) {
                try {
                    pool.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException error) {
                    interrupted = true;
                    pool.shutdownNow();
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
            return healthy.get() > 0 ? 0 : R.string.model_failed;
        }
    }

    private FileOutcome runTranscribeTask(Request job, FileSubtitleExporter exporter,
                                          TimedSpeechRecognizer recognizer, Path directory,
                                          ModelPack model, ModelLibrary library,
                                          BatchProgress asrProgress, int localIdx, int taskIdx,
                                          TaskSpec spec, long mediaDurMs,
                                          Set<String> deletedSourceIds,
                                          Map<String, List<Integer>> dependentsByUpstream,
                                          BlockingQueue<Integer> liveTranslateQueue,
                                          double[] taskFractions, double[] taskWeights,
                                          AtomicLong lastProgressPost, AtomicLong lastEta,
                                          InferenceDiagnostics.Run trace) throws InterruptedException {
        setResult(job, taskIdx, new Result(spec.id(), spec.kind(), spec.displayPath(),
                Step.PROCESSING, "", 0, FileFailureClassifier.Kind.NONE, "", "", "", false));
        Result result;
        FileOutcome outcome;
        AtomicBoolean llmActive = new AtomicBoolean();
        int totalTasks = tasksSize(job);
        long totalDurUs = Math.max(1L, mediaDurMs * 1000L);
        try {
            var prefs = CaptionSettings.preferences(this);
            String trackPref = prefs.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto");
            FileAudioDecoder.AudioTrackInfo track = FileAudioDecoder.selectTrack(
                    this, spec.sourceUri(), trackPref, model.engine());
            int trackIndex = track == null ? -1 : track.index();
            String trackLang = track == null ? "" : track.language();
            String languageHint = track == null ? null : FileAudioDecoder.qwenLanguageHint(track.language());
            boolean allowCorrection = SubtitleCorrectorFactory.isFileCorrectionEnabled(prefs);
            boolean shouldProofread = allowCorrection && !deletedSourceIds.contains(spec.id());
            SubtitleCorrector rawProofreader = shouldProofread
                    ? SubtitleCorrectorFactory.openForFile(this, library, true, false) : null;
            SubtitleCorrector proofreader = rawProofreader == null ? null
                    : new PhaseAwareCorrector(rawProofreader, llmActive);
            FileSubtitleExporter.SourceExportResult exported;
            try {
                exported = exporter.exportSourceOnly(spec.sourceUri(), spec.sourceName(), recognizer,
                        new ExportCheckpoint(directory, spec.checkpointIndex()), job.pauseBased(),
                        model.name(), model.engine(), trackIndex, trackLang, languageHint, proofreader,
                        spec.useLanguageSubfolder(), job.includeIntro(),
                        mediaUs -> {
                            asrProgress.update(localIdx, mediaUs);
                            synchronized (taskFractions) {
                                taskFractions[taskIdx] = Math.max(0.0,
                                        Math.min(0.99, mediaUs / (double) totalDurUs));
                            }
                            BatchProgress.Estimate est = asrProgress.at(SystemClock.elapsedRealtime());
                            lastEta.set(est.remainingSeconds());
                            trace.maybeSampleFile(taskIdx + 1, totalTasks, mediaUs / 1000L, mediaDurMs,
                                    recognizer.executionDevice());
                            postUnifiedProgress(job, taskFractions, taskWeights, lastProgressPost, lastEta, false);
                        });
            } finally {
                if (rawProofreader instanceof Closeable closeable) {
                    try { closeable.close(); } catch (IOException ignored) {}
                }
            }
            if (exported == null) {
                String code = ErrorCode.ASR_01.code();
                result = new Result(spec.id(), spec.kind(), spec.displayPath(), Step.FAILED, "",
                        R.string.file_no_speech, FileFailureClassifier.Kind.NO_SPEECH, code, "", "", false);
                outcome = new FileOutcome("no_speech", FileFailureClassifier.Kind.NO_SPEECH, code, "none");
                failDependents(job, spec.id(), dependentsByUpstream, taskFractions, taskWeights, lastProgressPost, lastEta);
            } else {
                result = new Result(spec.id(), spec.kind(), spec.displayPath(), Step.EXPORTED,
                        exported.outputPath(), 0, FileFailureClassifier.Kind.NONE, "",
                        exported.sourceLangTag(), exported.sourceLangTag(), false);
                outcome = new FileOutcome("exported", FileFailureClassifier.Kind.NONE, "", "none");
                resolveDependents(job, spec.id(), exported, dependentsByUpstream, liveTranslateQueue);
            }
        } catch (IOException | RuntimeException error) {
            if (stopping || Thread.currentThread().isInterrupted()) throw new InterruptedException();
            Log.w("LocalCapFiles", "Transcribe task failed", error);
            FileFailureClassifier.Kind kind = FileFailureClassifier.classify(error, llmActive.get());
            String code = FileFailureClassifier.errorCode(error, kind, llmActive.get());
            String detail = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            result = new Result(spec.id(), spec.kind(), spec.displayPath(), Step.FAILED, "",
                    FileFailureClassifier.rowMessageRes(code, kind), kind, code, detail, "", false);
            outcome = new FileOutcome("failed", kind, code, error.getClass().getSimpleName());
            failDependents(job, spec.id(), dependentsByUpstream, taskFractions, taskWeights, lastProgressPost, lastEta);
        }
        setResult(job, taskIdx, result);
        if (result.step() == Step.EXPORTED && !save(this, job)) {
            Log.w("LocalCapFiles", "Could not commit completed transcription");
        }
        asrProgress.finish(localIdx);
        synchronized (taskFractions) {
            taskFractions[taskIdx] = 1.0;
        }
        postUnifiedProgress(job, taskFractions, taskWeights, lastProgressPost, lastEta, true);
        return outcome;
    }

    private void resolveDependents(Request job, String upstreamId,
                                   FileSubtitleExporter.SourceExportResult exported,
                                   Map<String, List<Integer>> dependentsByUpstream,
                                   BlockingQueue<Integer> liveTranslateQueue) {
        List<Integer> deps = dependentsByUpstream.get(upstreamId);
        if (deps == null || deps.isEmpty()) return;
        for (int depIdx : deps) {
            TaskSpec dep = getTask(job, depIdx);
            TaskSpec resolved = dep.withResolvedSource(
                    exported.documentUri(), exported.fileName(), exported.sourceLangTag(),
                    exported.sourceMediaName(), exported.speechModel(),
                    exported.executionDevice(), exported.generatedAtMs());
            setTask(job, depIdx, resolved);
            if (!save(this, job)) {
                Log.w("LocalCapFiles", "Could not persist resolved translation dependency");
            }
            if (liveTranslateQueue != null) {
                liveTranslateQueue.offer(depIdx);
            }
        }
    }

    private void failDependents(Request job, String upstreamId,
                                Map<String, List<Integer>> dependentsByUpstream,
                                double[] taskFractions, double[] taskWeights,
                                AtomicLong lastProgressPost, AtomicLong lastEta) {
        List<Integer> deps = dependentsByUpstream.get(upstreamId);
        if (deps == null || deps.isEmpty()) return;
        for (int depIdx : deps) {
            markDependencyFailed(job, depIdx, taskFractions, taskWeights, lastProgressPost, lastEta);
        }
    }

    private void markDependencyFailed(Request job, int depIdx, double[] taskFractions, double[] taskWeights,
                                      AtomicLong lastProgressPost, AtomicLong lastEta) {
        TaskSpec dep = getTask(job, depIdx);
        setResult(job, depIdx, new Result(dep.id(), dep.kind(), dep.displayPath(), Step.FAILED, "",
                R.string.file_fail_dep_transcribe, FileFailureClassifier.Kind.DEPENDENCY,
                ErrorCode.DEP_01.code(), "", dep.targetLangTag(), dep.bilingual()));
        synchronized (taskFractions) {
            taskFractions[depIdx] = 1.0;
        }
        postUnifiedProgress(job, taskFractions, taskWeights, lastProgressPost, lastEta, true);
    }

    private void runTranslatorLoop(Request job, FileSubtitleExporter exporter, ModelLibrary library,
                                   Path directory, BlockingQueue<Integer> queue,
                                   double[] taskFractions, double[] taskWeights,
                                   AtomicLong lastProgressPost, AtomicLong lastEta) {
        var prefs = CaptionSettings.preferences(this);
        boolean localLlm = "local".equals(prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online"));
        boolean allowCorrection = SubtitleCorrectorFactory.isFileCorrectionEnabled(prefs);
        Map<CorrectorKey, SubtitleCorrector> cache = new LinkedHashMap<>();
        var trace = InferenceDiagnostics.open(this, "srt", localLlm ? "local-llm" : "online-llm", 1);
        trace.ready(localLlm ? "local-llm" : "online-llm");
        String stopReason = "completed";
        try {
            while (!stopping) {
                Integer nextIdx = queue.take();
                if (nextIdx == null || nextIdx < 0) {
                    break;
                }
                int taskIdx = nextIdx;
                TaskSpec spec = getTask(job, taskIdx);
                if (getResult(job, taskIdx).step() == Step.EXPORTED) {
                    continue;
                }
                if (spec.sourceUri() == null) {
                    markDependencyFailed(job, taskIdx, taskFractions, taskWeights, lastProgressPost, lastEta);
                    continue;
                }
                setResult(job, taskIdx, new Result(spec.id(), spec.kind(), spec.displayPath(),
                        Step.PROCESSING, "", 0, FileFailureClassifier.Kind.NONE, "", "",
                        spec.targetLangTag(), spec.bilingual()));
                long startWall = SystemClock.elapsedRealtime();
                long startCpu = android.os.Process.getElapsedCpuTime();
                AtomicBoolean llmActive = new AtomicBoolean(true);
                try {
                    CorrectorKey key = new CorrectorKey(spec.targetLangCode(), spec.bilingual(), allowCorrection);
                    SubtitleCorrector corrector = cache.get(key);
                    if (corrector == null) {
                        if (localLlm && !cache.isEmpty()) {
                            closeCorrectors(cache);
                        }
                        String targetCode = spec.targetLangCode().isBlank()
                                ? SubtitleCorrectorFactory.resolveTargetLanguage(prefs, true)
                                : spec.targetLangCode();
                        corrector = SubtitleCorrectorFactory.openForFile(
                                this, library, allowCorrection, true, spec.bilingual(), targetCode);
                        if (corrector == null) {
                            ErrorCode code = localLlm ? ErrorCode.TR_301 : ErrorCode.TR_404;
                            String msg = localLlm ? "Local language model plugin not ready"
                                    : "Online API endpoint not configured";
                            throw new TranslationException(code, msg);
                        }
                        cache.put(key, corrector);
                    }
                    String raw = readSubtitle(getContentResolver(), spec.sourceUri());
                    ExportCheckpoint cp = new ExportCheckpoint(directory, spec.checkpointIndex());
                    String outputName = exporter.translateSubtitle(
                            raw,
                            spec.sourceUri(),
                            spec.sourceName(),
                            spec.sourceMediaName(),
                            spec.hasDependency(),
                            spec.resolvedSourceLang(),
                            spec.resolvedSpeechModel(),
                            spec.resolvedExecDevice(),
                            spec.resolvedGeneratedAtMs(),
                            cp,
                            corrector,
                            spec.targetLangTag(),
                            spec.bilingual(),
                            spec.deleteSourceAfter(),
                            spec.useLanguageSubfolder(),
                            job.includeIntro(),
                            (doneCues, totalCues) -> {
                                double frac = totalCues <= 0 ? 0.0 : doneCues / (double) totalCues;
                                synchronized (taskFractions) {
                                    taskFractions[taskIdx] = Math.max(0.0, Math.min(0.99, frac));
                                }
                                String batchDetail = totalCues > 0 ? doneCues + "/" + totalCues : "";
                                setResultSilent(job, taskIdx, new Result(spec.id(), spec.kind(),
                                        spec.displayPath(), Step.PROCESSING, "", 0,
                                        FileFailureClassifier.Kind.NONE, "", batchDetail,
                                        spec.targetLangTag(), spec.bilingual()));
                                postUnifiedProgress(job, taskFractions, taskWeights, lastProgressPost, lastEta, false);
                            });
                    if (stopping || Thread.currentThread().isInterrupted()) {
                        throw new InterruptedException();
                    }
                    setResult(job, taskIdx, new Result(spec.id(), spec.kind(), spec.displayPath(),
                            Step.EXPORTED, outputName, 0, FileFailureClassifier.Kind.NONE, "", "",
                            spec.targetLangTag(), spec.bilingual()));
                    if (!save(this, job)) {
                        Log.w("LocalCapFiles", "Could not commit completed translation");
                    }
                    trace.stage("translate_returned task=" + spec.id()
                            + " outcome=exported wall_ms=" + (SystemClock.elapsedRealtime() - startWall)
                            + " cpu_ms=" + (android.os.Process.getElapsedCpuTime() - startCpu));
                } catch (InterruptedException error) {
                    stopReason = "cancelled";
                    throw error;
                } catch (IOException | RuntimeException error) {
                    if (stopping || Thread.currentThread().isInterrupted()) {
                        stopReason = "cancelled";
                        throw new InterruptedException();
                    }
                    Log.w("LocalCapFiles", "Translate task failed", error);
                    FileFailureClassifier.Kind kind = FileFailureClassifier.classify(error, llmActive.get());
                    String code = FileFailureClassifier.errorCode(error, kind, llmActive.get());
                    String detail = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
                    setResult(job, taskIdx, new Result(spec.id(), spec.kind(), spec.displayPath(),
                            Step.FAILED, "", FileFailureClassifier.rowMessageRes(code, kind),
                            kind, code, detail, spec.targetLangTag(), spec.bilingual()));
                    trace.stage("translate_returned task=" + spec.id()
                            + " outcome=failed code=" + code
                            + " error=" + error.getClass().getSimpleName()
                            + " wall_ms=" + (SystemClock.elapsedRealtime() - startWall));
                } finally {
                    synchronized (taskFractions) {
                        taskFractions[taskIdx] = 1.0;
                    }
                    postUnifiedProgress(job, taskFractions, taskWeights, lastProgressPost, lastEta, true);
                }
            }
            if (stopping) stopReason = "cancelled";
        } catch (InterruptedException ignored) {
            stopReason = "cancelled";
            Thread.currentThread().interrupt();
        } finally {
            closeCorrectors(cache);
            trace.summary("end", 0, localLlm ? "local-llm" : "online-llm", stopReason, true);
        }
    }

    private static void closeCorrectors(Map<CorrectorKey, SubtitleCorrector> cache) {
        for (SubtitleCorrector corrector : cache.values()) {
            if (corrector instanceof Closeable closeable) {
                try { closeable.close(); } catch (IOException ignored) {}
            }
        }
        cache.clear();
    }

    private void postUnifiedProgress(Request job, double[] taskFractions, double[] taskWeights,
                                     AtomicLong lastNotify, AtomicLong lastEta, boolean force) {
        long now = SystemClock.elapsedRealtime();
        long prev = lastNotify.get();
        if (!force && now - prev < 500) {
            return;
        }
        if (!force && !lastNotify.compareAndSet(prev, now)) {
            return;
        }
        if (force) {
            lastNotify.set(now);
        }
        double weightedDone = 0.0;
        double weightedTotal = 0.0;
        synchronized (taskFractions) {
            for (int i = 0; i < taskFractions.length; i++) {
                weightedTotal += taskWeights[i];
                weightedDone += taskFractions[i] * taskWeights[i];
            }
        }
        int pct = weightedTotal <= 0 ? -1 : Math.min(99, (int) Math.round(weightedDone * 100.0 / weightedTotal));
        long eta = lastEta.get();
        main.post(() -> {
            if (request != job || state.cancelling()) return;
            update(new State(true, false, false, results(job), pct, eta, 0,
                    job.sourceName(), job.destinationName(), job.modelId()));
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        });
    }

    private static final int MAX_SRT_BYTES = 32 * 1024 * 1024;

    /** Reads a subtitle file in any supported encoding (UTF-8, UTF-16 with BOM or GB18030). */
    static String readSubtitle(ContentResolver resolver, Uri uri) throws IOException {
        try (var in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("Subtitle file unavailable");
            var out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int total = 0;
            for (int n; (n = in.read(buf)) != -1; ) {
                total += n;
                if (total > MAX_SRT_BYTES) {
                    throw new IOException("Subtitle file exceeded " + MAX_SRT_BYTES + " bytes");
                }
                out.write(buf, 0, n);
            }
            return SubtitleFormats.decode(out.toByteArray());
        }
    }

    private int workerCount(ModelPack model, int pending) {
        if (pending < 2 || !model.engine().equals("nemotron")
                || Runtime.getRuntime().availableProcessors() < 6) return 1;
        ActivityManager manager = getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        long twoModels = Math.max(2_500_000_000L, model.bytes() * 6L);
        return !manager.isLowRamDevice() && !info.lowMemory && info.availMem >= twoModels ? 2 : 1;
    }

    private record FileOutcome(String status, FileFailureClassifier.Kind category,
                               String errorCode, String errorClass) {}

    private static final class PhaseAwareCorrector implements SubtitleCorrector {
        private final SubtitleCorrector delegate;
        private final AtomicBoolean active;

        PhaseAwareCorrector(SubtitleCorrector delegate, AtomicBoolean active) {
            this.delegate = delegate;
            this.active = active;
        }

        @Override
        public int preferredBatchSize() {
            return delegate.preferredBatchSize();
        }

        @Override
        public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
            active.set(true);
            try {
                return delegate.correctBatch(cues, priorContext);
            } finally {
                active.set(false);
            }
        }

        @Override
        public List<String> correctBatch(List<Cue> cues, String priorContext, int tokenBoost) throws IOException {
            active.set(true);
            try {
                return delegate.correctBatch(cues, priorContext, tokenBoost);
            } finally {
                active.set(false);
            }
        }

        @Override
        public String correctLive(String utterance, String recentContext) throws IOException {
            active.set(true);
            try {
                return delegate.correctLive(utterance, recentContext);
            } finally {
                active.set(false);
            }
        }
    }

    private static TaskSpec getTask(Request job, int index) {
        synchronized (job.tasks()) {
            return job.tasks().get(index);
        }
    }

    private static void setTask(Request job, int index, TaskSpec spec) {
        synchronized (job.tasks()) {
            job.tasks().set(index, spec);
        }
    }

    private static int tasksSize(Request job) {
        synchronized (job.tasks()) {
            return job.tasks().size();
        }
    }

    private static List<TaskSpec> tasksCopy(Request job) {
        synchronized (job.tasks()) {
            return List.copyOf(job.tasks());
        }
    }

    private static Result getResult(Request job, int index) {
        synchronized (job.results()) {
            return job.results().get(index);
        }
    }

    private void setResultSilent(Request job, int index, Result result) {
        synchronized (job.results()) {
            job.results().set(index, result);
        }
    }

    private void setResult(Request job, int index, Result result) {
        synchronized (job.results()) {
            job.results().set(index, result);
        }
        main.post(() -> {
            if (request != job) return;
            update(new State(true, state.cancelling(), false, results(job), state.percent(), state.etaSeconds(),
                    state.cancelling() ? (job.persistent() ? R.string.file_pausing : R.string.file_cancelling) : 0,
                    job.sourceName(), job.destinationName(), job.modelId()));
        });
    }

    private static List<Result> results(Request job) {
        synchronized (job.results()) {
            return List.copyOf(job.results());
        }
    }

    private void done(Request job, int message, boolean interrupted) {
        if (request != job) return;
        boolean paused = (interrupted || state.cancelling() || message != 0) && job.persistent();
        synchronized (job.results()) {
            for (int i = 0; i < job.results().size(); i++) {
                Result current = job.results().get(i);
                if (current.step() == Step.WAITING || current.step() == Step.PROCESSING) {
                    job.results().set(i, new Result(current.taskId(), current.kind(), current.name(),
                            paused ? Step.WAITING : interrupted ? Step.CANCELLED : Step.FAILED,
                            "", 0, FileFailureClassifier.Kind.NONE, "", "",
                            current.targetLangTag(), current.bilingual()));
                }
            }
        }
        List<Result> finished = results(job);
        List<TaskSpec> specs = tasksCopy(job);
        String source = job.sourceName();
        String destination = job.destinationName();
        String modelId = job.modelId();
        if (paused) {
            save(this, job);
        } else {
            List<TaskSpec> retryTasks = buildRetryTasks(specs, finished);
            if (!retryTasks.isEmpty()) {
                lastRetry = new RetrySnapshot(List.copyOf(retryTasks), job.inputFolder(), job.directory(),
                        source, destination, modelId, List.copyOf(job.grants()), job.pauseBased(),
                        job.includeIntro(), job.id());
                // Preserve jobDir so Stage 2 translation checkpoints survive into retryFailed.
                cleanup(this, job, false, false);
            } else {
                discardLastRetry(this);
                cleanup(this, job, true, true);
            }
            request = null;
        }
        worker = null;
        translatorThread = null;
        update(new State(false, false, paused, finished, -1, -1,
                paused && message == 0 ? R.string.file_resume_ready
                        : interrupted && !paused ? R.string.file_cancelled : message,
                source, destination, modelId));
        releaseWakeLock();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void cancelWorker() {
        if (worker != null && state.active() && !stopping) {
            stopping = true;
            Request job = request;
            update(new State(true, true, false, state.results(), state.percent(), -1,
                    supportsResume() ? R.string.file_pausing : R.string.file_cancelling,
                    job != null ? job.sourceName() : state.sourceName(),
                    job != null ? job.destinationName() : state.destinationName(),
                    job != null ? job.modelId() : state.modelId()));
            worker.interrupt();
            Thread tl = translatorThread;
            if (tl != null) tl.interrupt();
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    @Override public void onTimeout(int startId, int fgsType) {
        cancelWorker();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        cancelWorker();
        releaseWakeLock();
        super.onDestroy();
    }

    private Notification notification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.tab_files),
                NotificationManager.IMPORTANCE_LOW));
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent show = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN_FILES, true);
        PendingIntent open = PendingIntent.getActivity(this, 2, show, flags);
        PendingIntent stop = PendingIntent.getService(this, 2,
                new Intent(this, FileSubtitleService.class).setAction(CANCEL), flags);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.file_running))
                .setContentIntent(open)
                .setProgress(100, Math.max(0, state.percent()), state.percent() < 0)
                .setContentText(state.etaSeconds() > 0 ? getString(R.string.file_eta,
                        android.text.format.DateUtils.formatElapsedTime(state.etaSeconds())) : null)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null,
                        getString(supportsResume() ? R.string.file_pause : R.string.file_cancel), stop).build())
                .build();
    }

    private static boolean holdGrant(ContentResolver resolver, Uri uri, int flags, List<Grant> grants) {
        for (var permission : resolver.getPersistedUriPermissions()) {
            if (permission.getUri().equals(uri)) {
                if (permission.isReadPermission()) {
                    flags &= ~Intent.FLAG_GRANT_READ_URI_PERMISSION;
                }
                if (permission.isWritePermission()) {
                    flags &= ~Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                }
            }
        }
        if (flags != 0) {
            try {
                resolver.takePersistableUriPermission(uri, flags);
                grants.add(new Grant(uri, flags));
            } catch (SecurityException ignored) {
                return false;
            }
        }
        return true;
    }

    private static void releaseGrants(ContentResolver resolver, Request job) {
        releaseGrantsList(resolver, job.grants());
    }

    private static void releaseGrantsList(ContentResolver resolver, List<Grant> grants) {
        for (Grant grant : grants) {
            try {
                resolver.releasePersistableUriPermission(grant.uri(), grant.flags());
            } catch (SecurityException ignored) {
                // Provider may have revoked access after the job began.
            }
        }
    }

    private static void update(State next) {
        boolean activeChanged = state.active() != next.active();
        state = next;
        for (Runnable listener : listeners) {
            listener.run();
        }
        if (activeChanged && appContext != null) {
            org.offlinecaptions.CaptionTileService.requestSync(appContext);
        }
    }
}
