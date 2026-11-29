package org.offlinecaptions.session;

import java.util.concurrent.locks.ReentrantLock;

/** Serializes native model lifetime across playback and file workers. */
public final class RecognitionSlot implements AutoCloseable {
    private static final ReentrantLock LOCK = new ReentrantLock();

    private RecognitionSlot() {}

    public static RecognitionSlot acquire() throws InterruptedException {
        LOCK.lockInterruptibly();
        return new RecognitionSlot();
    }

    @Override
    public void close() {
        LOCK.unlock();
    }
}
