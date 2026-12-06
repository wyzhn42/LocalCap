package org.offlinecaptions.recognition.models;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ModelPack(String id, String engine, String name, List<Asset> assets,
                        PluginKind kind, int apiVersion) {
    public record Asset(String path, long bytes, String sha256) {}

    /** A capability is a host API, not code supplied by the ZIP. */
    public enum PluginKind {
        SPEECH_RECOGNITION("speech-recognition");
        private final String wireName;
        PluginKind(String wireName) { this.wireName = wireName; }
        public String wireName() { return wireName; }
    }

    public ModelPack(String id, String engine, String name, List<Asset> assets) {
        this(id, engine, name, assets, PluginKind.SPEECH_RECOGNITION, 1);
    }

    public ModelPack {
        if (kind == null || apiVersion != 1) {
            throw new IllegalArgumentException("Unsupported plugin API");
        }
        assets = Collections.unmodifiableList(new ArrayList<>(assets));
    }

    public long bytes() {
        return assets.stream().mapToLong(Asset::bytes).sum();
    }
}
