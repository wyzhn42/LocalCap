package org.offlinecaptions.recognition;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class WhisperExecutionTest {
    @Test public void reportsOnlyObservedEngineAssignment() {
        assertEquals("NNAPI (unverified)", SherpaSpeechRecognizer.whisperExecutionDevice(0));
        assertEquals("NNAPI (unverified)", SherpaSpeechRecognizer.whisperExecutionDevice(1));
        assertEquals("NNAPI (unverified)", SherpaSpeechRecognizer.whisperExecutionDevice(4));
        assertEquals("CPU", SherpaSpeechRecognizer.whisperExecutionDevice(5));
        assertEquals("NNAPI + CPU", SherpaSpeechRecognizer.whisperExecutionDevice(3));
        assertEquals("NNAPI + CPU", SherpaSpeechRecognizer.whisperExecutionDevice(7));
    }
}
