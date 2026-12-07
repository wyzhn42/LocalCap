package org.offlinecaptions.session;

import org.junit.Test;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RecognitionStatusTest {
    @Test public void showsOneModelUntilItsLastWorkerFinishes() {
        assertTrue(RecognitionStatus.snapshot().isEmpty());
        try (var first = RecognitionStatus.open("Nemotron", "CPU")) {
            try (var second = RecognitionStatus.open("Nemotron", "CPU")) {
                assertEquals(1, RecognitionStatus.snapshot().size());
                assertEquals(new RecognitionStatus.Active("Nemotron", "CPU"),
                        RecognitionStatus.snapshot().get(0));
                second.close();
                second.close();
                assertEquals(1, RecognitionStatus.snapshot().size());
            }
        }
        assertTrue(RecognitionStatus.snapshot().isEmpty());
    }

    @Test public void processCpuShareUsesAllAvailableCores() {
        assertEquals(0.25, ProcessUsage.cpuShare(2_000, 2_000, 4), 0.0001);
        assertEquals(1.0, ProcessUsage.cpuShare(2_000, 10_000, 4), 0.0001);
        assertTrue(Double.isNaN(ProcessUsage.cpuShare(1, 0, 4)));
    }

    @Test public void readsActualDeviceChangesFromTheWorker() {
        var device = new AtomicReference<>("NNAPI (unverified)");
        try (var active = RecognitionStatus.open("Whisper", device::get, true)) {
            assertEquals("NNAPI (unverified)", RecognitionStatus.snapshot().get(0).executionDevice());
            device.set("NNAPI + CPU");
            assertEquals("NNAPI + CPU", RecognitionStatus.snapshot().get(0).executionDevice());
            device.set("CPU");
            assertEquals("CPU_FALLBACK", RecognitionStatus.snapshot().get(0).executionDevice());
        }
        assertTrue(RecognitionStatus.snapshot().isEmpty());
    }
}
