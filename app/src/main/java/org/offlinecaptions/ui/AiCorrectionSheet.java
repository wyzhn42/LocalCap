package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.dp;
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
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.offlinecaptions.R;
import org.offlinecaptions.ai.AiEndpointProber;
import org.offlinecaptions.settings.CaptionSettings;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Online API endpoint, credential, model, and advanced request configuration panel. */
@SuppressLint("ViewConstructor") // Built programmatically with SharedPreferences.
final class AiCorrectionSheet extends LinearLayout {
    private final SharedPreferences settings;
    private final Runnable onChanged;
    private final TextView probeStatus;
    private final ExecutorService probeExecutor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    AiCorrectionSheet(Context context, SharedPreferences settings, Runnable onChanged) {
        super(context);
        this.settings = settings;
        this.onChanged = onChanged;
        setOrientation(VERTICAL);

        TextInputEditText urlInput = field(this, R.string.ai_api_url, R.string.ai_api_url_hint,
                CaptionSettings.AI_API_BASE_URL, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, false, false);
        TextInputEditText keyInput = field(this, R.string.ai_api_key, 0,
                CaptionSettings.AI_API_KEY,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                true, false);
        TextInputEditText modelInput = field(this, R.string.ai_api_model, R.string.ai_api_model_hint,
                CaptionSettings.AI_API_MODEL, InputType.TYPE_CLASS_TEXT, false, false);

        LinearLayout advancedHeader = new LinearLayout(context);
        advancedHeader.setOrientation(HORIZONTAL);
        advancedHeader.setGravity(Gravity.CENTER_VERTICAL);
        advancedHeader.setMinimumHeight(dp(context, 48));
        advancedHeader.setPadding(dp(context, 4), 0, dp(context, 4), 0);
        advancedHeader.setClickable(true);
        advancedHeader.setFocusable(true);
        Views.applyPillRipple(advancedHeader, 12);
        TextView advancedTitle = text(context, R.string.ai_custom_request_title, 14, ON_VARIANT);
        advancedHeader.addView(advancedTitle, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView advancedChevron = new ImageView(context);
        advancedChevron.setImageResource(R.drawable.ic_chevron);
        advancedChevron.setColorFilter(Views.color(context, ON_VARIANT));
        advancedChevron.setRotation(90f);
        advancedHeader.addView(advancedChevron, new LayoutParams(dp(context, 18), dp(context, 18)));
        add(this, advancedHeader, 8);

        LinearLayout advancedBody = new LinearLayout(context);
        advancedBody.setOrientation(VERTICAL);
        advancedBody.setVisibility(View.GONE);
        TextInputEditText customHeadersInput = field(advancedBody, R.string.ai_custom_headers,
                R.string.ai_custom_headers_hint, CaptionSettings.AI_API_CUSTOM_HEADERS,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                false, true, true);
        TextInputEditText extraBodyInput = field(advancedBody, R.string.ai_extra_body,
                R.string.ai_extra_body_hint, CaptionSettings.AI_API_EXTRA_BODY,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                false, true, false);
        add(this, advancedBody, 0);

        advancedHeader.setOnClickListener(v -> {
            UiMotion.beginExpand(this);
            boolean expanding = advancedBody.getVisibility() != View.VISIBLE;
            advancedBody.setVisibility(expanding ? View.VISIBLE : View.GONE);
            advancedChevron.animate().rotation(expanding ? 270f : 90f).setDuration(180L).start();
        });

        probeStatus = text(context, 0, 13, ON_VARIANT);
        probeStatus.setVisibility(View.GONE);
        MaterialButton probeBtn = iconButton(context, R.string.ai_api_probe, R.drawable.ic_action_external, true, () -> {
            String rawUrl = textOf(urlInput);
            String key = textOf(keyInput);
            String model = textOf(modelInput);
            String customHeaders = textOf(customHeadersInput);
            String extraBody = textOf(extraBodyInput);
            probeStatus.setText(R.string.ai_api_probing);
            probeStatus.setVisibility(View.VISIBLE);
            probeExecutor.execute(() -> {
                AiEndpointProber.ProbeResult res = AiEndpointProber.probe(
                        rawUrl, key, model, customHeaders, extraBody);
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
        add(this, probeBtn, 10);
        add(this, probeStatus, 6);
    }

    private TextInputEditText field(LinearLayout parent, int labelRes, int hintRes, String prefKey,
                                    int inputType, boolean secret, boolean multiline) {
        return field(parent, labelRes, hintRes, prefKey, inputType, secret, multiline, secret);
    }

    private TextInputEditText field(LinearLayout parent, int labelRes, int hintRes, String prefKey,
                                    int inputType, boolean maskedSecret, boolean multiline, boolean encryptedStore) {
        Context context = getContext();
        TextInputLayout layout = new TextInputLayout(context);
        layout.setHint(context.getString(labelRes));
        TextInputEditText input = new TextInputEditText(context);
        input.setInputType(inputType);
        if (multiline) {
            input.setMinLines(2);
            input.setMaxLines(4);
        } else {
            input.setSingleLine(true);
        }
        if (maskedSecret) {
            // Apply PasswordTransformationMethod after setSingleLine so the key stays masked by default.
            input.setTransformationMethod(PasswordTransformationMethod.getInstance());
            input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    | android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            layout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        } else if (encryptedStore) {
            input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        if (encryptedStore) {
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        if (hintRes != 0) {
            layout.setHelperText(context.getString(hintRes));
        }
        boolean isCustomHeaders = CaptionSettings.AI_API_CUSTOM_HEADERS.equals(prefKey);
        String initialValue;
        if (encryptedStore) {
            initialValue = isCustomHeaders
                    ? org.offlinecaptions.settings.SecretStore.readCustomHeaders(context)
                    : org.offlinecaptions.settings.SecretStore.readApiKey(context);
        } else {
            initialValue = settings.getString(prefKey, "");
        }
        input.setText(initialValue);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String value = s == null ? "" : s.toString().trim();
                if (encryptedStore) {
                    boolean saved = isCustomHeaders
                            ? org.offlinecaptions.settings.SecretStore.writeCustomHeaders(context, value)
                            : org.offlinecaptions.settings.SecretStore.writeApiKey(context, value);
                    layout.setError(saved ? null : context.getString(R.string.ai_secret_save_failed));
                } else {
                    settings.edit().putString(prefKey, value).apply();
                }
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

    static CharSequence engineLabel(Context context, String mode) {
        return context.getString("local".equals(mode)
                ? R.string.ai_engine_local_qwen3
                : R.string.ai_engine_online_openai);
    }
}
