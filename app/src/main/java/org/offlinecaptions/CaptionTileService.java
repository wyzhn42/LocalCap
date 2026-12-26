package org.offlinecaptions;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.ModelImports;

/** Quick Settings tile for toggling live captions from the notification shade. */
public final class CaptionTileService extends TileService {

    /** Asks Android to rebind the active tile so its state reflects service changes. */
    public static void requestSync(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        try {
            requestListeningState(app, new ComponentName(app, CaptionTileService.class));
        } catch (RuntimeException ignored) {
            // The tile may not be added yet or the current user may not match the system UI.
        }
    }

    /** Opens the Android 13+ system dialog to add this tile directly to Quick Settings. */
    public static void requestAddTile(Context context) {
        if (Build.VERSION.SDK_INT < 33 || context == null) return;
        StatusBarManager statusBar = context.getSystemService(StatusBarManager.class);
        if (statusBar == null) {
            Toast.makeText(context, R.string.qs_tile_add_failed, Toast.LENGTH_LONG).show();
            return;
        }
        ComponentName component = new ComponentName(context, CaptionTileService.class);
        CharSequence label = context.getString(R.string.tab_captions);
        Icon icon = Icon.createWithResource(context, R.drawable.ic_qs_live_captions);
        try {
            statusBar.requestAddTileService(component, label, icon, context.getMainExecutor(), result -> {
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                    Toast.makeText(context, R.string.qs_tile_add_added, Toast.LENGTH_SHORT).show();
                    requestSync(context);
                } else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                    Toast.makeText(context, R.string.qs_tile_add_exists, Toast.LENGTH_SHORT).show();
                    requestSync(context);
                } else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                    Toast.makeText(context, R.string.qs_tile_add_failed, Toast.LENGTH_LONG).show();
                }
            });
        } catch (RuntimeException ignored) {
            Toast.makeText(context, R.string.qs_tile_add_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        syncTile();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (CaptionService.isRunning()) {
            stopService(new Intent(this, CaptionService.class));
            applyState(Tile.STATE_INACTIVE, R.string.qs_tile_state_off);
            return;
        }
        if (FileSubtitleService.state().active() || ModelImports.get(this).state().busy()) {
            syncTile();
            return;
        }
        if (isLocked()) {
            unlockAndRun(this::launchQuickStart);
        } else {
            launchQuickStart();
        }
    }

    private void launchQuickStart() {
        Intent intent = new Intent(this, QuickStartCaptionsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        collapseAndStart(intent);
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void collapseAndStart(Intent intent) {
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pending = PendingIntent.getActivity(
                    this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            startActivityAndCollapse(pending);
        } else {
            startActivityAndCollapse(intent);
        }
    }

    private void syncTile() {
        if (CaptionService.isRunning()) {
            int subtitle = CaptionService.status() == R.string.status_preparing
                    ? R.string.qs_tile_state_preparing
                    : R.string.qs_tile_state_on;
            applyState(Tile.STATE_ACTIVE, subtitle);
        } else if (FileSubtitleService.state().active()) {
            applyState(Tile.STATE_UNAVAILABLE, R.string.qs_tile_state_file_busy);
        } else if (ModelImports.get(this).state().busy()) {
            applyState(Tile.STATE_UNAVAILABLE, R.string.qs_tile_state_model_busy);
        } else if (selectedModel(this) == null) {
            // Stay clickable so tapping routes to the app to install or choose a model.
            applyState(Tile.STATE_INACTIVE, R.string.qs_tile_state_no_model);
        } else {
            applyState(Tile.STATE_INACTIVE, R.string.qs_tile_state_off);
        }
    }

    private void applyState(int state, int subtitleRes) {
        Tile tile = getQsTile();
        if (tile == null) return;
        CharSequence label = getString(R.string.tab_captions);
        CharSequence subtitle = getString(subtitleRes);
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_qs_live_captions));
        tile.setLabel(label);
        tile.setSubtitle(subtitle);
        tile.setState(state);
        if (Build.VERSION.SDK_INT >= 30) {
            tile.setContentDescription(label + ", " + subtitle);
        }
        tile.updateTile();
    }

    static ModelPack selectedModel(Context context) {
        String id = CaptionSettings.preferences(context).getString(CaptionSettings.MODEL_PACK, "");
        return ModelImports.get(context).library().selected(id);
    }
}
