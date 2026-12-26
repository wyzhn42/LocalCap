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
                if (!key.isEmpty() && !hasHeaderControlChars(key) && !hasHeaderControlChars(val)) {
                    String expanded = expandPlaceholders(val, sessionId, requestId, apiKey);
                    if (!hasHeaderControlChars(expanded)) {
                        result.put(key, expanded);
                    }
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
            if (!key.isEmpty() && !hasHeaderControlChars(key) && !hasHeaderControlChars(val)) {
                String expanded = expandPlaceholders(val, sessionId, requestId, apiKey);
                if (!hasHeaderControlChars(expanded)) {
                    result.put(key, expanded);
                }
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
            return isLocalHostName(URI.create(endpointUrl.trim()).getHost());
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    static boolean isLocalHostName(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String lower = host.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith("[") && lower.endsWith("]")) {
            lower = lower.substring(1, lower.length() - 1);
        }
        if (lower.equals("localhost") || lower.equals("::1") || lower.equals("0:0:0:0:0:0:0:1")) {
            return true;
        }
        int[] octets = parseIpv4(lower);
        if (octets == null) {
            return false;
        }
        return octets[0] == 127
                || octets[0] == 10
                || (octets[0] == 192 && octets[1] == 168)
                || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31);
    }

    private static int[] parseIpv4(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            int value = 0;
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < '0' || c > '9') {
                    return null;
                }
                value = value * 10 + (c - '0');
            }
            if (value > 255) {
                return null;
            }
            octets[i] = value;
        }
        return octets;
    }

    static boolean isSensitiveHeaderName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String lower = name.trim().toLowerCase(Locale.ROOT);
        return lower.equals("authorization")
                || lower.equals("proxy-authorization")
                || lower.contains("key")
                || lower.contains("token")
                || lower.contains("secret")
                || lower.contains("cookie")
                || lower.contains("auth");
    }

    public static void ensureTransportSafe(String endpointUrl, String apiKey) throws IOException {
        ensureTransportSafe(endpointUrl, apiKey, null);
    }

    public static void ensureTransportSafe(String endpointUrl, String apiKey,
                                           Map<String, String> resolvedHeaders) throws IOException {
        if (endpointUrl == null || endpointUrl.isBlank()) {
            return;
        }
        String lower = endpointUrl.trim().toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") || isLocalHost(endpointUrl)) {
            return;
        }
        boolean hasSecret = apiKey != null && !apiKey.isBlank();
        if (!hasSecret && resolvedHeaders != null) {
            for (Map.Entry<String, String> entry : resolvedHeaders.entrySet()) {
                if (isSensitiveHeaderName(entry.getKey())
                        && entry.getValue() != null && !entry.getValue().isBlank()) {
                    hasSecret = true;
                    break;
                }
            }
        }
        if (hasSecret) {
            throw new IOException("Refusing to send API key over unencrypted HTTP to a remote host. Use HTTPS.");
        }
    }

    public static String redactSecret(String text, String apiKey) {
        if (text == null || apiKey == null || apiKey.trim().length() < 6) {
            return text == null ? "" : text;
        }
        return text.replace(apiKey.trim(), "[REDACTED]");
    }

    public static String redactSecrets(String text, String apiKey, String rawCustomHeaders) {
        String redacted = redactSecret(text, apiKey);
        if (redacted.isEmpty() || rawCustomHeaders == null || rawCustomHeaders.isBlank()) {
            return redacted;
        }
        Map<String, String> custom = parseHeaders(rawCustomHeaders, "", "", apiKey);
        for (Map.Entry<String, String> entry : custom.entrySet()) {
            if (!isSensitiveHeaderName(entry.getKey())) {
                continue;
            }
            String value = entry.getValue();
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (trimmed.length() >= 6) {
                redacted = redacted.replace(trimmed, "[REDACTED]");
            }
            int space = trimmed.indexOf(' ');
            if (space > 0) {
                String credential = trimmed.substring(space + 1).trim();
                if (credential.length() >= 6) {
                    redacted = redacted.replace(credential, "[REDACTED]");
                }
            }
        }
        return redacted;
    }

    public static void applyHeaders(HttpURLConnection conn, String endpointUrl, String apiKey,
                                    String rawCustomHeaders, String sessionId) throws IOException {
        Map<String, String> headers = resolveHeaders(
                endpointUrl, apiKey, rawCustomHeaders, sessionId, UUID.randomUUID().toString());
        ensureTransportSafe(endpointUrl, apiKey, headers);
        conn.setInstanceFollowRedirects(false);
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (hasHeaderControlChars(entry.getKey()) || hasHeaderControlChars(entry.getValue())) {
                throw new IOException("Invalid control characters in HTTP header");
            }
            conn.setRequestProperty(entry.getKey(), entry.getValue());
        }
    }

    private static boolean hasHeaderControlChars(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r' || c == '\n' || c == '\0') {
                return true;
            }
        }
        return false;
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
