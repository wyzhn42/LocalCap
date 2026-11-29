package org.offlinecaptions.recognition;

import android.content.res.AssetManager;

import com.k2fsa.sherpa.onnx.EndpointConfig;
import com.k2fsa.sherpa.onnx.EndpointRule;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

import org.offlinecaptions.core.SpeechRecognizer;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Streams an initial caption and refines the completed phrase with Whisper. */
public final class TwoPassSpeechRecognizer implements SpeechRecognizer {
    private static final int MAX_SECONDS = 12;
    private static final double MIN_MEAN_SQUARE = 0.00003;
    private static final Pattern WORD = Pattern.compile("[a-zA-Z]+(?:'[a-zA-Z]+)?");
    private static final Pattern SOUND_CUE = Pattern.compile("^(?:\\s*[\\[(][^\\]\\)]*[\\])])+\\s*$");

    private final OnlineRecognizer online;
    private final OnlineStream onlineStream;
    private final OfflineRecognizer whisper;
    private final int sampleRate;
    private final float[] phrase;
    private float[] normalized = new float[0];
    private int samplesWritten;
    private double squareSum;

    private TwoPassSpeechRecognizer(AssetManager assets, int sampleRate) {
        this.sampleRate = sampleRate;
        phrase = new float[(MAX_SECONDS + 1) * sampleRate];
        online = new OnlineRecognizer(assets, onlineConfig(sampleRate));
        OnlineStream stream = null;
        try {
            stream = online.createStream("");
            whisper = new OfflineRecognizer(assets, whisperConfig(sampleRate));
            onlineStream = stream;
        } catch (RuntimeException | LinkageError error) {
            if (stream != null) {
                stream.release();
            }
            online.release();
            throw error;
        }
    }

    public static TwoPassSpeechRecognizer open(AssetManager assets, int sampleRate) {
        return new TwoPassSpeechRecognizer(assets, sampleRate);
    }

    @Override
    public boolean accept(short[] pcm, int count) {
        if (normalized.length != count) {
            normalized = new float[count];
        }
        for (int i = 0; i < count; i++) {
            float sample = pcm[i] / 32768f;
            normalized[i] = sample;
            squareSum += sample * sample;
        }
        System.arraycopy(normalized, 0, phrase, samplesWritten, count);
        samplesWritten += count;
        onlineStream.acceptWaveform(normalized, sampleRate);
        while (online.isReady(onlineStream)) {
            online.decode(onlineStream);
        }
        return online.isEndpoint(onlineStream) || samplesWritten >= MAX_SECONDS * sampleRate;
    }

    @Override
    public String partialText() {
        return online.getResult(onlineStream).getText().trim();
    }

    @Override
    public String completedText() {
        String partial = partialText();
        try {
            if (samplesWritten < sampleRate * 4 / 5 || squareSum / samplesWritten < MIN_MEAN_SQUARE
                    || Thread.currentThread().isInterrupted()) {
                return partial;
            }
            OfflineStream stream = whisper.createStream();
            try {
                stream.acceptWaveform(Arrays.copyOf(phrase, samplesWritten), sampleRate);
                whisper.decode(stream);
                String refined = whisper.getResult(stream).getText().trim();
                return usefulRefinement(refined) ? refined : partial;
            } finally {
                stream.release();
            }
        } finally {
            samplesWritten = 0;
            squareSum = 0;
            online.reset(onlineStream);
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
                whisper.release();
            }
        }
    }

    private static OnlineRecognizerConfig onlineConfig(int sampleRate) {
        OnlineTransducerModelConfig transducer = new OnlineTransducerModelConfig();
        transducer.setEncoder("online/encoder-epoch-99-avg-1.int8.onnx");
        transducer.setDecoder("online/decoder-epoch-99-avg-1.int8.onnx");
        transducer.setJoiner("online/joiner-epoch-99-avg-1.int8.onnx");
        OnlineModelConfig model = new OnlineModelConfig();
        model.setTransducer(transducer);
        model.setTokens("online/tokens.txt");
        model.setNumThreads(1);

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

    private static OfflineRecognizerConfig whisperConfig(int sampleRate) {
        OfflineWhisperModelConfig whisper = new OfflineWhisperModelConfig();
        whisper.setEncoder("whisper/base.en-encoder.int8.onnx");
        whisper.setDecoder("whisper/base.en-decoder.int8.onnx");
        whisper.setLanguage("en");
        whisper.setTask("transcribe");

        OfflineModelConfig model = new OfflineModelConfig();
        model.setWhisper(whisper);
        model.setTokens("whisper/base.en-tokens.txt");
        model.setNumThreads(Math.min(2, Runtime.getRuntime().availableProcessors()));

        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.getFeatConfig().setSampleRate(sampleRate);
        config.setModelConfig(model);
        return config;
    }
}
