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

import org.offlinecaptions.MainActivity;
import org.offlinecaptions.R;
import org.offlinecaptions.ai.SubtitleLanguages;
import org.offlinecaptions.core.SubtitleFormats;
import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.ModelPackStore;
import org.offlinecaptions.recognition.models.SpeechPluginAdapters;
import org.offlinecaptions.session.InferenceDiagnostics;
import org.offlinecaptions.session.RecognitionSlot;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.session.RecognitionStatus;
import org.offlinecaptions.settings.HardwareAcceleration;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Runs a user-selected batch while the activity may be recreated or backgrounded. */
public final class FileSubtitleService extends Service {
    private static final String CHANNEL = "file_subtitles";
    private static final String CANCEL = "org.offlinecaptions.CANCEL_EXPORT";
    private static final int NOTIFICATION_ID = 2;

    public enum Step { WAITING, PROCESSING, EXPORTED, FAILED, CANCELLED }

    public record Input(Uri uri, String name, String displayPath) {
        public Input(Uri uri, String name) {
            this(uri, name, name);
        }
    }
    public record Result(String name, Step step, String output, int message,
                         FileFailureClassifier.Kind failureKind) {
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
     * @param bilingual when translated subtitles are written, merge source and translation into one file
     */
    public record BatchOptions(boolean generateOriginal, boolean generateTranslated,
                               boolean translateExisting, boolean removeSubtitles, boolean bilingual) {
        public static final BatchOptions DEFAULT = new BatchOptions(true, false, false, false, false);

        public BatchOptions(boolean generateOriginal, boolean generateTranslated,
                            boolean translateExisting, boolean removeSubtitles) {
            this(generateOriginal, generateTranslated, translateExisting, removeSubtitles, false);
        }

        /** Maps the export language setting to the files that each kind of input produces. */
        public static BatchOptions forExport(String exportLanguage, boolean removeSubtitles) {
            return switch (exportLanguage == null ? "" : exportLanguage) {
                case SubtitleLanguages.EXPORT_TARGET ->
                        new BatchOptions(false, true, true, removeSubtitles, false);
                case SubtitleLanguages.EXPORT_BOTH ->
                        new BatchOptions(true, true, true, removeSubtitles, false);
                case SubtitleLanguages.EXPORT_MERGED ->
                        new BatchOptions(false, true, true, removeSubtitles, true);
                default -> new BatchOptions(true, false, false, removeSubtitles, false);
            };
        }

        /**
         * Like {@link #forExport}, but existing subtitles are always translated into the target language when
         * translation is on, so choosing the source language never leaves them with nothing to do.
         */
        public static BatchOptions forInputs(String exportLanguage, boolean translateEnabled, boolean removeSubtitles) {
            BatchOptions plan = forExport(exportLanguage, removeSubtitles);
            // Removing subtitle files replaces translating them, so a delete never follows a translation.
            boolean translateSubtitles = !removeSubtitles && (plan.translateExisting() || translateEnabled);
            return new BatchOptions(plan.generateOriginal(), plan.generateTranslated(), translateSubtitles,
                    removeSubtitles, plan.bilingual());
        }

        public BatchOptions withRemoveSubtitles(boolean remove) {
            return new BatchOptions(generateOriginal, generateTranslated, translateExisting, remove, bilingual);
        }

        public boolean hasMediaAction() { return generateOriginal || generateTranslated; }
        public boolean needsTranslation() { return generateTranslated || translateExisting; }
        public boolean needsOutputFolder() { return hasMediaAction() || translateExisting; }
        public boolean onlyRemove() { return removeSubtitles && !needsOutputFolder(); }
        public String suffix() { return bilingual ? "bilingual" : "translated"; }
    }

    private record Grant(Uri uri, int flags) {}
    private record Request(List<Input> inputs, Uri inputFolder, Uri directory, String sourceName, String destinationName,
                           String modelId, List<Grant> grants, String id, List<Result> results,
                           boolean persistent, boolean pauseBased, BatchOptions options) {}
    private record RetrySnapshot(List<Input> failedInputs, Uri inputFolder, Uri directory,
                                 String sourceName, String destinationName, String modelId,
                                 List<Grant> grants, boolean pauseBased, BatchOptions options) {}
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
    private volatile boolean stopping;
    private PowerManager.WakeLock wakeLock;

    public static boolean supportsResume() { return request != null && request.persistent(); }

    public static boolean canRetryFailed() {
        return !state.active() && !state.resumable() && lastRetry != null && !lastRetry.failedInputs().isEmpty();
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
            releaseRetryGrants(appContext);
            lastRetry = null;
            update(new State(false, false, Collections.emptyList(), -1, 0));
        }
    }

