package org.offlinecaptions.core;

import java.io.IOException;
import java.io.Writer;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SrtWriter {
    private static final int LINE_WIDTH = 42;
    private static final long MAX_TARGET_MS = 6_000;
    private static final long SHORT_CUE_TARGET_MS = 700;
    private static final String SENTENCE_END = "。！？!?…؟।॥";
    private static final String SOFT_END = "，、；：,;:";
    private static final String CLOSERS = "”’」』】）〕》〉\"')]}";
    private static final Set<String> ABBREVIATIONS = Set.of("mr", "mrs", "ms", "dr",
            "prof", "sr", "jr", "st", "vs", "e.g", "i.e", "etc");
    private final Writer output;
    private int count;
    private long previousEnd;

    public SrtWriter(Writer output) {
        this(output, 0, 0);
    }

    /** Continue an existing SRT without reusing cue numbers or timestamps. */
    public SrtWriter(Writer output, int existingCueCount, long lastEndMs) {
        if (existingCueCount < 0 || lastEndMs < 0) {
            throw new IllegalArgumentException("Invalid SRT checkpoint");
        }
        this.output = output;
        count = existingCueCount;
        previousEnd = lastEndMs;
    }

    public int count() {
        return count;
    }

    public long lastEndMs() {
        return previousEnd;
    }

    /** Keep recognized sentence boundaries visible without changing the recognized script or adding punctuation. */
    public static String sentenceLines(String text) {
        String caption = normalize(text);
        StringBuilder result = new StringBuilder(caption.length());
        for (Line line : lines(caption, Math.max(1, width(caption)))) {
            if (result.length() > 0) result.append('\n');
            result.append(line.text());
        }
        return result.toString();
    }

    private static String normalize(String text) {
        return text.replaceAll("[\\s\\p{Z}]+", " ").trim();
    }

    public void append(long startUs, long endUs, String text) throws IOException {
        String caption = normalize(text);
        long start = Math.max(previousEnd, startUs / 1_000);
        long end = endUs / 1_000;
        if (caption.isEmpty() || start >= end) {
            return;
        }
        long duration = end - start;
        int totalWidth = width(caption);
        // Aim for <=6 seconds per cue. Short cues and missing token timings remain approximate.
        int widthBudget = Math.max(12, Math.min(LINE_WIDTH * 2,
                (int) Math.min(Integer.MAX_VALUE, Math.ceil(totalWidth * (double) MAX_TARGET_MS / duration))));
        List<Line> lines = lines(caption, Math.min(LINE_WIDTH, widthBudget));
        List<Cue> cues = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Line first = lines.get(i);
            if (i + 1 < lines.size()) {
                Line second = lines.get(i + 1);
                boolean flash = duration * ((double) Math.min(first.weight, second.weight) / totalWidth)
                        < SHORT_CUE_TARGET_MS;
                // Preserve a sentence as its own cue unless it would flash too quickly to read.
                if ((!first.sentenceEnd || flash) && first.weight + second.weight <= widthBudget) {
                    cues.add(new Cue(first.text + "\n" + second.text, first.weight + second.weight));
                    i++;
                    continue;
                }
            }
            cues.add(new Cue(first.text, first.weight));
        }

        // Millisecond resolution cannot fit more cues than available milliseconds.
        // Keep every character in the final cue in that degenerate case.
        int writtenCues = (int) Math.min(cues.size(), duration);
        int totalWeight = 0;
        for (Cue cue : cues) {
            totalWeight += cue.weight;
        }
        int elapsedWeight = 0;
        long cueStart = start;
        for (int i = 0; i < writtenCues; i++) {
            Cue cue = cues.get(i);
            elapsedWeight += cue.weight;
            boolean last = i == writtenCues - 1;
            long target = start + Math.round(duration * ((double) elapsedWeight / totalWeight));
            long cueEnd = last ? end : Math.max(cueStart + 1, Math.min(target, end - (writtenCues - i - 1)));
            String cueText = cue.text;
            if (last && writtenCues < cues.size()) {
                StringBuilder remainder = new StringBuilder(cueText);
                for (int j = i + 1; j < cues.size(); j++) {
                    remainder.append('\n').append(cues.get(j).text);
                }
                cueText = remainder.toString();
            }
            output.write((count + 1) + "\n" + timestamp(cueStart) + " --> " + timestamp(cueEnd)
                    + "\n" + cueText + "\n\n");
            count++;
            previousEnd = cueEnd;
            cueStart = cueEnd;
        }
    }

    void appendCue(long startUs, long endUs, String text) throws IOException {
        long start = Math.max(previousEnd, startUs / 1_000);
        long end = endUs / 1_000;
        if (end <= start) throw new IllegalArgumentException("Invalid cue timing");
        output.write((count + 1) + "\n" + timestamp(start) + " --> " + timestamp(end) + "\n" + text + "\n\n");
        count++;
        previousEnd = end;
    }

    private static List<Line> lines(String caption, int lineWidth) {
        List<Line> result = new ArrayList<>();
        BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(caption);
        int start = 0;
        while (start < caption.length()) {
            if (caption.charAt(start) == ' ') {
                start++;
                continue;
            }
            int end = start;
            int boundary = start;
            int preferred = start;
            int lineColumns = 0;
            boolean sentenceEnd = false;
            for (int next = chars.following(start); next != BreakIterator.DONE; next = chars.next()) {
                int cp = caption.codePointBefore(next);
                int cellWidth = width(caption.substring(end, next));
                if (end > start && lineColumns + cellWidth > lineWidth) {
                    if (boundary > start) {
                        end = preferred > start ? preferred : boundary;
                    }
                    break;
                }
                lineColumns += cellWidth;
                end = next;
                if (isSentenceEnd(caption, next, cp)) {
                    while (end < caption.length()) {
                        int following = caption.codePointAt(end);
                        if (SENTENCE_END.indexOf(following) < 0 && CLOSERS.indexOf(following) < 0
                                && following != '.') {
                            break;
                        }
                        end += Character.charCount(following);
                    }
                    sentenceEnd = true;
                    break;
                }
                if (cp == ' ' || SOFT_END.indexOf(cp) >= 0
                        || wide(cp) && next < caption.length() && wide(caption.codePointAt(next))
                        && (SENTENCE_END + SOFT_END + CLOSERS).indexOf(caption.codePointAt(next)) < 0) {
                    boundary = end;
                    if (SOFT_END.indexOf(cp) >= 0 && lineColumns >= lineWidth * 2 / 3) {
                        preferred = end;
                    }
                }
            }
            String line = caption.substring(start, end).trim();
            if (!line.isEmpty()) {
                result.add(new Line(line, Math.max(1, width(line)), sentenceEnd));
            }
            start = end;
        }
        return result;
    }

    private static boolean isSentenceEnd(String text, int after, int cp) {
        if (SENTENCE_END.indexOf(cp) >= 0) {
            return true;
        }
        if (cp != '.' || after == text.length()) {
            return cp == '.';
        }
        int next = after;
        while (next < text.length() && CLOSERS.indexOf(text.codePointAt(next)) >= 0) {
            next += Character.charCount(text.codePointAt(next));
        }
        if (next < text.length() && text.charAt(next) != ' ' && !wide(text.codePointAt(next))) {
            return false;  // Decimal, compact abbreviation or URL.
        }
        int before = after - 1;
        while (before > 0 && (Character.isLetter(text.charAt(before - 1)) || text.charAt(before - 1) == '.')) {
            before--;
        }
        String word = text.substring(before, after - 1).toLowerCase(Locale.ROOT);
        return !ABBREVIATIONS.contains(word) && (word.length() != 1 || wide(word.codePointAt(0)));
    }

    static int width(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            int category = Character.getType(cp);
            if (category != Character.NON_SPACING_MARK && category != Character.ENCLOSING_MARK
                    && category != Character.FORMAT) {
                width += wide(cp) ? 2 : 1;
            }
        }
        return width;
    }

    private static boolean wide(int cp) {
        Character.UnicodeScript script = Character.UnicodeScript.of(cp);
        return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HANGUL
                || script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
                || (cp >= 0x3000 && cp <= 0x303f) || (cp >= 0xff01 && cp <= 0xff60);
    }

    private record Line(String text, int weight, boolean sentenceEnd) {}
    private record Cue(String text, int weight) {}

    private static String timestamp(long millis) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", millis / 3_600_000,
                millis / 60_000 % 60, millis / 1_000 % 60, millis % 1_000);
    }
}
