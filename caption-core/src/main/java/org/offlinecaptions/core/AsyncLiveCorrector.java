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
    private final Object closeLock = new Object();
    private boolean closed;
    private boolean running;
    private boolean correctorClosed;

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
        synchronized (closeLock) {
            if (closed) {
                return;
            }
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
        try {
            executor.execute(() -> {
                synchronized (closeLock) {
                    if (closed || epoch.get() != currentEpoch) {
                        return;
                    }
                    running = true;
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
                } finally {
                    boolean shouldClose;
                    synchronized (closeLock) {
                        running = false;
                        shouldClose = closed;
                    }
                    if (shouldClose) {
                        closeCorrectorOnce();
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Closed concurrently while submitting.
        }
    }

    public void invalidatePending() {
        epoch.incrementAndGet();
        generation.incrementAndGet();
    }

    @Override
    public void close() {
        invalidatePending();
        boolean closeNow;
        synchronized (closeLock) {
            if (closed) {
                return;
            }
            closed = true;
            closeNow = !running;
        }
        executor.shutdownNow();
        if (closeNow) {
            closeCorrectorOnce();
            return;
        }
        boolean wasInterrupted = Thread.interrupted();
        try {
            executor.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            wasInterrupted = true;
        } finally {
            if (wasInterrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void closeCorrectorOnce() {
        synchronized (closeLock) {
            if (correctorClosed) {
                return;
            }
            correctorClosed = true;
        }
        if (corrector instanceof Closeable closeable) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // Best-effort release.
            }
        }
    }
}
