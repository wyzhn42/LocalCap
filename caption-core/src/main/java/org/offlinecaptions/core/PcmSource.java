package org.offlinecaptions.core;

import java.io.IOException;

/** Supplies signed 16-bit mono PCM at the session's sample rate. */
public interface PcmSource extends AutoCloseable {
    /** Writes samples at the start of the buffer and returns the number written. */
    int read(short[] samples) throws IOException;

    /** Reports a gap immediately before the samples returned by the last read. */
    default boolean hasDiscontinuity() {
        return false;
    }

    @Override
    void close();
}
