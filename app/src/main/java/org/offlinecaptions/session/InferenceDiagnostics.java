package org.offlinecaptions.session;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;

import org.offlinecaptions.BuildConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.UUID;

public final class InferenceDiagnostics {
    private static final String PREFS = "inference-diagnostics";
    private static final String ENABLED = "enabled";
    private static final String SINCE = "since";
    private static final String UNTIL = "until";
    private static final String EVENTS = "events";
    private static final String LOG_FILE = "inference-diagnostics.log";
    private static final int MAX_LOG_BYTES = 256 * 1024;
    private static final int KEEP_LOG_BYTES = 192 * 1024;
    private static final int MAX_PREFS_CHARS = 18_000;
    private static final long SAMPLE_INTERVAL_MS = 30_000;
    private static final int[] LATENCY_BUCKETS_MS = {20, 40, 80, 120, 160, 240, 320, 480, 640, 1280, 2560, 5120};
    private static final Object FILE_LOCK = new Object();

    private InferenceDiagnostics() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static File logFile(Context context) {
        return new File(context.getFilesDir(), LOG_FILE);
    }

    public static boolean enabled(Context context) {
        return prefs(context).getBoolean(ENABLED, false);
    }

    public static synchronized void setEnabled(Context context, boolean enabled) {
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor edit = p.edit().putBoolean(ENABLED, enabled);
        if (enabled) {
            edit.putLong(SINCE, System.currentTimeMillis()).remove(UNTIL);
        } else {
            edit.putLong(UNTIL, System.currentTimeMillis());
        }
        edit.apply();
    }

    private static void append(Context context, SharedPreferences p, String line, boolean persistent) {
        if (!p.getBoolean(ENABLED, false)) return;
        String entry = line + '\n';
        if (context != null) {
            synchronized (FILE_LOCK) {
                File file = logFile(context);
                try {
                    if (file.exists() && file.length() + entry.length() > MAX_LOG_BYTES) {
                        rotate(file);
                    }
                    try (FileOutputStream out = new FileOutputStream(file, true)) {
                        out.write(entry.getBytes(StandardCharsets.UTF_8));
                        if (persistent) out.flush();
                    }
                    return;
                } catch (IOException | RuntimeException ignored) {
                    // Fall back to SharedPreferences below.
                }
            }
        }
        synchronized (InferenceDiagnostics.class) {
            String all = p.getString(EVENTS, "") + entry;
            if (all.length() > MAX_PREFS_CHARS) {
                int cut = all.indexOf('\n', all.length() - MAX_PREFS_CHARS);
                all = cut >= 0 ? all.substring(cut + 1) : all.substring(all.length() - MAX_PREFS_CHARS);
            }
            var edit = p.edit().putString(EVENTS, all);
            if (persistent) edit.commit();
            else edit.apply();
        }
    }

