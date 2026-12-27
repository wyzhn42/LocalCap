package org.offlinecaptions.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class MiniSparklineMathTest {
    @Test
    public void horizontalScaleStaysConstantAcrossWindow() {
        float width = 200f;
        long window = MiniSparklineView.WINDOW_MS;

        // Latest point is always anchored at the right edge
        assertEquals(200f, MiniSparklineView.mapX(10_000L, 10_000.0, width, window), 0.01f);
        // 1 second ago is always 20% left of the right edge regardless of total elapsed time
        assertEquals(160f, MiniSparklineView.mapX(9_000L, 10_000.0, width, window), 0.01f);
        assertEquals(160f, MiniSparklineView.mapX(999_000L, 1_000_000.0, width, window), 0.01f);
        // 5 seconds ago sits exactly at the left edge
        assertEquals(0f, MiniSparklineView.mapX(5_000L, 10_000.0, width, window), 0.01f);
        // Points older than 5 seconds slide smoothly past the left edge (negative X)
        assertTrue(MiniSparklineView.mapX(4_000L, 10_000.0, width, window) < 0f);
    }

    @Test
    public void cubicRightEdgeIntersectionTracksEndpointsAndMidpoint() {
        assertEquals(10f, MiniSparklineView.sampleCubicYAtX(160f, 10f, 200f, 30f, 160f), 0.05f);
        assertEquals(30f, MiniSparklineView.sampleCubicYAtX(160f, 10f, 200f, 30f, 200f), 0.05f);
        assertEquals(20f, MiniSparklineView.sampleCubicYAtX(160f, 10f, 200f, 30f, 180f), 0.1f);
    }
}
