package org.offlinecaptions;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.offlinecaptions.recognition.models.ModelPack;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.ModelImports;
import org.offlinecaptions.ui.settings.SettingsScreen;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends AppCompatActivity {
    private static final int REQUEST_OVERLAY = 1;
    private static final int REQUEST_PERMISSIONS = 2;
    private static final int REQUEST_PROJECTION = 3;
    private static final int REQUEST_APP_SETTINGS = 4;
    private static final int REQUEST_MODEL = 5;
    private static final String ASKED_AUDIO = "asked_audio";
    private static final String ASKED_NOTIFICATIONS = "asked_notifications";

    private final Runnable statusListener = () -> {
        localStatus = 0;
        updateStatus();
    };
    private final Runnable modelListener = this::updateStatus;
    private ModelImports models;
    private SharedPreferences preferences;
    private SettingsScreen screen;
    private int localStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(savedInstanceState);
        preferences = CaptionSettings.preferences(this);
        if (savedInstanceState != null) {
            localStatus = savedInstanceState.getInt("local_status");
        }
        models = ModelImports.get(this);
        screen = new SettingsScreen(this, preferences, this::toggleCaptions,
                this::chooseModel, this::importModel);
        setContentView(screen.view());
        updateStatus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        CaptionService.addStatusListener(statusListener);
        models.addListener(modelListener);
        updateStatus();
    }

    @Override
    protected void onStop() {
        CaptionService.removeStatusListener(statusListener);
        models.removeListener(modelListener);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("local_status", localStatus);
    }

    private void updateStatus() {
        boolean running = CaptionService.isRunning();
        boolean openSettings = !running && localStatus == R.string.audio_required && audioPermanentlyDenied();
        int action = running ? R.string.stop : openSettings ? R.string.audio_settings : R.string.start;
        List<ModelPack> installed = models.store().installed();
        ModelPack selected = selectedModel(installed);
        ModelImports.State modelState = models.state();
        screen.renderStatus(localStatus != 0 ? localStatus : CaptionService.status(), action, running);
        screen.setCanStart(running || selected != null && !modelState.busy());
        CharSequence modelMessage = modelState.busy()
                ? getString(R.string.model_import_progress, modelState.percent())
                : modelState.message() != 0 ? getString(modelState.message())
                : selected == null ? getString(R.string.model_required) : "";
        boolean changeAllowed = !running && !modelState.busy();
        screen.renderModel(selected == null ? "" : selected.name(), changeAllowed && installed.size() > 1,
                changeAllowed, modelMessage);
    }

    private ModelPack selectedModel(List<ModelPack> installed) {
        String selectedId = preferences.getString(CaptionSettings.MODEL_PACK, "");
        for (ModelPack pack : installed) {
            if (pack.id().equals(selectedId)) {
                return pack;
            }
        }
        return installed.isEmpty() ? null : installed.get(0);
    }

    private void chooseModel() {
        List<ModelPack> installed = models.store().installed();
        CharSequence[] names = installed.stream().map(ModelPack::name).toArray(CharSequence[]::new);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.model_choose)
                .setSingleChoiceItems(names, installed.indexOf(selectedModel(installed)), (dialog, index) -> {
                    preferences.edit().putString(CaptionSettings.MODEL_PACK, installed.get(index).id()).apply();
                    localStatus = 0;
                    updateStatus();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void importModel() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(picker, REQUEST_MODEL);
        } catch (ActivityNotFoundException error) {
            showStatus(R.string.model_picker_failed);
        }
    }

    private void toggleCaptions() {
        if (CaptionService.isRunning()) {
            stopService(new Intent(this, CaptionService.class));
        } else {
            startCaptions();
        }
    }

    private void showStatus(int status) {
        localStatus = status;
        updateStatus();
    }

    private void startCaptions() {
        if (selectedModel(models.store().installed()) == null || models.state().busy()) {
            showStatus(R.string.model_required);
            return;
        }
        showStatus(0);
        if (!Settings.canDrawOverlays(this)) {
            showStatus(R.string.overlay_required);
            launchSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, REQUEST_OVERLAY);
            return;
        }
        requestPermissionsForCapture();
    }

    private void launchSettings(String action, int request) {
        Intent intent = new Intent(action, Uri.fromParts("package", getPackageName(), null));
        try {
            startActivityForResult(intent, request);
        } catch (ActivityNotFoundException e) {
            showStatus(request == REQUEST_OVERLAY ? R.string.overlay_required : R.string.audio_required);
        }
    }

    private boolean hasAudioPermission() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean audioPermanentlyDenied() {
        return !hasAudioPermission() && preferences.getBoolean(ASKED_AUDIO, false)
                && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
    }

    private void requestPermissionsForCapture() {
        if (audioPermanentlyDenied()) {
            showStatus(R.string.audio_required);
            launchSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, REQUEST_APP_SETTINGS);
            return;
        }
        List<String> missing = new ArrayList<>();
        if (!hasAudioPermission()) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !preferences.getBoolean(ASKED_NOTIFICATIONS, false)) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
            preferences.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply();
        }
        if (missing.isEmpty()) {
            requestProjection();
        } else {
            requestPermissions(missing.toArray(new String[0]), REQUEST_PERMISSIONS);
        }
    }

    private void requestProjection() {
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        Intent request = Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
        try {
            startActivityForResult(request, REQUEST_PROJECTION);
        } catch (ActivityNotFoundException e) {
            showStatus(R.string.start_failed);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request != REQUEST_PERMISSIONS) {
            return;
        }
        if (hasAudioPermission()) {
            requestProjection();
        } else {
            if (grants.length > 0) {
                preferences.edit().putBoolean(ASKED_AUDIO, true).apply();
            }
            showStatus(R.string.audio_required);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        switch (request) {
            case REQUEST_MODEL:
                if (result == RESULT_OK && data != null && data.getData() != null) {
                    models.start(data.getData());
                }
                break;
            case REQUEST_OVERLAY:
                if (Settings.canDrawOverlays(this)) {
                    requestPermissionsForCapture();
                } else {
                    showStatus(R.string.overlay_required);
                }
                break;
            case REQUEST_APP_SETTINGS:
                if (hasAudioPermission()) {
                    requestPermissionsForCapture();
                } else {
                    showStatus(R.string.audio_required);
                }
                break;
            case REQUEST_PROJECTION:
                if (result != RESULT_OK || data == null) {
                    showStatus(R.string.projection_required);
                    return;
                }
                ModelPack selected = selectedModel(models.store().installed());
                if (selected == null || models.state().busy()) {
                    showStatus(R.string.model_required);
                    return;
                }
                showStatus(0);
                try {
                    startForegroundService(new Intent(this, CaptionService.class)
                            .setAction(CaptionService.ACTION_START)
                            .putExtra(CaptionService.EXTRA_CONSENT, data)
                            .putExtra(CaptionService.EXTRA_MODEL_PACK, selected.id()));
                } catch (IllegalStateException | SecurityException e) {
                    showStatus(R.string.start_failed);
                }
                break;
            default:
                break;
        }
    }
}
