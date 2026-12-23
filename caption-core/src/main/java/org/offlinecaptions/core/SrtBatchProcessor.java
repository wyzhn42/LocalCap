package org.offlinecaptions.core;

import org.offlinecaptions.core.SubtitleCorrector.Cue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Parses SRT cue blocks, runs batched SubtitleCorrector passes, and preserves original timings. */
public final class SrtBatchProcessor {
    private static final int DEFAULT_BATCH_SIZE = 16;
    private static final Pattern TIMING_LINE = Pattern.compile(
            "^\\d{2}:\\d{2}:\\d{2},\\d{3}\\s+-->\\s+\\d{2}:\\d{2}:\\d{2},\\d{3}.*$");

    private SrtBatchProcessor() {}

    public static String correctSrt(String srtContent, SubtitleCorrector corrector) {
        return correctSrt(srtContent, corrector, DEFAULT_BATCH_SIZE);
    }

    public static String correctSrt(String srtContent, SubtitleCorrector corrector, int batchSize) {
        return correctSrt(srtContent, corrector, batchSize, null);
    }

    public static String correctSrt(String srtContent, SubtitleCorrector corrector, int batchSize,
                                    java.util.function.BiConsumer<Integer, Integer> onProgress) {
        if (srtContent == null || srtContent.isBlank() || corrector == null) {
            return srtContent;
        }
        List<Cue> cues = parse(srtContent);
        if (cues.isEmpty()) {
            return srtContent;
        }
        int step = Math.max(1, batchSize);
        List<String> correctedTexts = new ArrayList<>(cues.size());
        StringBuilder priorContext = new StringBuilder();
        if (onProgress != null) {
            onProgress.accept(0, cues.size());
        }
        for (int start = 0; start < cues.size(); start += step) {
            int end = Math.min(cues.size(), start + step);
            List<Cue> batch = cues.subList(start, end);
            List<String> batchResult;
            try {
                batchResult = corrector.correctBatch(batch, priorContext.toString());
            } catch (IOException | RuntimeException error) {
                batchResult = null;
            }
            for (int i = 0; i < batch.size(); i++) {
                String original = batch.get(i).text();
                String candidate = (batchResult != null && batchResult.size() == batch.size())
                        ? batchResult.get(i) : null;
                String chosen = (candidate != null && !candidate.isBlank()) ? candidate.trim() : original;
                correctedTexts.add(chosen);
            }
            priorContext.setLength(0);
            int contextStart = Math.max(0, correctedTexts.size() - 3);
            for (int i = contextStart; i < correctedTexts.size(); i++) {
                if (priorContext.length() > 0) priorContext.append('\n');
                priorContext.append(correctedTexts.get(i).replace('\n', ' '));
            }
            if (onProgress != null) {
                onProgress.accept(end, cues.size());
            }
        }
        return format(cues, correctedTexts);
    }

    public static List<Cue> parse(String srtContent) {
        String normalized = srtContent.startsWith("\uFEFF") ? srtContent.substring(1) : srtContent;
        normalized = normalized.replace("\r\n", "\n").replace('\r', '\n');
        String[] blocks = normalized.split("\n{2,}");
        List<Cue> cues = new ArrayList<>();
        for (String block : blocks) {
            String trimmed = block.trim();
            if (trimmed.isEmpty()) continue;
            String[] lines = trimmed.split("\n");
            if (lines.length < 3) continue;
            int timingLineIndex = -1;
            for (int i = 0; i < Math.min(2, lines.length); i++) {
                if (TIMING_LINE.matcher(lines[i].trim()).matches()) {
                    timingLineIndex = i;
                    break;
                }
            }
            if (timingLineIndex <= 0 || timingLineIndex + 1 >= lines.length) continue;
            int index;
            try {
                index = Integer.parseInt(lines[0].trim());
            } catch (NumberFormatException ignored) {
                index = cues.size() + 1;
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

    private static String format(List<Cue> cues, List<String> texts) {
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
