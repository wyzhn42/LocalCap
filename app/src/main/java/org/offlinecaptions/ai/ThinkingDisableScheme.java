package org.offlinecaptions.ai;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Built-in strategies for disabling reasoning/thinking mode on online LLM endpoints
 * so latency-sensitive live captions respond quickly without exhausting token budgets.
 */
public enum ThinkingDisableScheme {
    NONE("none", "", ""),
    CUSTOM("custom", "", ""),
    UNSUPPORTED("unsupported", "", ""),
    OLLAMA_THINK_FALSE("ollama_think_false", "{\"think\":false}", "think=false"),
    ENABLE_THINKING_FALSE("enable_thinking_false", "{\"enable_thinking\":false}", "enable_thinking=false"),
    CHAT_TEMPLATE_KWARGS("chat_template_kwargs",
            "{\"chat_template_kwargs\":{\"enable_thinking\":false}}",
            "chat_template_kwargs.enable_thinking=false"),
    THINKING_DISABLED("thinking_disabled", "{\"thinking\":{\"type\":\"disabled\"}}", "thinking.type=disabled"),
    REASONING_EFFORT_NONE("reasoning_effort_none", "{\"reasoning_effort\":\"none\"}", "reasoning_effort=none"),
    REASONING_EFFORT_MINIMAL("reasoning_effort_minimal",
            "{\"reasoning_effort\":\"minimal\"}", "reasoning_effort=minimal"),
    REASONING_OBJECT_NONE("reasoning_object_none",
            "{\"reasoning\":{\"effort\":\"none\"}}", "reasoning.effort=none");

    private static final Pattern EXPLICIT_THINKING_KEY = Pattern.compile(
            "\"(?:enable_thinking|think|thinking|reasoning_effort|reasoning|chat_template_kwargs)\"\\s*:");
    private static final Pattern OPENAI_REASONING_MODELS = Pattern.compile(
            "(?:gpt-5|\\bo1\\b|\\bo3\\b|\\bo4\\b|o1-|o3-|o4-|gemini|grok)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DISABLED_OBJ_MODELS = Pattern.compile(
            "(?:doubao|seed|glm|claude|ark)", Pattern.CASE_INSENSITIVE);

    private final String id;
    private final String payloadJson;
    private final String displayParam;

    ThinkingDisableScheme(String id, String payloadJson, String displayParam) {
        this.id = id;
        this.payloadJson = payloadJson;
        this.displayParam = displayParam;
    }

    public String id() {
        return id;
    }

    public String payloadJson() {
        return payloadJson;
    }

    public String displayParam() {
        return displayParam;
    }

    public boolean hasPayload() {
        return !payloadJson.isEmpty();
    }

    public static ThinkingDisableScheme fromId(String id) {
        if (id == null || id.isBlank()) {
            return NONE;
        }
        String trimmed = id.trim();
        for (ThinkingDisableScheme scheme : values()) {
            if (scheme.id.equals(trimmed)) {
                return scheme;
            }
        }
        return NONE;
    }

    public static List<ThinkingDisableScheme> candidatesFor(String apiFormat, String modelName) {
        if (AiEndpointProber.FORMAT_OLLAMA.equals(apiFormat)) {
            return List.of(OLLAMA_THINK_FALSE);
        }
        String model = modelName == null ? "" : modelName.trim();
        if (OPENAI_REASONING_MODELS.matcher(model).find()) {
            return List.of(
                    REASONING_EFFORT_NONE,
                    REASONING_EFFORT_MINIMAL,
                    REASONING_OBJECT_NONE,
                    ENABLE_THINKING_FALSE,
                    THINKING_DISABLED,
                    CHAT_TEMPLATE_KWARGS
            );
        }
        if (DISABLED_OBJ_MODELS.matcher(model).find()) {
            return List.of(
                    THINKING_DISABLED,
                    ENABLE_THINKING_FALSE,
                    CHAT_TEMPLATE_KWARGS,
                    REASONING_EFFORT_NONE,
                    REASONING_EFFORT_MINIMAL,
                    REASONING_OBJECT_NONE
            );
        }
        return List.of(
                ENABLE_THINKING_FALSE,
                CHAT_TEMPLATE_KWARGS,
                THINKING_DISABLED,
                REASONING_EFFORT_NONE,
                REASONING_EFFORT_MINIMAL,
                REASONING_OBJECT_NONE
        );
    }

    public static boolean hasExplicitThinkingConfig(String extraBody) {
        if (extraBody == null || extraBody.isBlank()) {
            return false;
        }
        return EXPLICIT_THINKING_KEY.matcher(extraBody.trim()).find();
    }

    /** Computes a SHA-256 fingerprint of API settings so secrets are never stored in plaintext preferences. */
    public static String configHash(String rawUrl, String apiKey, String model,
                                    String customHeaders, String extraBody) {
        String normalizedUrl = AiEndpointProber.normalizeBase(rawUrl);
        String canonical = normalizedUrl
                + '\0' + safeTrim(apiKey)
                + '\0' + safeTrim(model)
                + '\0' + safeTrim(customHeaders)
                + '\0' + safeTrim(extraBody);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }

    public void applyToPayload(JSONObject payload) throws JSONException {
        if (payload == null || payloadJson.isEmpty()) {
            return;
        }
        JSONObject extra = new JSONObject(payloadJson);
        Iterator<String> keys = extra.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            payload.put(key, extra.get(key));
        }
    }

    private static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
