package org.offlinecaptions.recognition;

import com.k2fsa.sherpa.onnx.EndpointConfig;
import com.k2fsa.sherpa.onnx.EndpointRule;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import java.nio.file.Path;

/** Builds Sherpa-ONNX recognizer configurations for each supported speech engine. */
final class SherpaEngineConfigs {
    private SherpaEngineConfigs() {}

    static OnlineRecognizerConfig online(Path directory, int sampleRate, boolean nemotron, int threads,
                                         String provider, int maxSeconds) {
        OnlineTransducerModelConfig transducer = new OnlineTransducerModelConfig();
        String suffix = nemotron ? ".int8.onnx" : "-epoch-99-avg-1.int8.onnx";
        Path models = directory.resolve(nemotron ? "nemotron" : "online");
        transducer.setEncoder(asset(models, "encoder" + suffix));
        transducer.setDecoder(asset(models, "decoder" + suffix));
        transducer.setJoiner(asset(models, "joiner" + suffix));

        OnlineModelConfig model = new OnlineModelConfig();
        model.setTransducer(transducer);
        model.setTokens(asset(models, "tokens.txt"));
        model.setProvider(provider);
        model.setNumThreads(nemotron ? threads : 1);

        OnlineRecognizerConfig config = new OnlineRecognizerConfig();
        config.getFeatConfig().setSampleRate(sampleRate);
        config.getFeatConfig().setFeatureDim(80);
        config.setModelConfig(model);
        config.setEnableEndpoint(true);
        config.setEndpointConfig(new EndpointConfig(
                new EndpointRule(false, 2.0f, 0),
                new EndpointRule(true, 0.85f, 0),
                new EndpointRule(false, 0, maxSeconds)));
        return config;
    }

    static OfflineRecognizerConfig whisper(Path directory, int sampleRate, int threads, String provider) {
        OfflineWhisperModelConfig whisper = new OfflineWhisperModelConfig();
        whisper.setEncoder(asset(directory, "whisper/base.en-encoder.int8.onnx"));
        whisper.setDecoder(asset(directory, "whisper/base.en-decoder.int8.onnx"));
        whisper.setLanguage("en");
        whisper.setTask("transcribe");

        OfflineModelConfig model = new OfflineModelConfig();
        model.setWhisper(whisper);
        model.setTokens(asset(directory, "whisper/base.en-tokens.txt"));
        model.setProvider(provider);
        model.setNumThreads(threads);

        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.getFeatConfig().setSampleRate(sampleRate);
        config.setModelConfig(model);
        return config;
    }

    static OfflineRecognizerConfig qwen(Path directory, int sampleRate, int threads, String provider) {
        OfflineQwen3AsrModelConfig qwen = new OfflineQwen3AsrModelConfig();
        qwen.setConvFrontend(asset(directory, "qwen/conv_frontend.onnx"));
        qwen.setEncoder(asset(directory, "qwen/encoder.int8.onnx"));
        qwen.setDecoder(asset(directory, "qwen/decoder.int8.onnx"));
        qwen.setTokenizer(asset(directory, "qwen/tokenizer"));
        qwen.setMaxNewTokens(128);

        OfflineModelConfig model = new OfflineModelConfig();
        model.setQwen3Asr(qwen);
        model.setProvider(provider);
        model.setNumThreads(threads);

        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.getFeatConfig().setSampleRate(sampleRate);
        config.getFeatConfig().setFeatureDim(128);
        config.setModelConfig(model);
        return config;
    }

    private static String asset(Path directory, String name) {
        return directory.resolve(name).toString();
    }
}
