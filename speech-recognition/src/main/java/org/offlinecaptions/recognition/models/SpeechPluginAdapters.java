package org.offlinecaptions.recognition.models;

import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;

import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

/** Host-compiled adapter registry. ZIP plugins carry data; the host owns executable code. */
public final class SpeechPluginAdapters {
    @FunctionalInterface
    public interface Adapter {
        TimedSpeechRecognizer open(Path verifiedAssets, int sampleRate, int threads, boolean tryNnapi);
    }

    private static final Map<String, Adapter> ADAPTERS = Map.of(
            "nemotron", (assets, rate, threads, tryNnapi) ->
                    SherpaSpeechRecognizer.open(assets, "nemotron", rate, threads),
            "whisper", (assets, rate, threads, tryNnapi) ->
                    SherpaSpeechRecognizer.open(assets, "whisper", rate, threads, tryNnapi),
            "qwen", (assets, rate, threads, tryNnapi) ->
                    SherpaSpeechRecognizer.open(assets, "qwen", rate, threads));

    private SpeechPluginAdapters() {}

    public static boolean supports(String engine) {
        return ADAPTERS.containsKey(engine);
    }

    public static TimedSpeechRecognizer open(Path verifiedAssets, ModelPack pack, int sampleRate) {
        int cores = Runtime.getRuntime().availableProcessors();
        return open(verifiedAssets, pack, sampleRate, Math.min(4, Math.max(2, cores / 2)));
    }

    public static TimedSpeechRecognizer open(Path verifiedAssets, ModelPack pack, int sampleRate, int threads) {
        return open(verifiedAssets, pack, sampleRate, threads, false);
    }

    public static boolean supportsNnapi(String engine) {
        return "whisper".equals(engine);
    }

    public static TimedSpeechRecognizer open(Path verifiedAssets, ModelPack pack, int sampleRate, int threads,
                                              boolean tryNnapi) {
        return adapter(pack).open(verifiedAssets, sampleRate, threads, tryNnapi && supportsNnapi(pack.engine()));
    }

    /** Runtime options are supplied by the host; they are not part of the plugin manifest. */
    public static TimedSpeechRecognizer openWithOptions(Path verifiedAssets, ModelPack pack, int sampleRate, int threads,
            boolean tryNnapi, Path nemotronTuningCache, Consumer<String> onProfile,
            Consumer<Throwable> onWhisperFallback) {
        return openWithOptions(verifiedAssets, pack, sampleRate, threads, tryNnapi, false,
                nemotronTuningCache, onProfile, onWhisperFallback);
    }

    /** Runtime options are supplied by the host; they are not part of the plugin manifest. */
    public static TimedSpeechRecognizer openWithOptions(Path verifiedAssets, ModelPack pack, int sampleRate, int threads,
            boolean tryNnapi, boolean nnapiFp16, Path nemotronTuningCache, Consumer<String> onProfile,
            Consumer<Throwable> onWhisperFallback) {
        adapter(pack);
        return SherpaSpeechRecognizer.openWithOptions(verifiedAssets, pack.engine(), sampleRate, threads,
                tryNnapi && supportsNnapi(pack.engine()), nnapiFp16, nemotronTuningCache, onProfile, onWhisperFallback);
    }

    private static Adapter adapter(ModelPack pack) {
        Adapter adapter = ADAPTERS.get(pack.engine());
        if (adapter == null || pack.kind() != ModelPack.PluginKind.SPEECH_RECOGNITION
                || pack.apiVersion() != 1) {
            throw new IllegalArgumentException("Unsupported speech plugin: " + pack.id());
        }
        return adapter;
    }
}
