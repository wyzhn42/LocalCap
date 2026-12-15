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
import com.k2fsa.sherpa.onnx.TonSentenceNnapi;

import org.offlinecaptions.core.TimedSpeechRecognizer;
import org.offlinecaptions.core.SrtWriter;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Drives the selected streaming model and optional sentence-level decoder. */
public final class SherpaSpeechRecognizer implements TimedSpeechRecognizer {
    private static final String EXECUTION_PROVIDER = "cpu";
    private static final String EXECUTION_DEVICE = "CPU";
    public static final String NNAPI_REQUESTED = "NNAPI (unverified)";
    public static final String NNAPI_WITH_CPU = "NNAPI + CPU";
    public static final String CPU_TUNED = "CPU (1ms spin)";
    public static final String CPU_TUNING_FALLBACK = "CPU_TUNING_FALLBACK";
    private static final int MAX_SECONDS = 12;
    private static final double MIN_MEAN_SQUARE = 0.00003;
    private static final Pattern WORD = Pattern.compile("[a-zA-Z]+(?:'[a-zA-Z]+)?");
    private static final Pattern SOUND_CUE = Pattern.compile("^(?:\\s*[\\[(][^\\]\\)]*[\\])])+\\s*$");

    private final OnlineRecognizer online;
    private final Consumer<Throwable> onWhisperFallback;
    private OnlineStream onlineStream;
    private OfflineRecognizer finalizer;
    private final OfflineRecognizerConfig whisperCpuConfig;
    private boolean nnapiRequested;
    private boolean usedNnapi;
    private boolean unverifiedRun;
    private volatile String languageHint;
    private volatile String executionDevice = EXECUTION_DEVICE;
    private final MultilingualSegment multilingual;
    private final int sampleRate;
    private final float[] phrase;
    private float[] normalized = new float[0];
    private int samplesWritten;
    private double squareSum;
    private String cachedPartial;

    private SherpaSpeechRecognizer(Path directory, String engine, int sampleRate, int threads,
                                  boolean tryNnapi, boolean nnapiFp16, String onlineProvider,
                                  String initialExecutionDevice, Consumer<Throwable> onWhisperFallback) {
        this.onWhisperFallback = onWhisperFallback;
        this.sampleRate = sampleRate;
        if (initialExecutionDevice != null) {
            this.executionDevice = initialExecutionDevice;
        }
        boolean autoLanguage = engine.equals("qwen");
        multilingual = autoLanguage ? new MultilingualSegment(sampleRate) : null;
        boolean streamOnly = engine.equals("nemotron");
        whisperCpuConfig = engine.equals("whisper")
                ? whisperConfig(directory, sampleRate, threads, EXECUTION_PROVIDER) : null;
        OfflineRecognizerConfig finalConfig = switch (engine) {
            case "nemotron" -> null;
            case "whisper" -> whisperCpuConfig;
            case "qwen" -> qwenConfig(directory, sampleRate, threads);
            default -> throw new IllegalArgumentException("Unknown speech engine: " + engine);
        };
        phrase = streamOnly || autoLanguage ? null : new float[(MAX_SECONDS + 1) * sampleRate];
        online = autoLanguage ? null : new OnlineRecognizer(null, onlineConfig(directory, sampleRate, streamOnly, threads, onlineProvider));
        OnlineStream stream = null;
        try {
            stream = online == null ? null : online.createStream("");
            if (tryNnapi && whisperCpuConfig != null) {
                finalizer = withWhisperCpuFallback(() -> {
                    TonSentenceNnapi.setFp16(nnapiFp16);
                    OfflineRecognizer accelerated = new OfflineRecognizer(null,
                            whisperConfig(directory, sampleRate, threads, "nnapi"));
                    nnapiRequested = true;
                    executionDevice = NNAPI_REQUESTED;
                    return accelerated;
                }, () -> new OfflineRecognizer(null, whisperCpuConfig), this.onWhisperFallback);
            } else {
                finalizer = finalConfig == null ? null : new OfflineRecognizer(null, finalConfig);
            }
            onlineStream = stream;
        } catch (RuntimeException | LinkageError error) {
            if (stream != null) {
                stream.release();
            }
            if (online != null) online.release();
            throw error;
        }
    }

    public static SherpaSpeechRecognizer open(Path directory, String engine, int sampleRate) {
        return open(directory, engine, sampleRate, availableThreads(), false);
    }

