package org.offlinecaptions.recognition.models;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ModelPack(String id, String engine, String name, List<Asset> assets,
                        PluginKind kind, int apiVersion, String version) {
    public static final String LEGACY_VERSION = "1.0.0";
    private static final String VERSION_PATTERN = "(?:0|[1-9][0-9]{0,8})\\.(?:0|[1-9][0-9]{0,8})\\.(?:0|[1-9][0-9]{0,8})";
    public record Asset(String path, long bytes, String sha256) {}

    /** A capability is a host API, not code supplied by the ZIP. */
    public enum PluginKind {
        SPEECH_RECOGNITION("speech-recognition"),
        LLM_POST_PROCESS("llm-post-process");
        private final String wireName;
        PluginKind(String wireName) { this.wireName = wireName; }
        public String wireName() { return wireName; }
    }

    public ModelPack(String id, String engine, String name, List<Asset> assets) {
        this(id, engine, name, assets, PluginKind.SPEECH_RECOGNITION, 1, LEGACY_VERSION);
    }

    public ModelPack {
        if (kind == null || apiVersion != 1) {
            throw new IllegalArgumentException("Unsupported plugin API");
        }
        if (id == null || !id.matches("[a-z0-9][a-z0-9-]{0,62}")
                || version == null || !version.matches(VERSION_PATTERN)) {
            throw new IllegalArgumentException("Invalid plugin ID or version");
        }
        assets = Collections.unmodifiableList(new ArrayList<>(assets));
    }

    public boolean acceptsLegacyVersion() {
        return LEGACY_VERSION.equals(version);
    }

    public long bytes() {
        return assets.stream().mapToLong(Asset::bytes).sum();
    }
}
