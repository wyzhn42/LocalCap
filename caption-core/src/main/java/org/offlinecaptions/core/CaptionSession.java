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
    private static final int PRE_ROLL_CHUNKS = 25; // ~500 ms at 20 ms/chunk

    /** Lightweight periodic and per-event telemetry emitted from the recognition loop. */
    public interface MetricsListener {
        default void onFrame(boolean active, boolean silenceSkipped, long decodeNanos) {}
        default void onEndpoint(long refineNanos, boolean hardCap) {}
        default void onDiscontinuity() {}
        default void onHeartbeat(long nowMillis) {}
    }

    private final int chunkSamples;
    private final LongSupplier elapsedMillis;
    private final boolean twoPass;
    private final AsyncLiveCorrector liveCorrector;
    private final MetricsListener metrics;

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis) {
        this(chunkSamples, elapsedMillis, false, null, null);
    }

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis, boolean twoPass) {
        this(chunkSamples, elapsedMillis, twoPass, null, null);
    }

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis, boolean twoPass,
                          AsyncLiveCorrector liveCorrector) {
        this(chunkSamples, elapsedMillis, twoPass, liveCorrector, null);
    }

    public CaptionSession(int chunkSamples, LongSupplier elapsedMillis, boolean twoPass,
                          AsyncLiveCorrector liveCorrector, MetricsListener metrics) {
        this.chunkSamples = chunkSamples;
        this.elapsedMillis = elapsedMillis;
        this.twoPass = twoPass;
        this.liveCorrector = liveCorrector;
        this.metrics = metrics;
    }

    public void run(PcmSource audio, SpeechRecognizer recognizer, Consumer<CaptionUpdate> onCaption)
            throws IOException, InterruptedException {
        recognizer.beginLive();
        short[] samples = new short[chunkSamples];
        short[][] preRoll = new short[PRE_ROLL_CHUNKS][];
        int[] preRollCounts = new int[PRE_ROLL_CHUNKS];
        int preRollHead = 0;
        int preRollSize = 0;
        boolean gatingSilence = false;

        long lastAudio = elapsedMillis.getAsLong();
        long captionChangedAt = 0;
        String finalText = "";
        AtomicReference<String> asyncRefined = new AtomicReference<>("");
        TwoPassCaptionDisplay display = twoPass ? new TwoPassCaptionDisplay() : null;
        CaptionUpdate lastUpdateSent = new CaptionUpdate("", WaitingState.WAITING_FOR_PLAYBACK);
        while (!Thread.currentThread().isInterrupted()) {
            int count = audio.read(samples);
            long now = elapsedMillis.getAsLong();
            if (metrics != null) metrics.onHeartbeat(now);
            if (count == 0) {
                String pendingRefined = asyncRefined.get();
                if (!pendingRefined.isEmpty() && !pendingRefined.equals(finalText)) {
                    finalText = pendingRefined;
                    asyncRefined.set("");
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
                asyncRefined.set("");
                gatingSilence = false;
                preRollSize = 0;
                preRollHead = 0;
                if (liveCorrector != null) liveCorrector.invalidatePending();
                if (display != null) display.reset();
                if (metrics != null) metrics.onDiscontinuity();
            }
            boolean audible = hasSignal(samples, count);
            if (audible) {
                lastAudio = now;
            }

            // During sustained silence (NO_AUDIO), skip decoding pure silence to save CPU/battery,
            // while retaining a 500ms pre-roll ring buffer so the first syllable is never clipped.
            if (gatingSilence) {
                if (!audible) {
                    if (preRoll[preRollHead] == null || preRoll[preRollHead].length < count) {
                        preRoll[preRollHead] = new short[count];
                    }
                    System.arraycopy(samples, 0, preRoll[preRollHead], 0, count);
                    preRollCounts[preRollHead] = count;
                    preRollHead = (preRollHead + 1) % PRE_ROLL_CHUNKS;
                    if (preRollSize < PRE_ROLL_CHUNKS) preRollSize++;
                    if (metrics != null) metrics.onFrame(false, true, 0);
                    continue;
                }
                // Speech resumed: replay buffered pre-roll chunks into the recognizer first.
                gatingSilence = false;
                recognizer.reset();
                int start = (preRollHead - preRollSize + PRE_ROLL_CHUNKS) % PRE_ROLL_CHUNKS;
                for (int i = 0; i < preRollSize; i++) {
                    int idx = (start + i) % PRE_ROLL_CHUNKS;
                    long preStart = metrics == null ? 0 : System.nanoTime();
                    recognizer.accept(preRoll[idx], preRollCounts[idx]);
                    if (metrics != null) metrics.onFrame(false, false, System.nanoTime() - preStart);
                }
                preRollSize = 0;
                preRollHead = 0;
            }

            long decodeStart = metrics == null ? 0 : System.nanoTime();
            boolean endpoint = recognizer.accept(samples, count);
            long decodeNanos = metrics == null ? 0 : System.nanoTime() - decodeStart;
            if (metrics != null) metrics.onFrame(audible, false, decodeNanos);

            String partial = "";
            if (endpoint) {
                String raw = display == null ? "" : recognizer.partialText().trim();
                long refineStart = metrics == null ? 0 : System.nanoTime();
                String completed = recognizer.completedText().trim();
                long refineNanos = metrics == null ? 0 : System.nanoTime() - refineStart;
                if (metrics != null) metrics.onEndpoint(refineNanos, false);
                long completedAt = elapsedMillis.getAsLong();
                if (!completed.isEmpty() && (display == null
                        || !display.isImmediateDowngrade(finalText, completed, raw, completedAt))) {
                    // A failed/declined refinement returns the raw draft; keep displaying it in
                    // the same style. Only a corrected result is trusted verbatim.
                    finalText = display != null && completed.equals(raw)
                            ? TwoPassCaptionDisplay.readableDraft(completed) : completed;
                    asyncRefined.set("");
                    captionChangedAt = completedAt;
                    if (display != null) display.finalizeText(completed, raw, completedAt);
                    if (liveCorrector != null && !finalText.isEmpty()) {
                        String committed = finalText;
                        liveCorrector.submit(committed, refined -> asyncRefined.set(refined));
                    }
                }
            } else {
                partial = recognizer.partialText().trim();
                if (!partial.isEmpty() && display == null) {
                    asyncRefined.set("");
                }
            }

            if (now - captionChangedAt >= IDLE_TIMEOUT_MS && !finalText.isEmpty()) {
                finalText = "";
                asyncRefined.set("");
                if (display != null) display.clearVisibleDraft();
            }
            String pendingRefined = asyncRefined.get();
            String shownFinal = !pendingRefined.isEmpty() ? pendingRefined : finalText;
            String caption = display == null ? (partial.isEmpty() ? shownFinal : partial)
                    : display.present(shownFinal, partial, now);
            WaitingState waitingState = WaitingState.LISTENING;
            if (now - lastAudio >= IDLE_TIMEOUT_MS) {
                caption = "";
                finalText = "";
                asyncRefined.set("");
                if (liveCorrector != null) liveCorrector.invalidatePending();
                if (display != null) display.reset();
                waitingState = WaitingState.NO_AUDIO;
                gatingSilence = true;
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
