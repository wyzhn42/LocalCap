package org.offlinecaptions.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.offlinecaptions.core.BatchLineParser;
import org.offlinecaptions.core.SubtitleCorrector;
import org.offlinecaptions.core.TranslationException;
import org.offlinecaptions.core.TranslationException.ErrorCode;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.SSLException;

/**
 * Online SubtitleCorrector supporting OpenAI-compatible /v1/chat/completions and Ollama /api/chat.
 */
public final class OnlineLlmCorrector implements SubtitleCorrector {
    private static final String CHAT_SYSTEM_PROMPT = "You are a helpful, concise assistant.";
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int LIVE_READ_TIMEOUT_MS = 20_000;
    private static final int BATCH_READ_TIMEOUT_MS = 60_000;

    record LlmResponse(String content, String finishReason, boolean hasReasoning) {}

    private final String endpointUrl;
    private final String apiKey;
    private final String model;
    private final String customHeaders;
    private final String extraBody;
    private final String sessionId;
    private final Options options;
    private final boolean ollama;
    private final ThinkingDisableScheme liveThinkingScheme;

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model) {
        this(endpointOrDomain, apiKey, model, "", "", AiRequestOptions.newSessionId(),
                Options.PROOFREAD_ONLY, ThinkingDisableScheme.NONE);
    }

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model,
                              String customHeaders, String extraBody) {
        this(endpointOrDomain, apiKey, model, customHeaders, extraBody, AiRequestOptions.newSessionId(),
                Options.PROOFREAD_ONLY, ThinkingDisableScheme.NONE);
    }

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model,
                              String customHeaders, String extraBody, String sessionId) {
        this(endpointOrDomain, apiKey, model, customHeaders, extraBody, sessionId,
                Options.PROOFREAD_ONLY, ThinkingDisableScheme.NONE);
    }

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model,
                              String customHeaders, String extraBody, String sessionId, Options options) {
        this(endpointOrDomain, apiKey, model, customHeaders, extraBody, sessionId,
                options, ThinkingDisableScheme.NONE);
    }

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model,
                              String customHeaders, String extraBody, String sessionId,
                              Options options, ThinkingDisableScheme liveThinkingScheme) {
        String normalized = AiEndpointProber.normalizeBase(endpointOrDomain);
        if (!normalized.endsWith("/chat/completions") && !normalized.endsWith("/api/chat")) {
            List<String> candidates = AiEndpointProber.candidateChatEndpoints(normalized);
            normalized = candidates.isEmpty() ? normalized : candidates.get(0);
        }
        this.endpointUrl = normalized;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "gpt-4o-mini" : model.trim();
        this.customHeaders = customHeaders == null ? "" : customHeaders;
        this.extraBody = extraBody == null ? "" : extraBody;
        this.sessionId = (sessionId == null || sessionId.isBlank()) ? AiRequestOptions.newSessionId() : sessionId;
        this.options = options == null ? Options.PROOFREAD_ONLY : options;
        this.ollama = this.endpointUrl.endsWith("/api/chat");
        this.liveThinkingScheme = liveThinkingScheme == null ? ThinkingDisableScheme.NONE : liveThinkingScheme;
    }

    public String endpointUrl() {
        return endpointUrl;
    }

    public String model() {
        return model;
    }

    @Override
    public int preferredBatchSize() {
        return 10;
    }

    @Override
    public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
        return correctBatch(cues, priorContext, 1);
    }

    @Override
    public List<String> correctBatch(List<Cue> cues, String priorContext, int tokenBoost) throws IOException {
        if (cues.isEmpty()) return List.of();
        String user = SubtitleCorrector.batchUserPrompt(cues, priorContext, options);
        int perCue = options.translates() ? 320 : 192;
        int baseTokens = Math.max(4096, cues.size() * perCue);
        int maxTokens = Math.min(8192, baseTokens * Math.max(1, tokenBoost));
        LlmResponse response = sendMessagesDetailed(SubtitleCorrector.systemPrompt(options),
                List.of(new ChatMessage("user", user)), maxTokens, 0.2, BATCH_READ_TIMEOUT_MS,
                ThinkingDisableScheme.NONE);
        BatchLineParser.CleanResult cleaned = BatchLineParser.stripThinkAndFences(response.content());
        boolean hitLength = "length".equalsIgnoreCase(response.finishReason());
        if (cleaned.text().isBlank()) {
            boolean exhausted = response.hasReasoning() || hitLength || cleaned.unclosedThink();
            throw new TranslationException(ErrorCode.TR_201,
                    exhausted ? "Empty model reply (thinking or token limit reached)" : "Empty model reply",
                    0, exhausted);
        }
        if (hitLength || cleaned.unclosedThink()) {
            throw new TranslationException(ErrorCode.TR_202,
                    "Model output truncated (" + (hitLength ? "finish_reason=length" : "unclosed think block") + ")");
        }
        BatchLineParser.ParseResult parsed = BatchLineParser.parseStrict(cleaned.text(), cues.size());
        if (options.translates() && parsed.missingCount() > 0) {
            throw new TranslationException(ErrorCode.TR_203,
                    "Model returned " + parsed.matchedCount() + "/" + cues.size() + " numbered lines");
        }
        List<String> resolved = new ArrayList<>(cues.size());
        for (int i = 0; i < cues.size(); i++) {
            String candidate = parsed.lines().get(i);
            resolved.add((candidate != null && !candidate.isBlank()) ? candidate : cues.get(i).text());
        }
        if (!options.translates() || !options.bilingual()) {
            return resolved;
        }
        List<String> combined = new ArrayList<>(cues.size());
        for (int i = 0; i < cues.size(); i++) {
            combined.add(SubtitleCorrector.applyBilingual(cues.get(i).text(), resolved.get(i), options));
        }
        return combined;
    }

    @Override
    public String correctLive(String utterance, String recentContext) throws IOException {
        if (utterance == null || utterance.isBlank()) return utterance;
        String user = SubtitleCorrector.liveUserPrompt(utterance, recentContext, options);
        int maxTokens = liveThinkingScheme == ThinkingDisableScheme.UNSUPPORTED
                ? (options.translates() ? 1024 : 512)
                : (options.translates() ? 512 : 256);
        LlmResponse response = sendMessagesDetailed(SubtitleCorrector.systemPrompt(options),
                List.of(new ChatMessage("user", user)), maxTokens, 0.2,
                LIVE_READ_TIMEOUT_MS, liveThinkingScheme);
        String reply = BatchLineParser.stripThinkAndFences(response.content()).text();
        if (reply.isEmpty()) {
            return utterance;
        }
        return SubtitleCorrector.applyBilingual(utterance, reply, options);
    }

    @Override
    public String chat(List<ChatMessage> history) throws IOException {
        List<ChatMessage> trimmed = trimHistory(history, 10);
        if (trimmed.isEmpty()) {
            return "";
        }
        LlmResponse response = sendMessagesDetailed(CHAT_SYSTEM_PROMPT, trimmed, 512, 0.7,
                LIVE_READ_TIMEOUT_MS, ThinkingDisableScheme.NONE);
        return BatchLineParser.stripThinkAndFences(response.content()).text();
    }

    static List<ChatMessage> trimHistory(List<ChatMessage> history, int maxMessages) {
        if (history == null || history.isEmpty() || maxMessages <= 0) {
            return List.of();
        }
        int start = Math.max(0, history.size() - maxMessages);
        return history.subList(start, history.size());
    }

    static String summarizeErrorBody(String body) {
        if (body == null) {
            return "";
        }
        String collapsed = body.replaceAll("\\s+", " ").trim();
        if (collapsed.length() > 240) {
            return collapsed.substring(0, 240) + "…";
        }
        return collapsed;
    }

    static int parseRetryAfterSeconds(String header) {
        if (header == null || header.isBlank()) {
            return 0;
        }
        try {
            int seconds = Integer.parseInt(header.trim());
            return Math.max(0, Math.min(30, seconds));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    static ErrorCode mapHttpStatus(int code) {
        if (code == 401 || code == 403) {
            return ErrorCode.TR_401;
        }
        if (code == 429) {
            return ErrorCode.TR_429;
        }
        if (code == 408 || code >= 500) {
            return ErrorCode.TR_5XX;
        }
        return ErrorCode.TR_404;
    }

    private LlmResponse sendMessagesDetailed(String systemPrompt, List<ChatMessage> history,
                                             int maxTokens, double temperature, int readTimeoutMs,
                                             ThinkingDisableScheme thinkingScheme)
            throws IOException {
        if (endpointUrl.isEmpty()) {
            throw new TranslationException(ErrorCode.TR_404, "API endpoint not configured");
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(endpointUrl).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            AiRequestOptions.applyHeaders(conn, endpointUrl, apiKey, customHeaders, sessionId);
            JSONObject payload = new JSONObject();
            try {
                payload.put("model", model);
                payload.put("stream", false);
                payload.put("temperature", temperature);
                if (!ollama) {
                    payload.put("max_tokens", maxTokens);
                }
                JSONArray messages = new JSONArray();
                if (systemPrompt != null && !systemPrompt.isBlank()) {
                    messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
                }
                for (ChatMessage msg : history) {
                    String role = "assistant".equals(msg.role()) ? "assistant" : "user";
                    String content = msg.content() == null ? "" : msg.content();
                    messages.put(new JSONObject().put("role", role).put("content", content));
                }
                payload.put("messages", messages);
                if (thinkingScheme != null) {
                    thinkingScheme.applyToPayload(payload);
                }
            } catch (JSONException error) {
                throw new TranslationException(ErrorCode.TR_404, "Failed to build request JSON", error);
            }
            AiRequestOptions.mergeExtraBody(payload, extraBody);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            boolean ok = code >= 200 && code < 300;
            InputStream stream = ok ? conn.getInputStream() : conn.getErrorStream();
            String body = stream == null ? "" : AiEndpointProber.readStream(
                    stream, ok ? AiEndpointProber.MAX_RESPONSE_BYTES : AiEndpointProber.MAX_ERROR_BYTES);
            if (!ok) {
                String summary = AiRequestOptions.redactSecrets(summarizeErrorBody(body), apiKey, customHeaders);
                int retryAfter = (code == 429 || code == 503)
                        ? parseRetryAfterSeconds(conn.getHeaderField("Retry-After")) : 0;
                String msg = summary.isEmpty() ? "HTTP " + code : "HTTP " + code + ": " + summary;
                throw new TranslationException(mapHttpStatus(code), msg, retryAfter, false);
            }
            return extractResponse(body);
        } catch (TranslationException error) {
            throw error;
        } catch (SocketTimeoutException error) {
            String message = AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
            throw new TranslationException(ErrorCode.TR_102,
                    message.isEmpty() ? "Request timed out" : message, error);
        } catch (UnknownHostException | ConnectException | NoRouteToHostException error) {
            String message = AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
            throw new TranslationException(ErrorCode.TR_101,
                    message.isEmpty() ? "Unable to reach endpoint" : message, error);
        } catch (SSLException | SocketException | EOFException error) {
            String message = AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
            throw new TranslationException(ErrorCode.TR_103,
                    message.isEmpty() ? "Connection interrupted" : message, error);
        } catch (java.io.InterruptedIOException error) {
            String message = AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
            if (message.equals(error.getMessage())) {
                throw error;
            }
            java.io.InterruptedIOException redacted = new java.io.InterruptedIOException(message);
            redacted.initCause(error);
            throw redacted;
        } catch (IOException error) {
            String message = AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
            if (message.equals(error.getMessage())) {
                throw error;
            }
            throw new IOException(message, error);
        } finally {
            conn.disconnect();
        }
    }

    static String extractContent(String json) throws IOException {
        return extractResponse(json).content();
    }

    static LlmResponse extractResponse(String json) throws IOException {
        try {
            JSONObject obj = new JSONObject(json);
            JSONArray choices = obj.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject choice = choices.getJSONObject(0);
                String finishReason = choice.isNull("finish_reason") ? "" : choice.optString("finish_reason", "");
                JSONObject message = choice.optJSONObject("message");
                if (message != null) {
                    String content = readMessageContent(message);
                    boolean hasReasoning = hasNonBlankField(message, "reasoning_content")
                            || hasNonBlankField(message, "reasoning")
                            || hasNonBlankField(message, "thinking");
                    return new LlmResponse(content, finishReason, hasReasoning);
                }
                return new LlmResponse("", finishReason, false);
            }
            JSONObject message = obj.optJSONObject("message");
            if (message != null) {
                String doneReason = obj.isNull("done_reason") ? "" : obj.optString("done_reason", "");
                String content = readMessageContent(message);
                boolean hasReasoning = hasNonBlankField(message, "thinking")
                        || hasNonBlankField(message, "reasoning")
                        || hasNonBlankField(message, "reasoning_content");
                return new LlmResponse(content, doneReason, hasReasoning);
            }
            return new LlmResponse("", "", false);
        } catch (JSONException error) {
            throw new TranslationException(ErrorCode.TR_204, "Invalid LLM JSON response", error);
        }
    }

    private static String readMessageContent(JSONObject message) throws JSONException {
        if (message.isNull("content")) {
            return "";
        }
        Object raw = message.opt("content");
        if (raw instanceof String text) {
            return text;
        }
        if (raw instanceof JSONArray parts) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject part = parts.optJSONObject(i);
                if (part != null && !part.isNull("text")) {
                    sb.append(part.optString("text", ""));
                }
            }
            return sb.toString();
        }
        return "";
    }

    private static boolean hasNonBlankField(JSONObject obj, String name) {
        if (!obj.has(name) || obj.isNull(name)) {
            return false;
        }
        String value = obj.optString(name, "");
        return !value.isBlank();
    }
}
