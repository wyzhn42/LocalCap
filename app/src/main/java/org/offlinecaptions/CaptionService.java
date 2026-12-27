package org.offlinecaptions;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.offlinecaptions.core.CaptionUpdate;
import org.offlinecaptions.recognition.models.ModelLibrary;
import org.offlinecaptions.session.CaptionWorker;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.ModelImports;
import org.offlinecaptions.ui.overlay.CaptionOverlay;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class CaptionService extends Service {
    static final String ACTION_START = "org.offlinecaptions.START";
    static final String EXTRA_CONSENT = "consent";
    static final String EXTRA_MODEL_PACK = "model_pack";
    private static final String ACTION_STOP = "org.offlinecaptions.STOP";
    private static final String CHANNEL_ID = "live_captions";
    private static final String TAG = "OfflineCaptions";
    private static final int NOTIFICATION_ID = 1;

    private static final Set<Runnable> STATUS_LISTENERS = new HashSet<>();
    private static int status = R.string.status_off;
    private static android.content.Context appContext;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicReference<CaptionUpdate> pendingCaption = new AtomicReference<>();
    private MediaProjection projection;
    private CaptionOverlay overlay;
    private Thread worker;
    private SharedPreferences preferences;
    private boolean stopping;
    private final SharedPreferences.OnSharedPreferenceChangeListener onPreferenceChanged =
            (settings, key) -> {
                if (CaptionSettings.isAppearanceKey(key) && overlay != null) {
                    overlay.setAppearance(CaptionSettings.appearance(settings));
                }
            };
    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            endSession(R.string.projection_ended);
        }
    };

    static int status() {
        return status;
    }

    static boolean isRunning() {
        return status == R.string.status_on || status == R.string.status_preparing;
    }

    static void addStatusListener(Runnable listener) {
        STATUS_LISTENERS.add(listener);
    }

    static void removeStatusListener(Runnable listener) {
        STATUS_LISTENERS.remove(listener);
    }

    private static void setStatus(int message) {
        boolean changed = status != message;
        status = message;
        for (Runnable listener : STATUS_LISTENERS) {
            listener.run();
        }
        if (changed && appContext != null) {
            CaptionTileService.requestSync(appContext);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        appContext = getApplicationContext();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            endSession(R.string.status_off);
            return START_NOT_STICKY;
        }
        if (worker != null || stopping) {
            return START_NOT_STICKY;
        }
        if (intent == null || !ACTION_START.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            startForeground(NOTIFICATION_ID, notification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            Intent consent = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(EXTRA_CONSENT, Intent.class)
                    : intent.getParcelableExtra(EXTRA_CONSENT);
            MediaProjectionManager projections = getSystemService(MediaProjectionManager.class);
            projection = projections.getMediaProjection(Activity.RESULT_OK, consent);
            if (projection == null) {
                endSession(R.string.start_failed);
                return START_NOT_STICKY;
            }
            projection.registerCallback(projectionCallback, main);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start playback capture", e);
            endSession(R.string.start_failed);
            return START_NOT_STICKY;
        }

        ModelLibrary models = ModelImports.get(this).library();
        ModelPack pack = models.available(intent.getStringExtra(EXTRA_MODEL_PACK));
        if (pack == null) {
            endSession(R.string.model_required);
            return START_NOT_STICKY;
        }
        if (!Settings.canDrawOverlays(this)) {
            endSession(R.string.overlay_failed);
            return START_NOT_STICKY;
        }
        preferences = CaptionSettings.preferences(this);
        try {
            overlay = new CaptionOverlay(this, () -> endSession(R.string.status_off),
                    CaptionSettings.appearance(preferences));
            overlay.show();
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not show caption overlay", e);
            endSession(R.string.overlay_failed);
            return START_NOT_STICKY;
        }
        preferences.registerOnSharedPreferenceChangeListener(onPreferenceChanged);
        setStatus(R.string.status_preparing);

        CaptionWorker transcriber = new CaptionWorker(
                getApplicationContext(), projection, models, pack, new CaptionWorker.Listener() {
                    @Override
                    public void onReady() {
                        main.post(() -> {
                            if (!stopping && overlay != null) {
                                overlay.update("", R.string.wait_for_playback);
                                setStatus(R.string.status_on);
                            }
                        });
                    }

                    @Override
                    public void onCaption(CaptionUpdate update) {
                        if (pendingCaption.getAndSet(update) == null) {
                            main.post(CaptionService.this::renderPendingCaption);
                        }
                    }

                    @Override
                    public void onFailure(CaptionWorker.Failure failure) {
                        int message = switch (failure) {
                            case MODEL -> R.string.model_failed;
                            case MODEL_SPACE -> R.string.model_no_space;
                            case ENGINE -> R.string.engine_failed;
                            case CAPTURE -> R.string.capture_failed;
                            case AUDIO_PERMISSION -> R.string.audio_required;
                        };
                        main.post(() -> endSession(message));
                    }
                });
        worker = new Thread(transcriber, "playback-captions");
        worker.start();
        return START_NOT_STICKY;
    }

    private void renderPendingCaption() {
        CaptionUpdate update = pendingCaption.getAndSet(null);
        if (stopping || overlay == null || update == null) {
            return;
        }
        int message = switch (update.waitingState()) {
            case WAITING_FOR_PLAYBACK -> R.string.wait_for_playback;
            case LISTENING -> R.string.listening;
            case NO_AUDIO -> R.string.no_audio;
        };
        overlay.update(update.text(), message);
    }

    private void endSession(int message) {
        if (!stopping) {
            stopping = true;
            setStatus(message);
            stopSelf();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (overlay != null && !stopping) {
            overlay.resize();
        }
    }

    @Override
    public void onDestroy() {
        stopping = true;
        main.removeCallbacksAndMessages(null);
        if (preferences != null) {
            preferences.unregisterOnSharedPreferenceChangeListener(onPreferenceChanged);
        }
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
        if (overlay != null) {
            overlay.hide();
            overlay = null;
        }
        if (projection != null) {
            projection.unregisterCallback(projectionCallback);
            projection.stop();
            projection = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (isRunning()) {
            setStatus(R.string.status_off);
        }
        super.onDestroy();
    }

    private Notification notification() {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW));
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), pendingFlags);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, CaptionService.class).setAction(ACTION_STOP), pendingFlags);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_text))
                .setContentIntent(open)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null, getString(R.string.stop), stop).build());
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }
}
