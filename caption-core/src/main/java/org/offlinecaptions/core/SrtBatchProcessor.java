package org.offlinecaptions.core;

import org.offlinecaptions.core.SubtitleCorrector.Cue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Parses SRT cue blocks, runs batched SubtitleCorrector passes, and preserves original timings. */
public final class SrtBatchProcessor {
    private static final int DEFAULT_BATCH_SIZE = 10;
    private static final int MAX_TRANSPORT_ATTEMPTS = 4;
    private static final long[] RETRY_BACKOFF_MS = {1_500L, 3_000L, 6_000L};
    private static final long MAX_RETRY_AFTER_MS = 30_000L;
    private static final int MAX_SINGLE_CONTENT_ATTEMPTS = 3;
    private static final Pattern TIMING_LINE = Pattern.compile(
            "^\\d{2,}:\\d{2}:\\d{2}[,.]\\d{1,3}\\s+-->\\s+\\d{2,}:\\d{2}:\\d{2}[,.]\\d{1,3}.*$");

    public interface BatchCheckpoint {
        List<String> loadCompleted() throws IOException;

        void saveCompleted(List<String> completedTexts) throws IOException;
    }

    @FunctionalInterface
    public interface BackoffSleeper {
        void sleep(long millis) throws InterruptedException;
    }

    public record BatchResult(String content, int totalBatches, int failedBatches, int totalCues) {
        public boolean allFailed() {
            return totalBatches > 0 && failedBatches >= totalBatches;
        }
    }

    private SrtBatchProcessor() {}

    public static String correctSrt(String srtContent, SubtitleCorrector corrector) {
        return correctSrt(srtContent, corrector, DEFAULT_BATCH_SIZE);
    }

    public static String correctSrt(String srtContent, SubtitleCorrector corrector, int batchSize) {
        return correctSrt(srtContent, corrector, batchSize, null);
    }

    public static String correctSrt(String srtContent, SubtitleCorrector corrector, int batchSize,
                                    java.util.function.BiConsumer<Integer, Integer> onProgress) {
        return correctSrtDetailed(srtContent, corrector, batchSize, onProgress).content();
    }

    public static BatchResult correctSrtDetailed(String srtContent, SubtitleCorrector corrector, int batchSize,
                                                 java.util.function.BiConsumer<Integer, Integer> onProgress) {
        if (srtContent == null || srtContent.isBlank() || corrector == null) {
            return new BatchResult(srtContent, 0, 0, 0);
        }
        List<Cue> cues = parse(srtContent);
        if (cues.isEmpty()) {
            return new BatchResult(srtContent, 0, 0, 0);
        }
        int step = Math.max(1, batchSize);
        List<String> correctedTexts = new ArrayList<>(cues.size());
        StringBuilder priorContext = new StringBuilder();
        int totalBatches = 0;
        int failedBatches = 0;
        if (onProgress != null) {
            onProgress.accept(0, cues.size());
        }
        for (int start = 0; start < cues.size(); start += step) {
            int end = Math.min(cues.size(), start + step);
            List<Cue> batch = cues.subList(start, end);
            totalBatches++;
            if (Thread.currentThread().isInterrupted()) {
                failedBatches++;
                for (Cue cue : batch) {
                    correctedTexts.add(cue.text());
                }
                continue;
            }
            List<String> batchResult;
            try {
                batchResult = corrector.correctBatch(batch, priorContext.toString());
                if (batchResult == null || batchResult.size() != batch.size()) {
                    failedBatches++;
                }
            } catch (java.io.InterruptedIOException error) {
                if (!(error instanceof java.net.SocketTimeoutException) || Thread.currentThread().isInterrupted()) {
                    Thread.currentThread().interrupt();
                }
                batchResult = null;
                failedBatches++;
            } catch (IOException | RuntimeException error) {
                batchResult = null;
                failedBatches++;
            }
            for (int i = 0; i < batch.size(); i++) {
                String original = batch.get(i).text();
                String candidate = (batchResult != null && batchResult.size() == batch.size())
                        ? batchResult.get(i) : null;
                String chosen = (candidate != null && !candidate.isBlank()) ? candidate.trim() : original;
                correctedTexts.add(chosen);
            }
            updateContext(priorContext, correctedTexts);
            if (onProgress != null) {
                onProgress.accept(end, cues.size());
            }
        }
        return new BatchResult(format(cues, correctedTexts), totalBatches, failedBatches, cues.size());
    }

    public static String correctSrtStrict(String srtContent, SubtitleCorrector corrector)
            throws IOException, InterruptedException {
        return correctSrtStrict(srtContent, corrector, DEFAULT_BATCH_SIZE, null);
    }

    public static String correctSrtStrict(String srtContent, SubtitleCorrector corrector, int batchSize,
                                          java.util.function.BiConsumer<Integer, Integer> onProgress)
            throws IOException, InterruptedException {
        return correctSrtStrict(srtContent, corrector, batchSize, onProgress, null, Thread::sleep);
    }

