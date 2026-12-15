package org.offlinecaptions.core;

/** Host-side plugin contract for live and file speech recognition. Instances are worker-confined. */
public interface TimedSpeechRecognizer extends SpeechRecognizer {
    /**
     * Transcript and first/last token times in seconds relative to the current segment.
     * Use NaN for unknown timing; file export then uses the accepted PCM timeline.
     */
    record TimedText(String text, float firstTokenSeconds, float lastTokenSeconds,
                     String[] tokenPieces, float[] tokenSeconds) {
        public TimedText(String text, float firstTokenSeconds, float lastTokenSeconds) {
            this(text, firstTokenSeconds, lastTokenSeconds, null, null);
        }
    }

    /** Flush the current file segment and reset the recognizer to a fresh time origin. */
    TimedText completeFileSegment();

    /** Current execution route. Include uncertainty if actual accelerator use is unknown. */
    String executionDevice();

    /** Execution route(s) for an exported result, including any accelerator used before fallback. */
    default String exportExecutionDevice() { return executionDevice(); }

    /** Start a new file or resumed prefix without carrying attribution from another file. */
    default void beginFile() { reset(); }

    /** Optional ISO/display language hint from the selected media track. */
    default void setLanguageHint(String language) {}
}
