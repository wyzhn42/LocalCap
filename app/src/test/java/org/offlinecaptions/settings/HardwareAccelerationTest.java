package org.offlinecaptions.settings;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HardwareAccelerationTest {
    @Test public void keepsReportedPadOnCpu() {
        assertFalse(HardwareAcceleration.allowsNnapi("M2105K81AC", "elish"));
        assertFalse(HardwareAcceleration.allowsNnapi("M2105K81AC", "unknown"));
        assertFalse(HardwareAcceleration.allowsNnapi("Xiaomi Pad 5 Pro", "ELISH"));
    }

    @Test public void leavesOtherDevicesToTheExistingOptInAndAbiChecks() {
        assertTrue(HardwareAcceleration.allowsNnapi("other", "other"));
    }
}
