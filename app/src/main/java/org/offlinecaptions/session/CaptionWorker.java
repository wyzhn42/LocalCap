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
import org.offlinecaptions.core.SpeechRecognizer;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;

import java.io.IOException;
import java.nio.file.Path;

public final class CaptionWorker implements Runnable {
    private static final String TAG = "OfflineCaptions";
    private static final int SAMPLE_RATE = 16_000;
    private static final int CHUNK_SAMPLES = SAMPLE_RATE / 10;

    public enum Failure { MODEL, ENGINE, CAPTURE, AUDIO_PERMISSION }

    public interface Listener {
        void onReady();
        void onCaption(CaptionUpdate update);
        void onFailure(Failure failure);
    }

    private final Context context;
    private final MediaProjection projection;
    private final Listener listener;
    private final Path modelDirectory;
    private final String engine;

    public CaptionWorker(Context context, MediaProjection projection, Path modelDirectory,
                         String engine, Listener listener) {
        this.context = context;
        this.projection = projection;
        this.listener = listener;
        this.modelDirectory = modelDirectory;
        this.engine = engine;
    }

    @Override
    public void run() {
        Failure failure = Failure.MODEL;
        try (SpeechRecognizer recognizer = SherpaSpeechRecognizer.open(modelDirectory, engine, SAMPLE_RATE)) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            failure = Failure.CAPTURE;
            try (PcmSource audio = AndroidPlaybackSource.open(
                    context, projection, SAMPLE_RATE, CHUNK_SAMPLES)) {
                listener.onReady();
                new CaptionSession(CHUNK_SAMPLES, SystemClock::elapsedRealtime)
                        .run(audio, recognizer, listener::onCaption);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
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
