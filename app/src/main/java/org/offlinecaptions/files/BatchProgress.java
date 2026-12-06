package org.offlinecaptions.files;

/** File weights are their audio durations, not their byte sizes or number. */
final class BatchProgress {
    static final long UNKNOWN = -1;
    record Estimate(int percent, long remainingSeconds) {}

    private final long[] durations;
    private final long[] start;
    private final long[] position;
    private final boolean[] complete;
    private long startedMs;
    private long lastEstimatedMs;
    private double rate;

    BatchProgress(long[] durations, long[] start, boolean[] complete, long startedMs) {
        this.durations = durations.clone();
        this.start = start.clone();
        this.position = start.clone();
        this.complete = complete.clone();
        this.startedMs = startedMs;
        lastEstimatedMs = startedMs;
    }

    synchronized void update(int index, long mediaUs) {
        position[index] = Math.max(position[index], mediaUs);
    }

    synchronized void finish(int index) {
        complete[index] = true;
    }

    synchronized Estimate at(long nowMs) {
        long total = 0, done = 0, advanced = 0;
        boolean unknown = false;
        for (int i = 0; i < durations.length; i++) {
            long duration = durations[i];
            if (duration <= 0) {
                unknown |= !complete[i];
                continue;
            }
            total += duration;
            done += complete[i] ? duration : Math.min(duration, position[i]);
            // Skipped or failed files should not inflate the observed processing rate.
            advanced += Math.max(0, Math.min(duration, position[i]) - Math.min(duration, start[i]));
        }
        int percent = unknown || total == 0 ? -1 : Math.min(99, (int) (100.0 * done / total));
        long elapsed = nowMs - startedMs;
        if (elapsed >= 3_000 && nowMs - lastEstimatedMs >= 950 && advanced >= 2_000_000) {
            double observed = (double) advanced / elapsed;
            rate = rate == 0 ? observed : rate * 0.75 + observed * 0.25;
            lastEstimatedMs = nowMs;
        }
        long eta = unknown || rate <= 0 || total <= done ? UNKNOWN
                : Math.max(1, (long) Math.ceil((total - done) / rate / 1_000));
        return new Estimate(percent, eta);
    }
}
