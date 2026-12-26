package org.offlinecaptions;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import org.offlinecaptions.files.FileSubtitleService;
import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.ModelImports;

/**
 * Translucent trampoline launched from the Quick Settings tile so the MediaProjection
 * confirmation dialog appears directly over the current app instead of opening LocalCap.
 */
public final class QuickStartCaptionsActivity extends Activity {
    private static final int REQUEST_PROJECTION = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        suppressTransition(true);
        if (savedInstanceState != null) {
            return;
        }
        if (CaptionService.isRunning()
                || FileSubtitleService.state().active()
                || ModelImports.get(this).state().busy()) {
            finish();
            return;
        }
        ModelPack selected = CaptionTileService.selectedModel(this);
        boolean hasOverlay = Settings.canDrawOverlays(this);
        boolean hasAudio = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        if (selected == null || !hasOverlay || !hasAudio) {
            Intent openMain = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_START_CAPTIONS, true);
            try {
                startActivity(openMain);
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(getApplicationContext(), R.string.start_failed, Toast.LENGTH_LONG).show();
            }
            finish();
            return;
        }
        requestProjection();
    }

    private void requestProjection() {
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        if (manager == null) {
            Toast.makeText(getApplicationContext(), R.string.start_failed, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Intent request = Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
        try {
            startActivityForResult(request, REQUEST_PROJECTION);
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(getApplicationContext(), R.string.start_failed, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PROJECTION && resultCode == RESULT_OK && data != null) {
            ModelPack selected = CaptionTileService.selectedModel(this);
            if (selected != null
                    && !CaptionService.isRunning()
                    && !FileSubtitleService.state().active()
                    && !ModelImports.get(this).state().busy()) {
                try {
                    startForegroundService(new Intent(this, CaptionService.class)
                            .setAction(CaptionService.ACTION_START)
                            .putExtra(CaptionService.EXTRA_CONSENT, data)
                            .putExtra(CaptionService.EXTRA_MODEL_PACK, selected.id()));
                } catch (IllegalStateException | SecurityException error) {
                    Toast.makeText(getApplicationContext(), R.string.start_failed, Toast.LENGTH_LONG).show();
                }
            }
        }
        finish();
    }

    @Override
    public void finish() {
        super.finish();
        suppressTransition(false);
    }

    @SuppressWarnings("deprecation")
    private void suppressTransition(boolean opening) {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(opening ? OVERRIDE_TRANSITION_OPEN : OVERRIDE_TRANSITION_CLOSE, 0, 0);
        } else {
            overridePendingTransition(0, 0);
        }
    }
}
