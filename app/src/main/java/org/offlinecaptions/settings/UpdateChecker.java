package org.offlinecaptions.settings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks GitHub Releases for a newer version of TS Captions.
 */
public final class UpdateChecker {
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/wyzhn42/TonSentence-Subtitle/releases/latest";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ts-update-check");
        t.setDaemon(true);
        return t;
    });

    private static final Pattern TAG_PATTERN =
            Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"\\\\]+)\"");
    private static final Pattern URL_PATTERN =
            Pattern.compile("\"html_url\"\\s*:\\s*\"(https://github\\.com/[^\"]+/releases/tag/[^\"]+)\"");
    private static final Pattern BODY_PATTERN =
            Pattern.compile("\"body\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    public record ReleaseInfo(String tagName, String htmlUrl, String body) {}

    public record CheckResult(boolean ok, boolean updateAvailable, String latestTag,
                              String htmlUrl, String notes, String error) {}

    private UpdateChecker() {}

    public static void checkAsync(String currentVersion, Consumer<CheckResult> callback) {
        EXECUTOR.execute(() -> callback.accept(checkBlocking(currentVersion)));
    }

    public static CheckResult checkBlocking(String currentVersion) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(LATEST_RELEASE_API).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "TS-Captions");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return new CheckResult(false, false, "", "", "", "HTTP " + code);
            }
            String json = readStream(conn.getInputStream());
            ReleaseInfo info = parseLatestReleaseJson(json);
            if (info == null || info.tagName().isEmpty()) {
                return new CheckResult(false, false, "", "", "", "Empty release metadata");
            }
            boolean newer = isNewerVersion(currentVersion, info.tagName());
            return new CheckResult(true, newer, info.tagName(), info.htmlUrl(), info.body(), "");
        } catch (IOException | RuntimeException e) {
            String msg = e.getMessage();
            return new CheckResult(false, false, "", "", "",
                    msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static ReleaseInfo parseLatestReleaseJson(String json) {
        if (json == null) return null;
        Matcher tagMatcher = TAG_PATTERN.matcher(json);
        if (!tagMatcher.find()) return null;
        String tag = tagMatcher.group(1).trim();
        String url = "";
        Matcher urlMatcher = URL_PATTERN.matcher(json);
        if (urlMatcher.find()) {
            url = urlMatcher.group(1).trim();
        }
        String body = "";
        Matcher bodyMatcher = BODY_PATTERN.matcher(json);
        if (bodyMatcher.find()) {
            body = unescapeJsonString(bodyMatcher.group(1)).trim();
        }
        return new ReleaseInfo(tag, url, body);
    }

    public static boolean isNewerVersion(String currentVersion, String remoteVersion) {
        int[] cur = parseSemver(currentVersion);
        int[] rem = parseSemver(remoteVersion);
        int len = Math.max(cur.length, rem.length);
        for (int i = 0; i < len; i++) {
            int c = i < cur.length ? cur[i] : 0;
            int r = i < rem.length ? rem[i] : 0;
            if (r != c) return r > c;
        }
        return false;
    }

    private static int[] parseSemver(String raw) {
        if (raw == null) return new int[0];
        String cleaned = raw.trim();
        if (cleaned.startsWith("v") || cleaned.startsWith("V")) {
            cleaned = cleaned.substring(1);
        }
        int dash = cleaned.indexOf('-');
        if (dash >= 0) cleaned = cleaned.substring(0, dash);
        String[] parts = cleaned.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (NumberFormatException ignored) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static String unescapeJsonString(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(++i);
                switch (next) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> {}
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

    private static String readStream(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        for (int n; (n = stream.read(buf)) != -1; ) {
            out.write(buf, 0, n);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
