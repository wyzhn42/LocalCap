package org.offlinecaptions.files;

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
import android.util.Log;

import org.offlinecaptions.MainActivity;
import org.offlinecaptions.R;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.ModelPackStore;
import org.offlinecaptions.session.RecognitionSlot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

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
    public record Result(String name, Step step, String output, int message) {}
    public record State(boolean active, boolean cancelling, List<Result> results, int percent, int message) {}

    private record Grant(Uri uri, int flags) {}
    private record Request(List<Input> inputs, Uri directory, ModelPack model, List<Grant> grants) {}

    private static final Set<Runnable> listeners = new HashSet<>();
    private static State state = new State(false, false, Collections.emptyList(), -1, 0);
    private static Request request;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;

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
        if (!state.active()) {
            update(new State(false, false, Collections.emptyList(), -1, 0));
        }
    }

    public static String documentName(Context context, Uri uri, String fallback) {
        return FileSubtitleExporter.displayName(context.getContentResolver(), uri, fallback);
    }

    public static void start(Context context, List<Input> inputs, Uri inputFolder, Uri folder, ModelPack model) {
        if (state.active()) {
            return;
        }
        List<Grant> grants = new ArrayList<>();
        ContentResolver resolver = context.getContentResolver();
        int read = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (inputFolder != null) {
            holdGrant(resolver, inputFolder, read, grants);
        } else {
            for (Input input : inputs) {
                holdGrant(resolver, input.uri(), read, grants);
            }
        }
        holdGrant(resolver, folder, read | Intent.FLAG_GRANT_WRITE_URI_PERMISSION, grants);
        request = new Request(new ArrayList<>(inputs), folder, model, grants);
        List<Result> pending = inputs.stream()
                .map(input -> new Result(input.displayPath(), Step.WAITING, "", 0)).collect(Collectors.toList());
        update(new State(true, false, pending, -1, R.string.status_preparing));
        try {
            context.startForegroundService(new Intent(context, FileSubtitleService.class));
        } catch (RuntimeException error) {
            Log.w("TonSentenceFiles", "Unable to start file export", error);
            releaseGrants(resolver, request);
            request = null;
            update(new State(false, false, pending, -1, R.string.file_start_failed));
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
        if (request == null) {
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
            worker = new Thread(() -> runBatch(job), "file-subtitles");
            worker.start();
        } catch (RuntimeException error) {
            Log.w("TonSentenceFiles", "Unable to start file service", error);
            done(job, R.string.file_start_failed, false);
        }
        return START_NOT_STICKY;
    }

    private void runBatch(Request job) {
        int message = 0;
        int failure = R.string.model_failed;
        try (var slot = RecognitionSlot.acquire();
             var recognizer = SherpaSpeechRecognizer.open(new ModelLibrary(this).prepare(job.model()),
                job.model().engine(), FileSubtitleExporter.SAMPLE_RATE)) {
            failure = R.string.file_folder_failed;
            FileSubtitleExporter exporter = new FileSubtitleExporter(this, job.directory(), recognizer);
            for (int index = 0; index < job.inputs().size() && !Thread.currentThread().isInterrupted(); index++) {
                runFile(job, exporter, index);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (ModelPackStore.ImportException error) {
            message = error.problem == ModelPackStore.ImportProblem.NOT_ENOUGH_SPACE
                    ? R.string.model_no_space : R.string.model_failed;
        } catch (IOException error) {
            Log.w("TonSentenceFiles", "Unable to prepare file export", error);
            message = failure;
        } catch (RuntimeException | LinkageError error) {
            Log.w("TonSentenceFiles", "Unable to prepare recognition", error);
            message = failure;
        } finally {
            int finalMessage = message;
            boolean interrupted = Thread.currentThread().isInterrupted();
            main.post(() -> done(job, finalMessage, interrupted));
        }
    }

    private void runFile(Request job, FileSubtitleExporter exporter, int index) throws InterruptedException {
        Input input = job.inputs().get(index);
        main.post(() -> showResult(job, index, new Result(input.displayPath(), Step.PROCESSING, "", 0)));
        Result result;
        try {
            String filename = exporter.export(input.uri(), input.name(), percent -> main.post(() -> {
                if (request == job && !state.cancelling()) {
                    update(new State(true, false, state.results(), percent, 0));
                }
            }));
            result = filename == null
                    ? new Result(input.displayPath(), Step.FAILED, "", R.string.file_no_speech)
                    : new Result(input.displayPath(), Step.EXPORTED, filename, 0);
        } catch (IOException | RuntimeException error) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            Log.w("TonSentenceFiles", "File export failed", error);
            result = new Result(input.displayPath(), Step.FAILED, "", R.string.file_export_failed);
        }
        Result completed = result;
        main.post(() -> showResult(job, index, completed));
    }

    private void showResult(Request job, int index, Result result) {
        if (request != job) {
            return;
        }
        List<Result> results = new ArrayList<>(state.results());
        results.set(index, result);
        update(new State(true, state.cancelling(), results, -1,
                state.cancelling() ? R.string.file_cancelling : 0));
    }

    private void done(Request job, int message, boolean interrupted) {
        if (request != job) {
            return;
        }
        boolean cancelled = interrupted || state.cancelling();
        List<Result> results = state.results().stream().map(result -> {
            if (result.step() == Step.WAITING || result.step() == Step.PROCESSING) {
                return new Result(result.name(), cancelled ? Step.CANCELLED : Step.FAILED, "", 0);
            }
            return result;
        }).collect(Collectors.toList());
        releaseGrants(getContentResolver(), job);
        request = null;
        worker = null;
        update(new State(false, false, results, -1, cancelled ? R.string.file_cancelled : message));
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void cancelWorker() {
        if (worker != null && state.active()) {
            update(new State(true, true, state.results(), -1, R.string.file_cancelling));
            worker.interrupt();
        }
    }

    @Override public void onTimeout(int startId, int fgsType) {
        cancelWorker();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        cancelWorker();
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
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, getString(R.string.file_cancel), stop).build())
                .build();
    }

    private static void holdGrant(ContentResolver resolver, Uri uri, int flags, List<Grant> grants) {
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
            }
        }
    }

    private static void releaseGrants(ContentResolver resolver, Request job) {
        for (Grant grant : job.grants()) {
            try {
                resolver.releasePersistableUriPermission(grant.uri(), grant.flags());
            } catch (SecurityException ignored) {
                // The provider may have revoked access after the job began.
            }
        }
    }

    private static void update(State next) {
        state = next;
        for (Runnable listener : listeners) {
            listener.run();
        }
    }
}
