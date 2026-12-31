package org.offlinecaptions.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppExpandableMathTest {
    @Test
    public void expandCleanFadeWaitsUntilThresholdThenReachesOne() {
        assertEquals(0f, AppExpandable.cleanFadeAlpha(-0.5f, true), 1e-5f);
        assertEquals(0f, AppExpandable.cleanFadeAlpha(0f, true), 1e-5f);
        assertEquals(0f, AppExpandable.cleanFadeAlpha(0.15f, true), 1e-5f);
        assertEquals(0.5f, AppExpandable.cleanFadeAlpha(0.45f, true), 1e-5f);
        assertEquals(1f, AppExpandable.cleanFadeAlpha(0.75f, true), 1e-5f);
        assertEquals(1f, AppExpandable.cleanFadeAlpha(1f, true), 1e-5f);
        assertEquals(1f, AppExpandable.cleanFadeAlpha(1.5f, true), 1e-5f);
    }

    @Test
    public void collapseCleanFadeClearsBeforeClosingEndsAndIsMonotonic() {
        assertEquals(1f, AppExpandable.cleanFadeAlpha(-0.2f, false), 1e-5f);
        assertEquals(1f, AppExpandable.cleanFadeAlpha(0f, false), 1e-5f);
        assertEquals(0f, AppExpandable.cleanFadeAlpha(0.35f, false), 1e-5f);
        assertEquals(0f, AppExpandable.cleanFadeAlpha(0.6f, false), 1e-5f);
        assertEquals(0f, AppExpandable.cleanFadeAlpha(1f, false), 1e-5f);
        assertEquals(0f, AppExpandable.cleanFadeAlpha(1.4f, false), 1e-5f);

        float prev = 1f;
        for (int i = 1; i <= 35; i++) {
            float cur = AppExpandable.cleanFadeAlpha(i / 100f, false);
            assertTrue("Expected monotonic decrease at i=" + i, cur <= prev + 1e-6f);
            assertTrue("Expected alpha in [0,1]", cur >= 0f && cur <= 1f);
            prev = cur;
        }
    }

    @Test
    public void chevronRotationInterpolatesTreeAndAccordionRanges() {
        assertEquals(0f, AppExpandable.chevronRotation(-0.5f, 0f, 90f), 1e-5f);
        assertEquals(45f, AppExpandable.chevronRotation(0.5f, 0f, 90f), 1e-5f);
        assertEquals(90f, AppExpandable.chevronRotation(1.5f, 0f, 90f), 1e-5f);

        assertEquals(90f, AppExpandable.chevronRotation(0f, 90f, 270f), 1e-5f);
        assertEquals(180f, AppExpandable.chevronRotation(0.5f, 90f, 270f), 1e-5f);
        assertEquals(270f, AppExpandable.chevronRotation(1f, 90f, 270f), 1e-5f);

        assertEquals(270f, AppExpandable.chevronRotation(0f, 270f, 90f), 1e-5f);
        assertEquals(90f, AppExpandable.chevronRotation(1f, 270f, 90f), 1e-5f);
    }

    @Test
    public void durationMsIsClampedAndMonotonicWithDistance() {
        assertEquals(230L, AppExpandable.durationMs(-100, true));
        assertEquals(230L, AppExpandable.durationMs(0, true));
        assertEquals(300L, AppExpandable.durationMs(5000, true));
        assertTrue(AppExpandable.durationMs(500, true) >= AppExpandable.durationMs(100, true));

        assertEquals(185L, AppExpandable.durationMs(-50, false));
        assertEquals(185L, AppExpandable.durationMs(0, false));
        assertEquals(230L, AppExpandable.durationMs(5000, false));
        assertTrue(AppExpandable.durationMs(500, false) >= AppExpandable.durationMs(100, false));
    }
}
