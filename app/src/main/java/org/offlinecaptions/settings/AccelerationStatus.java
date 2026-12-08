package org.offlinecaptions.settings;

import org.offlinecaptions.session.RecognitionStatus;
import org.offlinecaptions.recognition.SherpaSpeechRecognizer;

import java.util.List;

/** Collapses worker observations to one label; explanations belong in the settings sheet. */
public final class AccelerationStatus {
    public enum State { ENABLED, OFF, NOT_APPLICABLE }

    public enum Reason {
        DEVICE(State.NOT_APPLICABLE), DEVICE_RECOVERY(State.NOT_APPLICABLE), MODEL(State.NOT_APPLICABLE),
        OBSERVED(State.ENABLED), RECOVERY(State.OFF), FALLBACK(State.OFF), REQUESTED(State.OFF),
        CPU(State.OFF), IDLE(State.OFF);

        public final State state;
        Reason(State state) { this.state = state; }
    }

    private AccelerationStatus() {}

    public static Reason assess(boolean runtimeSupported, boolean selectionSupports, boolean recovered,
                         List<RecognitionStatus.Active> workers) {
        if (!runtimeSupported) return recovered ? Reason.DEVICE_RECOVERY : Reason.DEVICE;
        if (workers.isEmpty() ? !selectionSupports
                : workers.stream().noneMatch(RecognitionStatus.Active::supportsAcceleration)) {
            return Reason.MODEL;
        }
        if (workers.stream().filter(RecognitionStatus.Active::supportsAcceleration)
                .anyMatch(worker -> SherpaSpeechRecognizer.NNAPI_WITH_CPU.equals(worker.executionDevice()))) {
            return Reason.OBSERVED;
        }
        if (recovered) return Reason.RECOVERY;
        if (workers.isEmpty()) return Reason.IDLE;
        if (workers.stream().filter(RecognitionStatus.Active::supportsAcceleration)
                .anyMatch(worker -> SherpaSpeechRecognizer.NNAPI_REQUESTED.equals(worker.executionDevice()))) {
            return Reason.REQUESTED;
        }
        if (workers.stream().anyMatch(worker -> "CPU_FALLBACK".equals(worker.executionDevice()))) {
            return Reason.FALLBACK;
        }
        return Reason.CPU;
    }
}
