package org.offlinecaptions.recognition;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class NemotronCpuProfileTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void createsIndependentSherpaConfigsAndCleansThemOnClose() throws Exception {
        Path cache = temp.newFolder("private cache").toPath();
        Path first;
        Path second;
        try (var one = NemotronCpuProfile.prepare(cache); var two = NemotronCpuProfile.prepare(cache)) {
            assertTrue(one.provider().startsWith("cpu:"));
            first = Paths.get(one.provider().substring(4));
            second = Paths.get(two.provider().substring(4));
            assertNotEquals(first, second);
            assertEquals(cache, first.getParent());
            assertEquals("SessionConfig.session.intra_op.allow_spinning=0\n"
                            + "SessionConfig.session.inter_op.allow_spinning=0\n",
                    new String(Files.readAllBytes(first), StandardCharsets.US_ASCII));
        }
        assertFalse(Files.exists(first));
        assertFalse(Files.exists(second));
    }

    @Test(expected = IOException.class)
    public void failsCleanlyWhenCacheIsUnavailable() throws Exception {
        NemotronCpuProfile.prepare(temp.getRoot().toPath().resolve("missing"));
    }
}
