package org.offlinecaptions.vosk;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;
import org.offlinecaptions.core.SpeechRecognizer;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.IOException;

public final class VoskSpeechRecognizer implements SpeechRecognizer {
    private final Model model;
    private final Recognizer recognizer;

    private VoskSpeechRecognizer(Model model, Recognizer recognizer) {
        this.model = model;
        this.recognizer = recognizer;
    }

    public static VoskSpeechRecognizer open(Context context, int sampleRate)
            throws IOException, InterruptedException {
        File modelDirectory = ModelAssets.install(context);
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
        Model model = new Model(modelDirectory.getAbsolutePath());
        try {
            return new VoskSpeechRecognizer(model, new Recognizer(model, sampleRate));
        } catch (IOException | RuntimeException | LinkageError error) {
            model.close();
            throw error;
        }
    }

    @Override
    public boolean accept(short[] samples, int count) {
        return recognizer.acceptWaveForm(samples, count);
    }

    @Override
    public String completedText() throws IOException {
        return readText(recognizer.getResult(), "text");
    }

    @Override
    public String partialText() throws IOException {
        return readText(recognizer.getPartialResult(), "partial");
    }

    @Override
    public void close() {
        try {
            recognizer.close();
        } finally {
            model.close();
        }
    }

    private static String readText(String result, String field) throws IOException {
        try {
            return new JSONObject(result).optString(field);
        } catch (JSONException error) {
            throw new IOException("Invalid Vosk recognition result", error);
        }
    }
}
