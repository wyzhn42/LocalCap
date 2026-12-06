package org.offlinecaptions.recognition.models;

import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;

import java.nio.file.Path;
import java.util.Map;

/** Host-compiled adapter registry. ZIP plugins carry data; the host owns executable code. */
public final class SpeechPluginAdapters {
    @FunctionalInterface
    public interface Adapter {
        TimedSpeechRecognizer open(Path verifiedAssets, int sampleRate, int threads);
    }

    private static final Map<String, Adapter> ADAPTERS = Map.of(
            "nemotron", (assets, rate, threads) ->
                    SherpaSpeechRecognizer.open(assets, "nemotron", rate, threads),
            "whisper", (assets, rate, threads) ->
                    SherpaSpeechRecognizer.open(assets, "whisper", rate, threads),
            "qwen", (assets, rate, threads) ->
                    SherpaSpeechRecognizer.open(assets, "qwen", rate, threads));

    private SpeechPluginAdapters() {}

    public static boolean supports(String engine) {
        return ADAPTERS.containsKey(engine);
    }

    public static TimedSpeechRecognizer open(Path verifiedAssets, ModelPack pack, int sampleRate) {
        return open(verifiedAssets, pack, sampleRate,
                Math.min(2, Runtime.getRuntime().availableProcessors()));
    }

    public static TimedSpeechRecognizer open(Path verifiedAssets, ModelPack pack, int sampleRate, int threads) {
        Adapter adapter = ADAPTERS.get(pack.engine());
        if (adapter == null || pack.kind() != ModelPack.PluginKind.SPEECH_RECOGNITION
                || pack.apiVersion() != 1) {
            throw new IllegalArgumentException("Unsupported speech plugin: " + pack.id());
        }
        return adapter.open(verifiedAssets, sampleRate, threads);
    }
}