    public static SherpaSpeechRecognizer open(Path directory, String engine, int sampleRate, int threads) {
        return open(directory, engine, sampleRate, threads, false);
    }

    public static SherpaSpeechRecognizer open(Path directory, String engine, int sampleRate, int threads,
                                              boolean tryNnapi) {
        return openWithOptions(directory, engine, sampleRate, threads, tryNnapi, false, null, ignored -> {}, ignored -> {});
    }

    public static SherpaSpeechRecognizer openWithOptions(Path directory, String engine, int sampleRate, int threads,
            boolean tryNnapi, Path nemotronTuningCache, Consumer<String> onProfile,
            Consumer<Throwable> onWhisperFallback) {
        return openWithOptions(directory, engine, sampleRate, threads, tryNnapi, false,
                nemotronTuningCache, onProfile, onWhisperFallback);
    }

    public static SherpaSpeechRecognizer openWithOptions(Path directory, String engine, int sampleRate, int threads,
            boolean tryNnapi, boolean nnapiFp16, Path nemotronTuningCache, Consumer<String> onProfile,
            Consumer<Throwable> onWhisperFallback) {
        int threadCount = Math.max(1, threads);
        if ("nemotron".equals(engine) && nemotronTuningCache != null && threadCount > 1) {
            try (NemotronCpuProfile profile = NemotronCpuProfile.prepare(nemotronTuningCache)) {
                onProfile.accept("nemotron_cpu_1ms_initializing");
                SherpaSpeechRecognizer tuned = new SherpaSpeechRecognizer(directory, engine, sampleRate,
                        threadCount, false, false, profile.provider(), CPU_TUNED, onWhisperFallback);
                onProfile.accept("nemotron_cpu_1ms_initialized");
                return tuned;
            } catch (Exception | LinkageError failure) {
                onProfile.accept("nemotron_cpu_1ms_fallback:" + failure.getClass().getSimpleName());
                return new SherpaSpeechRecognizer(directory, engine, sampleRate, threadCount, false, false,
                        EXECUTION_PROVIDER, CPU_TUNING_FALLBACK, onWhisperFallback);
            }
        }
        return new SherpaSpeechRecognizer(directory, engine, sampleRate, threadCount, tryNnapi, nnapiFp16,
                EXECUTION_PROVIDER, EXECUTION_DEVICE, onWhisperFallback);
    }

    @Override
    public void beginLive() {
        if (multilingual != null) multilingual.beginLive();
    }

    @Override
    public boolean accept(short[] pcm, int count) {
        if (multilingual != null) return multilingual.accept(pcm, count);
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
        if (multilingual != null) return "";
        if (cachedPartial == null) {
            cachedPartial = online.getResult(onlineStream).getText().trim();
        }
        return cachedPartial;
    }

