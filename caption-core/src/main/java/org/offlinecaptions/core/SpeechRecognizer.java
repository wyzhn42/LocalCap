package org.offlinecaptions.core;

import java.io.IOException;

/** An open streaming recognizer for the session's PCM format. */
public interface SpeechRecognizer extends AutoCloseable {
    /** Selects the latency profile before a new live session accepts any samples. */
    default void beginLive() {}

    /** Accepts samples and reports whether an utterance has reached its endpoint. */
    boolean accept(short[] samples, int count) throws IOException;

    String completedText() throws IOException;

    String partialText() throws IOException;

    void reset();

    @Override
    void close();
}
