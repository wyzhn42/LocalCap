package org.offlinecaptions.core;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Runs asynchronous LLM correction on finalized live-caption utterances without ever blocking
 * the streaming ASR draft (<200ms path). Latest-wins generation IDs discard stale results.
 */
public final class AsyncLiveCorrector implements Closeable {
    private final SubtitleCorrector corrector;
    private final ExecutorService executor;
    private final AtomicLong generation = new AtomicLong();
    private final Deque<String> recentLines = new ArrayDeque<>(4);

    public AsyncLiveCorrector(SubtitleCorrector corrector) {
        this.corrector = corrector;
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "ts-live-ai-corrector");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void submit(String finalizedUtterance, Consumer<String> onCorrected) {
        if (finalizedUtterance == null || finalizedUtterance.isBlank()) {
            return;
        }
        long ticket = generation.incrementAndGet();
        String context;
        synchronized (recentLines) {
            context = String.join("\n", recentLines);
            if (recentLines.size() >= 3) {
                recentLines.removeFirst();
            }
            recentLines.addLast(finalizedUtterance);
        }
        executor.execute(() -> {
            if (generation.get() != ticket) {
                return;
            }
            try {
                String refined = corrector.correctLive(finalizedUtterance, context);
                if (generation.get() == ticket && refined != null && !refined.isBlank()
                        && !refined.trim().equals(finalizedUtterance.trim())) {
                    onCorrected.accept(refined.trim());
                }
            } catch (IOException | RuntimeException ignored) {
                // Keep the original ASR utterance when async correction fails or times out.
            }
        });
    }

    public void invalidatePending() {
        generation.incrementAndGet();
    }

    @Override
    public void close() {
        generation.incrementAndGet();
        executor.shutdownNow();
        if (corrector instanceof Closeable closeable) {
            try {
                // Only free native resources once no inference is running.
                if (executor.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS)) {
                    closeable.close();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception ignored) {
                // Best-effort release.
            }
        }
    }
}
