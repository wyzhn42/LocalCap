package org.offlinecaptions.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.offlinecaptions.core.BatchLineParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Normalizes a user-supplied API URL or bare domain and probes common LLM chat/model endpoints.
 * Also detects whether the model enables reasoning by default and finds a working parameter
 * to disable it for low-latency live captions.
 */
public final class AiEndpointProber {
    public static final String FORMAT_OPENAI = "openai";
    public static final String FORMAT_OLLAMA = "ollama";
    private static final String PROBE_PROMPT = "Reply with only: OK";
    private static final int PROBE_MAX_TOKENS = 64;

    public record ProbeResult(boolean ok, String endpointUrl, String apiFormat,
                              List<String> models, String resolvedModel,
                              ThinkingDisableScheme thinkingScheme, String detail) {
        public ProbeResult(boolean ok, String endpointUrl, String apiFormat,
                           List<String> models, String detail) {
            this(ok, endpointUrl, apiFormat, models, "", ThinkingDisableScheme.NONE, detail);
        }
    }

    private record HttpProbeResponse(int code, String body) {}

    static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    static final int MAX_ERROR_BYTES = 512 * 1024;

    private AiEndpointProber() {}

    public static String normalizeBase(String rawInput) {
        if (rawInput == null) return "";
        String trimmed = rawInput.trim();
        if (trimmed.isEmpty()) return "";
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://")) {
            trimmed = "http://" + trimmed.substring(7);
        } else if (lower.startsWith("https://")) {
            trimmed = "https://" + trimmed.substring(8);
        } else {
            boolean local = AiRequestOptions.isLocalHost("http://" + trimmed);
            trimmed = (local ? "http://" : "https://") + trimmed;
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public static List<String> candidateChatEndpoints(String rawInput) {
        String base = normalizeBase(rawInput);
        if (base.isEmpty()) return List.of();
        Set<String> candidates = new LinkedHashSet<>();
        if (base.endsWith("/chat/completions") || base.endsWith("/api/chat")) {
            candidates.add(base);
            return new ArrayList<>(candidates);
        }
        if (base.endsWith("/v1")) {
            candidates.add(base + "/chat/completions");
            candidates.add(base.substring(0, base.length() - 3) + "/api/chat");
        } else {
            candidates.add(base + "/v1/chat/completions");
            candidates.add(base + "/chat/completions");
            candidates.add(base + "/api/v1/chat/completions");
            candidates.add(base + "/api/chat");
        }
        return new ArrayList<>(candidates);
    }

    public static List<String> candidateModelEndpoints(String rawInput) {
        String base = normalizeBase(rawInput);
        if (base.isEmpty()) return List.of();
        String root = base;
        for (String suffix : new String[] {"/v1/chat/completions", "/api/v1/chat/completions",
                "/chat/completions", "/api/chat", "/v1"}) {
            if (root.endsWith(suffix)) {
                root = root.substring(0, root.length() - suffix.length());
                break;
            }
        }
        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(root + "/v1/models");
        candidates.add(root + "/models");
        candidates.add(root + "/api/tags");
        return new ArrayList<>(candidates);
    }

    public static ProbeResult probe(String rawInput, String apiKey, String modelHint) {
        return probe(rawInput, apiKey, modelHint, "", "");
    }

    public static ProbeResult probe(String rawInput, String apiKey, String modelHint,
                                    String customHeaders, String extraBody) {
        List<String> chatCandidates = candidateChatEndpoints(rawInput);
        if (chatCandidates.isEmpty()) {
            return new ProbeResult(false, "", FORMAT_OPENAI, List.of(), "",
                    ThinkingDisableScheme.NONE, "Empty URL");
        }
        if (extraBody != null && !extraBody.isBlank()) {
            try {
                new JSONObject(extraBody.trim());
            } catch (JSONException error) {
                return new ProbeResult(false, chatCandidates.get(0), FORMAT_OPENAI, List.of(), "",
                        ThinkingDisableScheme.NONE, "Invalid extra request body JSON: " + error.getMessage());
            }
        }
        String sessionId = AiRequestOptions.newSessionId();
        List<String> models = discoverModels(rawInput, apiKey, customHeaders, sessionId);
        String testModel = (modelHint != null && !modelHint.isBlank()) ? modelHint.trim()
                : (!models.isEmpty() ? models.get(0) : "gpt-4o-mini");

        String lastDetail = "No reachable endpoint";
        for (String endpoint : chatCandidates) {
            String format = endpoint.endsWith("/api/chat") ? FORMAT_OLLAMA : FORMAT_OPENAI;
            try {
                HttpProbeResponse baseline = sendChatProbe(endpoint, format, apiKey, testModel,
                        customHeaders, extraBody, ThinkingDisableScheme.NONE, sessionId, 15_000);
                if (baseline.code() == 401 || baseline.code() == 403) {
                    return new ProbeResult(false, endpoint, format, models, testModel,
                            ThinkingDisableScheme.NONE,
                            formatHttpError(baseline.code(), baseline.body(), apiKey, customHeaders));
                }
                if (baseline.code() < 200 || baseline.code() >= 300) {
                    lastDetail = formatHttpError(baseline.code(), baseline.body(), apiKey, customHeaders);
                    continue;
                }
                OnlineLlmCorrector.LlmResponse resp = OnlineLlmCorrector.extractResponse(baseline.body());
                BatchLineParser.CleanResult cleaned = BatchLineParser.stripThinkAndFences(resp.content());
                boolean hadThinkTag = hasThinkTag(resp.content());
                boolean hitLength = "length".equalsIgnoreCase(resp.finishReason());
                boolean isThinking = resp.hasReasoning() || cleaned.unclosedThink() || hadThinkTag
                        || (cleaned.text().isBlank() && hitLength);
                if (ThinkingDisableScheme.hasExplicitThinkingConfig(extraBody)) {
                    return new ProbeResult(true, endpoint, format, models, testModel,
                            ThinkingDisableScheme.CUSTOM, "HTTP " + baseline.code());
                }
                if (!isThinking && !cleaned.text().isBlank()) {
                    return new ProbeResult(true, endpoint, format, models, testModel,
                            ThinkingDisableScheme.NONE, "HTTP " + baseline.code());
                }
                for (ThinkingDisableScheme candidate : ThinkingDisableScheme.candidatesFor(format, testModel)) {
                    try {
                        HttpProbeResponse trial = sendChatProbe(endpoint, format, apiKey, testModel,
                                customHeaders, extraBody, candidate, sessionId, 12_000);
                        if (trial.code() == 401 || trial.code() == 403) {
                            return new ProbeResult(false, endpoint, format, models, testModel,
                                    ThinkingDisableScheme.NONE,
                                    formatHttpError(trial.code(), trial.body(), apiKey, customHeaders));
                        }
                        if (trial.code() < 200 || trial.code() >= 300) {
                            continue;
                        }
                        OnlineLlmCorrector.LlmResponse candResp = OnlineLlmCorrector.extractResponse(trial.body());
                        BatchLineParser.CleanResult candClean = BatchLineParser.stripThinkAndFences(candResp.content());
                        boolean candHadThinkTag = hasThinkTag(candResp.content());
                        if (!candResp.hasReasoning() && !candClean.unclosedThink()
                                && !candHadThinkTag && !candClean.text().isBlank()) {
                            return new ProbeResult(true, endpoint, format, models, testModel,
                                    candidate, "HTTP " + trial.code());
                        }
                    } catch (IOException ignored) {
                        // Try next candidate scheme.
                    }
                }
                return new ProbeResult(true, endpoint, format, models, testModel,
                        ThinkingDisableScheme.UNSUPPORTED, "HTTP " + baseline.code());
            } catch (IOException error) {
                String msg = AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
                lastDetail = error.getClass().getSimpleName() + (msg.isEmpty() ? "" : ": " + msg);
            }
        }
        return new ProbeResult(false, chatCandidates.get(0), FORMAT_OPENAI, models, testModel,
                ThinkingDisableScheme.NONE, lastDetail);
    }

    private static boolean hasThinkTag(String content) {
        return content != null && (content.contains("<think>") || content.contains("</think>"));
    }

    private static String formatHttpError(int code, String body, String apiKey, String customHeaders) {
        String summary = AiRequestOptions.redactSecrets(
                OnlineLlmCorrector.summarizeErrorBody(body), apiKey, customHeaders);
        return summary.isEmpty() ? "HTTP " + code : "HTTP " + code + ": " + summary;
    }

    static List<String> discoverModels(String rawInput, String apiKey, String customHeaders, String sessionId) {
        for (String url : candidateModelEndpoints(rawInput)) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(5000);
                AiRequestOptions.applyHeaders(conn, url, apiKey, customHeaders, sessionId);
                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    String body = readStream(conn.getInputStream());
                    List<String> parsed = parseModelList(body);
                    if (!parsed.isEmpty()) return parsed;
                }
            } catch (IOException ignored) {
                // Probe next models endpoint.
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return List.of();
    }

