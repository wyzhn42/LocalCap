package org.offlinecaptions.ui;

import static org.offlinecaptions.ui.Views.ON_SURFACE;
import static org.offlinecaptions.ui.Views.ON_VARIANT;
import static org.offlinecaptions.ui.Views.add;
import static org.offlinecaptions.ui.Views.button;
import static org.offlinecaptions.ui.Views.color;
import static org.offlinecaptions.ui.Views.dp;
import static org.offlinecaptions.ui.Views.iconButton;
import static org.offlinecaptions.ui.Views.text;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.offlinecaptions.R;
import org.offlinecaptions.ai.OnlineLlmCorrector;
import org.offlinecaptions.ai.SubtitleCorrectorFactory;
import org.offlinecaptions.core.SubtitleCorrector.ChatMessage;
import org.offlinecaptions.recognition.models.LocalLlmCorrector;
import org.offlinecaptions.settings.CaptionSettings;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@SuppressLint("ViewConstructor") // Built programmatically with SharedPreferences.
final class LlmTestSheet extends LinearLayout {
    private final SharedPreferences settings;
    private final TextView targetTitle;
    private final TextView targetDetail;
    private final MaterialSwitch proofreadSwitch;
    private final TextView emptyHint;
    private final LinearLayout transcriptList;
    private final LinearProgressIndicator progress;
    private final TextView statusText;
    private final TextInputEditText input;
    private final MaterialButton sendButton;
    private final List<ChatMessage> history = new ArrayList<>();
    private final AtomicInteger generation = new AtomicInteger();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ts-llm-test");
        thread.setDaemon(true);
        return thread;
    });

    private LocalLlmCorrector cachedLocal;
    private String lastMode = "";
    private String testSessionId = org.offlinecaptions.ai.AiRequestOptions.newSessionId();
    private boolean sending;

    LlmTestSheet(Context context, SharedPreferences settings) {
        super(context);
        this.settings = settings;
        setOrientation(VERTICAL);
        int padding = dp(context, 24);
        setPadding(padding, dp(context, 4), padding, padding);

        MaterialCardView targetCard = new MaterialCardView(context);
        targetCard.setCardBackgroundColor(color(context, com.google.android.material.R.attr.colorSurfaceContainer));
        targetCard.setStrokeWidth(0);
        targetCard.setCardElevation(0);
        targetCard.setRadius(dp(context, 20));
        LinearLayout targetBody = new LinearLayout(context);
        targetBody.setOrientation(VERTICAL);
        int targetPad = dp(context, 14);
        targetBody.setPadding(targetPad, targetPad, targetPad, targetPad);
        targetTitle = text(context, 0, 15, ON_SURFACE);
        targetTitle.setTypeface(null, Typeface.BOLD);
        targetBody.addView(targetTitle);
        targetDetail = text(context, 0, 13, ON_VARIANT);
        LayoutParams detailParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(context, 2);
        targetBody.addView(targetDetail, detailParams);
        targetCard.addView(targetBody);
        add(this, targetCard, 12);

        LinearLayout modeRow = new LinearLayout(context);
        modeRow.setOrientation(HORIZONTAL);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout modeText = new LinearLayout(context);
        modeText.setOrientation(VERTICAL);
        modeText.addView(text(context, R.string.ai_test_proofread_mode, 15, ON_SURFACE));
        LayoutParams modeColParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        modeColParams.setMarginEnd(dp(context, 12));
        modeRow.addView(modeText, modeColParams);
        proofreadSwitch = new MaterialSwitch(context);
        proofreadSwitch.setMinHeight(dp(context, 48));
        proofreadSwitch.setContentDescription(context.getString(R.string.ai_test_proofread_mode));
        modeRow.addView(proofreadSwitch);
        modeRow.setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4));
        modeRow.setClickable(true);
        modeRow.setFocusable(true);
        Views.applyPillRipple(modeRow, 12);
        modeRow.setOnClickListener(v -> proofreadSwitch.toggle());
        add(this, modeRow, 12);

        MaterialCardView transcriptCard = new MaterialCardView(context);
        transcriptCard.setCardBackgroundColor(color(context, com.google.android.material.R.attr.colorSurfaceContainer));
        transcriptCard.setStrokeWidth(0);
        transcriptCard.setCardElevation(0);
        transcriptCard.setRadius(dp(context, 20));
        LinearLayout transcriptContainer = new LinearLayout(context);
        transcriptContainer.setOrientation(VERTICAL);
        int cardPad = dp(context, 16);
        transcriptContainer.setPadding(cardPad, cardPad, cardPad, cardPad);
        emptyHint = text(context, R.string.ai_test_empty, 13, ON_VARIANT);
        transcriptContainer.addView(emptyHint);
        transcriptList = new LinearLayout(context);
        transcriptList.setOrientation(VERTICAL);
        transcriptContainer.addView(transcriptList, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        transcriptCard.addView(transcriptContainer);
        add(this, transcriptCard, 12);

        progress = new LinearProgressIndicator(context);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        add(this, progress, 10);

        statusText = text(context, 0, 13, ON_VARIANT);
        statusText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusText.setVisibility(View.GONE);
        add(this, statusText, 6);

        TextInputLayout inputLayout = new TextInputLayout(context);
        inputLayout.setHint(context.getString(R.string.ai_test_input_hint));
        input = new TextInputEditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(4);
        inputLayout.addView(input);
        add(this, inputLayout, 12);

        sendButton = iconButton(context, R.string.ai_test_send, R.drawable.ic_state_play, false, this::send);
        sendButton.setEnabled(false);
        add(this, sendButton, 10);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                updateSendEnabled();
            }
        });

        LinearLayout secondaryRow = new LinearLayout(context);
        secondaryRow.setOrientation(HORIZONTAL);
        MaterialButton sampleBtn = button(context, R.string.ai_test_sample, true, () -> {
            input.setText(context.getString(proofreadSwitch.isChecked()
                    ? R.string.ai_test_sample_proofread : R.string.ai_test_sample_chat));
            Editable editable = input.getText();
            if (editable != null) {
                input.setSelection(editable.length());
            }
        });
        MaterialButton clearBtn = button(context, R.string.ai_test_clear, true, this::clearConversation);
        LayoutParams sampleParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        sampleParams.setMarginEnd(dp(context, 8));
        secondaryRow.addView(sampleBtn, sampleParams);
        secondaryRow.addView(clearBtn, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        add(this, secondaryRow, 8);

        refreshTarget();
    }

    void refreshTarget() {
        Context context = getContext();
        String mode = settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online");
        if (!lastMode.isEmpty() && !lastMode.equals(mode)) {
            executor.execute(this::closeCachedLocal);
        }
        lastMode = mode;

        if ("local".equals(mode)) {
            targetTitle.setText(R.string.ai_mode_local);
            targetDetail.setText(R.string.ai_engine_local_qwen3);
        } else {
            targetTitle.setText(R.string.ai_mode_online);
            String url = settings.getString(CaptionSettings.AI_API_BASE_URL, "");
            String model = settings.getString(CaptionSettings.AI_API_MODEL, "");
            if (url == null || url.isBlank()) {
                targetDetail.setText(R.string.ai_test_online_no_url);
            } else {
                String resolvedUrl = new OnlineLlmCorrector(url, "", model).endpointUrl();
                String resolvedModel = (model == null || model.isBlank()) ? "gpt-4o-mini" : model.trim();
                targetDetail.setText(context.getString(R.string.ai_test_target_online, resolvedModel, resolvedUrl));
            }
        }
    }

    void releaseSession() {
        generation.incrementAndGet();
        setSendingState(false);
        testSessionId = org.offlinecaptions.ai.AiRequestOptions.newSessionId();
        executor.execute(this::closeCachedLocal);
    }

    private void closeCachedLocal() {
        if (cachedLocal != null) {
            cachedLocal.close();
            cachedLocal = null;
        }
    }

    private void clearConversation() {
        generation.incrementAndGet();
        setSendingState(false);
        testSessionId = org.offlinecaptions.ai.AiRequestOptions.newSessionId();
        history.clear();
        transcriptList.removeAllViews();
        emptyHint.setVisibility(View.VISIBLE);
    }

    private void send() {
        String prompt = textOf(input);
        if (prompt.isEmpty() || sending) {
            return;
        }
        String mode = settings.getString(CaptionSettings.AI_CORRECTION_MODE, "online");
        String url = settings.getString(CaptionSettings.AI_API_BASE_URL, "");
        String key = org.offlinecaptions.settings.SecretStore.readApiKey(getContext());
        String model = settings.getString(CaptionSettings.AI_API_MODEL, "");
        String customHeaders = org.offlinecaptions.settings.SecretStore.readCustomHeaders(getContext());
        String extraBody = settings.getString(CaptionSettings.AI_API_EXTRA_BODY, "");
        String session = testSessionId;
        boolean proofread = proofreadSwitch.isChecked();
        int reqGen = generation.get();

        input.setText("");
        setSendingState(true);
        appendBubble(getContext().getString(R.string.ai_test_user_label), prompt, BubbleKind.USER);
        if (!proofread) {
            history.add(new ChatMessage("user", prompt));
        }
        List<ChatMessage> snapshot = new ArrayList<>(history);
        scrollToBottom();

        executor.execute(() -> {
            long startMs = SystemClock.elapsedRealtime();
            String reply = null;
            String errorDetail = null;
            try {
                if ("local".equals(mode)) {
                    if (cachedLocal == null) {
                        cachedLocal = SubtitleCorrectorFactory.openLocalForTest(getContext());
                    }
                    reply = proofread ? cachedLocal.correctLive(prompt, "") : cachedLocal.chat(snapshot);
                } else {
                    OnlineLlmCorrector online = SubtitleCorrectorFactory.openOnlineForTest(
                            getContext(), url, key, model, customHeaders, extraBody, session);
                    reply = proofread ? online.correctLive(prompt, "") : online.chat(snapshot);
                }
            } catch (IOException | RuntimeException | LinkageError error) {
                if ("local".equals(mode)) {
                    closeCachedLocal();
                }
                String msg = org.offlinecaptions.ai.AiRequestOptions.redactSecrets(
                        error.getMessage(), key, customHeaders);
                errorDetail = (msg == null || msg.isBlank()) ? error.getClass().getSimpleName() : msg;
            }
            long elapsedMs = SystemClock.elapsedRealtime() - startMs;
            String finalReply = reply;
            String finalError = errorDetail;
            main.post(() -> {
                if (generation.get() != reqGen) {
                    return;
                }
                setSendingState(false);
                if (finalError != null) {
                    rollbackFailedUserTurn(proofread);
                    appendBubble(getContext().getString(R.string.ai_test_error_header), finalError, BubbleKind.ERROR);
                } else if (finalReply == null || finalReply.isBlank()) {
                    rollbackFailedUserTurn(proofread);
                    appendBubble(getContext().getString(R.string.ai_test_error_header),
                            getContext().getString(R.string.ai_test_empty_reply), BubbleKind.ERROR);
                } else {
                    if (!proofread) {
                        history.add(new ChatMessage("assistant", finalReply));
                    }
                    appendBubble(getContext().getString(R.string.ai_test_assistant_header, elapsedMs),
                            finalReply, BubbleKind.ASSISTANT);
                }
                scrollToBottom();
            });
        });
    }

    private void rollbackFailedUserTurn(boolean proofread) {
        if (!proofread && !history.isEmpty() && "user".equals(history.get(history.size() - 1).role())) {
            history.remove(history.size() - 1);
        }
    }

    private void setSendingState(boolean busy) {
        sending = busy;
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        statusText.setText(R.string.ai_test_sending);
        statusText.setVisibility(busy ? View.VISIBLE : View.GONE);
        updateSendEnabled();
    }

    private void updateSendEnabled() {
        sendButton.setEnabled(!sending && !textOf(input).isEmpty());
    }

    private enum BubbleKind { USER, ASSISTANT, ERROR }

    private void appendBubble(CharSequence headerText, CharSequence bodyText, BubbleKind kind) {
        Context context = getContext();
        emptyHint.setVisibility(View.GONE);
        int bgAttr = switch (kind) {
            case USER -> com.google.android.material.R.attr.colorSecondaryContainer;
            case ASSISTANT -> com.google.android.material.R.attr.colorSurface;
            case ERROR -> com.google.android.material.R.attr.colorErrorContainer;
        };
        int headerColor = switch (kind) {
            case USER -> color(context, com.google.android.material.R.attr.colorOnSecondaryContainer);
            case ASSISTANT -> color(context, androidx.appcompat.R.attr.colorPrimary);
            case ERROR -> color(context, com.google.android.material.R.attr.colorOnErrorContainer);
        };
        int bodyColor = switch (kind) {
            case USER -> color(context, com.google.android.material.R.attr.colorOnSecondaryContainer);
            case ASSISTANT -> color(context, ON_SURFACE);
            case ERROR -> color(context, com.google.android.material.R.attr.colorOnErrorContainer);
        };

        LinearLayout bubble = new LinearLayout(context);
        bubble.setOrientation(VERTICAL);
        bubble.setBackground(Views.rounded(context, color(context, bgAttr), 14));
        int pad = dp(context, 12);
        bubble.setPadding(pad, pad, pad, pad);

        TextView headerView = new TextView(context);
        headerView.setText(headerText);
        headerView.setTextSize(12);
        headerView.setTypeface(null, Typeface.BOLD);
        headerView.setTextColor(headerColor);
        bubble.addView(headerView);

        TextView bodyView = new TextView(context);
        bodyView.setText(bodyText);
        bodyView.setTextSize(kind == BubbleKind.ERROR ? 13 : 15);
        bodyView.setTextColor(bodyColor);
        bodyView.setTextIsSelectable(true);
        LayoutParams bodyParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = dp(context, 4);
        bubble.addView(bodyView, bodyParams);

        LayoutParams bubbleParams = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (transcriptList.getChildCount() > 0) {
            bubbleParams.topMargin = dp(context, 8);
        }
        transcriptList.addView(bubble, bubbleParams);
    }

    private void scrollToBottom() {
        post(() -> {
            ViewParent p = getParent();
            while (p != null) {
                if (p instanceof androidx.core.widget.NestedScrollView nested && nested.getChildCount() > 0) {
                    int bottom = nested.getChildAt(0).getBottom() + nested.getPaddingBottom();
                    nested.smoothScrollTo(0, bottom);
                    return;
                }
                if (p instanceof ScrollView scroll && scroll.getChildCount() > 0) {
                    int bottom = scroll.getChildAt(0).getBottom() + scroll.getPaddingBottom();
                    scroll.smoothScrollTo(0, bottom);
                    return;
                }
                p = p.getParent();
            }
        });
    }

    private static String textOf(TextInputEditText field) {
        Editable e = field.getText();
        return e == null ? "" : e.toString().trim();
    }
}
