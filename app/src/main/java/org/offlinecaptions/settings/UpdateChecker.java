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
 * Checks GitHub Releases for a newer version of LocalCap.
 */
public final class UpdateChecker {
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/wyzhn42/LocalCap/releases/latest";
    private static final String ALL_RELEASES_API =
            "https://api.github.com/repos/wyzhn42/LocalCap/releases?per_page=1";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ts-update-check");
        t.setDaemon(true);
        return t;
    });

    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    private static final Pattern TAG_PATTERN =
            Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"\\\\]+)\"");
    private static final Pattern URL_PATTERN =
            Pattern.compile("\"html_url\"\\s*:\\s*\"(https://github\\.com/wyzhn42/LocalCap/releases/tag/[A-Za-z0-9._-]+)\"");
    private static final Pattern BODY_PATTERN =
            Pattern.compile("\"body\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern PRERELEASE_PATTERN =
            Pattern.compile("\"prerelease\"\\s*:\\s*(true|false)");

    public record ReleaseInfo(String tagName, String htmlUrl, String body, boolean prerelease) {
        public ReleaseInfo(String tagName, String htmlUrl, String body) {
            this(tagName, htmlUrl, body, isPrereleaseTag(tagName));
        }
    }

    public record CheckResult(boolean ok, boolean updateAvailable, String latestTag,
                              String htmlUrl, String notes, boolean prerelease, String error) {
        public CheckResult(boolean ok, boolean updateAvailable, String latestTag,
                           String htmlUrl, String notes, String error) {
            this(ok, updateAvailable, latestTag, htmlUrl, notes, false, error);
        }
    }

    private UpdateChecker() {}

    public static void checkAsync(String currentVersion, Consumer<CheckResult> callback) {
        EXECUTOR.execute(() -> callback.accept(checkBlocking(currentVersion, false)));
    }

    /** Checks only non-prerelease GitHub releases (used silently on every app launch). */
    public static void checkStableAsync(String currentVersion, Consumer<CheckResult> callback) {
        EXECUTOR.execute(() -> callback.accept(checkBlocking(currentVersion, true)));
    }

    public static CheckResult checkBlocking(String currentVersion) {
        return checkBlocking(currentVersion, false);
    }

    public static CheckResult checkBlocking(String currentVersion, boolean stableOnly) {
        try {
            FetchResult res = fetchUrl(LATEST_RELEASE_API);
            if (!stableOnly && res.code() == HttpURLConnection.HTTP_NOT_FOUND) {
                res = fetchUrl(ALL_RELEASES_API);
            }
            if (res.code() < 200 || res.code() >= 300) {
                return new CheckResult(false, false, "", "", "", false, "HTTP " + res.code());
            }
            ReleaseInfo info = parseLatestReleaseJson(res.body());
            if (info == null || info.tagName().isEmpty()) {
                return new CheckResult(false, false, "", "", "", false, "Empty release metadata");
            }
            boolean isPre = info.prerelease() || isPrereleaseTag(info.tagName());
            if (stableOnly && isPre) {
                return new CheckResult(true, false, info.tagName(), info.htmlUrl(), info.body(), true, "");
            }
            boolean newer = isNewerVersion(currentVersion, info.tagName());
            return new CheckResult(true, newer, info.tagName(), info.htmlUrl(), info.body(), isPre, "");
        } catch (IOException | RuntimeException e) {
            String msg = e.getMessage();
            return new CheckResult(false, false, "", "", "", false,
                    msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg);
        }
    }

    private record FetchResult(int code, String body) {}

    private static FetchResult fetchUrl(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "LocalCap");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return new FetchResult(code, "");
            }
            return new FetchResult(code, readStream(conn.getInputStream()));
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
            String candidate = urlMatcher.group(1).trim();
            if (!candidate.contains("..")) {
                url = candidate;
            }
        }
        String body = "";
        Matcher bodyMatcher = BODY_PATTERN.matcher(json);
        if (bodyMatcher.find()) {
            body = unescapeJsonString(bodyMatcher.group(1)).trim();
        }
        Matcher preMatcher = PRERELEASE_PATTERN.matcher(json);
        boolean pre = preMatcher.find() ? Boolean.parseBoolean(preMatcher.group(1)) : isPrereleaseTag(tag);
        return new ReleaseInfo(tag, url, body, pre);
    }

    public static boolean isPrereleaseTag(String version) {
        return parseVersion(version).stage < 3;
    }

    public static boolean isNewerVersion(String currentVersion, String remoteVersion) {
        Version cur = parseVersion(currentVersion);
        Version rem = parseVersion(remoteVersion);
        if (rem.major != cur.major) return rem.major > cur.major;
        if (rem.minor != cur.minor) return rem.minor > cur.minor;
        if (rem.patch != cur.patch) return rem.patch > cur.patch;
        if (rem.stage != cur.stage) return rem.stage > cur.stage;
        return rem.preNumber > cur.preNumber;
    }

    private record Version(int major, int minor, int patch, int stage, int preNumber) {}

    private static final Pattern VERSION_PATTERN = Pattern.compile(
            "^(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:[-.]?(a|alpha|b|beta|rc)(\\d+)?)?",
            Pattern.CASE_INSENSITIVE);

    private static Version parseVersion(String raw) {
        if (raw == null) return new Version(0, 0, 0, 3, 0);
        String cleaned = raw.trim();
        if (cleaned.startsWith("v") || cleaned.startsWith("V")) {
            cleaned = cleaned.substring(1);
        }
        Matcher m = VERSION_PATTERN.matcher(cleaned);
        if (!m.find()) return new Version(0, 0, 0, 3, 0);
        int major = parseIntOrZero(m.group(1));
        int minor = parseIntOrZero(m.group(2));
        int patch = parseIntOrZero(m.group(3));
        String tag = m.group(4);
        int stage;
        int preNum = 0;
        if (tag == null) {
            stage = 3; // final release
        } else {
            String lower = tag.toLowerCase(java.util.Locale.US);
            stage = lower.startsWith("a") ? 0 : lower.startsWith("b") ? 1 : 2;
            preNum = parseIntOrZero(m.group(5));
        }
        return new Version(major, minor, patch, stage, preNum);
    }

    private static int parseIntOrZero(String text) {
        if (text == null || text.isEmpty()) return 0;
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return 0;
        }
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
                    case '/' -> sb.append('/');
                    case 'u' -> {
                        if (i + 4 < raw.length()) {
                            String hex = raw.substring(i + 1, i + 5);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 4;
                            } catch (NumberFormatException ignored) {
                                sb.append("\\u");
                            }
                        } else {
                            sb.append("\\u");
                        }
                    }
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
        int total = 0;
        for (int n; (n = stream.read(buf)) != -1; ) {
            total += n;
            if (total > MAX_RESPONSE_BYTES) {
                throw new IOException("Release metadata exceeded " + MAX_RESPONSE_BYTES + " bytes");
            }
            out.write(buf, 0, n);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
