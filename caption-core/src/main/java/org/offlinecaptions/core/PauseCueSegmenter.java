package org.offlinecaptions.core;

import org.offlinecaptions.core.AudioPauses.Pause;
import org.offlinecaptions.core.TimedSpeechRecognizer.TimedText;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Selects SRT cue boundaries using word times, acoustic pauses and layout, without editing the words. */
public final class PauseCueSegmenter {
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern TERMINAL = Pattern.compile("[.!?。！？][\"'”’)]*$");
    private static final Set<String> KEEP_NEXT = Set.of(
            "a", "an", "the", "this", "these", "my", "your", "our", "his", "her", "its",
            "to", "of", "in", "on", "at", "with", "for", "by", "from", "and", "or", "but");
    private static final Set<String> CLAUSE = Set.of("and", "or", "but", "because", "so", "although", "however");
    private static final Set<String> SHORT_FORMS = Set.of("mr", "mrs", "dr", "ms", "st", "prof", "jr", "sr", "vs");
    private static final int COLS = 42;
    private static final long MAX_US = 6_200_000;
    private static final long MIN_US = 660_000;

    private PauseCueSegmenter() {}

    public static void append(SrtWriter out, long startUs, long endUs, long segmentStartUs,
                              TimedText result, List<Pause> pauses) throws IOException {
        String clean = SPACE.matcher(result.text()).replaceAll(" ").trim();
        if (clean.isEmpty()) return;
        startUs = Math.max(startUs, out.lastEndMs() * 1_000);
        String[] words = clean.split(" ");
        if (words.length < 2 || words.length > 256 || endUs - startUs < MIN_US) {
            out.append(startUs, endUs, clean);
            return;
        }
        int size = words.length;
        int[] prefix = new int[size + 1];
        String[] keys = new String[size];
        for (int i = 0; i < size; i++) {
            int width = SrtWriter.width(words[i]);
            if (width > COLS) {
                // Use the current grapheme-aware fallback for strings without word boundaries.
                out.append(startUs, endUs, clean);
                return;
            }
            prefix[i + 1] = prefix[i] + width + 1;
            keys[i] = key(words[i]);
        }

        long[] anchors = aligned(keys, result.tokenPieces(), result.tokenSeconds(), segmentStartUs, startUs, endUs);
        boolean timed = anchors != null;
        if (!timed) {
            anchors = new long[size + 1];
            for (int i = 0; i < size; i++) {
                anchors[i] = startUs + (endUs - startUs) * prefix[i] / prefix[size];
            }
        }
        anchors[0] = startUs;
        anchors[size] = endUs;
        long[] boundary = anchors.clone();
        double[] score = new double[size + 1];
        for (int i = 1; i < size; i++) {
            long earlier = anchors[i - 1], later = anchors[i];
            long quiet = 0;
            long quietTo = 0;
            for (Pause pause : pauses) {
                long near = timed ? 180_000 : 260_000;
                if (pause.endUs() < later - near || pause.startUs() > later + near
                        || (timed && pause.startUs() < earlier)) continue;
                long silence = pause.endUs() - pause.startUs();
                if (silence > quiet) {
                    quiet = silence;
                    quietTo = pause.endUs();
                }
            }
            boolean terminal = TERMINAL.matcher(words[i - 1]).find() && !SHORT_FORMS.contains(keys[i - 1]);
            score[i] = (terminal ? 1.1 : 0) + (CLAUSE.contains(keys[i]) ? 0.55 : 0)
                    - (KEEP_NEXT.contains(keys[i - 1]) ? 2.1 : 0);
            if (timed) score[i] += Math.min(0.65, Math.max(0, later - earlier - 180_000) / 650_000.0);
            if (quiet > 0) {
                score[i] += Math.min(timed ? 3.5 : 1.9, quiet / 145_000.0);
                boundary[i] = (timed ? Math.min(later, quietTo) : quietTo) - 60_000;
            } else if (timed) {
                boundary[i] = later - 65_000;
            }
            // Equal or coarse token times are allowed; later optimization checks real durations.
            boundary[i] = Math.max(startUs, Math.min(endUs, Math.max(boundary[i - 1], boundary[i])));
        }

        double[] cost = new double[size + 1];
        Arrays.fill(cost, Double.POSITIVE_INFINITY);
        int[] next = new int[size];
        int[] wrap = new int[size];
        cost[size] = 0;
        for (int i = size - 1; i >= 0; i--) {
            for (int j = i + 1; j <= size; j++) {
                int width = width(prefix, i, j);
                if (width > 2 * COLS + 1) break;
                long time = boundary[j] - boundary[i];
                if (time < 1_000 || (time > MAX_US && j != i + 1)) continue;
                int line = lineBreak(prefix, keys, i, j);
                if (line < 0) continue;
                double sec = time / 1_000_000.0;
                double shortPenalty = time < MIN_US ? (MIN_US - time) / 100_000.0 : 0;
                double speedPenalty = Math.min(8, Math.max(0, width / sec - 20) * .13);
                double tinyPenalty = j - i == 1 && size > 2 ? 1.4 : 0;
                double total = 2.3 + shortPenalty + speedPenalty + tinyPenalty - score[j] + cost[j];
                if (total < cost[i]) {
                    cost[i] = total;
                    next[i] = j;
                    wrap[i] = line;
                }
            }
        }
        if (!Double.isFinite(cost[0])) {
            out.append(startUs, endUs, clean);
            return;
        }
        for (int i = 0; i < size; i = next[i]) {
            int j = next[i], line = wrap[i];
            String text = join(words, i, line == j ? j : line);
            if (line != j) text += "\n" + join(words, line, j);
            out.appendCue(boundary[i], boundary[j], text);
        }
    }

