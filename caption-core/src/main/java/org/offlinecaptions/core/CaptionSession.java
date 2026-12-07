package org.offlinecaptions.core;

import org.offlinecaptions.core.CaptionUpdate.WaitingState;

import java.io.IOException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Converts a PCM stream into caption updates. The caller owns the source and recognizer. */
public final class CaptionSession {
    private static final long IDLE_TIMEOUT_MS = 5_000;
    private static final int SIGNAL_THRESHOLD = 24;

    private final int chunkSamples;
    private final LongSupplier elapsedMillis;
    private final boolean twoPass;

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis) {
        this(chunkSamples, elapsedMillis, false);
    }

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis, boolean twoPass) {
        this.chunkSamples = chunkSamples;
        this.elapsedMillis = elapsedMillis;
        this.twoPass = twoPass;
    }

    public void run(PcmSource audio, SpeechRecognizer recognizer, Consumer<CaptionUpdate> onCaption)
            throws IOException, InterruptedException {
        recognizer.beginLive();
        short[] samples = new short[chunkSamples];
        long lastAudio = elapsedMillis.getAsLong();
        long captionChangedAt = 0;
        String finalText = "";
        TwoPassCaptionDisplay display = twoPass ? new TwoPassCaptionDisplay() : null;
        CaptionUpdate lastUpdateSent = new CaptionUpdate("", WaitingState.WAITING_FOR_PLAYBACK);
        while (!Thread.currentThread().isInterrupted()) {
            int count = audio.read(samples);
            if (count == 0) {
                Thread.sleep(10);
                continue;
            }
            if (audio.hasDiscontinuity()) {
                recognizer.reset();
                finalText = "";
                if (display != null) display.reset();
            }
            long now = elapsedMillis.getAsLong();
            boolean audible = hasSignal(samples, count);
            if (audible) {
                lastAudio = now;
            }
            boolean endpoint = recognizer.accept(samples, count);

            String partial = "";
            if (endpoint) {
                String raw = display == null ? "" : recognizer.partialText().trim();
                String completed = recognizer.completedText().trim();
                long completedAt = elapsedMillis.getAsLong();
                if (!completed.isEmpty() && (display == null
                        || !display.isImmediateDowngrade(finalText, completed, raw, completedAt))) {
                    // A failed/declined refinement returns the raw draft; keep displaying it in
                    // the same style. Only a corrected result is trusted verbatim.
                    finalText = display != null && completed.equals(raw)
                            ? TwoPassCaptionDisplay.readableDraft(completed) : completed;
                    captionChangedAt = completedAt;
                    if (display != null) display.finalizeText(completed, raw, completedAt);
                }
            } else {
                partial = recognizer.partialText().trim();
            }

            if (now - captionChangedAt >= IDLE_TIMEOUT_MS && !finalText.isEmpty()) {
                finalText = "";
            }
            String caption = display == null ? (partial.isEmpty() ? finalText : partial)
                    : display.present(finalText, partial, now);
            WaitingState waitingState = WaitingState.LISTENING;
            if (now - lastAudio >= IDLE_TIMEOUT_MS) {
                caption = "";
                finalText = "";
                if (display != null) display.reset();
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
