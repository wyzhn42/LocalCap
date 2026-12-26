package org.offlinecaptions.ai;

import org.json.JSONArray;
import org.json.JSONObject;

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
 */
public final class AiEndpointProber {
    public static final String FORMAT_OPENAI = "openai";
    public static final String FORMAT_OLLAMA = "ollama";

    public record ProbeResult(boolean ok, String endpointUrl, String apiFormat,
                              List<String> models, String detail) {}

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
            return new ProbeResult(false, "", FORMAT_OPENAI, List.of(), "Empty URL");
        }
        String sessionId = AiRequestOptions.newSessionId();
        List<String> models = discoverModels(rawInput, apiKey, customHeaders, sessionId);
        String testModel = (modelHint != null && !modelHint.isBlank()) ? modelHint.trim()
                : (!models.isEmpty() ? models.get(0) : "gpt-4o-mini");

        String lastDetail = "No reachable endpoint";
        for (String endpoint : chatCandidates) {
            String format = endpoint.endsWith("/api/chat") ? FORMAT_OLLAMA : FORMAT_OPENAI;
            try {
                int code = testChatEndpoint(endpoint, format, apiKey, testModel, customHeaders, extraBody, sessionId);
                if ((code >= 200 && code < 300) || code == 400 || code == 422) {
                    return new ProbeResult(true, endpoint, format, models, "HTTP " + code);
                }
                if (code == 401 || code == 403) {
                    return new ProbeResult(false, endpoint, format, models, "Auth error HTTP " + code);
                }
                lastDetail = "HTTP " + code;
            } catch (IOException error) {
                lastDetail = error.getClass().getSimpleName() + ": "
                        + AiRequestOptions.redactSecrets(error.getMessage(), apiKey, customHeaders);
            }
        }
        return new ProbeResult(false, chatCandidates.get(0), FORMAT_OPENAI, models, lastDetail);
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

    private static int testChatEndpoint(String endpoint, String format, String apiKey, String model,
                                        String customHeaders, String extraBody, String sessionId)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(8000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            AiRequestOptions.applyHeaders(conn, endpoint, apiKey, customHeaders, sessionId);
            JSONObject payload = new JSONObject();
            try {
                payload.put("model", model);
                payload.put("stream", false);
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "user").put("content", "hi"));
                payload.put("messages", messages);
                if (FORMAT_OPENAI.equals(format)) {
                    payload.put("max_tokens", 1);
                }
            } catch (Exception ignored) {}
            AiRequestOptions.mergeExtraBody(payload, extraBody);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            return conn.getResponseCode();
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
