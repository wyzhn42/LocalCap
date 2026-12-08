package org.offlinecaptions.session;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

import org.offlinecaptions.BuildConfig;

import java.util.UUID;

public final class InferenceDiagnostics {
    private static final String PREFS = "inference-diagnostics";
    private static final String ENABLED = "enabled";
    private static final String SINCE = "since";
    private static final String UNTIL = "until";
    private static final String EVENTS = "events";
    private static final int MAX_CHARS = 18_000;
    private static final long SAMPLE_INTERVAL = 30_000;
    private static final int[] LATENCY_BUCKETS_MS = {40, 80, 160, 320, 640, 1280, 2560, 5120};

    private InferenceDiagnostics() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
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

    private static synchronized void append(SharedPreferences p, String line, boolean persistent) {
        if (!p.getBoolean(ENABLED, false)) return;
        String all = p.getString(EVENTS, "") + line + '\n';
        if (all.length() > MAX_CHARS) all = all.substring(all.indexOf('\n', all.length() - MAX_CHARS) + 1);
        var edit = p.edit().putString(EVENTS, all);
        if (persistent) edit.commit();
        else edit.apply();
    }

    public static String report(Context context) {
        SharedPreferences p = prefs(context);
        long since = p.getLong(SINCE, Long.MAX_VALUE);
        long until = p.getLong(UNTIL, Long.MAX_VALUE);
        StringBuilder report = new StringBuilder("TonSentence inference diagnostics\n")
                .append("App: ").append(BuildConfig.VERSION_NAME).append('\n')
                .append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                .append("Android API: ").append(Build.VERSION.SDK_INT).append('\n')
                .append("ABI: ").append(System.getProperty("os.arch", "unknown")).append('\n');
        if (Build.VERSION.SDK_INT >= 31) {
            report.append("SoC: ").append(Build.SOC_MANUFACTURER).append(' ').append(Build.SOC_MODEL).append('\n');
        }
        report.append("NNAPI bundled: ").append(BuildConfig.WHISPER_NNAPI).append('\n')
                .append("Timestamps are Unix milliseconds. CPU time is for the TonSentence process.\n")
                .append("First caption time starts when capture is ready. Update time starts at the audio queue.\n")
                .append("Recent events:\n").append(p.getString(EVENTS, ""));
        if (Build.VERSION.SDK_INT >= 30 && since != Long.MAX_VALUE) {
            ActivityManager am = context.getSystemService(ActivityManager.class);
            if (am != null) {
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
        }
        return report.toString();
    }

    public static Run open(Context context, String mode, String engine, int threads) {
        SharedPreferences p = prefs(context);
        Run run = new Run(p.getBoolean(ENABLED, false) ? p : null);
        run.stage("start mode=" + mode + " engine=" + engine + " threads=" + threads);
        return run;
    }

    public static final class Run {
        private final SharedPreferences prefs;
        private final String id;
        private final int[] latency = new int[LATENCY_BUCKETS_MS.length + 1];
        private long readyAt = -1;
        private long readyCpu;
        private long nextSummary;
        private long firstCaption = -1;
        private int updates;

        private Run(SharedPreferences prefs) {
            this.prefs = prefs;
            id = prefs == null ? "" : UUID.randomUUID().toString().substring(0, 8);
        }

        public void stage(String message) {
            event(message, true);
        }

        private void event(String message, boolean persistent) {
            if (prefs == null) return;
            append(prefs, System.currentTimeMillis() + " pid=" + Process.myPid() + " run=" + id + " " + message,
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
                summary("sample", droppedPackets, backend, false);
                nextSummary = now + SAMPLE_INTERVAL;
            }
        }

        public void summary(String kind, long droppedPackets, String backend, boolean persistent) {
            if (prefs == null || readyAt < 0) return;
            event(kind + " backend=" + backend + " wall_ms=" + (SystemClock.elapsedRealtime() - readyAt)
                    + " process_cpu_ms=" + (Process.getElapsedCpuTime() - readyCpu)
                    + " first_caption_ms=" + (firstCaption < 0 ? "n/a" : firstCaption)
                    + " caption_updates=" + updates + " update_p95_ms=" + p95()
                    + " dropped_packets=" + droppedPackets, persistent);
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
