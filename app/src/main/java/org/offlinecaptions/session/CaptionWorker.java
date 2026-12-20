package org.offlinecaptions.session;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjection;
import android.os.SystemClock;
import android.util.Log;

import org.offlinecaptions.capture.AndroidPlaybackSource;
import org.offlinecaptions.core.CaptionSession;
import org.offlinecaptions.core.CaptionUpdate;
import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.recognition.models.SpeechPluginAdapters;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.ModelPackStore;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.HardwareAcceleration;

import java.io.IOException;
import java.nio.file.Path;

public final class CaptionWorker implements Runnable {
    private static final String TAG = "OfflineCaptions";
    private static final int SAMPLE_RATE = 16_000;
    private static final int CHUNK_SAMPLES = SAMPLE_RATE / 50;
    private static final int STREAMING_QUEUE_MS = 1_200;
    private static final int TWO_PASS_QUEUE_MS = 6_000;

    public enum Failure { MODEL, MODEL_SPACE, ENGINE, CAPTURE, AUDIO_PERMISSION }

    public interface Listener {
        void onReady();
        void onCaption(CaptionUpdate update);
        void onFailure(Failure failure);
    }

    private final Context context;
    private final MediaProjection projection;
    private final Listener listener;
    private final ModelLibrary library;
    private final ModelPack pack;

    public CaptionWorker(Context context, MediaProjection projection, ModelLibrary library,
                         ModelPack pack, Listener listener) {
        this.context = context;
        this.projection = projection;
        this.listener = listener;
        this.library = library;
        this.pack = pack;
    }

    @Override
    public void run() {
        Failure failure = Failure.MODEL;
        boolean tryNnapi = SpeechPluginAdapters.supportsNnapi(pack.engine()) && HardwareAcceleration.enabled(context);
        boolean nnapiFp16 = tryNnapi && HardwareAcceleration.fp16Enabled(context);
        int cores = Runtime.getRuntime().availableProcessors();
        boolean tuneNemotron = "nemotron".equals(pack.engine()) && CaptionSettings.preferences(context)
                .getBoolean(CaptionSettings.NEMOTRON_CPU_TUNING, false);
        int threads = tuneNemotron
                ? Math.min(3, Math.max(2, cores / 2))
                : Math.min(4, Math.max(2, cores / 2));
        Path tuningCache = tuneNemotron ? context.getCacheDir().toPath() : null;
        boolean twoPass = pack.engine().equals("whisper");
        boolean segmentDecode = twoPass || pack.engine().equals("qwen");
        int queueMillis = segmentDecode ? TWO_PASS_QUEUE_MS : STREAMING_QUEUE_MS;
        var trace = InferenceDiagnostics.open(context, "live", pack.engine(), pack.id(), threads, queueMillis);
        try (var slot = RecognitionSlot.acquire();
             var attempt = HardwareAcceleration.open(context, tryNnapi);
             var recognizer = openRecognizer(threads, attempt.active(), nnapiFp16, tuningCache, trace);
             var active = RecognitionStatus.open(pack.name(), recognizer::executionDevice, attempt.active(),
                     SpeechPluginAdapters.supportsNnapi(pack.engine()))) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            failure = Failure.CAPTURE;
            // Whisper interleaves a live draft with refinement. Qwen emits whole
            // segments, but also needs extra queue time for an offline decode.
            try (AndroidPlaybackSource audio = AndroidPlaybackSource.open(
                    context, projection, SAMPLE_RATE, CHUNK_SAMPLES, queueMillis);
                 var liveAi = openLiveCorrector()) {
                trace.ready(recognizer.executionDevice());
                HardwareAcceleration.recordLastBackend(context, pack.engine(),
                        HardwareAcceleration.effectiveDevice(recognizer.executionDevice(), attempt.active()));
                listener.onReady();
                CaptionSession.MetricsListener metrics = new CaptionSession.MetricsListener() {
                    @Override public void onFrame(boolean frameActive, boolean silenceSkipped, long decodeNanos) {
                        trace.recordFrame(frameActive, silenceSkipped, decodeNanos);
                    }
                    @Override public void onEndpoint(long refineNanos, boolean hardCap) {
                        trace.recordEndpoint(refineNanos);
                    }
                    @Override public void onDiscontinuity() {
                        trace.recordDiscontinuity();
                    }
                    @Override public void onHeartbeat(long nowMillis) {
                        trace.heartbeat(nowMillis, audio.droppedPackets(), recognizer.executionDevice(),
                                audio::takeQueueWaitWindow);
                    }
                };
                try {
                    new CaptionSession(CHUNK_SAMPLES, SystemClock::elapsedRealtime, twoPass, liveAi, metrics)
                            .run(audio, recognizer, update -> {
                                listener.onCaption(update);
                                if (!update.text().isEmpty()) {
                                    trace.caption(audio.lastPacketQueuedAtMillis(), audio.droppedPackets(),
                                            recognizer.executionDevice(), audio::takeQueueWaitWindow);
                                }
                            });
                } finally {
                    String finalDevice = HardwareAcceleration.effectiveDevice(
                            recognizer.executionDevice(), attempt.active());
                    HardwareAcceleration.recordLastBackend(context, pack.engine(), finalDevice);
                    long[] q = audio.takeQueueWaitWindow();
                    trace.updateQueueWait(q[0], q[1]);
                    trace.summary("end", audio.droppedPackets(), recognizer.executionDevice(), true);
                }
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (ModelPackStore.ImportException error) {
            trace.stage("model_import_error=" + error.problem.name());
            reportFailure(error.problem == ModelPackStore.ImportProblem.NOT_ENOUGH_SPACE
                    ? Failure.MODEL_SPACE : Failure.MODEL, error);
        } catch (LinkageError error) {
            trace.stage("session_error=" + error.getClass().getSimpleName());
            reportFailure(Failure.ENGINE, error);
        } catch (SecurityException error) {
            trace.stage("session_error=" + error.getClass().getSimpleName());
            reportFailure(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    ? failure : Failure.AUDIO_PERMISSION, error);
        } catch (IOException | RuntimeException error) {
            trace.stage("session_error=" + error.getClass().getSimpleName());
            reportFailure(failure, error);
        }
    }

    private TimedSpeechRecognizer openRecognizer(int threads, boolean tryNnapi, boolean nnapiFp16,
            Path tuningCache, InferenceDiagnostics.Run trace) throws IOException, ModelPackStore.ImportException {
        var directory = library.prepare(pack);
        trace.stage("initializing nnapi=" + tryNnapi + " nnapi_fp16=" + nnapiFp16
                + " nemotron_tuning=" + (tuningCache != null));
        return SpeechPluginAdapters.openWithOptions(directory, pack, SAMPLE_RATE, threads, tryNnapi, nnapiFp16,
                tuningCache, trace::stage, trace::whisperFallback);
    }

    private org.offlinecaptions.core.AsyncLiveCorrector openLiveCorrector() {
        var corrector = org.offlinecaptions.ai.SubtitleCorrectorFactory.openForLive(context);
        return corrector == null ? null : new org.offlinecaptions.core.AsyncLiveCorrector(corrector);
    }

    private void reportFailure(Failure failure, Throwable error) {
        if (!Thread.currentThread().isInterrupted()) {
            Log.e(TAG, "Caption session failed", error);
            listener.onFailure(failure);
        }
    }
}
