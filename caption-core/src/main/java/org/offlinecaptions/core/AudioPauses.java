package org.offlinecaptions.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Finds low-energy intervals in one ASR segment without changing its PCM or running a VAD model. */
public final class AudioPauses {
    public record Pause(long startUs, long endUs) {}
    private final int frameSamples;
    private final List<Double> energy = new ArrayList<>();
    private long squareSum;
    private int used;

    public AudioPauses(int sampleRate) {
        frameSamples = sampleRate / 50;
        if (frameSamples <= 0 || sampleRate % 50 != 0) throw new IllegalArgumentException("Invalid sample rate");
    }

    public void accept(short[] samples, int count) {
        for (int i = 0; i < count; i++) {
            long sample = samples[i];
            squareSum += sample * sample;
            if (++used == frameSamples) {
                energy.add(Math.sqrt((double) squareSum / used));
                squareSum = 0;
                used = 0;
            }
        }
    }

    /** Return only pauses between audible frames, never leading or trailing silence. */
    public List<Pause> take(long originUs) {
        List<Pause> pauses = new ArrayList<>();
        double[] sorted = energy.stream().mapToDouble(Double::doubleValue).toArray();
        Arrays.sort(sorted);
        if (sorted.length > 0) {
            double loud = sorted[sorted.length * 3 / 4];
            double threshold = Math.max(48, Math.min(850, loud * 0.12));
            int first = -1;
            for (int i = 0; i < energy.size(); i++) {
                if (energy.get(i) <= threshold) {
                    if (first < 0) first = i;
                } else {
                    if (first > 0 && i - first >= 10) {
                        pauses.add(new Pause(originUs + first * 20_000L, originUs + i * 20_000L));
                    }
                    first = -1;
                }
            }
        }
        energy.clear();
        squareSum = 0;
        used = 0;
        return pauses;
    }
}