    private static void releaseRetryGrants(Context context) {
        if (lastRetry == null || lastRetry.grants().isEmpty() || context == null) return;
        releaseGrantsList(context.getContentResolver(), lastRetry.grants());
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

    /** Restore metadata only; a user gesture is required to start a foreground service. */
    public static void restore(Context context) {
        if (loaded) return;
        loaded = true;
        String saved = context.getSharedPreferences(JOURNAL, MODE_PRIVATE).getString(ACTIVE, null);
        if (saved == null) return;
        try {
            JSONObject json = new JSONObject(saved);
            String id = UUID.fromString(json.getString("id")).toString();
            List<Input> inputs = new ArrayList<>();
            List<Result> results = new ArrayList<>();
            JSONArray items = json.getJSONArray("items");
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                String display = item.getString("display");
                inputs.add(new Input(Uri.parse(item.getString("uri")), item.getString("name"), display));
                Step step = item.optBoolean("exported") ? Step.EXPORTED : Step.WAITING;
                results.add(new Result(display, step, item.optString("output"), 0));
            }
            List<Grant> grants = new ArrayList<>();
            JSONArray permissions = json.getJSONArray("grants");
            for (int i = 0; i < permissions.length(); i++) {
                JSONObject permission = permissions.getJSONObject(i);
                grants.add(new Grant(Uri.parse(permission.getString("uri")), permission.getInt("flags")));
            }
            String dirText = json.optString("directory", "");
            Uri directory = dirText.isEmpty() ? null : Uri.parse(dirText);
            String modelId = json.getString("model");
            String sourceName = json.optString("source_name", "");
            String destinationName = json.optString("destination_name", "");
            if (destinationName.isEmpty() && directory != null) {
                destinationName = treeDisplayPath(context, directory, context.getString(R.string.file_folder_selected));
            }
            BatchOptions options = new BatchOptions(
                    json.optBoolean("opt_gen_orig", true),
                    json.optBoolean("opt_gen_trans", false),
                    json.optBoolean("opt_trans_srt", false),
                    json.optBoolean("opt_remove_srt", false),
                    json.optBoolean("opt_bilingual", false));
            request = new Request(inputs, null, directory, sourceName, destinationName, modelId,
                    grants, id, results, true, json.optBoolean("pause_based", false), options);
            update(new State(false, false, true, List.copyOf(results), -1, -1, R.string.file_resume_ready,
                    request.sourceName(), request.destinationName(), request.modelId()));
        } catch (IllegalArgumentException | JSONException error) {
            Log.w("LocalCapFiles", "Invalid saved job", error);
            context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().remove(ACTIVE).apply();
        }
    }

    public static boolean isSubtitleFile(String name) {
        return SubtitleFormats.isSubtitleName(name);
    }

    public static boolean allSubtitles(List<Input> inputs) {
        return inputs != null && !inputs.isEmpty()
                && inputs.stream().allMatch(input -> isSubtitleFile(input.name()));
    }

    public static void start(Context context, List<Input> inputs, Uri inputFolder, String sourceName,
                             Uri folder, String destinationName, ModelPack model, boolean pauseBased) {
        start(context, inputs, inputFolder, sourceName, folder, destinationName, model, pauseBased,
                BatchOptions.DEFAULT);
    }

    /** Keeps only inputs that have a configured action so skipped files are never marked failed. */
    public static List<Input> filterActionable(List<Input> inputs, BatchOptions options) {
        if (inputs == null || inputs.isEmpty() || options == null) return Collections.emptyList();
        boolean doMedia = options.hasMediaAction();
        boolean doSubtitles = options.translateExisting() || options.removeSubtitles();
        List<Input> result = new ArrayList<>();
        for (Input input : inputs) {
            boolean isSub = isSubtitleFile(input.name());
            if ((isSub && doSubtitles) || (!isSub && doMedia)) {
                result.add(input);
            }
        }
        return result;
    }

    public static void start(Context context, List<Input> inputs, Uri inputFolder, String sourceName,
                             Uri folder, String destinationName, ModelPack model, boolean pauseBased,
                             BatchOptions options) {
        restore(context);
        if (state.active() || request != null || inputs == null || inputs.isEmpty()) return;
        releaseRetryGrants(context);
        lastRetry = null;
        startInternal(context, inputs, inputFolder, sourceName, folder, destinationName, model, pauseBased,
                options, Collections.emptyList());
    }

    public static boolean retryFailed(Context context, ModelPack fallbackModel) {
        restore(context);
        if (!canRetryFailed()) return false;
        RetrySnapshot retry = lastRetry;
        ModelPack model = null;
        if (retry.options().hasMediaAction()) {
            model = new ModelLibrary(context).available(retry.modelId());
            if (model == null) model = fallbackModel;
            if (model == null) return false;
        }
        lastRetry = null;
        startInternal(context, retry.failedInputs(), retry.inputFolder(), retry.sourceName(), retry.directory(),
                retry.destinationName(), model, retry.pauseBased(), retry.options(), retry.grants());
        return state.active();
    }

