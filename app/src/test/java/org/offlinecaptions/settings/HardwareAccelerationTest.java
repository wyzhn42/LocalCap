package org.offlinecaptions.settings;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HardwareAccelerationTest {
    @Test public void bundledRuntimeCanBeUsedOnArm64() {
        assertTrue(HardwareAcceleration.supportsRuntime(true, "aarch64"));
        assertTrue(HardwareAcceleration.supportsRuntime(true, "arm64"));
    }

    @Test public void requiresTheRuntimeAndArm64Binary() {
        assertFalse(HardwareAcceleration.supportsRuntime(false, "aarch64"));
        assertFalse(HardwareAcceleration.supportsRuntime(true, "x86_64"));
        assertFalse(HardwareAcceleration.supportsRuntime(true, "armv7l"));
    }
}
