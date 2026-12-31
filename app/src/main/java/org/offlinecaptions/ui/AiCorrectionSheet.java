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
import org.offlinecaptions.ai.ThinkingDisableScheme;
import org.offlinecaptions.settings.CaptionSettings;
import org.offlinecaptions.settings.SecretStore;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Online API endpoint, credential, model, and advanced request configuration panel with mandatory verify-before-save. */
@SuppressLint("ViewConstructor") // Built programmatically with SharedPreferences.
final class AiCorrectionSheet extends LinearLayout {
    private final SharedPreferences settings;
    private final Runnable onChanged;
    private final TextInputLayout keyLayout;
    private final TextInputLayout customHeadersLayout;
    private final TextInputEditText urlInput;
    private final TextInputEditText keyInput;
    private final TextInputEditText modelInput;
    private final TextInputEditText customHeadersInput;
    private final TextInputEditText extraBodyInput;
    private final MaterialButton verifyBtn;
    private final MaterialButton saveBtn;
    private final MaterialButton chooseModelBtn;
    private final TextView probeStatus;
    private final ExecutorService probeExecutor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger probeGeneration = new AtomicInteger();

    private Runnable onSavedDismiss;
    private boolean binding;
    private boolean probing;
    private String savedUrl = "";
    private String savedHash = "";
    private boolean savedWasVerified;
    private String verifiedHash = "";
    private ThinkingDisableScheme verifiedScheme = ThinkingDisableScheme.NONE;
    private List<String> discoveredModels = Collections.emptyList();

