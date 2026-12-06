package org.offlinecaptions.files;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class BatchProgressTest {
    private static final long SECOND = 1_000_000L;

    @Test public void reportsTotalAudioAcrossParallelFilesAndCompletedCheckpoints() {
        var p = new BatchProgress(new long[]{20 * SECOND, 120 * SECOND, 60 * SECOND},
                new long[]{0, 30 * SECOND, 0}, new boolean[]{true, false, false}, 5_000);
        assertEquals(25, p.at(5_000).percent());
        assertEquals(-1, p.at(5_000).remainingSeconds());
        p.update(1, 40 * SECOND);
        p.update(2, 10 * SECOND);
        assertEquals(35, p.at(15_000).percent());
        assertEquals(65, p.at(15_000).remainingSeconds());
        p.update(1, 35 * SECOND);
        assertEquals(35, p.at(15_000).percent());
    }

    @Test public void missingDurationDoesNotInventAnEta() {
        var p = new BatchProgress(new long[]{0, 90 * SECOND}, new long[2], new boolean[2], 0);
        p.update(1, 12 * SECOND);
        assertEquals(-1, p.at(5_000).percent());
        assertEquals(-1, p.at(5_000).remainingSeconds());
        p.finish(0);
        assertTrue(p.at(6_000).remainingSeconds() > 0);
    }
}
