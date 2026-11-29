package org.offlinecaptions.core;

import java.nio.ByteBuffer;

/** Mixes interleaved PCM to mono and averages it over each output sample interval. */
public final class PcmResampler {
    private final int inputRate;
    private final int outputRate;
    private final int channels;
    private final boolean floatPcm;
    private int filled;
    private long sum;

    public PcmResampler(int inputRate, int outputRate, int channels, boolean floatPcm) {
        if (inputRate <= 0 || outputRate <= 0 || channels <= 0) {
            throw new IllegalArgumentException("Invalid PCM format");
        }
        this.inputRate = inputRate;
        this.outputRate = outputRate;
        this.channels = channels;
        this.floatPcm = floatPcm;
    }

    public short[] convert(ByteBuffer pcm) {
        int bytesPerFrame = channels * (floatPcm ? Float.BYTES : Short.BYTES);
        long inputFrames = pcm.remaining() / bytesPerFrame;
        short[] output = new short[(int) ((filled + inputFrames * outputRate) / inputRate)];
        int index = 0;
        while (pcm.remaining() >= bytesPerFrame) {
            int mix = 0;
            for (int channel = 0; channel < channels; channel++) {
                mix += floatPcm ? Math.round(Math.max(-1f, Math.min(1f, pcm.getFloat())) * 32767)
                        : pcm.getShort();
            }
            int sample = mix / channels;
            int remaining = outputRate;
            while (remaining > 0) {
                int width = Math.min(remaining, inputRate - filled);
                sum += (long) sample * width;
                filled += width;
                remaining -= width;
                if (filled == inputRate) {
                    output[index++] = (short) (sum / inputRate);
                    filled = 0;
                    sum = 0;
                }
            }
        }
        return output;
    }
}