    private static final java.util.regex.Pattern ID_FIELD =
            java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"\\\\]+)\"");
    private static final java.util.regex.Pattern NAME_FIELD =
            java.util.regex.Pattern.compile("\"name\"\\s*:\\s*\"([^\"\\\\]+)\"");

    static List<String> parseModelList(String json) {
        if (json == null) return List.of();
        String trimmed = json.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return List.of();
        Set<String> out = new LinkedHashSet<>();
        if (trimmed.contains("\"data\"")) {
            var m = ID_FIELD.matcher(trimmed);
            while (m.find() && out.size() < 30) {
                String id = m.group(1);
                if (id != null && !id.isEmpty()) out.add(id);
            }
        }
        if (out.isEmpty() && trimmed.contains("\"models\"")) {
            var m = NAME_FIELD.matcher(trimmed);
            while (m.find() && out.size() < 30) {
                String name = m.group(1);
                if (name != null && !name.isEmpty()) out.add(name);
            }
        }
        return new ArrayList<>(out);
    }

    private static HttpProbeResponse sendChatProbe(String endpoint, String format, String apiKey, String model,
                                                   String customHeaders, String extraBody,
                                                   ThinkingDisableScheme scheme, String sessionId,
                                                   int readTimeoutMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            AiRequestOptions.applyHeaders(conn, endpoint, apiKey, customHeaders, sessionId);
            JSONObject payload = new JSONObject();
            try {
                payload.put("model", model);
                payload.put("stream", false);
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "user").put("content", PROBE_PROMPT));
                payload.put("messages", messages);
                if (FORMAT_OPENAI.equals(format)) {
                    payload.put("max_tokens", PROBE_MAX_TOKENS);
                }
                if (scheme != null) {
                    scheme.applyToPayload(payload);
                }
            } catch (JSONException error) {
                throw new IOException("Failed to build probe JSON: " + error.getMessage(), error);
            }
            AiRequestOptions.mergeExtraBody(payload, extraBody);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            boolean ok = code >= 200 && code < 300;
            InputStream stream = ok ? conn.getInputStream() : conn.getErrorStream();
            String body = stream == null ? "" : readStream(stream, ok ? MAX_RESPONSE_BYTES : MAX_ERROR_BYTES);
            return new HttpProbeResponse(code, body);
        } finally {
            conn.disconnect();
        }
    }

    static String readStream(InputStream stream) throws IOException {
        return readStream(stream, MAX_RESPONSE_BYTES);
    }

    static String readStream(InputStream stream, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        for (int n; (n = stream.read(buf)) != -1; ) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("Response body exceeded " + maxBytes + " bytes");
            }
            out.write(buf, 0, n);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