    private static void rotate(File file) throws IOException {
        byte[] bytes = Files.readAllBytes(file.toPath());
        int start = Math.max(0, bytes.length - KEEP_LOG_BYTES);
        while (start < bytes.length && bytes[start] != '\n') {
            start++;
        }
        if (start < bytes.length) start++;
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(bytes, start, bytes.length - start);
        }
    }

    private static String readEvents(Context context, SharedPreferences p) {
        StringBuilder out = new StringBuilder();
        String legacy = p.getString(EVENTS, "");
        if (!legacy.isEmpty()) {
            out.append(legacy);
            if (!legacy.endsWith("\n")) out.append('\n');
        }
        synchronized (FILE_LOCK) {
            File file = logFile(context);
            if (file.exists() && file.isFile()) {
                try {
                    out.append(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
                } catch (IOException | RuntimeException ignored) {
                    out.append("(Unable to read rolling diagnostic log file.)\n");
                }
            }
        }
        return out.toString();
    }

    public static String report(Context context) {
        SharedPreferences p = prefs(context);
        boolean isEnabled = p.getBoolean(ENABLED, false);
        long since = p.getLong(SINCE, Long.MAX_VALUE);
        long until = p.getLong(UNTIL, Long.MAX_VALUE);
        ActivityManager am = context.getSystemService(ActivityManager.class);
        StringBuilder report = new StringBuilder("TonSentence inference diagnostics\n")
                .append("App: ").append(BuildConfig.VERSION_NAME).append('\n')
                .append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                .append("Android API: ").append(Build.VERSION.SDK_INT).append('\n')
                .append("ABI: ").append(System.getProperty("os.arch", "unknown")).append('\n');
        if (Build.VERSION.SDK_INT >= 31) {
            report.append("SoC: ").append(Build.SOC_MANUFACTURER).append(' ').append(Build.SOC_MODEL).append('\n');
        }
        report.append("CPU cores: ").append(Runtime.getRuntime().availableProcessors()).append('\n');
        if (am != null) {
            ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mem);
            report.append("RAM total MiB: ").append(mem.totalMem / (1024 * 1024))
                    .append(", avail MiB: ").append(mem.availMem / (1024 * 1024))
                    .append(", lowRamDevice: ").append(am.isLowRamDevice()).append('\n');
        }
        report.append("NNAPI bundled: ").append(BuildConfig.WHISPER_NNAPI).append('\n')
                .append("Recording enabled: ").append(isEnabled).append('\n')
                .append("Timestamps are Unix milliseconds. CPU time is for the TonSentence process.\n")
                .append("cpu_cores is interval process_cpu_ms / wall_ms (1.0 = one full core).\n")
                .append("First caption time starts when capture is ready. Update time starts at the audio queue.\n")
                .append("Recent events:\n");
        String events = readEvents(context, p);
        if (events.isEmpty()) {
            report.append(isEnabled
                    ? "(No events recorded yet. Run a live caption or file export session first.)\n"
                    : "(Diagnostic recording is currently turned off. Enable 'Record recognition diagnostics' in Settings before running a session.)\n");
        } else {
            report.append(events);
        }
        if (Build.VERSION.SDK_INT >= 30 && since != Long.MAX_VALUE && am != null) {
            try {
                for (ApplicationExitInfo info : am.getHistoricalProcessExitReasons(null, 0, 8)) {
                    // Ignore routine service stops and collect no trace, package description, or file path.
                    int reason = info.getReason();
                    if (info.getTimestamp() >= since && info.getTimestamp() <= until
                            && (reason == ApplicationExitInfo.REASON_CRASH
                            || reason == ApplicationExitInfo.REASON_CRASH_NATIVE
                            || reason == ApplicationExitInfo.REASON_ANR
                            || reason == ApplicationExitInfo.REASON_LOW_MEMORY
                            || reason == ApplicationExitInfo.REASON_SIGNALED)) {
                        report.append("exit t=").append(info.getTimestamp()).append(" pid=").append(info.getPid())
                                .append(" reason=").append(reason).append(" status=").append(info.getStatus())
                                .append(" rss_kib=").append(info.getRss()).append('\n');
                    }
                }
            } catch (RuntimeException ignored) {
                report.append("Android process exit records unavailable.\n");
            }
        }
        return report.toString();
    }

    public static Run open(Context context, String mode, String engine, int threads) {
        return open(context, mode, engine, "", threads, 0);
    }

    public static Run open(Context context, String mode, String engine, String modelId, int threads, int queueMs) {
        SharedPreferences p = prefs(context);
        boolean active = p.getBoolean(ENABLED, false);
        Context appContext = context.getApplicationContext();
        Run run = new Run(active ? appContext : null, active ? p : null);
        StringBuilder details = new StringBuilder("start mode=").append(mode)
                .append(" engine=").append(engine);
        if (modelId != null && !modelId.isEmpty()) {
            details.append(" model=").append(modelId);
        }
        details.append(" threads=").append(threads);
        if (queueMs > 0) {
            details.append(" queue_ms=").append(queueMs);
        }
        run.stage(details.toString());
        return run;
    }

    public static final class Run {
        private final Context context;
        private final SharedPreferences prefs;
        private final ActivityManager activityManager;
        private final String id;
        private final int[] cumLatency = new int[LATENCY_BUCKETS_MS.length + 1];
        private final int[] winLatency = new int[LATENCY_BUCKETS_MS.length + 1];
        private long readyAt = -1;
        private long readyCpu;
        private long lastSampleAt;
        private long lastSampleCpu;
        private long lastDropped;
        private int lastUpdates;
        private long nextSummary;
        private long firstCaption = -1;
        private int updates;
        private int winUpdates;
        private long winMaxUpdateMs;
        private long activeFrames;
        private long silenceSkippedFrames;
        private long endpoints;
        private long discontinuities;
        private long decodeNanosSum;
        private long decodeCount;
        private long decodeNanosMax;
        private long refineNanosSum;
        private long refineCount;
        private long refineNanosMax;
        private long lastQueueAvgMs;
        private long lastQueueMaxMs;

        private Run(Context context, SharedPreferences prefs) {
            this.context = context;
            this.prefs = prefs;
            this.activityManager = context == null ? null : context.getSystemService(ActivityManager.class);
            this.id = prefs == null ? "" : UUID.randomUUID().toString().substring(0, 8);
        }

        public void stage(String message) {
            event(message, true);
        }

        private void event(String message, boolean persistent) {
            if (prefs == null) return;
            append(context, prefs,
                    System.currentTimeMillis() + " pid=" + Process.myPid() + " run=" + id + " " + message,
                    persistent);
        }

        public void whisperFallback(Throwable failure) {
            String message = failure.getMessage();
            boolean rejected = message != null && message.contains("current set of target devices");
            stage("whisper_cpu_fallback=" + (rejected ? "nnapi_target_rejected" : failure.getClass().getSimpleName()));
        }

        public void ready(String backend) {
            if (prefs == null) return;
            readyAt = SystemClock.elapsedRealtime();
            readyCpu = Process.getElapsedCpuTime();
            lastSampleAt = readyAt;
            lastSampleCpu = readyCpu;
            nextSummary = readyAt + SAMPLE_INTERVAL_MS;
            stage("ready backend=" + backend + memoryFields());
        }

        public void recordFrame(boolean active, boolean silenceSkipped, long decodeNanos) {
            if (prefs == null) return;
            if (active) activeFrames++;
            if (silenceSkipped) {
                silenceSkippedFrames++;
            } else {
                decodeNanosSum += decodeNanos;
                decodeCount++;
                if (decodeNanos > decodeNanosMax) decodeNanosMax = decodeNanos;
            }
        }

        public void recordEndpoint(long refineNanos) {
            if (prefs == null) return;
            endpoints++;
            refineNanosSum += refineNanos;
            refineCount++;
            if (refineNanos > refineNanosMax) refineNanosMax = refineNanos;
        }

        public void recordDiscontinuity() {
            if (prefs == null) return;
            discontinuities++;
        }

        public void updateQueueWait(long avgMs, long maxMs) {
            if (prefs == null) return;
            lastQueueAvgMs = avgMs;
            lastQueueMaxMs = maxMs;
        }

        public boolean shouldSample(long nowElapsedMs) {
            return prefs != null && readyAt >= 0 && nowElapsedMs >= nextSummary;
        }

        public void heartbeat(long nowElapsedMs, long droppedPackets, String backend,
                              java.util.function.Supplier<long[]> queueWindowSupplier) {
            if (!shouldSample(nowElapsedMs)) return;
            long[] queueWindow = queueWindowSupplier == null ? null : queueWindowSupplier.get();
            if (queueWindow != null && queueWindow.length == 2) {
                lastQueueAvgMs = queueWindow[0];
                lastQueueMaxMs = queueWindow[1];
            }
            summary("sample", droppedPackets, backend, false);
            nextSummary = nowElapsedMs + SAMPLE_INTERVAL_MS;
        }

        public void caption(long queuedAt, long droppedPackets, String backend) {
            caption(queuedAt, droppedPackets, backend, () -> null);
        }

        public void caption(long queuedAt, long droppedPackets, String backend,
                            java.util.function.Supplier<long[]> queueWindowSupplier) {
            if (prefs == null || readyAt < 0) return;
            long now = SystemClock.elapsedRealtime();
            if (firstCaption < 0) {
                firstCaption = now - readyAt;
                event("first_caption_ms=" + firstCaption + memoryFields(), false);
            }
            if (queuedAt > 0) {
                long elapsed = Math.max(0, now - queuedAt);
                int index = bucket(elapsed);
                cumLatency[index]++;
                winLatency[index]++;
                updates++;
                winUpdates++;
                if (elapsed > winMaxUpdateMs) winMaxUpdateMs = elapsed;
            }
            if (now >= nextSummary) {
                long[] queueWindow = queueWindowSupplier == null ? null : queueWindowSupplier.get();
                if (queueWindow != null && queueWindow.length == 2) {
                    lastQueueAvgMs = queueWindow[0];
                    lastQueueMaxMs = queueWindow[1];
                }
                summary("sample", droppedPackets, backend, false);
                nextSummary = now + SAMPLE_INTERVAL_MS;
            }
        }

        public void fileCompleted(int index, long audioMs, long decodeWallMs, String backend) {
            if (prefs == null) return;
            String rtf = audioMs > 0 ? String.format(Locale.ROOT, "%.2f", decodeWallMs / (double) audioMs) : "n/a";
            stage("file_done idx=" + index
                    + " backend=" + backend
                    + " audio_ms=" + audioMs
                    + " decode_ms=" + decodeWallMs
                    + " rtf=" + rtf
                    + memoryFields());
        }

        public void summary(String kind, long droppedPackets, String backend, boolean persistent) {
            if (prefs == null || readyAt < 0) return;
            long now = SystemClock.elapsedRealtime();
            long cpu = Process.getElapsedCpuTime();
            long wall = now - readyAt;
            long totalCpu = cpu - readyCpu;
            long dWall = Math.max(1, now - lastSampleAt);
            long dCpu = Math.max(0, cpu - lastSampleCpu);
            double cpuCores = dCpu / (double) dWall;
            long dDropped = droppedPackets - lastDropped;
            int dUpdates = updates - lastUpdates;

            long decodeAvgMs = decodeCount == 0 ? 0 : (decodeNanosSum / decodeCount) / 1_000_000L;
            long decodeMaxMs = decodeNanosMax / 1_000_000L;
            long refineAvgMs = refineCount == 0 ? 0 : (refineNanosSum / refineCount) / 1_000_000L;
            long refineMaxMs = refineNanosMax / 1_000_000L;

            event(kind + " backend=" + backend
                    + " wall_ms=" + wall
                    + " d_wall_ms=" + dWall
                    + " process_cpu_ms=" + totalCpu
                    + " d_cpu_ms=" + dCpu
                    + " cpu_cores=" + String.format(Locale.ROOT, "%.2f", cpuCores)
                    + memoryFields()
                    + " first_caption_ms=" + (firstCaption < 0 ? "n/a" : firstCaption)
                    + " caption_updates=" + updates
                    + " d_updates=" + dUpdates
                    + " win_p50_ms=" + percentile(winLatency, winUpdates, 50)
                    + " win_p95_ms=" + percentile(winLatency, winUpdates, 95)
                    + " win_max_ms=" + (winUpdates == 0 ? "n/a" : winMaxUpdateMs)
                    + " update_p95_ms=" + percentile(cumLatency, updates, 95)
                    + " queue_avg_ms=" + lastQueueAvgMs
                    + " queue_max_ms=" + lastQueueMaxMs
                    + " decode_avg_ms=" + decodeAvgMs
                    + " decode_max_ms=" + decodeMaxMs
                    + " refine_avg_ms=" + refineAvgMs
                    + " refine_max_ms=" + refineMaxMs
                    + " active_frames=" + activeFrames
                    + " silence_skipped=" + silenceSkippedFrames
                    + " endpoints=" + endpoints
                    + " disc=" + discontinuities
                    + " dropped_packets=" + droppedPackets
                    + " d_dropped=" + dDropped,
                    persistent);

            lastSampleAt = now;
            lastSampleCpu = cpu;
            lastDropped = droppedPackets;
            lastUpdates = updates;
            java.util.Arrays.fill(winLatency, 0);
            winUpdates = 0;
            winMaxUpdateMs = 0;
            decodeNanosSum = 0;
            decodeCount = 0;
            decodeNanosMax = 0;
            refineNanosSum = 0;
            refineCount = 0;
            refineNanosMax = 0;
            activeFrames = 0;
            silenceSkippedFrames = 0;
        }

        private String memoryFields() {
            StringBuilder sb = new StringBuilder();
            try {
                Debug.MemoryInfo mem = new Debug.MemoryInfo();
                Debug.getMemoryInfo(mem);
                Runtime rt = Runtime.getRuntime();
                long javaUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
                long nativeMb = Debug.getNativeHeapAllocatedSize() / (1024 * 1024);
                sb.append(" pss_mb=").append(mem.getTotalPss() / 1024)
                        .append(" java_mb=").append(javaUsedMb)
                        .append(" native_mb=").append(nativeMb);
            } catch (RuntimeException ignored) {
                // Best-effort memory telemetry.
            }
            if (activityManager != null) {
                try {
                    ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                    activityManager.getMemoryInfo(info);
                    sb.append(" avail_mb=").append(info.availMem / (1024 * 1024))
                            .append(" low_mem=").append(info.lowMemory);
                } catch (RuntimeException ignored) {
                    // Best-effort system memory telemetry.
                }
            }
            return sb.toString();
        }

        private static int bucket(long elapsedMs) {
            int index = 0;
            while (index < LATENCY_BUCKETS_MS.length && elapsedMs > LATENCY_BUCKETS_MS[index]) index++;
            return index;
        }

        private static String percentile(int[] buckets, int total, int pct) {
            if (total == 0) return "n/a";
            int target = Math.max(1, (int) Math.ceil(total * (pct / 100.0)));
            int seen = 0;
            for (int i = 0; i < buckets.length; i++) {
                seen += buckets[i];
                if (seen >= target) {
                    return i == LATENCY_BUCKETS_MS.length ? ">5120" : "<=" + LATENCY_BUCKETS_MS[i];
                }
            }
            return "n/a";
        }
    }
}
