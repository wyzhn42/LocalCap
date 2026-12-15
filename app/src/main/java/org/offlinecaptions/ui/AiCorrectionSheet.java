package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.heading;
import static org.offlinecaptions.ui.Views.iconButton;
import static org.offlinecaptions.ui.Views.text;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.offlinecaptions.R;
import org.offlinecaptions.ai.AiEndpointProber;
import org.offlinecaptions.settings.CaptionSettings;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressLint("ViewConstructor") // Built programmatically with SharedPreferences.
final class AiCorrectionSheet extends LinearLayout {
    private final SharedPreferences settings;
    private final Runnable onChanged;
    private final MaterialSwitch liveSwitch;
    private final LinearLayout onlineSection;
    private final TextView localHint;
    private final TextView probeStatus;
    private final ExecutorService probeExecutor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    AiCorrectionSheet(Context context, SharedPreferences settings, Runnable onChanged) {
        super(context);
        this.settings = settings;
        this.onChanged = onChanged;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, padding, padding, padding);

        add(this, heading(context, R.string.ai_correction_title), 0);

        liveSwitch = new MaterialSwitch(context);
        liveSwitch.setText(R.string.ai_live_correction);
        liveSwitch.setMinHeight(dp(context, 48));
        liveSwitch.setChecked(settings.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false));
        liveSwitch.setOnCheckedChangeListener((btn, checked) -> {
            settings.edit().putBoolean(CaptionSettings.AI_LIVE_CORRECTION, checked).apply();
            onChanged.run();
        });
        add(this, liveSwitch, 12);
        add(this, text(context, R.string.ai_live_correction_detail, 13, ON_VARIANT), 2);

        MaterialSwitch fileSwitch = new MaterialSwitch(context);
        fileSwitch.setText(R.string.ai_file_correction);
        fileSwitch.setMinHeight(dp(context, 48));
        fileSwitch.setChecked(settings.getBoolean(CaptionSettings.AI_FILE_CORRECTION, false));
        fileSwitch.setOnCheckedChangeListener((btn, checked) -> {
            settings.edit().putBoolean(CaptionSettings.AI_FILE_CORRECTION, checked).apply();
            onChanged.run();
        });
        add(this, fileSwitch, 12);
        add(this, text(context, R.string.ai_file_correction_detail, 13, ON_VARIANT), 2);

        StatusCard modeCard = new StatusCard(context, R.string.ai_correction_mode, R.drawable.ic_tab_plugins, null);
        modeCard.setValue(modeLabel(context, settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online")));
        add(this, modeCard, 12);

        onlineSection = new LinearLayout(context);
        onlineSection.setOrientation(VERTICAL);

        TextInputEditText urlInput = field(onlineSection, R.string.ai_api_url, R.string.ai_api_url_hint,
                CaptionSettings.AI_API_BASE_URL, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        TextInputEditText keyInput = field(onlineSection, R.string.ai_api_key, 0,
                CaptionSettings.AI_API_KEY, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextInputEditText modelInput = field(onlineSection, R.string.ai_api_model, R.string.ai_api_model_hint,
                CaptionSettings.AI_API_MODEL, InputType.TYPE_CLASS_TEXT);

        probeStatus = text(context, 0, 13, ON_VARIANT);
        probeStatus.setVisibility(View.GONE);
        MaterialButton probeBtn = iconButton(context, R.string.ai_api_probe, R.drawable.ic_action_external, true, () -> {
            String rawUrl = textOf(urlInput);
            String key = textOf(keyInput);
            String model = textOf(modelInput);
            probeStatus.setText(R.string.ai_api_probing);
            probeStatus.setVisibility(View.VISIBLE);
            probeExecutor.execute(() -> {
                AiEndpointProber.ProbeResult res = AiEndpointProber.probe(rawUrl, key, model);
                main.post(() -> {
                    if (res.ok()) {
                        urlInput.setText(res.endpointUrl());
                        if (textOf(modelInput).isEmpty() && !res.models().isEmpty()) {
                            modelInput.setText(res.models().get(0));
                        }
                        probeStatus.setText(context.getString(R.string.ai_api_probe_ok, res.endpointUrl()));
                        if (res.models().size() > 1) {
                            CharSequence[] items = res.models().toArray(new CharSequence[0]);
                            new MaterialAlertDialogBuilder(context)
                                    .setTitle(R.string.ai_api_model)
                                    .setItems(items, (d, which) -> modelInput.setText(items[which]))
                                    .show();
                        }
                    } else {
                        probeStatus.setText(context.getString(R.string.ai_api_probe_fail, res.detail()));
                    }
                });
            });
        });
        add(onlineSection, probeBtn, 10);
        add(onlineSection, probeStatus, 6);
        add(this, onlineSection, 8);

        localHint = text(context, R.string.ai_local_hint, 13, ON_VARIANT);
        add(this, localHint, 10);

        modeCard.setOnClickListener(v -> {
            String[] values = {"online", "local"};
            CharSequence[] labels = {
                    context.getString(R.string.ai_mode_online),
                    context.getString(R.string.ai_mode_local)
            };
            int checked = "local".equals(settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online")) ? 1 : 0;
            new MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.ai_correction_mode)
                    .setSingleChoiceItems(labels, checked, (d, which) -> {
                        d.dismiss();
                        settings.edit().putString(CaptionSettings.AI_CORRECTION_MODE, values[which]).apply();
                        modeCard.setValue(labels[which]);
                        refreshModeVisibility();
                        onChanged.run();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });
        refreshModeVisibility();
    }

    private void refreshModeVisibility() {
        boolean local = "local".equals(settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online"));
        onlineSection.setVisibility(local ? View.GONE : View.VISIBLE);
        localHint.setVisibility(local ? View.VISIBLE : View.GONE);
        liveSwitch.setEnabled(!local);
    }

    private TextInputEditText field(LinearLayout parent, int labelRes, int hintRes, String prefKey, int inputType) {
        Context context = getContext();
        TextInputLayout layout = new TextInputLayout(context);
        layout.setHint(context.getString(labelRes));
        TextInputEditText input = new TextInputEditText(context);
        input.setInputType(inputType);
        input.setSingleLine(true);
        if (hintRes != 0) {
            layout.setHelperText(context.getString(hintRes));
        }
        input.setText(settings.getString(prefKey, ""));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                settings.edit().putString(prefKey, s == null ? "" : s.toString().trim()).apply();
                onChanged.run();
            }
        });
        layout.addView(input);
        add(parent, layout, 10);
        return input;
    }

    private static String textOf(TextInputEditText input) {
        Editable e = input.getText();
        return e == null ? "" : e.toString().trim();
    }

    static CharSequence summary(Context context, SharedPreferences prefs) {
        String mode = prefs.getString(CaptionSettings.AI_CORRECTION_MODE, "online");
        boolean local = "local".equals(mode);
        boolean live = !local && prefs.getBoolean(CaptionSettings.AI_LIVE_CORRECTION, false);
        boolean file = prefs.getBoolean(CaptionSettings.AI_FILE_CORRECTION, false);
        if (!live && !file) {
            return context.getString(R.string.ai_correction_off);
        }
        StringBuilder scope = new StringBuilder();
        if (live) scope.append(context.getString(R.string.ai_summary_live));
        if (file) {
            if (scope.length() > 0) scope.append(" + ");
            scope.append(context.getString(R.string.ai_summary_file));
        }
        return scope + " (" + modeLabel(context, mode) + ")";
    }

    private static CharSequence modeLabel(Context context, String mode) {
        return context.getString("local".equals(mode) ? R.string.ai_mode_local : R.string.ai_mode_online);
    }
}