    private static void startInternal(Context context, List<Input> inputs, Uri inputFolder, String sourceName,
                                      Uri folder, String destinationName, ModelPack model, boolean pauseBased,
                                      BatchOptions options, List<Grant> carriedGrants) {
        BatchOptions effectiveOptions = options == null ? BatchOptions.DEFAULT : options;
        List<Input> actionable = filterActionable(inputs, effectiveOptions);
        if (actionable.isEmpty()) {
            releaseGrantsList(context.getContentResolver(), carriedGrants);
            return;
        }
        boolean hasMedia = actionable.stream().anyMatch(input -> !isSubtitleFile(input.name()));
        boolean needsMediaRun = hasMedia && effectiveOptions.hasMediaAction();
        if (needsMediaRun && model == null) {
            releaseGrantsList(context.getContentResolver(), carriedGrants);
            return;
        }
        if (effectiveOptions.needsOutputFolder() && folder == null) {
            releaseGrantsList(context.getContentResolver(), carriedGrants);
            return;
        }
        inputs = actionable;
        List<Grant> grants = new ArrayList<>(carriedGrants);
        ContentResolver resolver = context.getContentResolver();
        int read = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        int readWrite = read | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        boolean persistent = true;
        if (inputFolder != null) {
            persistent = holdGrant(resolver, inputFolder, effectiveOptions.removeSubtitles() ? readWrite : read, grants);
        } else {
            for (Input input : inputs) persistent &= holdGrant(resolver, input.uri(), read, grants);
        }
        if (folder != null) {
            persistent &= holdGrant(resolver, folder, readWrite, grants);
        }
        List<Result> pending = new ArrayList<>();
        for (Input input : inputs) pending.add(new Result(input.displayPath(), Step.WAITING, "", 0));
        String safeSource = sourceName == null ? "" : sourceName;
        String safeDestination = destinationName == null ? "" : destinationName;
        String modelId = model == null ? "" : model.id();
        request = new Request(List.copyOf(inputs), inputFolder, folder, safeSource, safeDestination, modelId, grants,
                UUID.randomUUID().toString(), pending, persistent, pauseBased, effectiveOptions);
        if (persistent && !save(context, request)) {
            releaseGrants(resolver, request);
            request = null;
            update(new State(false, false, pending, -1, R.string.file_start_failed));
            return;
        }
        launch(context);
    }

    public static void resume(Context context) {
        if (state.resumable() && request != null) launch(context);
    }

    public static void discard(Context context) {
        if (!state.active() && request != null) {
            releaseRetryGrants(context);
            lastRetry = null;
            cleanup(context, request);
            request = null;
            update(new State(false, false, Collections.emptyList(), -1, 0));
        }
    }

    private static void launch(Context context) {
        appContext = context.getApplicationContext();
        Request job = request;
        List<Result> pending = List.copyOf(job.results());
        update(new State(true, false, false, pending, -1, -1,
                job.options().hasMediaAction() ? R.string.status_preparing : R.string.file_preparing,
                job.sourceName(), job.destinationName(), job.modelId()));
        try {
            context.startForegroundService(new Intent(context, FileSubtitleService.class));
        } catch (RuntimeException error) {
            Log.w("LocalCapFiles", "Unable to start file export", error);
            if (!job.persistent()) {
                cleanup(context, job);
                request = null;
            }
            update(new State(false, false, job.persistent(), pending, -1, -1, R.string.file_start_failed,
                    job.persistent() ? job.sourceName() : "", job.persistent() ? job.destinationName() : "",
                    job.persistent() ? job.modelId() : ""));
        }
    }

    private static boolean save(Context context, Request job) {
        if (!job.persistent()) return true;
        try {
            JSONObject json = new JSONObject().put("id", job.id())
                    .put("directory", job.directory() == null ? "" : job.directory().toString())
                    .put("source_name", job.sourceName()).put("destination_name", job.destinationName())
                    .put("model", job.modelId()).put("pause_based", job.pauseBased())
                    .put("opt_gen_orig", job.options().generateOriginal())
                    .put("opt_gen_trans", job.options().generateTranslated())
                    .put("opt_trans_srt", job.options().translateExisting())
                    .put("opt_remove_srt", job.options().removeSubtitles())
                    .put("opt_bilingual", job.options().bilingual());
            JSONArray items = new JSONArray();
            synchronized (job.results()) {
                for (int i = 0; i < job.inputs().size(); i++) {
                    Input input = job.inputs().get(i);
                    Result result = job.results().get(i);
                    items.put(new JSONObject().put("uri", input.uri().toString()).put("name", input.name())
                            .put("display", input.displayPath()).put("exported", result.step() == Step.EXPORTED)
                            .put("output", result.output()));
                }
                JSONArray grants = new JSONArray();
                for (Grant grant : job.grants()) grants.put(new JSONObject().put("uri", grant.uri().toString())
                        .put("flags", grant.flags()));
                json.put("items", items).put("grants", grants);
                return context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().putString(ACTIVE, json.toString()).commit();
            }
        } catch (JSONException error) {
            return false;
        }
    }

    private static Path jobDir(Context context, Request job) {
        return context.getNoBackupFilesDir().toPath().resolve("file-export").resolve(job.id());
    }

    private static void cleanup(Context context, Request job) {
        cleanup(context, job, true);
    }

