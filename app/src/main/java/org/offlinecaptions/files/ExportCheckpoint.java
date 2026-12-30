package org.offlinecaptions.files;

import android.net.Uri;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** A committed media timestamp describes the durable SRT byte prefix, and transProgress stores translated cues. */
final class ExportCheckpoint {
    private final AtomicFile state;
    private final AtomicFile transState;
    final Path srt;
    final Path transProgress;
    long nextUs;
    long bytes;
    long lastEndMs;
    long generatedAtMs;
    String executionDevice = "CPU";
    String sourceLangTag = "";
    int cues;
    boolean decoded;
    Uri target;
    Uri translatedTarget;

    ExportCheckpoint(Path directory, int index) throws IOException {
        srt = directory.resolve(index + ".srt");
        transProgress = directory.resolve(index + ".trans.json");
        state = new AtomicFile(directory.resolve(index + ".properties").toFile());
        transState = new AtomicFile(transProgress.toFile());
        if (!state.getBaseFile().exists()) return;
        Properties values = new Properties();
        try (var input = state.openRead()) {
            values.load(input);
        }
        try {
            nextUs = Long.parseLong(values.getProperty("time", "0"));
            bytes = Long.parseLong(values.getProperty("bytes", "0"));
            lastEndMs = Long.parseLong(values.getProperty("end", "0"));
            generatedAtMs = Long.parseLong(values.getProperty("generated", "0"));
            executionDevice = values.getProperty("execution_device", "CPU");
            sourceLangTag = values.getProperty("source_lang", "");
            cues = Integer.parseInt(values.getProperty("cues", "0"));
            decoded = Boolean.parseBoolean(values.getProperty("decoded", "false"));
            String uri = values.getProperty("target");
            if (uri != null) target = Uri.parse(uri);
            String translatedUri = values.getProperty("translated_target");
            if (translatedUri != null) translatedTarget = Uri.parse(translatedUri);
            if (nextUs < 0 || bytes < 0 || lastEndMs < 0 || generatedAtMs < 0 || cues < 0) throw new NumberFormatException();
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid subtitle checkpoint", error);
        }
    }

    void restorePrefix() throws IOException {
        try (FileChannel channel = FileChannel.open(srt, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            if (channel.size() < bytes) throw new IOException("Incomplete subtitle checkpoint");
            channel.truncate(bytes);
        }
    }

    void save() throws IOException {
        if (Files.exists(srt)) {
            try (FileChannel channel = FileChannel.open(srt, StandardOpenOption.WRITE)) {
                channel.force(false);
            }
            bytes = Files.size(srt);
        }
        Properties values = new Properties();
        values.setProperty("time", Long.toString(nextUs));
        values.setProperty("bytes", Long.toString(bytes));
        values.setProperty("end", Long.toString(lastEndMs));
        values.setProperty("generated", Long.toString(generatedAtMs));
        values.setProperty("execution_device", executionDevice);
        if (sourceLangTag != null && !sourceLangTag.isEmpty()) {
            values.setProperty("source_lang", sourceLangTag);
        }
        values.setProperty("cues", Integer.toString(cues));
        values.setProperty("decoded", Boolean.toString(decoded));
        if (target != null) values.setProperty("target", target.toString());
        if (translatedTarget != null) values.setProperty("translated_target", translatedTarget.toString());
        var output = state.startWrite();
        try {
            values.store(output, null);
            state.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            state.failWrite(output);
            throw error;
        }
    }

    List<String> loadTranslatedPrefix() {
        if (!transState.getBaseFile().exists()) {
            return List.of();
        }
        try {
            byte[] data = transState.readFully();
            JSONArray array = new JSONArray(new String(data, StandardCharsets.UTF_8));
            List<String> out = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) {
                if (array.isNull(i)) {
                    return List.of();
                }
                String value = array.optString(i, "");
                if (value.isBlank()) {
                    return List.of();
                }
                out.add(value);
            }
            return out;
        } catch (IOException | JSONException | RuntimeException ignored) {
            return List.of();
        }
    }

    void saveTranslatedPrefix(List<String> completedTexts) throws IOException {
        JSONArray array = new JSONArray();
        for (String line : completedTexts) {
            array.put(line);
        }
        byte[] bytes = array.toString().getBytes(StandardCharsets.UTF_8);
        var output = transState.startWrite();
        try {
            output.write(bytes);
            transState.finishWrite(output);
        } catch (IOException | RuntimeException error) {
            transState.failWrite(output);
            throw error;
        }
    }

    void clearTranslatedPrefix() {
        transState.delete();
    }
}
