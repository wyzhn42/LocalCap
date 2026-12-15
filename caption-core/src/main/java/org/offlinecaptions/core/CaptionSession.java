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
    private final AsyncLiveCorrector liveCorrector;

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis) {
        this(chunkSamples, elapsedMillis, false, null);
    }

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis, boolean twoPass) {
        this(chunkSamples, elapsedMillis, twoPass, null);
    }

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis, boolean twoPass,
                          AsyncLiveCorrector liveCorrector) {
        this.chunkSamples = chunkSamples;
        this.elapsedMillis = elapsedMillis;
        this.twoPass = twoPass;
        this.liveCorrector = liveCorrector;
    }

    public void run(PcmSource audio, SpeechRecognizer recognizer, Consumer<CaptionUpdate> onCaption)
            throws IOException, InterruptedException {
        recognizer.beginLive();
        short[] samples = new short[chunkSamples];
        long lastAudio = elapsedMillis.getAsLong();
        long captionChangedAt = 0;
        final String[] finalTextRef = {""};
        final String[] asyncRefinedRef = {""};
        TwoPassCaptionDisplay display = twoPass ? new TwoPassCaptionDisplay() : null;
        CaptionUpdate lastUpdateSent = new CaptionUpdate("", WaitingState.WAITING_FOR_PLAYBACK);
        while (!Thread.currentThread().isInterrupted()) {
            int count = audio.read(samples);
            if (count == 0) {
                if (!asyncRefinedRef[0].isEmpty() && !asyncRefinedRef[0].equals(finalTextRef[0])) {
                    finalTextRef[0] = asyncRefinedRef[0];
                    asyncRefinedRef[0] = "";
                    CaptionUpdate refinedUpdate = new CaptionUpdate(finalTextRef[0], WaitingState.LISTENING);
                    if (!refinedUpdate.equals(lastUpdateSent)) {
                        onCaption.accept(refinedUpdate);
                        lastUpdateSent = refinedUpdate;
                    }
                }
                Thread.sleep(4);
                continue;
            }
            if (audio.hasDiscontinuity()) {
                recognizer.reset();
                finalTextRef[0] = "";
                asyncRefinedRef[0] = "";
                if (liveCorrector != null) liveCorrector.invalidatePending();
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
                        || !display.isImmediateDowngrade(finalTextRef[0], completed, raw, completedAt))) {
                    // A failed/declined refinement returns the raw draft; keep displaying it in
                    // the same style. Only a corrected result is trusted verbatim.
                    finalTextRef[0] = display != null && completed.equals(raw)
                            ? TwoPassCaptionDisplay.readableDraft(completed) : completed;
                    asyncRefinedRef[0] = "";
                    captionChangedAt = completedAt;
                    if (display != null) display.finalizeText(completed, raw, completedAt);
                    if (liveCorrector != null && !finalTextRef[0].isEmpty()) {
                        String committed = finalTextRef[0];
                        liveCorrector.submit(committed, refined -> asyncRefinedRef[0] = refined);
                    }
                }
            } else {
                partial = recognizer.partialText().trim();
                if (!partial.isEmpty()) {
                    asyncRefinedRef[0] = "";
                }
            }

            if (now - captionChangedAt >= IDLE_TIMEOUT_MS && !finalTextRef[0].isEmpty()) {
                finalTextRef[0] = "";
                asyncRefinedRef[0] = "";
            }
            String shownFinal = !asyncRefinedRef[0].isEmpty() ? asyncRefinedRef[0] : finalTextRef[0];
            String caption = display == null ? (partial.isEmpty() ? shownFinal : partial)
                    : display.present(shownFinal, partial, now);
            WaitingState waitingState = WaitingState.LISTENING;
            if (now - lastAudio >= IDLE_TIMEOUT_MS) {
                caption = "";
                finalTextRef[0] = "";
                asyncRefinedRef[0] = "";
                if (liveCorrector != null) liveCorrector.invalidatePending();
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