    @Override
    public String completedText() {
        if (multilingual != null) return SrtWriter.sentenceLines(completeMultilingual().text());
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
        if (multilingual != null) return completeMultilingual();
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
        if (multilingual != null) {
            multilingual.reset();
            return;
        }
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

    @Override
    public void setLanguageHint(String language) {
        this.languageHint = language;
    }

    private TimedText completeMultilingual() {
        try {
            MultilingualSegment.Speech speech = multilingual.speech();
            if (speech == null || Thread.currentThread().isInterrupted()) {
                return new TimedText("", Float.NaN, Float.NaN);
            }
            OfflineStream stream = finalizer.createStream();
            try {
                String hint = languageHint;
                if (hint != null && !hint.isEmpty()) {
                    stream.setOption("language", hint);
                }
                stream.acceptWaveform(withTrailingSilence(speech.audio(), sampleRate), sampleRate);
                finalizer.decode(stream);
                String text = finalizer.getResult(stream).getText().trim();
                return new TimedText(usefulMultilingualText(text) ? text : "",
                        speech.firstSeconds(), speech.lastSeconds());
            } finally {
                stream.release();
            }
        } finally {
            multilingual.reset();
        }
    }

    static boolean usefulMultilingualText(String text) {
        String soundCueCheck = text.trim().replace('（', '(').replace('）', ')')
                .replace('【', '[').replace('】', ']');
        return !SOUND_CUE.matcher(soundCueCheck).matches()
                && text.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    private String refine(String partial) {
        if (finalizer == null || samplesWritten < sampleRate / 2 || squareSum / samplesWritten < MIN_MEAN_SQUARE
                || Thread.currentThread().isInterrupted()) {
            return partial;
        }
        float[] audio = Arrays.copyOf(phrase, samplesWritten);
        String refined = nnapiRequested ? withWhisperCpuFallback(() -> {
            TonSentenceNnapi.take();
            String text = whisperText(audio);
            executionDevice = whisperExecutionDevice(TonSentenceNnapi.take());
            usedNnapi |= NNAPI_WITH_CPU.equals(executionDevice);
            unverifiedRun |= NNAPI_REQUESTED.equals(executionDevice);
            return text;
        }, () -> {
            OfflineRecognizer previous = finalizer;
            finalizer = null;
            previous.release();
            finalizer = new OfflineRecognizer(null, whisperCpuConfig);
            nnapiRequested = false;
            executionDevice = EXECUTION_DEVICE;
            return whisperText(audio);
        }, onWhisperFallback) : whisperText(audio);
        return usefulRefinement(refined) ? refined : partial;
    }

    static <T> T withWhisperCpuFallback(Supplier<T> accelerated, Supplier<T> cpu) {
        return withWhisperCpuFallback(accelerated, cpu, ignored -> {});
    }

    static <T> T withWhisperCpuFallback(Supplier<T> accelerated, Supplier<T> cpu,
                                        Consumer<Throwable> onFallback) {
        try {
            return accelerated.get();
        } catch (Exception | LinkageError failure) {
            // A JNI call can throw a checked Exception even if its Java API declares none.
            onFallback.accept(failure);
            return cpu.get();
        }
    }

    private String whisperText(float[] audio) {
        OfflineStream stream = finalizer.createStream();
        try {
            stream.acceptWaveform(withTrailingSilence(audio, sampleRate), sampleRate);
            finalizer.decode(stream);
            return finalizer.getResult(stream).getText().trim();
        } finally {
            stream.release();
        }
    }

    private static float[] withTrailingSilence(float[] audio, int sampleRate) {
        int pad = sampleRate / 4; // 250ms trailing silence prevents final-syllable clipping.
        float[] padded = Arrays.copyOf(audio, audio.length + pad);
        return padded;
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
            if (onlineStream != null) onlineStream.release();
        } finally {
            try {
                if (online != null) online.release();
            } finally {
                if (finalizer != null) {
                    finalizer.release();
                }
            }
        }
    }

    @Override
    public String executionDevice() {
        return executionDevice;
    }

    @Override
    public String exportExecutionDevice() {
        return usedNnapi ? NNAPI_WITH_CPU : unverifiedRun ? NNAPI_REQUESTED : EXECUTION_DEVICE;
    }

    @Override
    public void beginFile() {
        usedNnapi = false;
        unverifiedRun = false;
        languageHint = null;
        reset();
    }

    static String whisperExecutionDevice(int outcome) {
        if ((outcome & TonSentenceNnapi.NNAPI) != 0) return NNAPI_WITH_CPU;
        if ((outcome & TonSentenceNnapi.BOTH_OBSERVED) == TonSentenceNnapi.BOTH_OBSERVED) return EXECUTION_DEVICE;
        return NNAPI_REQUESTED;
    }

    private static OnlineRecognizerConfig onlineConfig(Path directory, int sampleRate, boolean nemotron, int threads,
                                                       String provider) {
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
                new EndpointRule(false, 0, MAX_SECONDS)));
        return config;
    }

    private static OfflineRecognizerConfig whisperConfig(Path directory, int sampleRate, int threads, String provider) {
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

    private static OfflineRecognizerConfig qwenConfig(Path directory, int sampleRate, int threads) {
        OfflineQwen3AsrModelConfig qwen = new OfflineQwen3AsrModelConfig();
        qwen.setConvFrontend(asset(directory, "qwen/conv_frontend.onnx"));
        qwen.setEncoder(asset(directory, "qwen/encoder.int8.onnx"));
        qwen.setDecoder(asset(directory, "qwen/decoder.int8.onnx"));
        qwen.setTokenizer(asset(directory, "qwen/tokenizer"));
        qwen.setMaxNewTokens(128);
        OfflineModelConfig model = new OfflineModelConfig();
        model.setQwen3Asr(qwen);
        model.setProvider(EXECUTION_PROVIDER);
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
        int cores = Runtime.getRuntime().availableProcessors();
        return Math.min(4, Math.max(2, cores / 2));
    }
}
