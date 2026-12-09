package org.offlinecaptions.settings;

import android.content.Context;
import android.content.SharedPreferences;

import org.offlinecaptions.BuildConfig;

/** User opt-in and a crash guard for the experimental driver path. */
public final class HardwareAcceleration implements AutoCloseable {
    private static final String ENABLED = "whisper_nnapi";
    private static final String FP16 = "whisper_nnapi_fp16";
    private static final String IN_PROGRESS = "whisper_nnapi_in_progress";
    private static final String LAST_ENGINE = "last_backend_engine";
    private static final String LAST_DEVICE = "last_backend_device";
    private static boolean initialized;
    private static boolean recovered;
    private final SharedPreferences preferences;
    private final boolean active;

    private HardwareAcceleration(SharedPreferences preferences, boolean active) {
        this.preferences = preferences;
        this.active = active;
    }

    public static boolean supported() {
        String arch = System.getProperty("os.arch", "");
        return supportsRuntime(BuildConfig.WHISPER_NNAPI, arch);
    }

    static boolean supportsRuntime(boolean backendBundled, String arch) {
        return backendBundled && ("aarch64".equals(arch) || "arm64".equals(arch));
    }

    private static synchronized SharedPreferences prefs(Context context) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        if (!initialized) {
            initialized = true;
            if (prefs.getBoolean(IN_PROGRESS, false)) {
                recovered = prefs.getBoolean(ENABLED, false);
                prefs.edit().remove(IN_PROGRESS).putBoolean(ENABLED, false).apply();
            }
        }
        return prefs;
    }

    public static boolean enabled(Context context) {
        return prefs(context).getBoolean(ENABLED, false) && supported();
    }

    public static synchronized void setEnabled(Context context, boolean enabled) {
        if (!supported()) return;
        prefs(context).edit().putBoolean(ENABLED, enabled).apply();
        recovered = false;
    }

    public static boolean fp16Enabled(Context context) {
        return prefs(context).getBoolean(FP16, false) && supported();
    }

    public static synchronized void setFp16Enabled(Context context, boolean enabled) {
        if (!supported()) return;
        prefs(context).edit().putBoolean(FP16, enabled).apply();
    }

    public static String effectiveDevice(String device, boolean accelerationAttempt) {
        if ("CPU".equals(device) && accelerationAttempt) {
            return "CPU_FALLBACK";
        }
        return device;
    }

    public static void recordLastBackend(Context context, String engine, String device) {
        if (engine == null || device == null) return;
        prefs(context).edit()
                .putString(LAST_ENGINE, engine)
                .putString(LAST_DEVICE, device)
                .apply();
    }

    public static String lastBackendEngine(Context context) {
        return prefs(context).getString(LAST_ENGINE, "");
    }

    public static String lastBackendDevice(Context context) {
        return prefs(context).getString(LAST_DEVICE, "");
    }

    public static synchronized boolean recovered(Context context) {
        prefs(context);
        return recovered;
    }

    public static HardwareAcceleration open(Context context, boolean requested) {
        SharedPreferences prefs = prefs(context);
        boolean attempt = requested && supported()
                && prefs.edit().putBoolean(IN_PROGRESS, true).commit();
        return new HardwareAcceleration(prefs, attempt);
    }

    public boolean active() {
        return active;
    }

    @Override public void close() {
        if (active) preferences.edit().remove(IN_PROGRESS).commit();
    }
}