    private static int width(int[] prefix, int i, int j) {
        return prefix[j] - prefix[i] - 1;
    }

    private static int lineBreak(int[] prefix, String[] keys, int i, int j) {
        if (width(prefix, i, j) <= COLS) return j;
        int best = -1, bestCost = Integer.MAX_VALUE;
        for (int k = i + 1; k < j; k++) {
            int a = width(prefix, i, k), b = width(prefix, k, j);
            if (a > COLS || b > COLS) continue;
            int cost = Math.abs(a - b) + (KEEP_NEXT.contains(keys[k - 1]) ? 12 : 0);
            if (cost < bestCost) {
                best = k;
                bestCost = cost;
            }
        }
        return best;
    }

    private static String join(String[] words, int i, int j) {
        return String.join(" ", Arrays.asList(words).subList(i, j));
    }

    private static String key(String text) {
        StringBuilder b = new StringBuilder();
        text.replace("▁", "").replace("Ġ", "").toLowerCase(Locale.ROOT)
                .codePoints().filter(Character::isLetterOrDigit).forEach(b::appendCodePoint);
        return b.toString();
    }

    static long[] aligned(String[] keys, String[] pieces, float[] times,
                          long origin, long start, long end) {
        if (pieces == null || times == null || pieces.length != times.length || pieces.length == 0) return null;
        StringBuilder raw = new StringBuilder();
        long[] positions = new long[256];
        long previous = Long.MIN_VALUE;
        for (int i = 0; i < pieces.length; i++) {
            if (pieces[i] == null) return null;
            String token = key(pieces[i]);
            if (token.isEmpty()) continue;
            if (!Float.isFinite(times[i]) || times[i] < 0) return null;
            long time = origin + Math.round(times[i] * 1_000_000.0);
            if (time < previous || time > end + 100_000) return null;
            previous = time;
            int limit = raw.length() + token.length();
            if (limit > positions.length) positions = Arrays.copyOf(positions, Math.max(limit, positions.length * 2));
            Arrays.fill(positions, raw.length(), limit, Math.min(end, Math.max(start, time)));
            raw.append(token);
        }
        String normal = String.join("", keys);
        if (normal.isEmpty() || !normal.contentEquals(raw)) return null;
        long[] result = new long[keys.length + 1];
        int position = 0;
        for (int i = 0; i < keys.length; i++) {
            result[i] = position < raw.length() ? positions[position] : end;
            position += keys[i].length();
        }
        result[keys.length] = end;
        return result;
    }
}
