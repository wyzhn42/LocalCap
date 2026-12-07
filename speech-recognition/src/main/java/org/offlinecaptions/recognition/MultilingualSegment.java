package org.offlinecaptions.recognition;

/** Bounded, language-independent silence endpointing for the offline Qwen recognizer. */
final class MultilingualSegment {
    private static final int FRAME_MILLIS = 20;
    private static final int MIN_ACTIVE_MILLIS = 100;
    private static final int TRAILING_PAUSE_MILLIS = 600;
    private static final int MAX_MILLIS = 12_000;
    private static final int NO_SPEECH_MILLIS = 1_200;
    // Raw signed 16-bit PCM RMS, not a neural voice-activity classifier.
    private static final double ACTIVE_RMS = 110;

    record Speech(float[] audio, float firstSeconds, float lastSeconds) {}

    private final int sampleRate;
    private final int frameSamples;
    private final int maxSamples;
    private final short[] audio;
    private int used;
    private int inFrame;
    private long framePower;
    private int first;
    private int last;
    private int activeSamples;

    MultilingualSegment(int sampleRate) {
        if (sampleRate <= 0 || sampleRate % 1000 != 0) {
            throw new IllegalArgumentException("Expected a whole number of samples per millisecond");
        }
        this.sampleRate = sampleRate;
        frameSamples = millis(FRAME_MILLIS);
        maxSamples = millis(MAX_MILLIS);
        // Leave room for the last incoming block; the live/file callers feed at most 100 ms.
        audio = new short[maxSamples + millis(1000)];
        reset();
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
        return used >= maxSamples || (first < 0 ? used >= millis(NO_SPEECH_MILLIS)
                : used - last >= millis(TRAILING_PAUSE_MILLIS));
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
        if (framePower >= ACTIVE_RMS * ACTIVE_RMS * inFrame) {
            if (first < 0) first = used - inFrame;
            last = used;
            activeSamples += inFrame;
        }
        framePower = 0;
        inFrame = 0;
    }

    private int millis(int millis) { return millis * (sampleRate / 1000); }
}
