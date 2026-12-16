package org.offlinecaptions.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.offlinecaptions.core.SubtitleCorrector;
import org.offlinecaptions.recognition.models.LocalLlmCorrector;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Online SubtitleCorrector supporting OpenAI-compatible /v1/chat/completions and Ollama /api/chat.
 */
public final class OnlineLlmCorrector implements SubtitleCorrector {
    private static final String SYSTEM_PROMPT =
            "You are a subtitle proofreader. Fix speech recognition typos, punctuation, and proper noun "
                    + "consistency across lines without translating or adding explanations.";
    private static final String CHAT_SYSTEM_PROMPT = "You are a helpful, concise assistant.";

    private final String endpointUrl;
    private final String apiKey;
    private final String model;
    private final String customHeaders;
    private final String extraBody;
    private final String sessionId;
    private final boolean ollama;

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model) {
        this(endpointOrDomain, apiKey, model, "", "", AiRequestOptions.newSessionId());
    }

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model,
                              String customHeaders, String extraBody) {
        this(endpointOrDomain, apiKey, model, customHeaders, extraBody, AiRequestOptions.newSessionId());
    }

    public OnlineLlmCorrector(String endpointOrDomain, String apiKey, String model,
                              String customHeaders, String extraBody, String sessionId) {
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
        this.ollama = this.endpointUrl.endsWith("/api/chat");
    }

    public String endpointUrl() {
        return endpointUrl;
    }

    public String model() {
        return model;
    }

    @Override
    public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
        if (cues.isEmpty()) return List.of();
        StringBuilder user = new StringBuilder();
        if (priorContext != null && !priorContext.isBlank()) {
            user.append("Context:\n").append(priorContext.trim()).append("\n\n");
        }
        user.append("Correct ASR typos, punctuation, and entity consistency. Return exactly ")
            .append(cues.size())
            .append(" numbered lines (1..").append(cues.size()).append("), keeping meaning and order:\n");
        for (int i = 0; i < cues.size(); i++) {
            user.append(i + 1).append("| ").append(cues.get(i).text().replace('\n', ' ')).append('\n');
        }
        String reply = sendMessages(SYSTEM_PROMPT,
                List.of(new ChatMessage("user", user.toString())),
                Math.min(1500, cues.size() * 64), 0.2);
        return LocalLlmCorrector.parseNumberedLines(reply, cues);
    }

    @Override
    public String correctLive(String utterance, String recentContext) throws IOException {
        if (utterance == null || utterance.isBlank()) return utterance;
        StringBuilder user = new StringBuilder();
        if (recentContext != null && !recentContext.isBlank()) {
            user.append("Previous:\n").append(recentContext.trim()).append("\n\n");
        }
        user.append("Fix ASR typos and punctuation only. Output only the corrected subtitle line:\n")
            .append(utterance.trim());
        String reply = sendMessages(SYSTEM_PROMPT,
                List.of(new ChatMessage("user", user.toString())), 128, 0.2).trim();
        return reply.isEmpty() ? utterance : reply;
    }

    @Override
    public String chat(List<ChatMessage> history) throws IOException {
        List<ChatMessage> trimmed = trimHistory(history, 10);
        if (trimmed.isEmpty()) {
            return "";
        }
        return sendMessages(CHAT_SYSTEM_PROMPT, trimmed, 512, 0.7).trim();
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

    private String sendMessages(String systemPrompt, List<ChatMessage> history, int maxTokens, double temperature)
            throws IOException {
        if (endpointUrl.isEmpty()) {
            throw new IOException("API endpoint not configured");
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(endpointUrl).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(6_000);
            conn.setReadTimeout(20_000);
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
            } catch (JSONException error) {
                throw new IOException("Failed to build request JSON", error);
            }
            AiRequestOptions.mergeExtraBody(payload, extraBody);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            String body = stream == null ? "" : AiEndpointProber.readStream(stream);
            if (code < 200 || code >= 300) {
                String summary = AiRequestOptions.redactSecret(summarizeErrorBody(body), apiKey);
                throw new IOException(summary.isEmpty() ? "HTTP " + code : "HTTP " + code + ": " + summary);
            }
            return extractContent(body);
        } finally {
            conn.disconnect();
        }
    }

    static String extractContent(String json) throws IOException {
        try {
            JSONObject obj = new JSONObject(json);
            JSONArray choices = obj.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject message = choices.getJSONObject(0).optJSONObject("message");
                if (message != null) {
                    return message.optString("content", "");
                }
            }
            JSONObject message = obj.optJSONObject("message");
            if (message != null) {
                return message.optString("content", "");
            }
            return "";
        } catch (JSONException error) {
            throw new IOException("Invalid LLM JSON response", error);
        }
    }
}
