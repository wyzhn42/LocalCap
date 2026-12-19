package org.offlinecaptions.recognition;

/** Bounded, language-independent silence endpointing for the offline Qwen recognizer. */
final class MultilingualSegment {
    private static final int FRAME_MILLIS = 20;
    private static final int MIN_ACTIVE_MILLIS = 100;
    private static final int FILE_MAX_MILLIS = 12_000;
    private static final int LIVE_MAX_MILLIS = 7_500;
    private static final int NO_SPEECH_MILLIS = 1_200;
    // Raw signed 16-bit PCM RMS, not a neural voice-activity classifier.
    private static final double ACTIVE_RMS = 110;

    record Speech(float[] audio, float firstSeconds, float lastSeconds) {}

    private final int sampleRate;
    private final int frameSamples;
    private final short[] audio;
    private boolean live;
    private int used;
    private int inFrame;
    private long framePower;
    private int first;
    private int last;
    private int activeSamples;
    private double noiseFloor = ACTIVE_RMS * 0.5;

    MultilingualSegment(int sampleRate) {
        if (sampleRate <= 0 || sampleRate % 1000 != 0) {
            throw new IllegalArgumentException("Expected a whole number of samples per millisecond");
        }
        this.sampleRate = sampleRate;
        frameSamples = millis(FRAME_MILLIS);
        // Leave room for the last incoming block; the live/file callers feed at most 100 ms.
        audio = new short[millis(FILE_MAX_MILLIS + 1000)];
        reset();
    }

    void beginLive() {
        reset();
        live = true;
    }

    boolean accept(short[] block, int count) {
        if (count < 0 || count > block.length || count > audio.length - used) {
            throw new IllegalArgumentException("Oversize Qwen PCM block");
        }
        System.arraycopy(block, 0, audio, used, count);
        for (int i = 0; i < count; i++) {
            long sample = block[i];
            framePower += sample * sample;
            used++;
            if (++inFrame == frameSamples) {
                sealFrame();
            }
        }
        if (first < 0) return used >= millis(NO_SPEECH_MILLIS);
        int length = used - first;
        if (used >= millis(live ? LIVE_MAX_MILLIS : FILE_MAX_MILLIS)) return true;
        if (activeSamples < millis(MIN_ACTIVE_MILLIS)) return used - last >= millis(600);
        // Give brief syllable gaps time to continue. Prefer progressively shorter pauses
        // once a long sentence has accumulated, instead of waiting for the hard limit.
        int pause = live ? (length >= millis(2_000) ? 220
                : activeSamples >= millis(220) ? 360 : 500)
                : (length >= millis(4_000) ? 360 : 600);
        return used - last >= millis(pause);
    }

    Speech speech() {
        if (inFrame > 0) sealFrame();
        if (activeSamples < millis(MIN_ACTIVE_MILLIS)) return null;
        int from = Math.max(0, first - millis(80));
        int to = Math.min(used, last + millis(120));
        float[] samples = new float[to - from];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = audio[from + i] / 32768f;
        }
        return new Speech(samples, first / (float) sampleRate, last / (float) sampleRate);
    }

    void reset() {
        used = 0;
        inFrame = 0;
        framePower = 0;
        first = -1;
        last = 0;
        activeSamples = 0;
    }

    private void sealFrame() {
        double rms = Math.sqrt((double) framePower / inFrame);
        double threshold = Math.max(ACTIVE_RMS, Math.min(360.0, noiseFloor * 1.65));
        if (rms >= threshold) {
            if (first < 0) first = used - inFrame;
            last = used;
            activeSamples += inFrame;
        } else {
            // Track quiet frames slowly so steady hum or soft BGM does not force hard-cap cuts.
            double clamped = Math.max(ACTIVE_RMS * 0.4, Math.min(180.0, rms));
            noiseFloor = noiseFloor * 0.94 + clamped * 0.06;
        }
        framePower = 0;
        inFrame = 0;
    }

    private int millis(int millis) { return millis * (sampleRate / 1000); }
}
