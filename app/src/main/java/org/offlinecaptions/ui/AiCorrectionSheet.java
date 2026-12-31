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
import org.offlinecaptions.ai.LlmProfile;
import org.offlinecaptions.ai.LlmProfileStore;
import org.offlinecaptions.ai.ThinkingDisableScheme;
import org.offlinecaptions.settings.SecretStore;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Online API profile editor with mandatory connection verification before saving. */
@SuppressLint("ViewConstructor") // Built programmatically with SharedPreferences and optional profile.
final class AiCorrectionSheet extends LinearLayout {
    private final SharedPreferences settings;
    private final LlmProfile editingProfile;
    private final Runnable onChanged;
    private final TextInputLayout keyLayout;
    private final TextInputLayout customHeadersLayout;
    private final TextInputEditText urlInput;
    private final TextInputEditText keyInput;
    private final TextInputEditText modelInput;
    private final TextInputEditText nameInput;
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
    private String savedName = "";
    private String savedHash = "";
    private boolean savedWasVerified;
    private String verifiedHash = "";
    private ThinkingDisableScheme verifiedScheme = ThinkingDisableScheme.NONE;
    private List<String> discoveredModels = Collections.emptyList();

    AiCorrectionSheet(Context context, SharedPreferences settings, LlmProfile editingProfile,
                      Runnable onChanged) {
        super(context);
        this.settings = settings;
        this.editingProfile = editingProfile;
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

        TextInputLayout nameLayout = createLayout(R.string.ai_model_name_label, R.string.ai_model_name_hint);
        nameInput = createInput(nameLayout, InputType.TYPE_CLASS_TEXT, false, false, false);
        add(this, nameLayout, 10);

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

        TextWatcher apiWatcher = new TextWatcher() {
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
        urlInput.addTextChangedListener(apiWatcher);
        keyInput.addTextChangedListener(apiWatcher);
        modelInput.addTextChangedListener(apiWatcher);
        customHeadersInput.addTextChangedListener(apiWatcher);
        extraBodyInput.addTextChangedListener(apiWatcher);

        // Changing only the optional display alias keeps existing API verification intact.
        nameInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (binding) return;
                updateActionState(false);
            }
        });

        loadProfile(editingProfile);
    }

    void setOnSavedDismiss(Runnable onSavedDismiss) {
        this.onSavedDismiss = onSavedDismiss;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        probeGeneration.incrementAndGet();
        probeExecutor.shutdownNow();
    }

    private void loadProfile(LlmProfile profile) {
        Context context = getContext();
        probeGeneration.incrementAndGet();
        probing = false;
        discoveredModels = Collections.emptyList();
        chooseModelBtn.setVisibility(View.GONE);
        keyLayout.setError(null);
        customHeadersLayout.setError(null);

        if (profile == null) {
            savedName = "";
            savedHash = "";
            savedWasVerified = false;
            verifiedHash = "";
            verifiedScheme = ThinkingDisableScheme.NONE;
            binding = true;
            try {
                urlInput.setText("");
                keyInput.setText("");
                modelInput.setText("");
                nameInput.setText("");
                customHeadersInput.setText("");
                extraBodyInput.setText("");
            } finally {
                binding = false;
            }
            updateActionState(false);
            showStatus(context.getString(R.string.ai_api_verify_required), ON_VARIANT);
            return;
        }

        String savedUrl = profile.baseUrl();
        String savedKey = LlmProfileStore.readApiKey(context, profile);
        String savedModel = profile.model();
        savedName = profile.name();
        String savedHeaders = LlmProfileStore.readCustomHeaders(context, profile);
        String savedExtra = profile.extraBody();
        ThinkingDisableScheme storedScheme = ThinkingDisableScheme.fromId(profile.thinkingSchemeId());
        String storedVerifiedHash = profile.verifiedHash();

        savedHash = ThinkingDisableScheme.configHash(savedUrl, savedKey, savedModel, savedHeaders, savedExtra);
        savedWasVerified = !savedUrl.isBlank() && savedHash.equals(storedVerifiedHash);
        verifiedHash = savedWasVerified ? savedHash : "";
        verifiedScheme = savedWasVerified ? storedScheme : ThinkingDisableScheme.NONE;

        binding = true;
        try {
            urlInput.setText(savedUrl);
            keyInput.setText(savedKey);
            modelInput.setText(savedModel);
            nameInput.setText(savedName);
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
        if (probing || rawUrl.isEmpty()) {
            return;
        }
        String currentHash = draftHash();
        if (!currentHash.equals(verifiedHash)) {
            showStatus(context.getString(R.string.ai_api_verify_required), ON_VARIANT);
            updateActionState(false);
            return;
        }
        String profileId = editingProfile != null ? editingProfile.id() : LlmProfile.newOnlineId();
        String key = textOf(keyInput);
        String customHeaders = textOf(customHeadersInput);
        if (!SecretStore.writeProfileApiKey(context, profileId, key)) {
            keyLayout.setError(context.getString(R.string.ai_secret_save_failed));
            return;
        }
        if (!SecretStore.writeProfileCustomHeaders(context, profileId, customHeaders)) {
            customHeadersLayout.setError(context.getString(R.string.ai_secret_save_failed));
            return;
        }
        String normalizedUrl = AiEndpointProber.normalizeBase(rawUrl);
        String model = textOf(modelInput);
        String displayName = textOf(nameInput);
        String extraBody = textOf(extraBodyInput);
        String persistedHash = ThinkingDisableScheme.configHash(
                normalizedUrl, key, model, customHeaders, extraBody);
        LlmProfile saved = LlmProfile.online(
                profileId, displayName, normalizedUrl, model, extraBody,
                verifiedScheme.id(), persistedHash);
        LlmProfileStore.saveProfile(context, settings, saved, editingProfile == null);
        onChanged.run();
        if (onSavedDismiss != null) onSavedDismiss.run();
    }

    private void updateActionState(boolean fromEdit) {
        boolean hasUrl = !textOf(urlInput).isEmpty();
        boolean isVerified = hasUrl && draftHash().equals(verifiedHash);
        boolean nameChanged = !textOf(nameInput).equals(savedName);
        boolean isDirty = editingProfile == null || !draftHash().equals(savedHash) || nameChanged;
        verifyBtn.setEnabled(!probing && hasUrl);
        saveBtn.setEnabled(!probing && hasUrl && isVerified && (isDirty || !savedWasVerified));
        if (fromEdit) {
            if (hasUrl && !isVerified && isDirty) {
                showStatus(getContext().getString(R.string.ai_api_verify_required), ON_VARIANT);
            } else if (!hasUrl) {
                probeStatus.setVisibility(View.GONE);
            }
        }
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
        int colorAttr = effective == ThinkingDisableScheme.UNSUPPORTED
                ? androidx.appcompat.R.attr.colorError
                : androidx.appcompat.R.attr.colorPrimary;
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
}
