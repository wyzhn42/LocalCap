package org.offlinecaptions.settings;

import org.junit.Test;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;
import org.offlinecaptions.session.RecognitionStatus;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.offlinecaptions.settings.AccelerationStatus.Reason.*;

public class AccelerationStatusTest {
    @Test public void idleIsOffAndLosesObservationsFromTheLastWorker() {
        assertEquals(IDLE, AccelerationStatus.assess(true, true, false, List.of()));
        var device = new AtomicReference<>(SherpaSpeechRecognizer.NNAPI_REQUESTED);
        try (var worker = RecognitionStatus.open("Whisper", device::get, true, true)) {
            assertEquals(REQUESTED, AccelerationStatus.assess(true, true, false, RecognitionStatus.snapshot()));
            device.set(SherpaSpeechRecognizer.NNAPI_WITH_CPU);
            assertEquals(OBSERVED, AccelerationStatus.assess(true, true, false, RecognitionStatus.snapshot()));
        }
        assertEquals(IDLE, AccelerationStatus.assess(true, true, false, RecognitionStatus.snapshot()));
    }

    @Test public void fallbackAndPlainCpuAreBothOff() {
        var cpu = List.of(new RecognitionStatus.Active("Whisper", "CPU", true));
        var fallback = List.of(new RecognitionStatus.Active("Whisper", "CPU_FALLBACK", true));
        assertEquals(CPU, AccelerationStatus.assess(true, true, false, cpu));
        assertEquals(FALLBACK, AccelerationStatus.assess(true, true, false, fallback));
        assertEquals(AccelerationStatus.State.OFF, FALLBACK.state);
        assertEquals(RECOVERY, AccelerationStatus.assess(true, true, true, List.of()));
    }

    @Test public void missingRuntimeIsOffAndUnsupportedModelsAreNotApplicable() {
        assertEquals(RUNTIME, AccelerationStatus.assess(false, true, false, List.of()));
        assertEquals(RUNTIME, AccelerationStatus.assess(false, true, true, List.of()));
        assertEquals(AccelerationStatus.State.OFF, RUNTIME.state);
        assertEquals(MODEL, AccelerationStatus.assess(true, false, false, List.of()));
        assertEquals(AccelerationStatus.State.NOT_APPLICABLE, MODEL.state);
    }

    @Test public void actualWorkerTakesPrecedenceOverSelectedModel() {
        var cpuOnly = List.of(new RecognitionStatus.Active("Qwen", "CPU"));
        var observed = List.of(new RecognitionStatus.Active("Whisper",
                SherpaSpeechRecognizer.NNAPI_WITH_CPU, true));
        assertEquals(MODEL, AccelerationStatus.assess(true, true, false, cpuOnly));
        assertEquals(OBSERVED, AccelerationStatus.assess(true, false, false, observed));
        assertEquals(AccelerationStatus.State.ENABLED, OBSERVED.state);
    }
}
