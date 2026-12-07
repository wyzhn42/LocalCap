package org.offlinecaptions.session;

import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;

/** Foreground samples of this app process; no additional permissions are required. */
public final class ProcessUsage {
    public record Sample(long memoryBytes, double cpuShare) {}

    private long lastElapsed = SystemClock.elapsedRealtime();
    private long lastCpu = Process.getElapsedCpuTime();
    private final int cores = Runtime.getRuntime().availableProcessors();

    public Sample sample() {
        long elapsed = SystemClock.elapsedRealtime();
        long cpu = Process.getElapsedCpuTime();
        double share = cpuShare(elapsed - lastElapsed, cpu - lastCpu, cores);
        lastElapsed = elapsed;
        lastCpu = cpu;
        Debug.MemoryInfo memory = new Debug.MemoryInfo();
        Debug.getMemoryInfo(memory);
        return new Sample(memory.getTotalPss() * 1024L, share);
    }

    static double cpuShare(long elapsed, long cpu, int cores) {
        if (elapsed < 500 || cpu < 0 || cores < 1) return Double.NaN;
        return Math.min(1, cpu / (elapsed * (double) cores));
    }
}
