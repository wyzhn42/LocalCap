package org.offlinecaptions.core;

import org.offlinecaptions.core.CaptionUpdate.WaitingState;

import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Converts a PCM stream into caption updates. The caller owns the source and recognizer. */
public final class CaptionSession {
    private static final long UPDATE_INTERVAL_MS = 200;
    private static final long IDLE_TIMEOUT_MS = 5_000;
    private static final int SIGNAL_THRESHOLD = 24;

    private final int chunkSamples;
    private final LongSupplier elapsedMillis;

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis) {
        this.chunkSamples = chunkSamples;
        this.elapsedMillis = elapsedMillis;
    }

    public void run(PcmSource audio, SpeechRecognizer recognizer, Consumer<CaptionUpdate> onCaption)
            throws IOException, InterruptedException {
        short[] samples = new short[chunkSamples];
        long lastAudio = elapsedMillis.getAsLong();
        long lastUpdate = 0;
        long captionChangedAt = 0;
        String finalText = "";
        CaptionUpdate lastUpdateSent = new CaptionUpdate("", WaitingState.WAITING_FOR_PLAYBACK);
        while (!Thread.currentThread().isInterrupted()) {
            int count = audio.read(samples);
            if (count == 0) {
                Thread.sleep(10);
                continue;
            }
            long now = elapsedMillis.getAsLong();
            boolean audible = hasSignal(samples, count);
            if (audible) {
                lastAudio = now;
            }
            boolean endpoint = recognizer.accept(samples, count);
            if (!endpoint && now - lastUpdate < UPDATE_INTERVAL_MS) {
                continue;
            }
            lastUpdate = now;

            String partial = "";
            if (endpoint) {
                String completed = recognizer.completedText().trim();
                if (!completed.isEmpty()) {
                    finalText = completed;
                    captionChangedAt = elapsedMillis.getAsLong();
                }
            } else {
                partial = recognizer.partialText().trim();
            }

            if (now - captionChangedAt >= IDLE_TIMEOUT_MS) {
                finalText = "";
            }
            String caption = partial.isEmpty() ? finalText : partial;
            WaitingState waitingState = WaitingState.LISTENING;
            if (now - lastAudio >= IDLE_TIMEOUT_MS) {
                caption = "";
                finalText = "";
                waitingState = WaitingState.NO_AUDIO;
            } else if (caption.isEmpty() && lastUpdateSent.waitingState() == WaitingState.WAITING_FOR_PLAYBACK
                    && !audible) {
                waitingState = WaitingState.WAITING_FOR_PLAYBACK;
            }
            CaptionUpdate update = new CaptionUpdate(caption, waitingState);
            if (!update.equals(lastUpdateSent)) {
                onCaption.accept(update);
                lastUpdateSent = update;
            }
        }
    }

    private static boolean hasSignal(short[] samples, int count) {
        for (int i = 0; i < count; i++) {
            if (Math.abs((int) samples[i]) > SIGNAL_THRESHOLD) {
                return true;
            }
        }
        return false;
    }
}
