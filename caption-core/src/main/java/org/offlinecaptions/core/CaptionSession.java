package org.offlinecaptions.core;

import org.offlinecaptions.core.CaptionUpdate.WaitingState;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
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
        String finalText = "";
        String lastRefined = "";
        AtomicReference<String> asyncRefinedRef = new AtomicReference<>("");
        TwoPassCaptionDisplay display = twoPass ? new TwoPassCaptionDisplay() : null;
        CaptionUpdate lastUpdateSent = new CaptionUpdate("", WaitingState.WAITING_FOR_PLAYBACK);
        while (!Thread.currentThread().isInterrupted()) {
            int count = audio.read(samples);
            String pendingRefined = asyncRefinedRef.getAndSet("");
            if (!pendingRefined.isEmpty() && !pendingRefined.equals(finalText)) {
                finalText = pendingRefined;
                lastRefined = pendingRefined;
                captionChangedAt = elapsedMillis.getAsLong();
            }
            if (count == 0) {
                if (!pendingRefined.isEmpty()) {
                    CaptionUpdate refinedUpdate = new CaptionUpdate(finalText, WaitingState.LISTENING);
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
                finalText = "";
                lastRefined = "";
                asyncRefinedRef.set("");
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
                        || !display.isImmediateDowngrade(finalText, completed, raw, completedAt))) {
                    // A failed/declined refinement returns the raw draft; keep displaying it in
                    // the same style. Only a corrected result is trusted verbatim.
                    finalText = display != null && completed.equals(raw)
                            ? TwoPassCaptionDisplay.readableDraft(completed) : completed;
                    captionChangedAt = completedAt;
                    if (display != null) display.finalizeText(completed, raw, completedAt);
                    if (liveCorrector != null && !finalText.isEmpty()) {
                        String committed = finalText;
                        liveCorrector.submit(committed, asyncRefinedRef::set);
                    }
                }
            } else {
                partial = recognizer.partialText().trim();
            }

            if (now - captionChangedAt >= IDLE_TIMEOUT_MS && !finalText.isEmpty()) {
                finalText = "";
                lastRefined = "";
                asyncRefinedRef.set("");
            }
            String caption = composeCaption(display, finalText, lastRefined, partial, now, liveCorrector != null);
            WaitingState waitingState = WaitingState.LISTENING;
            if (now - lastAudio >= IDLE_TIMEOUT_MS) {
                caption = "";
                finalText = "";
                lastRefined = "";
                asyncRefinedRef.set("");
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

    private static String composeCaption(TwoPassCaptionDisplay display, String finalText,
                                         String lastRefined, String partial, long now,
                                         boolean liveAiActive) {
        if (display != null) {
            return display.present(finalText, partial, now);
        }
        if (partial.isEmpty()) {
            return finalText;
        }
        if (liveAiActive && !lastRefined.isEmpty()) {
            int newline = lastRefined.indexOf('\n');
            if (newline > 0 && newline < lastRefined.length() - 1) {
                return partial + "\n" + lastRefined.substring(newline + 1).trim();
            }
            return lastRefined;
        }
        return partial;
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