    private static void cleanup(Context context, Request job, boolean shouldReleaseGrants) {
        context.getSharedPreferences(JOURNAL, MODE_PRIVATE).edit().remove(ACTIVE).commit();
        Path directory = jobDir(context, job);
        if (!Files.exists(directory)) {
            if (shouldReleaseGrants) releaseGrants(context.getContentResolver(), job);
            return;
        }
        // Remove only unpublished placeholders; leave successfully exported SRTs alone.
        for (int i = 0; i < job.results().size(); i++) {
            if (job.results().get(i).step() == Step.EXPORTED) continue;
            try {
                ExportCheckpoint cp = new ExportCheckpoint(directory, i);
                if (cp.target != null)
                    android.provider.DocumentsContract.deleteDocument(context.getContentResolver(), cp.target);
                if (cp.translatedTarget != null)
                    android.provider.DocumentsContract.deleteDocument(context.getContentResolver(), cp.translatedTarget);
            } catch (IOException | RuntimeException error) {
                Log.w("LocalCapFiles", "Unable to remove incomplete SRT", error);
            }
        }
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.deleteIfExists(path);
        } catch (IOException error) {
            Log.w("LocalCapFiles", "Unable to remove checkpoints", error);
        } finally {
            if (shouldReleaseGrants) releaseGrants(context.getContentResolver(), job);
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
        BatchOptions opts = job.options();
        boolean hasMediaWork = opts.hasMediaAction()
                && job.inputs().stream().anyMatch(input -> !isSubtitleFile(input.name()));
        if (!hasMediaWork) {
            runSubtitleOnlyBatch(job);
            return;
        }
        int problem = R.string.model_failed;
        boolean nnapiEnabled = HardwareAcceleration.enabled(this);
        try (var slot = RecognitionSlot.acquire()) {
            ModelLibrary library = new ModelLibrary(this);
            ModelPack model = library.available(job.modelId());
            if (model == null) throw new IOException("Saved recognition plugin missing");
            Path location = library.prepare(model);
            problem = R.string.file_folder_failed;
            FileSubtitleExporter exporter = new FileSubtitleExporter(this, job.directory());
            Path directory = jobDir(this, job);
            Files.createDirectories(directory);
            int size = job.inputs().size();
            long[] durations = new long[size];
            long[] starts = new long[size];
            boolean[] done = new boolean[size];
            int pendingMedia = 0;
            for (int i = 0; i < size; i++) {
                if (stopping) throw new InterruptedException();
                boolean isSrt = isSubtitleFile(job.inputs().get(i).name());
                done[i] = isSrt || job.results().get(i).step() == Step.EXPORTED;
                if (isSrt) continue;
                try {
                    durations[i] = FileAudioDecoder.durationUs(this, job.inputs().get(i).uri());
                } catch (IOException | RuntimeException ignored) {
                    // Unknown total has indeterminate ETA.
                }
                if (!done[i]) {
                    try { starts[i] = new ExportCheckpoint(directory, i).nextUs; }
                    catch (IOException ignored) { /* handled as an individual file failure */ }
                    pendingMedia++;
                }
            }
            int workers = workerCount(model, pendingMedia);
            int totalPendingMedia = pendingMedia;
            String fgsType = Build.VERSION.SDK_INT >= 35 ? "mediaProcessing" : "dataSync";
            boolean tryNnapi = nnapiEnabled && SpeechPluginAdapters.supportsNnapi(model.engine());
            boolean nnapiFp16 = tryNnapi && HardwareAcceleration.fp16Enabled(this);
            BatchProgress progress = new BatchProgress(durations, starts, done, SystemClock.elapsedRealtime());
            AtomicInteger next = new AtomicInteger();
            AtomicLong lastUpdate = new AtomicLong();
            AtomicInteger healthy = new AtomicInteger();
            ExecutorService running = Executors.newFixedThreadPool(workers);
            for (int i = 0; i < workers && !stopping; i++) {
                running.execute(() -> {
                    int threadBudget = Math.min(workers == 2 ? 2 : 3, Runtime.getRuntime().availableProcessors());
                    var trace = InferenceDiagnostics.open(this, "file", model.engine(), threadBudget);
                    trace.stage("initializing nnapi_requested=" + tryNnapi
                            + " nnapi_fp16=" + nnapiFp16
                            + " workers=" + workers
                            + " pending_files=" + totalPendingMedia
                            + " total_files=" + size
                            + " fgs_type=" + fgsType
                            + " pause_based=" + job.pauseBased()
                            + " opt_orig=" + opts.generateOriginal()
                            + " opt_trans=" + opts.generateTranslated()
                            + " opt_bilingual=" + opts.bilingual()
                            + " opt_remove=" + opts.removeSubtitles());
                    try (var attempt = HardwareAcceleration.open(this, tryNnapi);
                         var recognizer = SpeechPluginAdapters.openWithOptions(location, model,
                            FileSubtitleExporter.SAMPLE_RATE, threadBudget, attempt.active(), nnapiFp16, null,
                            trace::stage, trace::whisperFallback);
                         var active = RecognitionStatus.open(model.name(), recognizer::executionDevice, attempt.active(),
                                 SpeechPluginAdapters.supportsNnapi(model.engine()))) {
                        healthy.incrementAndGet();
                        trace.ready(recognizer.executionDevice());
                        HardwareAcceleration.recordLastBackend(this, model.engine(),
                                HardwareAcceleration.effectiveDevice(recognizer.executionDevice(), attempt.active()));
                        String stopReason = "completed";
                        try {
                            for (int index; !stopping && (index = next.getAndIncrement()) < size;) {
                                if (done[index]) continue;
                                long durMs = Math.max(0L, durations[index] / 1000L);
                                long resumeMs = Math.max(0L, starts[index] / 1000L);
                                trace.stage("file_recognition_started index=" + (index + 1) + "/" + size
                                        + " media_dur_ms=" + durMs + " resume_ms=" + resumeMs);
                                long fileStartWall = SystemClock.elapsedRealtime();
                                long fileStartCpu = android.os.Process.getElapsedCpuTime();
                                FileOutcome outcome = runFile(job, exporter, recognizer, directory, model, library,
                                        progress, lastUpdate, index, durMs, trace);
                                long fileWallMs = SystemClock.elapsedRealtime() - fileStartWall;
                                long fileCpuMs = android.os.Process.getElapsedCpuTime() - fileStartCpu;
                                trace.stage("file_recognition_returned index=" + (index + 1) + "/" + size
                                        + " outcome=" + outcome.status()
                                        + " category=" + FileFailureClassifier.diagnosticName(outcome.category())
                                        + " error=" + outcome.errorClass()
                                        + " wall_ms=" + fileWallMs
                                        + " cpu_ms=" + fileCpuMs
                                        + " backend=" + recognizer.executionDevice());
                            }
                            if (stopping) stopReason = "cancelled";
                        } catch (InterruptedException error) {
                            stopReason = "cancelled";
                            throw error;
                        } catch (RuntimeException | LinkageError error) {
                            stopReason = "worker_error:" + error.getClass().getSimpleName();
                            throw error;
                        } catch (Error error) {
                            stopReason = "uncaught_error:" + error.getClass().getSimpleName();
                            trace.stage("uncaught_error=" + error.getClass().getSimpleName());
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
            running.shutdown();
            boolean interrupted = false;
            while (!running.isTerminated()) {
                try {
                    running.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException error) {
                    interrupted = true;
                    running.shutdownNow();
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
            problem = healthy.get() > 0 ? 0 : R.string.model_failed;
            if (!stopping && (opts.translateExisting() || opts.removeSubtitles())) {
                int srtProblem = runSubtitlePhase(job, exporter, library, directory,
                        healthy.get() > 0 ? 85 : 0, healthy.get() > 0 ? 15 : 100);
                if (problem == 0 && srtProblem != 0) problem = srtProblem;
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (ModelPackStore.ImportException error) {
            problem = error.problem == ModelPackStore.ImportProblem.NOT_ENOUGH_SPACE
                    ? R.string.model_no_space : R.string.model_failed;
        } catch (IOException | RuntimeException | LinkageError error) {
            Log.w("LocalCapFiles", "Unable to run file export", error);
        } finally {
            int message = problem;
            boolean interrupted = stopping || Thread.currentThread().isInterrupted();
            main.post(() -> done(job, message, interrupted));
        }
    }

    private void runSubtitleOnlyBatch(Request job) {
        int problem = R.string.file_folder_failed;
        try {
            ModelLibrary library = new ModelLibrary(this);
            FileSubtitleExporter exporter = job.options().needsOutputFolder()
                    ? new FileSubtitleExporter(this, job.directory()) : null;
            Path directory = jobDir(this, job);
            Files.createDirectories(directory);
            problem = runSubtitlePhase(job, exporter, library, directory, 0, 100);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException error) {
            Log.w("LocalCapFiles", "Unable to run SRT batch", error);
        } finally {
            int message = problem;
            boolean interrupted = stopping || Thread.currentThread().isInterrupted();
            main.post(() -> done(job, message, interrupted));
        }
    }

    private int runSubtitlePhase(Request job, FileSubtitleExporter exporter, ModelLibrary library, Path directory,
                                 int progressBase, int progressSpan)
            throws InterruptedException {
        BatchOptions opts = job.options();
        var prefs = CaptionSettings.preferences(this);
        List<Integer> srtIndices = new ArrayList<>();
        for (int i = 0; i < job.inputs().size(); i++) {
            if (isSubtitleFile(job.inputs().get(i).name()) && job.results().get(i).step() != Step.EXPORTED) {
                srtIndices.add(i);
            }
        }
        if (srtIndices.isEmpty()) return 0;

        org.offlinecaptions.core.SubtitleCorrector corrector = null;
        if (opts.translateExisting()) {
            boolean allowCorrection = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileCorrectionEnabled(prefs);
            corrector = org.offlinecaptions.ai.SubtitleCorrectorFactory.openForFile(
                    this, library, allowCorrection, true, opts.bilingual());
            if (corrector == null) {
                return org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileLlmConfigured(library, prefs)
                        ? R.string.model_failed : R.string.file_srt_needs_llm;
            }
        }
        String suffix = opts.suffix();
        int totalSrts = srtIndices.size();
        AtomicLong lastNotify = new AtomicLong();
        var trace = InferenceDiagnostics.open(this, "srt", opts.onlyRemove() ? "remove" : "llm", 1);
        trace.stage("srt_phase_started count=" + totalSrts
                + " opt_trans=" + opts.translateExisting()
                + " opt_bilingual=" + opts.bilingual()
                + " opt_remove=" + opts.removeSubtitles());
        trace.ready(opts.onlyRemove() ? "local" : "llm");
        java.util.concurrent.atomic.AtomicBoolean llmActive = new java.util.concurrent.atomic.AtomicBoolean();
        org.offlinecaptions.core.SubtitleCorrector trackedCorrector = corrector == null ? null
                : new PhaseAwareCorrector(corrector, llmActive);
        String stopReason = "completed";
        try {
            for (int pos = 0; pos < totalSrts && !stopping; pos++) {
                int index = srtIndices.get(pos);
                Input input = job.inputs().get(index);
                final int filePos = pos;
                setResult(job, index, new Result(input.displayPath(), Step.PROCESSING, "", 0));
                long itemStartWall = SystemClock.elapsedRealtime();
                long itemStartCpu = android.os.Process.getElapsedCpuTime();
                try {
                    String outputNote = "";
                    if (opts.translateExisting() && exporter != null && trackedCorrector != null) {
                        String raw = readSubtitle(getContentResolver(), input.uri());
                        String asSrt = SubtitleFormats.toSrt(raw, input.name());
                        var cues = org.offlinecaptions.core.SrtBatchProcessor.parse(asSrt);
                        if (cues.isEmpty()) {
                            setResult(job, index, new Result(input.displayPath(), Step.FAILED, "",
                                    R.string.file_subtitle_empty, FileFailureClassifier.Kind.EMPTY_SUBTITLE));
                            trace.stage("srt_item_returned index=" + (pos + 1) + "/" + totalSrts
                                    + " outcome=failed category=empty_subtitle error=none wall_ms="
                                    + (SystemClock.elapsedRealtime() - itemStartWall));
                            continue;
                        }
                        String translatedSrt = org.offlinecaptions.core.SrtBatchProcessor.correctSrtStrict(
                                asSrt, trackedCorrector, 16, (doneCues, totalCues) -> {
                                    double local = totalCues <= 0 ? 0.0
                                            : (filePos + doneCues / (double) totalCues) / totalSrts;
                                    int pct = Math.min(100, (int) Math.round(progressBase + local * progressSpan));
                                    postSubtitleProgress(job, pct, lastNotify, false);
                                });
                        if (stopping || Thread.currentThread().isInterrupted()) {
                            throw new InterruptedException();
                        }
                        String outputText = SubtitleFormats.fromSrt(translatedSrt, input.name(), raw);
                        outputNote = exporter.writeSubtitle(new ExportCheckpoint(directory, index),
                                input.name(), suffix, outputText);
                    }
                    // Delete only after any requested translation finishes writing safely and without cancellation.
                    if (opts.removeSubtitles()) {
                        if (stopping || Thread.currentThread().isInterrupted()) {
                            throw new InterruptedException();
                        }
                        boolean deleted = android.provider.DocumentsContract.deleteDocument(
                                getContentResolver(), input.uri());
                        if (!deleted) {
                            setResult(job, index, new Result(input.displayPath(), Step.FAILED, outputNote,
                                    R.string.file_remove_failed, FileFailureClassifier.Kind.REMOVE));
                            trace.stage("srt_item_returned index=" + (pos + 1) + "/" + totalSrts
                                    + " outcome=failed category=remove error=none wall_ms="
                                    + (SystemClock.elapsedRealtime() - itemStartWall));
                            continue;
                        }
                        if (outputNote.isEmpty()) {
                            outputNote = getString(R.string.file_removed_ok);
                        }
                    }
                    setResult(job, index, new Result(input.displayPath(), Step.EXPORTED, outputNote, 0));
                    if (!save(this, job)) {
                        Log.w("LocalCapFiles", "Could not commit completed SRT action");
                    }
                    trace.stage("srt_item_returned index=" + (pos + 1) + "/" + totalSrts
                            + " outcome=exported category=none error=none wall_ms="
                            + (SystemClock.elapsedRealtime() - itemStartWall)
                            + " cpu_ms=" + (android.os.Process.getElapsedCpuTime() - itemStartCpu));
                    int pct = Math.min(100, (int) Math.round(progressBase + ((filePos + 1.0) / totalSrts) * progressSpan));
                    postSubtitleProgress(job, pct, lastNotify, true);
                } catch (IOException | RuntimeException error) {
                    if (stopping || Thread.currentThread().isInterrupted()) {
                        throw new InterruptedException();
                    }
                    Log.w("LocalCapFiles", "SRT batch item failed", error);
                    FileFailureClassifier.Kind kind = opts.onlyRemove()
                            ? FileFailureClassifier.Kind.REMOVE
                            : FileFailureClassifier.classify(error, llmActive.get());
                    setResult(job, index, new Result(input.displayPath(), Step.FAILED, "",
                            FileFailureClassifier.rowMessageRes(kind), kind));
                    trace.stage("srt_item_returned index=" + (pos + 1) + "/" + totalSrts
                            + " outcome=failed category=" + FileFailureClassifier.diagnosticName(kind)
                            + " error=" + error.getClass().getSimpleName()
                            + " wall_ms=" + (SystemClock.elapsedRealtime() - itemStartWall)
                            + " cpu_ms=" + (android.os.Process.getElapsedCpuTime() - itemStartCpu));
                }
            }
            if (stopping) stopReason = "cancelled";
        } catch (InterruptedException error) {
            stopReason = "cancelled";
            throw error;
        } catch (Error error) {
            stopReason = "uncaught_error:" + error.getClass().getSimpleName();
            trace.stage("uncaught_error=" + error.getClass().getSimpleName());
            throw error;
        } finally {
            trace.summary("end", 0, opts.onlyRemove() ? "local" : "llm", stopReason, true);
            if (corrector instanceof java.io.Closeable closeable) {
                try { closeable.close(); } catch (IOException ignored) {}
            }
        }
        return 0;
    }

    private void postSubtitleProgress(Request job, int pct, AtomicLong lastNotify, boolean forceNotify) {
        long now = SystemClock.elapsedRealtime();
        long prev = lastNotify.get();
        boolean notify = forceNotify || (now - prev >= 1000 && lastNotify.compareAndSet(prev, now));
        main.post(() -> {
            if (request != job || state.cancelling()) return;
            update(new State(true, false, false, results(job), pct, -1, 0,
                    job.sourceName(), job.destinationName(), job.modelId()));
            if (notify) {
                getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
            }
        });
    }

    private static final int MAX_SRT_BYTES = 32 * 1024 * 1024;

    /** Reads a subtitle file in any supported encoding (UTF-8, UTF-16 with BOM or GB18030). */
    private static String readSubtitle(ContentResolver resolver, Uri uri) throws IOException {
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

    private record FileOutcome(String status, FileFailureClassifier.Kind category, String errorClass) {}

    private static final class PhaseAwareCorrector implements org.offlinecaptions.core.SubtitleCorrector {
        private final org.offlinecaptions.core.SubtitleCorrector delegate;
        private final java.util.concurrent.atomic.AtomicBoolean active;

        PhaseAwareCorrector(org.offlinecaptions.core.SubtitleCorrector delegate,
                            java.util.concurrent.atomic.AtomicBoolean active) {
            this.delegate = delegate;
            this.active = active;
        }

        @Override
        public List<String> correctBatch(List<org.offlinecaptions.core.SubtitleCorrector.Cue> cues,
                                         String priorContext) throws IOException {
            active.set(true);
            try {
                return delegate.correctBatch(cues, priorContext);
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

    private FileOutcome runFile(Request job, FileSubtitleExporter exporter, TimedSpeechRecognizer recognizer,
                                Path directory, ModelPack model, ModelLibrary library,
                                BatchProgress progress, AtomicLong lastUpdate, int index,
                                long mediaDurMs, InferenceDiagnostics.Run trace)
            throws InterruptedException {
        Input input = job.inputs().get(index);
        setResult(job, index, new Result(input.displayPath(), Step.PROCESSING, "", 0));
        Result result;
        FileOutcome outcome;
        java.util.concurrent.atomic.AtomicBoolean llmActive = new java.util.concurrent.atomic.AtomicBoolean();
        int totalFiles = job.inputs().size();
        try {
            var prefs = CaptionSettings.preferences(this);
            String trackPref = prefs.getString(CaptionSettings.AUDIO_TRACK_PREFERENCE, "auto");
            FileAudioDecoder.AudioTrackInfo track = FileAudioDecoder.selectTrack(
                    this, input.uri(), trackPref, model.engine());
            int trackIndex = track == null ? -1 : track.index();
            String languageHint = track == null ? null : FileAudioDecoder.qwenLanguageHint(track.language());
            boolean allowCorrection = org.offlinecaptions.ai.SubtitleCorrectorFactory.isFileCorrectionEnabled(prefs);
            boolean writeOriginal = job.options().generateOriginal();
            boolean writeTranslated = job.options().generateTranslated();
            String suffix = job.options().suffix();
            org.offlinecaptions.core.SubtitleCorrector corrector = writeOriginal
                    ? org.offlinecaptions.ai.SubtitleCorrectorFactory.openForFile(this, library, allowCorrection, false)
                    : null;
            org.offlinecaptions.core.SubtitleCorrector translator = writeTranslated
                    ? org.offlinecaptions.ai.SubtitleCorrectorFactory.openForFile(this, library, allowCorrection, true,
                            job.options().bilingual())
                    : null;
            org.offlinecaptions.core.SubtitleCorrector trackedCorrector = corrector == null ? null
                    : new PhaseAwareCorrector(corrector, llmActive);
            org.offlinecaptions.core.SubtitleCorrector trackedTranslator = translator == null ? null
                    : new PhaseAwareCorrector(translator, llmActive);
            try {
                String filename = exporter.exportDual(input.uri(), input.name(), recognizer,
                        new ExportCheckpoint(directory, index), job.pauseBased(), model.name(),
                        trackIndex, languageHint, writeOriginal, writeTranslated, suffix,
                        trackedCorrector, trackedTranslator, mediaUs -> {
                            progress.update(index, mediaUs);
                            trace.maybeSampleFile(index + 1, totalFiles, mediaUs / 1000L, mediaDurMs,
                                    recognizer.executionDevice());
                            long now = SystemClock.elapsedRealtime();
                            long old = lastUpdate.get();
                            if (now - old >= 1000 && lastUpdate.compareAndSet(old, now)) postProgress(job, progress);
                        });
                if (filename == null) {
                    result = new Result(input.displayPath(), Step.FAILED, "", R.string.file_no_speech,
                            FileFailureClassifier.Kind.NO_SPEECH);
                    outcome = new FileOutcome("no_speech", FileFailureClassifier.Kind.NO_SPEECH, "none");
                } else {
                    result = new Result(input.displayPath(), Step.EXPORTED, filename, 0);
                    outcome = new FileOutcome("exported", FileFailureClassifier.Kind.NONE, "none");
                }
            } finally {
                if (corrector instanceof java.io.Closeable closeable) {
                    try { closeable.close(); } catch (IOException ignored) {}
                }
                if (translator instanceof java.io.Closeable closeable) {
                    try { closeable.close(); } catch (IOException ignored) {}
                }
            }
        } catch (IOException | RuntimeException error) {
            if (stopping || Thread.currentThread().isInterrupted()) throw new InterruptedException();
            Log.w("LocalCapFiles", "File export failed", error);
            FileFailureClassifier.Kind kind = FileFailureClassifier.classify(error, llmActive.get());
            result = new Result(input.displayPath(), Step.FAILED, "",
                    FileFailureClassifier.rowMessageRes(kind), kind);
            outcome = new FileOutcome("failed", kind, error.getClass().getSimpleName());
        }
        setResult(job, index, result);
        if (result.step() == Step.EXPORTED && !save(this, job))
            Log.w("LocalCapFiles", "Could not commit completed export");
        progress.finish(index);
        postProgress(job, progress);
        return outcome;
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
        synchronized (job.results()) { return List.copyOf(job.results()); }
    }

    private void postProgress(Request job, BatchProgress progress) {
        boolean hasSubtitleWork = (job.options().translateExisting() || job.options().removeSubtitles())
                && job.inputs().stream().anyMatch(input -> isSubtitleFile(input.name()));
        main.post(() -> {
            if (request != job || state.cancelling()) return;
            BatchProgress.Estimate info = progress.at(SystemClock.elapsedRealtime());
            int percent = info.percent() < 0 ? -1
                    : (hasSubtitleWork ? (int) Math.round(info.percent() * 0.85) : info.percent());
            long eta = info.remainingSeconds() > 0 ? info.remainingSeconds()
                    : (percent >= 0 ? 0 : -1);
            update(new State(true, false, false, results(job), percent, eta, 0,
                    job.sourceName(), job.destinationName(), job.modelId()));
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        });
    }

    private void done(Request job, int message, boolean interrupted) {
        if (request != job) return;
        boolean paused = (interrupted || state.cancelling() || message != 0) && job.persistent();
        synchronized (job.results()) {
            for (int i = 0; i < job.results().size(); i++) {
                Result current = job.results().get(i);
                if (current.step() == Step.WAITING || current.step() == Step.PROCESSING) {
                    job.results().set(i, new Result(current.name(), paused ? Step.WAITING
                            : interrupted ? Step.CANCELLED : Step.FAILED, "", 0));
                }
            }
        }
        List<Result> finished = results(job);
        String source = job.sourceName();
        String destination = job.destinationName();
        String modelId = job.modelId();
        if (paused) save(this, job);
        else {
            List<Input> failedInputs = new ArrayList<>();
            for (int i = 0; i < job.results().size() && i < job.inputs().size(); i++) {
                if (job.results().get(i).step() == Step.FAILED) {
                    failedInputs.add(job.inputs().get(i));
                }
            }
            if (!failedInputs.isEmpty()) {
                lastRetry = new RetrySnapshot(List.copyOf(failedInputs), job.inputFolder(), job.directory(),
                        source, destination, modelId, List.copyOf(job.grants()), job.pauseBased(), job.options());
                cleanup(this, job, false);
            } else {
                releaseRetryGrants(this);
                lastRetry = null;
                cleanup(this, job, true);
            }
            request = null;
        }
        worker = null;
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
                .addAction(new Notification.Action.Builder(null, getString(supportsResume() ? R.string.file_pause : R.string.file_cancel), stop).build())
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
                // The activity's temporary grant is usable with providers that cannot persist it.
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
                // The provider may have revoked access after the job began.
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
