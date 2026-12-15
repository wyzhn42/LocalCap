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

        LinearLayout modeRow = new LinearLayout(context);
        modeRow.setOrientation(HORIZONTAL);
        modeRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        modeRow.setMinimumHeight(dp(context, 48));
        TextView modeTitle = text(context, R.string.ai_correction_mode, 15, ON_SURFACE);
        modeRow.addView(modeTitle, new LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView modeValue = text(context, 0, 14, ON_VARIANT);
        modeValue.setText(modeLabel(context, settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online")));
        modeRow.addView(modeValue);
        android.widget.ImageView chevron = new android.widget.ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(Views.color(context, ON_VARIANT));
        LayoutParams chevParams = new LayoutParams(dp(context, 18), dp(context, 18));
        chevParams.setMarginStart(dp(context, 4));
        modeRow.addView(chevron, chevParams);
        modeRow.setClickable(true);
        modeRow.setFocusable(true);
        add(this, modeRow, 0);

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
        add(this, onlineSection, 4);

        localHint = text(context, R.string.ai_local_hint, 13, ON_VARIANT);
        add(this, localHint, 8);

        modeRow.setOnClickListener(v -> {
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
                        modeValue.setText(labels[which]);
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

    static CharSequence modeLabel(Context context, String mode) {
        return context.getString("local".equals(mode) ? R.string.ai_mode_local : R.string.ai_mode_online);
    }
}
