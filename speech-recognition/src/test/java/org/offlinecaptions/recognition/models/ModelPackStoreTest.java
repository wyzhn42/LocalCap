package org.offlinecaptions.recognition.models;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class ModelPackStoreTest {
    private static final String PATH = "online/encoder.onnx";
    private static final String DIGEST = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final ModelPack PACK = new ModelPack("known-v1", "whisper", "Known",
            List.of(new ModelPack.Asset(PATH, 3, DIGEST)));

    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private ModelPackStore store;
    private Path root;

    @Before
    public void setUp() {
        root = temporary.getRoot().toPath().resolve("models");
        store = new ModelPackStore(root, List.of(PACK));
    }

    @Test
    public void installsVerifiedPackAndReportsFinalProgress() throws IOException {
        List<Integer> progress = new ArrayList<>();
        assertEquals(PACK, store.importArchive(archive(PACK.id(), PATH, "abc"), progress::add));
        assertEquals(List.of(PACK), store.installed());
        assertEquals("abc", new String(Files.readAllBytes(store.directory(PACK).resolve(PATH)),
                StandardCharsets.UTF_8));
        assertEquals(Integer.valueOf(100), progress.get(progress.size() - 1));
        assertEquals(PACK, store.importArchive(archive(PACK.id(), PATH, "abc"), ignored -> {}));
        assertFalse(Files.exists(root.resolve(".importing")));
    }

    @Test
    public void removesIncompleteImportAfterChecksumFailureAndAllowsRetry() throws IOException {
        assertInvalid(archive(PACK.id(), PATH, "abd"));
        assertTrue(store.installed().isEmpty());
        assertFalse(Files.exists(root.resolve(".importing")));
        store.importArchive(archive(PACK.id(), PATH, "abc"), ignored -> {});
        assertEquals(List.of(PACK), store.installed());
    }

    @Test
    public void rejectsUnknownPackAndUnexpectedArchivePaths() throws IOException {
        assertInvalid(archive("unknown-v1", PATH, "abc"));
        assertInvalid(archive(PACK.id(), "../unexpected.onnx", "abc"));
        assertFalse(Files.exists(root.resolve("unexpected.onnx")));
        assertTrue(store.installed().isEmpty());
    }

    @Test
    public void rejectsOversizedOrMissingAssets() throws IOException {
        assertInvalid(archive(PACK.id(), PATH, "abcd"));
        assertInvalid(archive(PACK.id(), null, ""));
        assertTrue(store.installed().isEmpty());
    }

    @Test
    public void checksManifestAgainstHostCatalog() throws IOException {
        String manifest = "id=known-v1\nkind=speech-recognition\nengine=whisper\napiVersion=1\n";
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest.replace("apiVersion=1", "apiVersion=2")));
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest.replace("engine=whisper", "engine=qwen")));
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest + "engine=whisper\n"));
        assertEquals(PACK, store.importArchive(archive(PACK.id(), PATH, "abc", manifest), ignored -> {}));
    }

    @Test
    public void acceptsVersionOneAndRejectsWrongVersionsEvenWhenInstalled() throws IOException {
        assertEquals("1.0.0", PACK.version());
        String manifest = "id=known-v1\nkind=speech-recognition\nengine=whisper\napiVersion=1\n";
        assertEquals(PACK, store.importArchive(archive(PACK.id(), PATH, "abc",
                manifest + "version=1.0.0\n"), ignored -> {}));
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest + "version=1.1.0\n"));
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest + "version=01.0.0\n"));
        assertInvalid(archive(PACK.id(), PATH, "abd", manifest + "version=1.0.0\n"));
        assertTrue(store.isInstalled(PACK));
        assertEquals(PACK, store.importArchive(archive(PACK.id(), PATH, "abc", manifest), ignored -> {}));
    }

    @Test
    public void aNewCatalogVersionDoesNotReuseOrOverwriteOldInstallation() throws IOException {
        String manifest = "id=known-v1\nkind=speech-recognition\nengine=whisper\napiVersion=1\n";
        store.importArchive(archive(PACK.id(), PATH, "abc"), ignored -> {});
        assertEquals(root.resolve(PACK.id()), store.directory(PACK));

        ModelPack next = new ModelPack(PACK.id(), PACK.engine(), PACK.name(), PACK.assets(),
                PACK.kind(), PACK.apiVersion(), "1.1.0");
        store = new ModelPackStore(root, List.of(next));
        assertFalse(store.isInstalled(next));
        assertInvalid(archive(PACK.id(), PATH, "abc"));
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest));
        assertInvalid(archive(PACK.id(), PATH, "abc", manifest + "version=1.0.0\n"));
        assertEquals(next, store.importArchive(archive(PACK.id(), PATH, "abc",
                manifest + "version=1.1.0\n"), ignored -> {}));
        assertEquals(root.resolve("known-v1@1.1.0"), store.directory(next));
        assertTrue(store.isInstalled(next));
        assertTrue(store.isInstalled(PACK));
    }

    @Test
    public void rejectsInvalidVersionAndDuplicateIdInCatalog() {
        assertThrows(IllegalArgumentException.class, () -> new ModelPack(PACK.id(), PACK.engine(),
                PACK.name(), PACK.assets(), PACK.kind(), PACK.apiVersion(), "01.2.3"));
        assertThrows(IllegalArgumentException.class, () -> new ModelPackStore(root, List.of(PACK, PACK)));
    }

    @Test
    public void prefersNemotronAndKeepsExplicitChoice() {
        ModelPack nemotron = new ModelPack(ModelLibrary.DEFAULT_SPEECH_ID, "nemotron", "Nemotron", List.of());
        var whisper = new ModelLibrary.Option(PACK, false, true);
        var ready = new ModelLibrary.Option(nemotron, true, false);
        var missing = new ModelLibrary.Option(nemotron, false, false);
        assertEquals(nemotron, ModelLibrary.selectSpeech(List.of(whisper, ready), ""));
        assertEquals(PACK, ModelLibrary.selectSpeech(List.of(whisper, ready), PACK.id()));
        assertEquals(PACK, ModelLibrary.selectSpeech(List.of(whisper, missing), ""));
        assertEquals(null, ModelLibrary.selectSpeech(List.of(missing), ""));
    }

    @Test
    public void serializesConcurrentImportsAcrossSeparateStoreInstances() throws Exception {
        ModelPack second = new ModelPack("second-v1", "whisper", "Second",
                List.of(new ModelPack.Asset(PATH, 3, DIGEST)));
        ModelPackStore firstStore = new ModelPackStore(root, List.of(PACK, second));
        ModelPackStore secondStore = new ModelPackStore(root, List.of(PACK, second));
        var entered = new java.util.concurrent.CountDownLatch(1);
        var errors = new java.util.concurrent.CopyOnWriteArrayList<Throwable>();

        Thread t1 = new Thread(() -> {
            try {
                firstStore.importArchive(archive(PACK.id(), PATH, "abc"), pct -> {
                    if (pct > 0) {
                        entered.countDown();
                        try { Thread.sleep(50); } catch (InterruptedException ignored) {}
                    }
                });
            } catch (Throwable error) {
                errors.add(error);
            }
        });
        Thread t2 = new Thread(() -> {
            try {
                entered.await(2, java.util.concurrent.TimeUnit.SECONDS);
                secondStore.importArchive(archive(second.id(), PATH, "abc"), ignored -> {});
            } catch (Throwable error) {
                errors.add(error);
            }
        });
        t1.start();
        t2.start();
        t1.join(5000);
        t2.join(5000);

        assertTrue("Unexpected errors: " + errors, errors.isEmpty());
        assertTrue(firstStore.isInstalled(PACK));
        assertTrue(secondStore.isInstalled(second));
    }

    private void assertInvalid(ByteArrayInputStream archive) {
        ModelPackStore.ImportException error = assertThrows(ModelPackStore.ImportException.class,
                () -> store.importArchive(archive, ignored -> {}));
        assertEquals(ModelPackStore.ImportProblem.INVALID_PACKAGE, error.problem);
    }

    private static ByteArrayInputStream archive(String id, String path, String payload) throws IOException {
        return archive(id, path, payload, null);
    }

    private static ByteArrayInputStream archive(String id, String path, String payload, String manifest)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            entry(zip, "tonsentence-model.txt", id + "\n");
            if (manifest != null) {
                entry(zip, "tonsentence-plugin.properties", manifest);
            }
            if (path != null) {
                entry(zip, path, payload);
            }
            entry(zip, "MODEL-LICENSE.txt", "Test license");
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private static void entry(ZipOutputStream zip, String path, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
