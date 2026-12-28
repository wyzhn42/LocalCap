package org.offlinecaptions.session;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Debug;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;

import org.offlinecaptions.BuildConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

public final class InferenceDiagnostics {
    private static final String PREFS = "inference-diagnostics";
    private static final String ENABLED = "enabled";
    private static final String SINCE = "since";
    private static final String UNTIL = "until";
    private static final String EVENTS = "events";
    private static final String LOG_DIR = "diagnostics";
    private static final String LOG_FILE = "events.log";
    static final int MAX_LOG_BYTES = 512 * 1024;
    private static final int TRIM_THRESHOLD_BYTES = MAX_LOG_BYTES + 64 * 1024;
    private static final int MAX_EXIT_RECORDS = 32;
    private static final long SAMPLE_INTERVAL = 30_000;
    private static final long FILE_SAMPLE_INTERVAL = 60_000;
    private static final int[] LATENCY_BUCKETS_MS = {40, 80, 160, 320, 640, 1280, 2560, 5120};
    private static final Object LOCK = new Object();

    private InferenceDiagnostics() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Path logPath(Context context) {
        return context.getNoBackupFilesDir().toPath().resolve(LOG_DIR).resolve(LOG_FILE);
    }

    public static boolean enabled(Context context) {
        return prefs(context).getBoolean(ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        synchronized (LOCK) {
            SharedPreferences p = prefs(context);
            SharedPreferences.Editor edit = p.edit().putBoolean(ENABLED, enabled);
            if (enabled) {
                edit.putLong(SINCE, System.currentTimeMillis()).remove(UNTIL);
            } else {
                edit.putLong(UNTIL, System.currentTimeMillis());
            }
            edit.apply();
        }
    }

    private static void append(Context context, SharedPreferences p, String line, boolean persistent) {
        synchronized (LOCK) {
            if (!p.getBoolean(ENABLED, false)) return;
            Path file = logPath(context);
            try {
                Files.createDirectories(file.getParent());
                if (!Files.exists(file)) {
                    String legacy = p.getString(EVENTS, "");
                    if (!legacy.isEmpty()) {
                        Files.write(file, legacy.getBytes(StandardCharsets.UTF_8),
                                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                        p.edit().remove(EVENTS).apply();
                    }
                }
                Files.write(file, (line + '\n').getBytes(StandardCharsets.UTF_8),
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                if (Files.size(file) > TRIM_THRESHOLD_BYTES) {
                    trimFile(file, MAX_LOG_BYTES);
                }
            } catch (IOException | RuntimeException ignored) {
                // Fall back to SharedPreferences when filesystem storage is temporarily unavailable.
                String all = trimLog(p.getString(EVENTS, "") + line + '\n', MAX_LOG_BYTES);
                var edit = p.edit().putString(EVENTS, all);
                if (persistent) edit.commit();
                else edit.apply();
            }
        }
    }

    private static void trimFile(Path file, int maxBytes) throws IOException {
        byte[] raw = Files.readAllBytes(file);
        String trimmed = trimLog(new String(raw, StandardCharsets.UTF_8), maxBytes);
        Path tmp = file.resolveSibling(LOG_FILE + ".tmp");
        Files.write(tmp, trimmed.getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static String trimLog(String text, int maxBytes) {
        if (text == null || text.isEmpty()) return "";
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) return text;
        int start = bytes.length - maxBytes;
        while (start < bytes.length && (bytes[start] & 0xC0) == 0x80) {
            start++;
        }
        String tail = new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8);
        int newline = tail.indexOf('\n');
        return newline >= 0 && newline + 1 < tail.length() ? tail.substring(newline + 1) : tail;
    }

    private static String readEvents(Context context, SharedPreferences p) {
        synchronized (LOCK) {
            String legacy = p.getString(EVENTS, "");
            Path file = logPath(context);
            if (!Files.exists(file)) return legacy;
            try {
                String fromFile = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                return legacy.isEmpty() ? fromFile : legacy + fromFile;
            } catch (IOException | RuntimeException ignored) {
                return legacy;
            }
        }
    }

    public static String environmentSnapshot(Context context) {
        StringBuilder sb = new StringBuilder();
        try {
            ActivityManager am = context.getSystemService(ActivityManager.class);
            if (am != null) {
                ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(info);
                sb.append("avail_mem_mb=").append(info.availMem / (1024L * 1024L))
                        .append(" low_mem=").append(info.lowMemory);
            }
        } catch (RuntimeException ignored) {
            sb.append("avail_mem_mb=unknown");
        }
        sb.append(" native_heap_mb=").append(Debug.getNativeHeapAllocatedSize() / (1024L * 1024L));
        sb.append(" thermal=").append(thermalStatusName(currentThermalStatus(context)));
        return sb.toString();
    }

    public static String powerSnapshot(Context context) {
        boolean ignoringBattery = false;
        boolean powerSave = false;
        PowerManager pm = context.getSystemService(PowerManager.class);
        if (pm != null) {
            try {
                ignoringBattery = pm.isIgnoringBatteryOptimizations(context.getPackageName());
            } catch (RuntimeException ignored) {}
            try {
                powerSave = pm.isPowerSaveMode();
            } catch (RuntimeException ignored) {}
        }
        return "ignoring_battery_opt=" + ignoringBattery
                + " power_save=" + powerSave
                + " thermal=" + thermalStatusName(currentThermalStatus(context));
    }

    private static int currentThermalStatus(Context context) {
        if (Build.VERSION.SDK_INT < 29) return -1;
        PowerManager pm = context.getSystemService(PowerManager.class);
        if (pm == null) return -1;
        try {
            return pm.getCurrentThermalStatus();
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    static String thermalStatusName(int status) {
        return switch (status) {
            case 0 -> "none";
            case 1 -> "light";
            case 2 -> "moderate";
            case 3 -> "severe";
            case 4 -> "critical";
            case 5 -> "emergency";
            case 6 -> "shutdown";
            default -> "unknown";
        };
    }

    static String exitReasonName(int reason) {
        return switch (reason) {
            case 0 -> "UNKNOWN";
            case 1 -> "EXIT_SELF";
            case 2 -> "SIGNALED";
            case 3 -> "LOW_MEMORY";
            case 4 -> "CRASH";
            case 5 -> "CRASH_NATIVE";
            case 6 -> "ANR";
            case 7 -> "INITIALIZATION_FAILURE";
            case 8 -> "PERMISSION_CHANGE";
            case 9 -> "EXCESSIVE_RESOURCE_USAGE";
            case 10 -> "USER_REQUESTED";
            case 11 -> "USER_STOPPED";
            case 12 -> "DEPENDENCY_DIED";
            case 13 -> "OTHER";
            case 14 -> "FREEZER";
            case 15 -> "PACKAGE_STATE_CHANGE";
            case 16 -> "PACKAGE_UPDATED";
            default -> "CODE_" + reason;
        };
    }

    static String formatExitLine(long timestampMs, int pid, int reason, int status, int importance,
                                 long pssKib, long rssKib) {
        return "exit t=" + timestampMs
                + " pid=" + pid
                + " reason=" + exitReasonName(reason)
                + " status=" + status
                + " importance=" + importance
                + " pss_kib=" + pssKib
                + " rss_kib=" + rssKib;
    }

    public static String report(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences p = prefs(app);
        boolean isEnabled = p.getBoolean(ENABLED, false);
        long since = p.getLong(SINCE, Long.MAX_VALUE);
        long until = p.getLong(UNTIL, Long.MAX_VALUE);
        long nowMs = System.currentTimeMillis();
        String nowIso = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        StringBuilder report = new StringBuilder("LocalCap inference diagnostics\n")
                .append("App: ").append(BuildConfig.VERSION_NAME).append('\n')
                .append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                .append("Android API: ").append(Build.VERSION.SDK_INT).append('\n')
                .append("ABI: ").append(System.getProperty("os.arch", "unknown")).append('\n');
        if (Build.VERSION.SDK_INT >= 31) {
            report.append("SoC: ").append(Build.SOC_MANUFACTURER).append(' ').append(Build.SOC_MODEL).append('\n');
        }
        report.append("NNAPI bundled: ").append(BuildConfig.WHISPER_NNAPI).append('\n')
                .append("Exported: ").append(nowMs).append(" (").append(nowIso).append(")\n")
                .append("Recording enabled: ").append(isEnabled)
                .append(" since=").append(since == Long.MAX_VALUE ? "none" : since)
                .append(" until=").append(until == Long.MAX_VALUE ? "open" : until).append('\n')
                .append("CPU cores: ").append(Runtime.getRuntime().availableProcessors()).append('\n');
        try {
            ActivityManager am = app.getSystemService(ActivityManager.class);
            if (am != null) {
                ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(info);
                report.append("RAM: total_mb=").append(info.totalMem / (1024L * 1024L))
                        .append(" avail_mb=").append(info.availMem / (1024L * 1024L))
                        .append(" low_mem=").append(info.lowMemory).append('\n');
            }
        } catch (RuntimeException ignored) {}
        report.append("Power: ").append(powerSnapshot(app)).append('\n')
                .append("Log limit: ").append(MAX_LOG_BYTES / 1024).append(" KiB\n")
                .append("Timestamps are Unix milliseconds. CPU time is for the LocalCap process.\n")
                .append("First caption time starts when capture is ready. Update time starts at the audio queue.\n")
                .append("No filenames, paths, subtitle text, traces, or exit descriptions are collected.\n")
                .append("Recent events:\n").append(readEvents(app, p));
        if (Build.VERSION.SDK_INT >= 30 && since != Long.MAX_VALUE) {
            ActivityManager am = app.getSystemService(ActivityManager.class);
            if (am != null) {
                try {
                    report.append("Process exits:\n");
                    int count = 0;
                    for (ApplicationExitInfo info : am.getHistoricalProcessExitReasons(null, 0, MAX_EXIT_RECORDS)) {
                        // Collect no trace, raw description, package details, or file path.
                        if (info.getTimestamp() >= since && info.getTimestamp() <= until) {
                            report.append(formatExitLine(info.getTimestamp(), info.getPid(), info.getReason(),
                                    info.getStatus(), info.getImportance(), info.getPss(), info.getRss()))
                                    .append('\n');
                            count++;
                        }
                    }
                    if (count == 0) {
                        report.append("none recorded in range\n");
                    }
                } catch (RuntimeException ignored) {
                    report.append("Android process exit records unavailable.\n");
                }
            }
        }
        return report.toString();
    }

    public static Run open(Context context, String mode, String engine, int threads) {
        Context app = context.getApplicationContext();
        SharedPreferences p = prefs(app);
        Run run = new Run(p.getBoolean(ENABLED, false) ? app : null, p.getBoolean(ENABLED, false) ? p : null);
        run.stage("start mode=" + mode + " engine=" + engine + " threads=" + threads
                + " " + powerSnapshot(app) + " " + environmentSnapshot(app));
        return run;
    }

    public static final class Run {
        private final Context context;
        private final SharedPreferences prefs;
        private final String id;
        private final int[] latency = new int[LATENCY_BUCKETS_MS.length + 1];
        private long readyAt = -1;
        private long readyCpu;
        private long nextSummary;
        private long nextFileSample;
        private long firstCaption = -1;
        private int updates;

        private Run(Context context, SharedPreferences prefs) {
            this.context = context;
            this.prefs = prefs;
            id = prefs == null ? "" : UUID.randomUUID().toString().substring(0, 8);
        }

        public void stage(String message) {
            event(message, true);
        }

        private void event(String message, boolean persistent) {
            if (prefs == null || context == null) return;
            append(context, prefs, System.currentTimeMillis() + " pid=" + Process.myPid() + " run=" + id + " " + message,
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
            nextSummary = readyAt + SAMPLE_INTERVAL;
            nextFileSample = readyAt + FILE_SAMPLE_INTERVAL;
            stage("ready backend=" + backend);
        }

        public void caption(long queuedAt, long droppedPackets, String backend) {
            if (prefs == null || readyAt < 0) return;
            long now = SystemClock.elapsedRealtime();
            if (firstCaption < 0) {
                firstCaption = now - readyAt;
                event("first_caption_ms=" + firstCaption, false);
            }
            if (queuedAt > 0) {
                int index = 0;
                long elapsed = now - queuedAt;
                while (index < LATENCY_BUCKETS_MS.length && elapsed > LATENCY_BUCKETS_MS[index]) index++;
                latency[index]++;
                updates++;
            }
            if (now >= nextSummary) {
                summary("sample", droppedPackets, backend, null, false);
                nextSummary = now + SAMPLE_INTERVAL;
            }
        }

        public void maybeSampleFile(int indexOneBased, int total, long mediaPosMs, long mediaDurMs, String backend) {
            if (prefs == null || readyAt < 0 || context == null) return;
            long now = SystemClock.elapsedRealtime();
            if (now < nextFileSample) return;
            nextFileSample = now + FILE_SAMPLE_INTERVAL;
            event("sample mode=file index=" + indexOneBased + "/" + total
                    + " media_pos_ms=" + Math.max(0L, mediaPosMs)
                    + " media_dur_ms=" + Math.max(0L, mediaDurMs)
                    + " backend=" + backend
                    + " wall_ms=" + (now - readyAt)
                    + " process_cpu_ms=" + (Process.getElapsedCpuTime() - readyCpu)
                    + " " + environmentSnapshot(context), false);
        }

        public void summary(String kind, long droppedPackets, String backend, boolean persistent) {
            summary(kind, droppedPackets, backend, null, persistent);
        }

        public void summary(String kind, long droppedPackets, String backend, String stopReason, boolean persistent) {
            if (prefs == null || readyAt < 0 || context == null) return;
            StringBuilder msg = new StringBuilder(kind)
                    .append(" backend=").append(backend);
            if (stopReason != null && !stopReason.isEmpty()) {
                msg.append(" stop_reason=").append(stopReason);
            }
            msg.append(" wall_ms=").append(SystemClock.elapsedRealtime() - readyAt)
                    .append(" process_cpu_ms=").append(Process.getElapsedCpuTime() - readyCpu)
                    .append(" first_caption_ms=").append(firstCaption < 0 ? "n/a" : firstCaption)
                    .append(" caption_updates=").append(updates)
                    .append(" update_p95_ms=").append(p95())
                    .append(" dropped_packets=").append(droppedPackets)
                    .append(' ').append(environmentSnapshot(context));
            event(msg.toString(), persistent);
        }

        private String p95() {
            if (updates == 0) return "n/a";
            int rank = updates - updates / 20;
            for (int i = 0; i < latency.length; i++) {
                rank -= latency[i];
                if (rank <= 0) return i == LATENCY_BUCKETS_MS.length ? ">5120" : "<=" + LATENCY_BUCKETS_MS[i];
            }
            return "n/a";
        }
    }
}
