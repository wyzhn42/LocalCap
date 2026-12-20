package org.offlinecaptions.recognition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Sherpa reads this session-options file while constructing the ONNX Runtime sessions. */
final class NemotronCpuProfile implements AutoCloseable {
    private static final byte[] CONFIG = (
            "SessionConfig.session.intra_op.allow_spinning=0\n" +
            "SessionConfig.session.inter_op.allow_spinning=0\n")
            .getBytes(StandardCharsets.US_ASCII);
    private final Path file;

    private NemotronCpuProfile(Path file) {
        this.file = file;
    }

    static NemotronCpuProfile prepare(Path cacheDirectory) throws IOException {
        Path temp = Files.createTempFile(cacheDirectory, "nemotron-cpu-", ".conf");
        NemotronCpuProfile profile = new NemotronCpuProfile(temp);
        try {
            Files.write(temp, CONFIG);
            return profile;
        } catch (IOException | RuntimeException error) {
            profile.close();
            throw error;
        }
    }

    String provider() {
        return "cpu:" + file.toAbsolutePath();
    }

    @Override
    public void close() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | RuntimeException ignored) {
            // The file contains only the public tuning parameter. It is kept in the app cache.
        }
    }
}
