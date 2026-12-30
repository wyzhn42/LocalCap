package org.offlinecaptions.files;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ExportExecutionDeviceTest {
    @Test public void retainedPrefixKeepsObservedAccelerationAfterCpuFallback() {
        assertEquals("NNAPI + CPU", FileSubtitleExporter.mergeExecutionDevices("NNAPI + CPU", "CPU"));
        assertEquals("NNAPI + CPU", FileSubtitleExporter.mergeExecutionDevices("CPU", "NNAPI + CPU"));
        assertEquals("NNAPI + CPU", FileSubtitleExporter.mergeExecutionDevices("NNAPI (unverified)", "NNAPI + CPU"));
        assertEquals("NNAPI (unverified)", FileSubtitleExporter.mergeExecutionDevices("CPU", "NNAPI (unverified)"));
        assertEquals("GPU + NPU", FileSubtitleExporter.mergeExecutionDevices("GPU", "NPU"));
    }
}
