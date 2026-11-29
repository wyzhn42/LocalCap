package org.offlinecaptions.recognition.models;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record ModelPack(String id, String engine, String name, List<Asset> assets) {
    public record Asset(String path, long bytes, String sha256) {}

    public ModelPack {
        assets = Collections.unmodifiableList(new ArrayList<>(assets));
    }

    public long bytes() {
        return assets.stream().mapToLong(Asset::bytes).sum();
    }
}
