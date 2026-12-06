package org.offlinecaptions.recognition;

import com.k2fsa.sherpa.onnx.EndpointConfig;
import com.k2fsa.sherpa.onnx.EndpointRule;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizerResult;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import org.offlinecaptions.core.TimedSpeechRecognizer;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Drives the selected streaming model and optional sentence-level decoder. */
public final class SherpaSpeechRecognizer implements TimedSpeechRecognizer {
    private static final int MAX_SECONDS = 12;
    private static final double MIN_MEAN_SQUARE = 0.00003;
    private static final Pattern WORD = Pattern.compile("[a-zA-Z]+(?:'[a-zA-Z]+)?");
    private static final Pattern SOUND_CUE = Pattern.compile("^(?:\\s*[\\[(][^\\]\\)]*[\\])])+\\s*$");

    private final OnlineRecognizer online;
    private OnlineStream onlineStream;
    private final OfflineRecognizer finalizer;
    private final boolean promptEnglish;
    private final int sampleRate;
    private final float[] phrase;
    private float[] normalized = new float[0];
    private int samplesWritten;
    private double squareSum;
    private String cachedPartial;

    private SherpaSpeechRecognizer(Path directory, String engine, int sampleRate, int threads) {
        this.sampleRate = sampleRate;
        promptEnglish = engine.equals("qwen");
        boolean streamOnly = engine.equals("nemotron");
        OfflineRecognizerConfig finalConfig = switch (engine) {
            case "nemotron" -> null;
            case "whisper" -> whisperConfig(directory, sampleRate, threads);
            case "qwen" -> qwenConfig(directory, sampleRate, threads);
            default -> throw new IllegalArgumentException("Unknown speech engine: " + engine);
        };
        phrase = streamOnly ? null : new float[(MAX_SECONDS + 1) * sampleRate];
        online = new OnlineRecognizer(null, onlineConfig(directory, sampleRate, streamOnly, threads));
        OnlineStream stream = null;
        try {
            stream = online.createStream("");
            finalizer = finalConfig == null ? null : new OfflineRecognizer(null, finalConfig);
            onlineStream = stream;
        } catch (RuntimeException | LinkageError error) {
            if (stream != null) {
                stream.release();
            }
            online.release();
            throw error;
        }
    }

    public static SherpaSpeechRecognizer open(Path directory, String engine, int sampleRate) {
        return new SherpaSpeechRecognizer(directory, engine, sampleRate, availableThreads());
    }

    public static SherpaSpeechRecognizer open(Path directory, String engine, int sampleRate, int threads) {
        return new SherpaSpeechRecognizer(directory, engine, sampleRate, Math.max(1, threads));
    }

    @Override
    public boolean accept(short[] pcm, int count) {
        if (normalized.length != count) {
            normalized = new float[count];
        }
        for (int i = 0; i < count; i++) {
            float sample = pcm[i] / 32768f;
            normalized[i] = sample;
            if (phrase != null) {
                squareSum += sample * sample;
            }
        }
        if (phrase != null) {
            System.arraycopy(normalized, 0, phrase, samplesWritten, count);
        }
        samplesWritten += count;
        onlineStream.acceptWaveform(normalized, sampleRate);
        boolean decoded = decodeReady();
        return (decoded && online.isEndpoint(onlineStream)) || samplesWritten >= MAX_SECONDS * sampleRate;
    }

    private boolean decodeReady() {
        boolean decoded = false;
        while (online.isReady(onlineStream)) {
            online.decode(onlineStream);
            cachedPartial = null;
            decoded = true;
        }
        return decoded;
    }

    @Override
    public String partialText() {
        if (cachedPartial == null) {
            cachedPartial = online.getResult(onlineStream).getText().trim();
        }
        return cachedPartial;
    }

    @Override
    public String completedText() {
        try {
            return refine(partialText());
        } finally {
            clearPhrase();
            online.reset(onlineStream);
        }
    }

    /** Finalizes a file segment and starts a stream with a fresh timestamp origin. */
    @Override
    public TimedText completeFileSegment() {
        if (samplesWritten == 0) {
            return new TimedText("", Float.NaN, Float.NaN);
        }
        try {
            // Give the streaming encoder enough frames to consume a short trailing chunk.
            onlineStream.acceptWaveform(new float[sampleRate], sampleRate);
            onlineStream.inputFinished();
            decodeReady();
            OnlineRecognizerResult result = online.getResult(onlineStream);
            float[] timestamps = result.getTimestamps();
            return new TimedText(refine(result.getText().trim()),
                    timestamps.length == 0 ? Float.NaN : timestamps[0],
                    timestamps.length == 0 ? Float.NaN : timestamps[timestamps.length - 1],
                    result.getTokens(), timestamps);
        } finally {
            reset();
        }
    }

