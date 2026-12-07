package org.offlinecaptions.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.offlinecaptions.BuildConfig;

/** User opt-in and a crash guard for the experimental driver path. */
public final class HardwareAcceleration implements AutoCloseable {
    private static final String ENABLED = "whisper_nnapi";
    private static final String IN_PROGRESS = "whisper_nnapi_in_progress";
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
        return BuildConfig.WHISPER_NNAPI && ("aarch64".equals(arch) || "arm64".equals(arch))
                && allowsNnapi(Build.MODEL, Build.DEVICE);
    }

    static boolean allowsNnapi(String model, String device) {
        // App termination reported for Xiaomi Pad 5 Pro (SM8250).
        // Keep this model on CPU until the driver path can be tested on hardware.
        return !"M2105K81AC".equalsIgnoreCase(model) && !"elish".equalsIgnoreCase(device);
    }

    private static synchronized SharedPreferences prefs(Context context) {
        SharedPreferences prefs = CaptionSettings.preferences(context);
        if (!initialized) {
            initialized = true;
            if (prefs.getBoolean(IN_PROGRESS, false)
                    || (!allowsNnapi(Build.MODEL, Build.DEVICE) && prefs.getBoolean(ENABLED, false))) {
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