    AiCorrectionSheet(Context context, SharedPreferences settings, Runnable onChanged) {
        super(context);
        this.settings = settings;
        this.onChanged = onChanged;
        setOrientation(VERTICAL);

        TextInputLayout urlLayout = createLayout(R.string.ai_api_url, R.string.ai_api_url_hint);
        urlInput = createInput(urlLayout, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                false, false, false);
        add(this, urlLayout, 10);

        keyLayout = createLayout(R.string.ai_api_key, 0);
        keyInput = createInput(keyLayout,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                true, false, true);
        add(this, keyLayout, 10);

        TextInputLayout modelLayout = createLayout(R.string.ai_api_model, R.string.ai_api_model_hint);
        modelInput = createInput(modelLayout, InputType.TYPE_CLASS_TEXT, false, false, false);
        add(this, modelLayout, 10);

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
        customHeadersLayout = createLayout(R.string.ai_custom_headers, R.string.ai_custom_headers_hint);
        customHeadersInput = createInput(customHeadersLayout,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                false, true, true);
        add(advancedBody, customHeadersLayout, 10);

        TextInputLayout extraBodyLayout = createLayout(R.string.ai_extra_body, R.string.ai_extra_body_hint);
        extraBodyInput = createInput(extraBodyLayout,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                false, true, false);
        add(advancedBody, extraBodyLayout, 10);
        add(this, advancedBody, 0);

        advancedHeader.setOnClickListener(v -> {
            boolean expanding = !AppExpandable.isExpandedOrExpanding(advancedBody);
            AppExpandable.setExpanded(advancedBody, expanding, advancedChevron,
                    AppExpandable.CHEVRON_ACCORDION_CLOSED, AppExpandable.CHEVRON_ACCORDION_OPEN,
                    true, null);
        });

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(HORIZONTAL);
        verifyBtn = iconButton(context, R.string.ai_api_verify, AppIcons.EXTERNAL, true, this::runVerify);
        LayoutParams verifyLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        verifyLp.setMarginEnd(dp(context, 8));
        actions.addView(verifyBtn, verifyLp);

        saveBtn = iconButton(context, R.string.ai_api_save, AppIcons.CHECK, false, this::saveDraft);
        LayoutParams saveLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        actions.addView(saveBtn, saveLp);
        add(this, actions, 12);

        chooseModelBtn = iconButton(context, R.string.ai_api_choose_model, AppIcons.CHEVRON, true, this::showModelPicker);
        chooseModelBtn.setVisibility(View.GONE);
        add(this, chooseModelBtn, 6);

        probeStatus = text(context, 0, 13, ON_VARIANT);
        probeStatus.setVisibility(View.GONE);
        add(this, probeStatus, 8);

        TextWatcher draftWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (binding) return;
                probeGeneration.incrementAndGet();
                probing = false;
                keyLayout.setError(null);
                customHeadersLayout.setError(null);
                String hash = draftHash();
                if (!hash.equals(verifiedHash)) {
                    verifiedHash = "";
                    verifiedScheme = ThinkingDisableScheme.NONE;
                }
                updateActionState(true);
            }
        };
        urlInput.addTextChangedListener(draftWatcher);
        keyInput.addTextChangedListener(draftWatcher);
        modelInput.addTextChangedListener(draftWatcher);
        customHeadersInput.addTextChangedListener(draftWatcher);
        extraBodyInput.addTextChangedListener(draftWatcher);

        reloadFromSettings();
    }

    void setOnSavedDismiss(Runnable onSavedDismiss) {
        this.onSavedDismiss = onSavedDismiss;
    }

    void reloadFromSettings() {
        Context context = getContext();
        probeGeneration.incrementAndGet();
        probing = false;
        discoveredModels = Collections.emptyList();
        chooseModelBtn.setVisibility(View.GONE);
        keyLayout.setError(null);
        customHeadersLayout.setError(null);

        savedUrl = settings.getString(CaptionSettings.AI_API_BASE_URL, "");
        String savedKey = SecretStore.readApiKey(context);
        String savedModel = settings.getString(CaptionSettings.AI_API_MODEL, "");
        String savedHeaders = SecretStore.readCustomHeaders(context);
        String savedExtra = settings.getString(CaptionSettings.AI_API_EXTRA_BODY, "");
        ThinkingDisableScheme storedScheme = ThinkingDisableScheme.fromId(
                settings.getString(CaptionSettings.AI_API_THINKING_SCHEME, ""));
        String storedVerifiedHash = settings.getString(CaptionSettings.AI_API_VERIFIED_HASH, "");

        savedHash = ThinkingDisableScheme.configHash(savedUrl, savedKey, savedModel, savedHeaders, savedExtra);
        savedWasVerified = !savedUrl.isBlank() && savedHash.equals(storedVerifiedHash);
        verifiedHash = savedWasVerified ? savedHash : "";
        verifiedScheme = savedWasVerified ? storedScheme : ThinkingDisableScheme.NONE;

        binding = true;
        try {
            urlInput.setText(savedUrl);
            keyInput.setText(savedKey);
            modelInput.setText(savedModel);
            customHeadersInput.setText(savedHeaders);
            extraBodyInput.setText(savedExtra);
        } finally {
            binding = false;
        }
        updateActionState(false);
        if (savedWasVerified) {
            showVerifiedStatus(verifiedScheme);
        } else if (!savedUrl.isBlank()) {
            showStatus(context.getString(R.string.ai_api_verify_required), ON_VARIANT);
        } else {
            probeStatus.setVisibility(View.GONE);
        }
    }

    private void runVerify() {
        Context context = getContext();
        String rawUrl = textOf(urlInput);
        String key = textOf(keyInput);
        String model = textOf(modelInput);
        String customHeaders = textOf(customHeadersInput);
        String extraBody = textOf(extraBodyInput);
        if (rawUrl.isEmpty()) {
            showStatus(context.getString(R.string.ai_api_verify_fail, "Empty URL"), androidx.appcompat.R.attr.colorError);
            return;
        }
        int generation = probeGeneration.incrementAndGet();
        probing = true;
        verifiedHash = "";
        verifiedScheme = ThinkingDisableScheme.NONE;
        discoveredModels = Collections.emptyList();
        chooseModelBtn.setVisibility(View.GONE);
        updateActionState(false);
        showStatus(context.getString(R.string.ai_api_verifying), ON_VARIANT);
        probeExecutor.execute(() -> {
            AiEndpointProber.ProbeResult res = AiEndpointProber.probe(
                    rawUrl, key, model, customHeaders, extraBody);
            main.post(() -> {
                if (generation != probeGeneration.get()) return;
                probing = false;
                if (res.ok()) {
                    binding = true;
                    try {
                        urlInput.setText(res.endpointUrl());
                        if (textOf(modelInput).isEmpty() && res.resolvedModel() != null && !res.resolvedModel().isBlank()) {
                            modelInput.setText(res.resolvedModel());
                        }
                    } finally {
                        binding = false;
                    }
                    verifiedHash = draftHash();
                    verifiedScheme = res.thinkingScheme() == null ? ThinkingDisableScheme.NONE : res.thinkingScheme();
                    discoveredModels = res.models() == null ? Collections.emptyList() : res.models();
                    chooseModelBtn.setVisibility(discoveredModels.size() > 1 ? View.VISIBLE : View.GONE);
                    showVerifiedStatus(verifiedScheme);
                } else {
                    verifiedHash = "";
                    verifiedScheme = ThinkingDisableScheme.NONE;
                    showStatus(context.getString(R.string.ai_api_verify_fail, res.detail()), androidx.appcompat.R.attr.colorError);
                }
                updateActionState(false);
            });
        });
    }

    private void showModelPicker() {
        if (discoveredModels.size() <= 1) return;
        CharSequence[] items = discoveredModels.toArray(new CharSequence[0]);
        new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.ai_api_model)
                .setItems(items, (d, which) -> {
                    String chosen = items[which].toString().trim();
                    if (!chosen.equals(textOf(modelInput))) {
                        binding = true;
                        try {
                            modelInput.setText(chosen);
                        } finally {
                            binding = false;
                        }
                        runVerify();
                    }
                })
                .show();
    }

    private void saveDraft() {
        Context context = getContext();
        String rawUrl = textOf(urlInput);
        boolean isClearing = rawUrl.isEmpty();
        boolean isDirty = isDirty(rawUrl);
        if (probing) return;
        if (isClearing) {
            if (!isDirty) return;
            if (!SecretStore.writeApiKey(context, "")) {
                keyLayout.setError(context.getString(R.string.ai_secret_save_failed));
                return;
            }
            if (!SecretStore.writeCustomHeaders(context, "")) {
                customHeadersLayout.setError(context.getString(R.string.ai_secret_save_failed));
                return;
            }
            settings.edit()
                    .remove(CaptionSettings.AI_API_BASE_URL)
                    .remove(CaptionSettings.AI_API_MODEL)
                    .remove(CaptionSettings.AI_API_EXTRA_BODY)
                    .remove(CaptionSettings.AI_API_THINKING_SCHEME)
                    .remove(CaptionSettings.AI_API_VERIFIED_HASH)
                    .apply();
            onChanged.run();
            if (onSavedDismiss != null) onSavedDismiss.run();
            return;
        }
        String currentHash = draftHash();
        if (!currentHash.equals(verifiedHash)) {
            showStatus(context.getString(R.string.ai_api_verify_required), ON_VARIANT);
            updateActionState(false);
            return;
        }
        String key = textOf(keyInput);
        String customHeaders = textOf(customHeadersInput);
        if (!SecretStore.writeApiKey(context, key)) {
            keyLayout.setError(context.getString(R.string.ai_secret_save_failed));
            return;
        }
        if (!SecretStore.writeCustomHeaders(context, customHeaders)) {
            customHeadersLayout.setError(context.getString(R.string.ai_secret_save_failed));
            return;
        }
        String normalizedUrl = AiEndpointProber.normalizeBase(rawUrl);
        String model = textOf(modelInput);
        String extraBody = textOf(extraBodyInput);
        String persistedHash = ThinkingDisableScheme.configHash(
                normalizedUrl, key, model, customHeaders, extraBody);
        settings.edit()
                .putString(CaptionSettings.AI_API_BASE_URL, normalizedUrl)
                .putString(CaptionSettings.AI_API_MODEL, model)
                .putString(CaptionSettings.AI_API_EXTRA_BODY, extraBody)
                .putString(CaptionSettings.AI_API_THINKING_SCHEME, verifiedScheme.id())
                .putString(CaptionSettings.AI_API_VERIFIED_HASH, persistedHash)
                .apply();
        onChanged.run();
        if (onSavedDismiss != null) onSavedDismiss.run();
    }

    private void updateActionState(boolean fromEdit) {
        String rawUrl = textOf(urlInput);
        boolean isClearing = rawUrl.isEmpty();
        boolean isDirty = isDirty(rawUrl);
        boolean isVerified = !isClearing && draftHash().equals(verifiedHash);
        verifyBtn.setEnabled(!probing && !isClearing);
        saveBtn.setEnabled(!probing && (isClearing ? isDirty : (isVerified && (isDirty || !savedWasVerified))));
        if (fromEdit) {
            if (!isClearing && !isVerified && isDirty) {
                showStatus(getContext().getString(R.string.ai_api_verify_required), ON_VARIANT);
            } else if (isClearing) {
                probeStatus.setVisibility(View.GONE);
            }
        }
    }

    private boolean isDirty(String rawUrl) {
        boolean isClearing = rawUrl.isEmpty();
        return !draftHash().equals(savedHash) || (isClearing && !savedUrl.isBlank());
    }

    private String draftHash() {
        return ThinkingDisableScheme.configHash(
                textOf(urlInput),
                textOf(keyInput),
                textOf(modelInput),
                textOf(customHeadersInput),
                textOf(extraBodyInput));
    }

    private void showVerifiedStatus(ThinkingDisableScheme scheme) {
        Context context = getContext();
        ThinkingDisableScheme effective = scheme == null ? ThinkingDisableScheme.NONE : scheme;
        String message = switch (effective) {
            case NONE -> context.getString(R.string.ai_api_verify_ok_none);
            case CUSTOM -> context.getString(R.string.ai_api_verify_ok_custom);
            case UNSUPPORTED -> context.getString(R.string.ai_api_verify_ok_unsupported);
            default -> context.getString(R.string.ai_api_verify_ok_scheme, effective.displayParam());
        };
        int colorAttr = effective == ThinkingDisableScheme.UNSUPPORTED ? androidx.appcompat.R.attr.colorError : androidx.appcompat.R.attr.colorPrimary;
        showStatus(message, colorAttr);
    }

    private void showStatus(String message, int colorAttr) {
        probeStatus.setText(message);
        probeStatus.setTextColor(Views.color(getContext(), colorAttr));
        probeStatus.setVisibility(View.VISIBLE);
    }

    private TextInputLayout createLayout(int labelRes, int hintRes) {
        Context context = getContext();
        TextInputLayout layout = new TextInputLayout(context);
        layout.setHint(context.getString(labelRes));
        if (hintRes != 0) {
            layout.setHelperText(context.getString(hintRes));
        }
        return layout;
    }

    private TextInputEditText createInput(TextInputLayout layout, int inputType,
                                          boolean maskedSecret, boolean multiline, boolean encryptedStore) {
        TextInputEditText input = new TextInputEditText(getContext());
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
        layout.addView(input);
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
