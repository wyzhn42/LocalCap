package org.offlinecaptions.recognition;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class WhisperExecutionTest {
    @Test public void fallsBackForTheCheckedExceptionRaisedByTheAndroidDriver() {
        assertEquals("CPU", SherpaSpeechRecognizer.withWhisperCpuFallback(
                () -> throwFromNative(new Exception("The model cannot run using the current set of target devices")),
                () -> "CPU"));
    }

    @Test public void fallsBackWhenTheNativeProviderCannotLink() {
        assertEquals("CPU", SherpaSpeechRecognizer.withWhisperCpuFallback(
                () -> { throw new UnsatisfiedLinkError("provider"); }, () -> "CPU"));
    }

    @Test public void exposesTheFallbackCauseBeforeOpeningTheCpuBackend() {
        Exception rejection = new Exception("driver rejected model");
        var observed = new AtomicReference<Throwable>();
        assertEquals("CPU", SherpaSpeechRecognizer.withWhisperCpuFallback(
                () -> throwFromNative(rejection), () -> {
                    assertSame(rejection, observed.get());
                    return "CPU";
                }, observed::set));
    }

    @Test public void keepsASuccessfulAcceleratedResult() {
        assertEquals("NNAPI", SherpaSpeechRecognizer.withWhisperCpuFallback(
                () -> "NNAPI", () -> { throw new AssertionError("unexpected fallback"); }));
    }

    @Test(expected = AssertionError.class)
    public void doesNotHideUnrelatedFatalErrors() {
        SherpaSpeechRecognizer.withWhisperCpuFallback(
                () -> { throw new AssertionError("unexpected"); }, () -> "CPU");
    }

    @SuppressWarnings("unchecked")
    private static <T, E extends Throwable> T throwFromNative(Throwable failure) throws E {
        throw (E) failure;
    }

    @Test public void reportsOnlyObservedEngineAssignment() {
        assertEquals("NNAPI (unverified)", SherpaSpeechRecognizer.whisperExecutionDevice(0));
        assertEquals("NNAPI (unverified)", SherpaSpeechRecognizer.whisperExecutionDevice(1));
        assertEquals("NNAPI (unverified)", SherpaSpeechRecognizer.whisperExecutionDevice(4));
        assertEquals("CPU", SherpaSpeechRecognizer.whisperExecutionDevice(5));
        assertEquals("NNAPI + CPU", SherpaSpeechRecognizer.whisperExecutionDevice(3));
        assertEquals("NNAPI + CPU", SherpaSpeechRecognizer.whisperExecutionDevice(7));
    }
}
