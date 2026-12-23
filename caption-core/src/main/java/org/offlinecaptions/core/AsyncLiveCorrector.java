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
 * Runs asynchronous LLM correction/translation on finalized live-caption utterances without ever
 * blocking the streaming ASR draft (<200ms path).
 */
public final class AsyncLiveCorrector implements Closeable {
    private final SubtitleCorrector corrector;
    private final Consumer<Throwable> onError;
    private final ExecutorService executor;
    private final AtomicLong generation = new AtomicLong();
    private final AtomicLong epoch = new AtomicLong();
    private final AtomicLong lastAcceptedTicket = new AtomicLong();
    private final Deque<String> recentLines = new ArrayDeque<>(4);

    public AsyncLiveCorrector(SubtitleCorrector corrector) {
        this(corrector, null);
    }

    public AsyncLiveCorrector(SubtitleCorrector corrector, Consumer<Throwable> onError) {
        this.corrector = corrector;
        this.onError = onError;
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
        long currentEpoch = epoch.get();
        String context;
        synchronized (recentLines) {
            context = String.join("\n", recentLines);
            if (recentLines.size() >= 3) {
                recentLines.removeFirst();
            }
            recentLines.addLast(finalizedUtterance);
        }
        executor.execute(() -> {
            if (epoch.get() != currentEpoch) {
                return;
            }
            try {
                String refined = corrector.correctLive(finalizedUtterance, context);
                if (epoch.get() == currentEpoch && ticket > lastAcceptedTicket.get()
                        && refined != null && !refined.isBlank()
                        && !refined.trim().equals(finalizedUtterance.trim())) {
                    lastAcceptedTicket.accumulateAndGet(ticket, Math::max);
                    onCorrected.accept(refined.trim());
                }
            } catch (IOException | RuntimeException error) {
                if (onError != null) {
                    onError.accept(error);
                }
            }
        });
    }

    public void invalidatePending() {
        epoch.incrementAndGet();
        generation.incrementAndGet();
    }

    @Override
    public void close() {
        invalidatePending();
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