    /**
     * Strict batch processor for translation workflows: supports checkpoint resume, backoff retries
     * on transient network/rate-limit failures, token-boost retry and recursive binary splitting on
     * truncation or incomplete replies, and propagates typed errors instead of silently falling back
     * to untranslated source lines.
     */
    public static String correctSrtStrict(String srtContent, SubtitleCorrector corrector, int batchSize,
                                          java.util.function.BiConsumer<Integer, Integer> onProgress,
                                          BatchCheckpoint checkpoint, BackoffSleeper sleeper)
            throws IOException, InterruptedException {
        if (corrector == null) {
            throw new TranslationException(TranslationException.ErrorCode.TR_301, "Subtitle corrector unavailable");
        }
        if (srtContent == null || srtContent.isBlank()) {
            throw new IOException("Empty subtitle content");
        }
        List<Cue> cues = parse(srtContent);
        if (cues.isEmpty()) {
            throw new IOException("No valid SRT cues found");
        }
        BackoffSleeper effectiveSleeper = sleeper == null ? Thread::sleep : sleeper;
        int step = Math.max(1, batchSize);
        List<String> correctedTexts = new ArrayList<>(cues.size());
        if (checkpoint != null) {
            List<String> saved = checkpoint.loadCompleted();
            if (saved != null && !saved.isEmpty() && saved.size() <= cues.size()) {
                boolean valid = true;
                for (String item : saved) {
                    if (item == null || item.isBlank()) {
                        valid = false;
                        break;
                    }
                }
                if (valid) {
                    correctedTexts.addAll(saved);
                }
            }
        }
        StringBuilder priorContext = new StringBuilder();
        updateContext(priorContext, correctedTexts);
        if (onProgress != null) {
            onProgress.accept(correctedTexts.size(), cues.size());
        }
        for (int start = correctedTexts.size(); start < cues.size(); start += step) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Subtitle batch cancelled");
            }
            int end = Math.min(cues.size(), start + step);
            List<Cue> batch = cues.subList(start, end);
            List<String> batchResult = executeWithRecovery(batch, priorContext.toString(),
                    corrector, effectiveSleeper, 1, 0);
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Subtitle batch cancelled");
            }
            for (String candidate : batchResult) {
                if (candidate == null || candidate.isBlank()) {
                    throw new TranslationException(TranslationException.ErrorCode.TR_203,
                            "Incomplete subtitle translation batch");
                }
                correctedTexts.add(candidate.trim());
            }
            if (checkpoint != null) {
                checkpoint.saveCompleted(List.copyOf(correctedTexts));
            }
            updateContext(priorContext, correctedTexts);
            if (onProgress != null) {
                onProgress.accept(end, cues.size());
            }
        }
        return format(cues, correctedTexts);
    }

    private static List<String> executeWithRecovery(List<Cue> batch, String priorContext,
                                                    SubtitleCorrector corrector, BackoffSleeper sleeper,
                                                    int tokenBoost, int singleContentAttempts)
            throws IOException, InterruptedException {
        IOException lastError = null;
        for (int attempt = 1; attempt <= MAX_TRANSPORT_ATTEMPTS; attempt++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Subtitle batch cancelled");
            }
            try {
                List<String> result = tokenBoost > 1
                        ? corrector.correctBatch(batch, priorContext, tokenBoost)
                        : corrector.correctBatch(batch, priorContext);
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("Subtitle batch cancelled");
                }
                if (isComplete(result, batch.size())) {
                    return result;
                }
                int matched = countNonBlank(result);
                throw new TranslationException(matched == 0
                        ? TranslationException.ErrorCode.TR_201
                        : TranslationException.ErrorCode.TR_203,
                        matched == 0
                                ? "Empty subtitle translation batch"
                                : "Incomplete subtitle translation batch (" + matched + "/" + batch.size() + ")");
            } catch (java.io.InterruptedIOException error) {
                if (!TranslationException.isTimeout(error) || Thread.currentThread().isInterrupted()) {
                    Thread.currentThread().interrupt();
                    InterruptedException interrupted = new InterruptedException("Subtitle batch cancelled");
                    interrupted.initCause(error);
                    throw interrupted;
                }
                lastError = error;
                if (attempt < MAX_TRANSPORT_ATTEMPTS) {
                    sleepBeforeRetry(sleeper, RETRY_BACKOFF_MS[Math.min(attempt - 1, RETRY_BACKOFF_MS.length - 1)]);
                    continue;
                }
                throw error;
            } catch (IOException error) {
                TranslationException.ErrorCode code = TranslationException.extractCode(error);
                if (code.retryable()) {
                    lastError = error;
                    if (attempt < MAX_TRANSPORT_ATTEMPTS) {
                        long waitMs = RETRY_BACKOFF_MS[Math.min(attempt - 1, RETRY_BACKOFF_MS.length - 1)];
                        if (error instanceof TranslationException typed && typed.retryAfterSeconds() > 0) {
                            waitMs = Math.min(MAX_RETRY_AFTER_MS, typed.retryAfterSeconds() * 1_000L);
                        }
                        sleepBeforeRetry(sleeper, waitMs);
                        continue;
                    }
                    throw error;
                }
                if (code.splittable()) {
                    if (tokenBoost == 1 && (code == TranslationException.ErrorCode.TR_201
                            || code == TranslationException.ErrorCode.TR_202)) {
                        return executeWithRecovery(batch, priorContext, corrector, sleeper, 2, singleContentAttempts);
                    }
                    if (batch.size() > 1) {
                        int mid = batch.size() / 2;
                        List<String> left = executeWithRecovery(batch.subList(0, mid), priorContext,
                                corrector, sleeper, 1, 0);
                        String rightContext = appendContext(priorContext, left);
                        List<String> right = executeWithRecovery(batch.subList(mid, batch.size()), rightContext,
                                corrector, sleeper, 1, 0);
                        List<String> merged = new ArrayList<>(batch.size());
                        merged.addAll(left);
                        merged.addAll(right);
                        return merged;
                    }
                    if (singleContentAttempts + 1 < MAX_SINGLE_CONTENT_ATTEMPTS) {
                        return executeWithRecovery(batch, priorContext, corrector, sleeper,
                                Math.max(tokenBoost, 2), singleContentAttempts + 1);
                    }
                }
                throw error;
            }
        }
        throw lastError != null ? lastError
                : new TranslationException(TranslationException.ErrorCode.UNKNOWN, "Subtitle translation batch failed");
    }

    private static void sleepBeforeRetry(BackoffSleeper sleeper, long waitMs) throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Subtitle batch cancelled");
        }
        if (waitMs > 0) {
            sleeper.sleep(waitMs);
        }
    }

    private static boolean isComplete(List<String> result, int expected) {
        if (result == null || result.size() != expected) {
            return false;
        }
        for (String item : result) {
            if (item == null || item.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static int countNonBlank(List<String> result) {
        if (result == null) return 0;
        int n = 0;
        for (String item : result) {
            if (item != null && !item.isBlank()) n++;
        }
        return n;
    }

    private static String appendContext(String base, List<String> added) {
        List<String> lines = new ArrayList<>();
        if (base != null && !base.isBlank()) {
            for (String line : base.split("\n")) {
                if (!line.isBlank()) lines.add(line.trim());
            }
        }
        for (String line : added) {
            if (line != null && !line.isBlank()) lines.add(line.replace('\n', ' ').trim());
        }
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, lines.size() - 3);
        for (int i = start; i < lines.size(); i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private static void updateContext(StringBuilder priorContext, List<String> correctedTexts) {
        priorContext.setLength(0);
        int contextStart = Math.max(0, correctedTexts.size() - 3);
        for (int i = contextStart; i < correctedTexts.size(); i++) {
            if (priorContext.length() > 0) priorContext.append('\n');
            priorContext.append(correctedTexts.get(i).replace('\n', ' '));
        }
    }

    public static List<Cue> parse(String srtContent) {
        String normalized = srtContent.startsWith("\uFEFF") ? srtContent.substring(1) : srtContent;
        normalized = normalized.replace("\r\n", "\n").replace('\r', '\n');
        String[] blocks = normalized.split("\n[ \\t]*\n+");
        List<Cue> cues = new ArrayList<>();
        for (String block : blocks) {
            String trimmed = block.trim();
            if (trimmed.isEmpty()) continue;
            String[] lines = trimmed.split("\n");
            if (lines.length < 2) continue;
            int timingLineIndex = -1;
            for (int i = 0; i < Math.min(2, lines.length); i++) {
                if (TIMING_LINE.matcher(lines[i].trim()).matches()) {
                    timingLineIndex = i;
                    break;
                }
            }
            if (timingLineIndex < 0 || timingLineIndex + 1 >= lines.length) continue;
            int index = cues.size() + 1;
            if (timingLineIndex > 0) {
                try {
                    index = Integer.parseInt(lines[0].trim());
                } catch (NumberFormatException ignored) {
                    index = cues.size() + 1;
                }
            }
            String timing = lines[timingLineIndex].trim();
            StringBuilder text = new StringBuilder();
            for (int i = timingLineIndex + 1; i < lines.length; i++) {
                if (text.length() > 0) text.append('\n');
                text.append(lines[i]);
            }
            cues.add(new Cue(index, timing, text.toString()));
        }
        return cues;
    }

    public static String format(List<Cue> cues, List<String> texts) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cues.size(); i++) {
            Cue cue = cues.get(i);
            out.append(cue.index()).append('\n')
               .append(cue.timing()).append('\n')
               .append(texts.get(i)).append("\n\n");
        }
        return out.toString();
    }
}
