package org.offlinecaptions.recognition.models;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ModelLibrary {
    public static final String DEFAULT_SPEECH_ID = "nemotron-en-v1";
    private static final String BUNDLED_DIRECTORY = "bundled-models";
    private final AssetManager assets;
    private final ModelPackStore store;
    private final Set<String> bundledFiles;

    public record Option(ModelPack pack, boolean bundled, boolean installed) {
        public boolean available() {
            return bundled || installed;
        }
    }

    public ModelLibrary(Context context) {
        assets = context.getAssets();
        store = ModelCatalog.open(context);
        try {
            String[] files = assets.list(BUNDLED_DIRECTORY);
            bundledFiles = files == null ? new HashSet<>() : new HashSet<>(Arrays.asList(files));
        } catch (IOException error) {
            throw new IllegalStateException("Could not list bundled model packs", error);
        }
    }

    public List<Option> options() {
        List<Option> result = new ArrayList<>();
        for (ModelPack pack : store.knownPacks()) {
            result.add(new Option(pack, isBundled(pack), store.isInstalled(pack)));
        }
        return result;
    }

    public ModelPack selected(String requestedId) {
        return selectSpeech(options(), requestedId);
    }

    static ModelPack selectSpeech(List<Option> options, String requestedId) {
        ModelPack firstAvailable = null;
        ModelPack preferred = null;
        for (Option option : options) {
            if (option.available() && option.pack().kind() == ModelPack.PluginKind.SPEECH_RECOGNITION) {
                ModelPack pack = option.pack();
                if (pack.id().equals(requestedId)) {
                    return pack;
                }
                if (pack.id().equals(DEFAULT_SPEECH_ID)) {
                    preferred = pack;
                }
                if (firstAvailable == null) {
                    firstAvailable = pack;
                }
            }
        }
        return preferred == null ? firstAvailable : preferred;
    }

    public ModelPack available(String id) {
        ModelPack pack = store.lookup(id);
        return pack != null && (isBundled(pack) || store.isInstalled(pack)) ? pack : null;
    }

    public ModelPack importArchive(InputStream source, java.util.function.IntConsumer progress) throws IOException {
        return store.importArchive(source, progress);
    }

    public Path prepare(ModelPack pack) throws IOException {
        if (!store.isInstalled(pack)) {
            if (!isBundled(pack)) {
                throw new IOException("Model pack is no longer available: " + pack.id());
            }
            try (InputStream source = assets.open(BUNDLED_DIRECTORY + "/" + filename(pack))) {
                ModelPack imported = store.importArchive(source, ignored -> {});
                if (!pack.equals(imported)) {
                    throw new IOException("Bundled model ID did not match: " + pack.id());
                }
            }
        }
        return store.directory(pack);
    }

    public boolean isBundled(ModelPack pack) {
        return bundledFiles.contains(filename(pack));
    }

    private static String filename(ModelPack pack) {
        return "TonSentence-model-" + pack.id() + ".zip";
    }
}
