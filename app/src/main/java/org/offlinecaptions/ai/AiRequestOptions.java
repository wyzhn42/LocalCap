package org.offlinecaptions.ai;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and applies optional custom HTTP headers, extra JSON body fields,
 * dynamic placeholders, and automatic provider adaptations (e.g. OpenCode session header).
 */
public final class AiRequestOptions {
    static final String OPENCODE_SESSION_HEADER = "x-opencode-session";
    private static final Pattern JSON_KV =
            Pattern.compile("\"([^\"\\\\]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private AiRequestOptions() {}

    public static String newSessionId() {
        return "ses_" + UUID.randomUUID().toString().replace("-", "");
    }

    public static boolean isOpenCodeUrl(String endpointUrl) {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            return false;
        }
        try {
            String host = URI.create(endpointUrl.trim()).getHost();
            if (host == null) {
                return false;
            }
            String lower = host.toLowerCase(Locale.ROOT);
            return lower.equals("opencode.ai") || lower.endsWith(".opencode.ai");
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /**
     * Parses custom headers from either line-based {@code Key: Value} format or a JSON object.
     * Supports placeholders {@code {{session_id}}}, {@code {{request_id}}}, and {@code {{api_key}}}.
     */
    public static Map<String, String> parseHeaders(String rawHeaders, String sessionId,
                                                   String requestId, String apiKey) {
        Map<String, String> result = new LinkedHashMap<>();
        if (rawHeaders == null || rawHeaders.isBlank()) {
            return result;
        }
        String trimmed = rawHeaders.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            Matcher matcher = JSON_KV.matcher(trimmed);
            while (matcher.find()) {
                String key = matcher.group(1).trim();
                String val = unescapeJson(matcher.group(2));
                if (!key.isEmpty()) {
                    result.put(key, expandPlaceholders(val, sessionId, requestId, apiKey));
                }
            }
            return result;
        }
        for (String line : trimmed.replace("\r\n", "\n").split("\n")) {
            String item = line.trim();
            if (item.isEmpty() || item.startsWith("#")) {
                continue;
            }
            int colon = item.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = item.substring(0, colon).trim();
            String val = item.substring(colon + 1).trim();
            if (!key.isEmpty()) {
                result.put(key, expandPlaceholders(val, sessionId, requestId, apiKey));
            }
        }
        return result;
    }

    /**
     * Builds the final HTTP headers for a request, combining default Authorization,
     * automatic OpenCode session routing, and user-defined custom headers.
     */
    public static Map<String, String> resolveHeaders(String endpointUrl, String apiKey,
                                                     String rawCustomHeaders,
                                                     String sessionId, String requestId) {
        String effectiveSession = (sessionId == null || sessionId.isBlank()) ? newSessionId() : sessionId;
        String effectiveRequest = (requestId == null || requestId.isBlank()) ? UUID.randomUUID().toString() : requestId;
        Map<String, String> custom = parseHeaders(rawCustomHeaders, effectiveSession, effectiveRequest, apiKey);

        Map<String, String> resolved = new LinkedHashMap<>();
        boolean hasCustomAuth = containsHeaderIgnoreCase(custom, "Authorization");
        if (!hasCustomAuth && apiKey != null && !apiKey.isBlank()) {
            resolved.put("Authorization", "Bearer " + apiKey.trim());
        }
        if (isOpenCodeUrl(endpointUrl) && !containsHeaderIgnoreCase(custom, OPENCODE_SESSION_HEADER)) {
            resolved.put(OPENCODE_SESSION_HEADER, effectiveSession);
        }
        resolved.putAll(custom);
        return resolved;
    }

    public static boolean isLocalHost(String endpointUrl) {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            return false;
        }
        try {
            String host = URI.create(endpointUrl.trim()).getHost();
            if (host == null) {
                return false;
            }
            String lower = host.toLowerCase(Locale.ROOT);
            if (lower.equals("localhost") || lower.equals("127.0.0.1") || lower.equals("::1")
                    || lower.startsWith("10.") || lower.startsWith("192.168.")) {
                return true;
            }
            if (lower.startsWith("172.")) {
                String[] parts = lower.split("\\.");
                if (parts.length >= 2) {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                }
            }
            return false;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public static void ensureTransportSafe(String endpointUrl, String apiKey) throws IOException {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            return;
        }
        String lower = endpointUrl.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") && apiKey != null && !apiKey.isBlank() && !isLocalHost(endpointUrl)) {
            throw new IOException("Refusing to send API key over unencrypted HTTP to a remote host. Use HTTPS.");
        }
    }

    public static String redactSecret(String text, String apiKey) {
        if (text == null || apiKey == null || apiKey.trim().length() < 6) {
            return text == null ? "" : text;
        }
        return text.replace(apiKey.trim(), "[REDACTED]");
    }

    public static void applyHeaders(HttpURLConnection conn, String endpointUrl, String apiKey,
                                    String rawCustomHeaders, String sessionId) throws IOException {
        ensureTransportSafe(endpointUrl, apiKey);
        conn.setInstanceFollowRedirects(false);
        Map<String, String> headers = resolveHeaders(
                endpointUrl, apiKey, rawCustomHeaders, sessionId, UUID.randomUUID().toString());
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            conn.setRequestProperty(entry.getKey(), entry.getValue());
        }
    }

    public static void mergeExtraBody(JSONObject payload, String rawExtraBody) throws IOException {
        if (rawExtraBody == null || rawExtraBody.isBlank()) {
            return;
        }
        String trimmed = rawExtraBody.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new IOException("Extra request body must be a JSON object");
        }
        try {
            JSONObject extra = new JSONObject(trimmed);
            Iterator<String> keys = extra.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                payload.put(key, extra.get(key));
            }
        } catch (JSONException error) {
            throw new IOException("Invalid extra request body JSON: " + error.getMessage(), error);
        }
    }

    static boolean containsHeaderIgnoreCase(Map<String, String> headers, String target) {
        for (String key : headers.keySet()) {
            if (key.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private static String expandPlaceholders(String value, String sessionId, String requestId, String apiKey) {
        String out = value;
        if (sessionId != null) {
            out = out.replace("{{session_id}}", sessionId);
        }
        if (requestId != null) {
            out = out.replace("{{request_id}}", requestId);
        }
        if (apiKey != null) {
            out = out.replace("{{api_key}}", apiKey.trim());
        }
        return out;
    }

    private static String unescapeJson(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                switch (next) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    default -> sb.append(next);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
