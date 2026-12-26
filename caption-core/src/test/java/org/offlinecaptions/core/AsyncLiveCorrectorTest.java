package org.offlinecaptions.core;

import org.junit.Test;

import java.io.Closeable;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertTrue;

public final class AsyncLiveCorrectorTest {
    @Test
    public void closesCorrectorEvenWhenCallerThreadIsInterrupted() throws Exception {
        AtomicBoolean closed = new AtomicBoolean(false);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);

        class SlowCloseable implements SubtitleCorrector, Closeable {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) {
                return List.of();
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                started.countDown();
                try {
                    Thread.sleep(60);
                } catch (InterruptedException ignored) {
                    // Simulate native inference that finishes shortly after interrupt.
                }
                finished.countDown();
                return utterance + "!";
            }

            @Override
            public void close() {
                closed.set(true);
            }
        }

        AsyncLiveCorrector liveAi = new AsyncLiveCorrector(new SlowCloseable());
        liveAi.submit("hello", ignored -> {});
        assertTrue(started.await(2, TimeUnit.SECONDS));

        Thread.currentThread().interrupt();
        try {
            liveAi.close();
        } finally {
            assertTrue(Thread.interrupted());
        }
        assertTrue(finished.await(2, TimeUnit.SECONDS));
        assertTrue(closed.get());
    }
}