    @Override
    public void reset() {
        OnlineStream next = online.createStream("");
        onlineStream.release();
        onlineStream = next;
        clearPhrase();
    }

    private void clearPhrase() {
        samplesWritten = 0;
        squareSum = 0;
        cachedPartial = null;
    }

    private String refine(String partial) {
        if (finalizer == null || samplesWritten < sampleRate * 4 / 5 || squareSum / samplesWritten < MIN_MEAN_SQUARE
                || Thread.currentThread().isInterrupted()) {
            return partial;
        }
        OfflineStream stream = finalizer.createStream();
        try {
            if (promptEnglish) {
                stream.setOption("language", "English");
            }
            stream.acceptWaveform(Arrays.copyOf(phrase, samplesWritten), sampleRate);
            finalizer.decode(stream);
            String refined = finalizer.getResult(stream).getText().trim();
            return usefulRefinement(refined) ? refined : partial;
        } finally {
            stream.release();
        }
    }

    static boolean usefulRefinement(String text) {
        if (SOUND_CUE.matcher(text).matches()) {
            return false;
        }
        Matcher words = WORD.matcher(text);
        String previous = "";
        int repeats = 0;
        while (words.find()) {
            String word = words.group().toLowerCase(Locale.ROOT);
            repeats = word.equals(previous) ? repeats + 1 : 1;
            if (repeats >= 4) {
                return false;
            }
            previous = word;
        }
        return !previous.isEmpty();
    }

    @Override
    public void close() {
        try {
            onlineStream.release();
        } finally {
            try {
                online.release();
            } finally {
                if (finalizer != null) {
                    finalizer.release();
                }
            }
        }
    }

    private static OnlineRecognizerConfig onlineConfig(Path directory, int sampleRate, boolean nemotron, int threads) {
        OnlineTransducerModelConfig transducer = new OnlineTransducerModelConfig();
        String suffix = nemotron ? ".int8.onnx" : "-epoch-99-avg-1.int8.onnx";
        Path models = directory.resolve(nemotron ? "nemotron" : "online");
        transducer.setEncoder(asset(models, "encoder" + suffix));
        transducer.setDecoder(asset(models, "decoder" + suffix));
        transducer.setJoiner(asset(models, "joiner" + suffix));
        OnlineModelConfig model = new OnlineModelConfig();
        model.setTransducer(transducer);
        model.setTokens(asset(models, "tokens.txt"));
        model.setNumThreads(nemotron ? threads : 1);

        OnlineRecognizerConfig config = new OnlineRecognizerConfig();
        config.getFeatConfig().setSampleRate(sampleRate);
        config.getFeatConfig().setFeatureDim(80);
        config.setModelConfig(model);
        config.setEnableEndpoint(true);
        config.setEndpointConfig(new EndpointConfig(
                new EndpointRule(false, 2.4f, 0),
                new EndpointRule(true, 1.25f, 0),
                new EndpointRule(false, 0, MAX_SECONDS)));
        return config;
    }

    private static OfflineRecognizerConfig whisperConfig(Path directory, int sampleRate, int threads) {
        OfflineWhisperModelConfig whisper = new OfflineWhisperModelConfig();
        whisper.setEncoder(asset(directory, "whisper/base.en-encoder.int8.onnx"));
        whisper.setDecoder(asset(directory, "whisper/base.en-decoder.int8.onnx"));
        whisper.setLanguage("en");
        whisper.setTask("transcribe");

        OfflineModelConfig model = new OfflineModelConfig();
        model.setWhisper(whisper);
        model.setTokens(asset(directory, "whisper/base.en-tokens.txt"));
        model.setNumThreads(threads);

        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.getFeatConfig().setSampleRate(sampleRate);
        config.setModelConfig(model);
        return config;
    }

    private static OfflineRecognizerConfig qwenConfig(Path directory, int sampleRate, int threads) {
        OfflineQwen3AsrModelConfig qwen = new OfflineQwen3AsrModelConfig();
        qwen.setConvFrontend(asset(directory, "qwen/conv_frontend.onnx"));
        qwen.setEncoder(asset(directory, "qwen/encoder.int8.onnx"));
        qwen.setDecoder(asset(directory, "qwen/decoder.int8.onnx"));
        qwen.setTokenizer(asset(directory, "qwen/tokenizer"));
        qwen.setMaxNewTokens(128);
        OfflineModelConfig model = new OfflineModelConfig();
        model.setQwen3Asr(qwen);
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

    private static int availableThreads() {
        return Math.min(2, Runtime.getRuntime().availableProcessors());
    }
}
