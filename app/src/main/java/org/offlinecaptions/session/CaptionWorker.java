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
import org.offlinecaptions.core.PcmSource;
import org.offlinecaptions.recognition.models.SpeechPluginAdapters;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.recognition.models.ModelPackStore;
import org.offlinecaptions.settings.HardwareAcceleration;

import java.io.IOException;

public final class CaptionWorker implements Runnable {
    private static final String TAG = "OfflineCaptions";
    private static final int SAMPLE_RATE = 16_000;
    private static final int CHUNK_SAMPLES = SAMPLE_RATE / 50;
    private static final int STREAMING_QUEUE_MS = 400;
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
        try (var slot = RecognitionSlot.acquire();
             var attempt = HardwareAcceleration.open(context, tryNnapi);
             var recognizer = SpeechPluginAdapters.open(library.prepare(pack), pack, SAMPLE_RATE,
                     Math.min(2, Runtime.getRuntime().availableProcessors()), attempt.active());
             var active = RecognitionStatus.open(pack.name(), recognizer::executionDevice, attempt.active(),
                     SpeechPluginAdapters.supportsNnapi(pack.engine()))) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            failure = Failure.CAPTURE;
            // Whisper interleaves a live draft with refinement. Qwen emits whole
            // segments, but also needs extra queue time for an offline decode.
            boolean twoPass = pack.engine().equals("whisper");
            boolean segmentDecode = twoPass || pack.engine().equals("qwen");
            int queueMillis = segmentDecode ? TWO_PASS_QUEUE_MS : STREAMING_QUEUE_MS;
            try (PcmSource audio = AndroidPlaybackSource.open(
                    context, projection, SAMPLE_RATE, CHUNK_SAMPLES, queueMillis)) {
                listener.onReady();
                new CaptionSession(CHUNK_SAMPLES, SystemClock::elapsedRealtime, twoPass)
                        .run(audio, recognizer, listener::onCaption);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (ModelPackStore.ImportException error) {
            reportFailure(error.problem == ModelPackStore.ImportProblem.NOT_ENOUGH_SPACE
                    ? Failure.MODEL_SPACE : Failure.MODEL, error);
        } catch (LinkageError error) {
            reportFailure(Failure.ENGINE, error);
        } catch (SecurityException error) {
            reportFailure(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    ? failure : Failure.AUDIO_PERMISSION, error);
        } catch (IOException | RuntimeException error) {
            reportFailure(failure, error);
        }
    }

    private void reportFailure(Failure failure, Throwable error) {
        if (!Thread.currentThread().isInterrupted()) {
            Log.e(TAG, "Caption session failed", error);
            listener.onFailure(failure);
        }
    }
}
