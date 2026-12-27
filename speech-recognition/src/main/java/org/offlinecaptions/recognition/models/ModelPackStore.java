package org.offlinecaptions.recognition.models;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class ModelPackStore {
    private static final String MARKER = "tonsentence-model.txt";
    private static final String MANIFEST = "tonsentence-plugin.properties";
    private static final String LICENSE = "MODEL-LICENSE.txt";
    private static final String NOTICE = "NOTICE.txt";
    private static final int LICENSE_LIMIT = 128 * 1024;
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final java.util.concurrent.ConcurrentHashMap<Path, Object> ROOT_LOCKS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final Path root;
    private final Path normalizedRoot;
    private final Map<String, ModelPack> catalog = new LinkedHashMap<>();

    public enum ImportProblem { INVALID_PACKAGE, NOT_ENOUGH_SPACE }

    public static final class ImportException extends IOException {
        public final ImportProblem problem;

        ImportException(ImportProblem problem) {
            super(problem.name());
            this.problem = problem;
        }
    }

    public ModelPackStore(Path root, Collection<ModelPack> catalog) {
        this.root = root;
        this.normalizedRoot = root.toAbsolutePath().normalize();
        for (ModelPack pack : catalog) {
            if (this.catalog.putIfAbsent(pack.id(), pack) != null) {
                throw new IllegalArgumentException("Duplicate plugin ID: " + pack.id());
            }
        }
    }

    public ModelPack lookup(String id) {
        return catalog.get(id);
    }

    public Collection<ModelPack> knownPacks() {
        return Collections.unmodifiableCollection(catalog.values());
    }

    public List<ModelPack> installed() {
        List<ModelPack> result = new ArrayList<>();
        for (ModelPack pack : catalog.values()) {
            if (isInstalled(pack)) {
                result.add(pack);
            }
        }
        return Collections.unmodifiableList(result);
    }

    public Path directory(ModelPack pack) {
        return root.resolve(pack.acceptsLegacyVersion() ? pack.id() : pack.id() + "@" + pack.version());
    }

    public boolean isInstalled(ModelPack pack) {
        Path directory = directory(pack);
        if (!Files.isDirectory(directory)) {
            return false;
        }
        try {
            for (ModelPack.Asset asset : pack.assets()) {
                Path file = directory.resolve(asset.path());
                if (!Files.isRegularFile(file) || Files.size(file) != asset.bytes()) {
                    return false;
                }
            }
            return true;
        } catch (IOException error) {
            return false;
        }
    }

    public ModelPack importArchive(InputStream input, IntConsumer progress) throws IOException {
        Object lock = ROOT_LOCKS.computeIfAbsent(normalizedRoot, ignored -> new Object());
        synchronized (lock) {
            try (ZipInputStream archive = new ZipInputStream(new BufferedInputStream(input))) {
                ZipEntry metadata = archive.getNextEntry();
                if (metadata == null || !MARKER.equals(metadata.getName()) || metadata.isDirectory()) {
                    throw invalid();
                }
                ModelPack pack = lookup(readId(archive));
                if (pack == null) {
                    throw invalid();
                }
                Files.createDirectories(root);
                cleanupStaleStagingDirectories(root);
                if (isInstalled(pack)) {
                    // Still verify the provided archive: a matching ID alone does not prove its version.
                    extract(archive, pack, null, progress);
                    progress.accept(100);
                    return pack;
                }
                if (root.toFile().getUsableSpace() < pack.bytes()) {
                    throw new ImportException(ImportProblem.NOT_ENOUGH_SPACE);
                }
                Path staging = Files.createTempDirectory(root, ".importing-");
                try {
                    extract(archive, pack, staging, progress);
                    checkInterrupted();
                    Path installed = directory(pack);
                    // Only an incomplete directory can be replaced here. Healthy packs return above.
                    deleteDirectory(installed);
                    Files.move(staging, installed, StandardCopyOption.ATOMIC_MOVE);
                    progress.accept(100);
                    return pack;
                } finally {
                    deleteDirectory(staging);
                }
            }
        }
    }

    private static void cleanupStaleStagingDirectories(Path root) throws IOException {
        try (Stream<Path> entries = Files.list(root)) {
            for (Path entry : (Iterable<Path>) entries::iterator) {
                String name = entry.getFileName().toString();
                if (".importing".equals(name) || name.startsWith(".importing-")) {
                    deleteDirectory(entry);
                }
            }
        }
    }

    private void extract(ZipInputStream archive, ModelPack pack, Path staging, IntConsumer progress)
            throws IOException {
        Map<String, ModelPack.Asset> remaining = new LinkedHashMap<>();
        for (ModelPack.Asset asset : pack.assets()) {
            remaining.put(asset.path(), asset);
        }
        byte[] buffer = new byte[BUFFER_SIZE];
        long totalBytes = pack.bytes();
        long done = 0;
        int reported = 0;
        Set<String> notices = new HashSet<>();
        boolean manifestSeen = false;
        for (ZipEntry entry; (entry = archive.getNextEntry()) != null; ) {
            String path = entry.getName();
            if (MANIFEST.equals(path)) {
                if (manifestSeen || entry.isDirectory()) {
                    throw invalid();
                }
                verifyManifest(archive, pack);
                manifestSeen = true;
                continue;
            }
            if ((LICENSE.equals(path) || NOTICE.equals(path)) && notices.add(path) && !entry.isDirectory()) {
                copyLicense(archive, staging == null ? null : staging.resolve(path), buffer);
                continue;
            }
            ModelPack.Asset asset = remaining.remove(path);
            if (asset == null || entry.isDirectory()
                    || (entry.getSize() >= 0 && entry.getSize() != asset.bytes())) {
                throw invalid();
            }
            Path target = staging == null ? null : staging.resolve(asset.path());
            if (target != null) Files.createDirectories(target.getParent());
            MessageDigest digest = newDigest();
            long size = 0;
            try (OutputStream output = target == null ? null : Files.newOutputStream(target)) {
                for (int count; (count = archive.read(buffer)) != -1; ) {
                    checkInterrupted();
                    size += count;
                    if (size > asset.bytes()) {
                        throw invalid();
                    }
                    if (output != null) output.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                    int percentage = (int) Math.min(99, (done + size) * 100 / totalBytes);
                    if (percentage > reported) {
                        reported = percentage;
                        progress.accept(percentage);
                    }
                }
            }
            if (size != asset.bytes() || !hex(digest.digest()).equals(asset.sha256())) {
                throw invalid();
            }
            done += size;
        }
        if (!remaining.isEmpty() || !notices.contains(LICENSE)
                || (!manifestSeen && !pack.acceptsLegacyVersion())) {
            throw invalid();
        }
    }

    private static void verifyManifest(InputStream input, ModelPack pack) throws IOException {
        byte[] bytes = new byte[1025];
        int offset = 0;
        for (int count; offset < bytes.length
                && (count = input.read(bytes, offset, bytes.length - offset)) != -1;) {
            offset += count;
        }
        if (offset == bytes.length) {
            throw invalid();
        }
        Map<String, String> expected = Map.of(
                "id", pack.id(), "kind", pack.kind().wireName(), "engine", pack.engine(),
                "apiVersion", Integer.toString(pack.apiVersion()));
        Map<String, String> actual = new LinkedHashMap<>();
        for (String line : new String(bytes, 0, offset, StandardCharsets.UTF_8).split("\\R")) {
            int equals = line.indexOf('=');
            if (equals <= 0 || actual.putIfAbsent(line.substring(0, equals),
                    line.substring(equals + 1)) != null) {
                throw invalid();
            }
        }
        String declaredVersion = actual.remove("version");
        if (!actual.equals(expected)
                || (declaredVersion == null ? !pack.acceptsLegacyVersion() : !pack.version().equals(declaredVersion))) {
            throw invalid();
        }
    }

    private static String readId(InputStream input) throws IOException {
        byte[] bytes = new byte[65];
        int offset = 0;
        for (int count; offset < bytes.length && (count = input.read(bytes, offset, bytes.length - offset)) != -1; ) {
            offset += count;
        }
        if (offset == bytes.length) {
            throw invalid();
        }
        return new String(bytes, 0, offset, StandardCharsets.UTF_8).trim();
    }

    private static void copyLicense(InputStream input, Path target, byte[] buffer) throws IOException {
        int size = 0;
        try (OutputStream output = target == null ? null : Files.newOutputStream(target)) {
            for (int count; (count = input.read(buffer)) != -1; ) {
                size += count;
                if (size > LICENSE_LIMIT) {
                    throw invalid();
                }
                if (output != null) output.write(buffer, 0, count);
            }
        }
    }

    private static void deleteDirectory(Path folder) throws IOException {
        if (Files.exists(folder)) {
            try (Stream<Path> paths = Files.walk(folder)) {
                for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
                    Files.delete(path);
                }
            }
        }
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String hex(byte[] bytes) {
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            result[i * 2] = HEX[(bytes[i] & 0xff) >>> 4];
            result[i * 2 + 1] = HEX[bytes[i] & 0xf];
        }
        return new String(result);
    }

    private static ImportException invalid() {
        return new ImportException(ImportProblem.INVALID_PACKAGE);
    }

    private static void checkInterrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("Model import cancelled");
        }
    }
}
