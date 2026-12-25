package org.offlinecaptions.files;

import android.net.Uri;
import android.util.AtomicFile;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

/** A committed media timestamp describes exactly the durable SRT byte prefix. */
final class ExportCheckpoint {
    private final AtomicFile state;
    final Path srt;
    long nextUs;
    long bytes;
    long lastEndMs;
    long generatedAtMs;
    String executionDevice = "CPU";
    int cues;
    boolean decoded;
    Uri target;
    Uri translatedTarget;

    ExportCheckpoint(Path directory, int index) throws IOException {
        srt = directory.resolve(index + ".srt");
        state = new AtomicFile(directory.resolve(index + ".properties").toFile());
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
}
