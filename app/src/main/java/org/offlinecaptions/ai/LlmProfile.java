package org.offlinecaptions.ai;

import org.offlinecaptions.recognition.models.LocalLlmCorrector;

import java.net.URI;
import java.util.Locale;
import java.util.UUID;

/** Immutable representation of a saved language model entry (local plugin or online API). */
public record LlmProfile(
        String id,
        Kind kind,
        String name,
        String localPluginId,
        String baseUrl,
        String model,
        String extraBody,
        String thinkingSchemeId,
        String verifiedHash
) {
    public enum Kind {
        LOCAL("local"),
        ONLINE("online");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public static Kind fromId(String value) {
            return LOCAL.id.equals(value) ? LOCAL : ONLINE;
        }
    }

    public static final String LOCAL_QWEN3_ID = "local:" + LocalLlmCorrector.QWEN3_LLM_ID;
    private static final String DEFAULT_ONLINE_MODEL = "gpt-4o-mini";

    public LlmProfile {
        id = id == null ? "" : id.trim();
        kind = kind == null ? Kind.ONLINE : kind;
        name = name == null ? "" : name.trim();
        localPluginId = localPluginId == null ? "" : localPluginId.trim();
        baseUrl = baseUrl == null ? "" : baseUrl.trim();
        model = model == null ? "" : model.trim();
        extraBody = extraBody == null ? "" : extraBody.trim();
        thinkingSchemeId = thinkingSchemeId == null ? "" : thinkingSchemeId.trim();
        verifiedHash = verifiedHash == null ? "" : verifiedHash.trim();
    }

    public static LlmProfile localQwen3() {
        return new LlmProfile(LOCAL_QWEN3_ID, Kind.LOCAL, "",
                LocalLlmCorrector.QWEN3_LLM_ID, "", "", "", "", "");
    }

    public static LlmProfile online(String id, String name, String baseUrl, String model,
                                    String extraBody, String thinkingSchemeId, String verifiedHash) {
        return new LlmProfile(id, Kind.ONLINE, name, "",
                baseUrl, model, extraBody, thinkingSchemeId, verifiedHash);
    }

    public static String newOnlineId() {
        return "online:" + UUID.randomUUID();
    }

    public boolean isLocal() {
        return kind == Kind.LOCAL;
    }

    public boolean isOnline() {
        return kind == Kind.ONLINE;
    }

    public String resolvedModel() {
        return model.isEmpty() ? DEFAULT_ONLINE_MODEL : model;
    }

    public String displayTitle(String localQwenLabel) {
        if (!name.isEmpty()) {
            return name;
        }
        if (isLocal()) {
            return (localQwenLabel == null || localQwenLabel.isEmpty()) ? localPluginId : localQwenLabel;
        }
        if (!model.isEmpty()) {
            return model;
        }
        String host = hostSummary(baseUrl);
        return host.isEmpty() ? DEFAULT_ONLINE_MODEL : host;
    }

    public String onlineSubtitle() {
        String host = hostSummary(baseUrl);
        return host.isEmpty() ? resolvedModel() : host;
    }

    public static String hostSummary(String url) {
        if (url == null) {
            return "";
        }
        String trimmed = url.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String candidate = trimmed.contains("://") ? trimmed : ("https://" + trimmed);
        try {
            URI uri = URI.create(candidate);
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return "";
            }
            int port = uri.getPort();
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            boolean defaultPort = ("http".equals(scheme) && port == 80)
                    || ("https".equals(scheme) && port == 443);
            if (port > 0 && !defaultPort) {
                return host + ":" + port;
            }
            return host;
        } catch (IllegalArgumentException ignored) {
            return "";
        }
    }
}
