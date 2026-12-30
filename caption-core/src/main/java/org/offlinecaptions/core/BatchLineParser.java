package org.offlinecaptions.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Strict line-start parser and think/fence cleaner for batched LLM subtitle outputs. */
public final class BatchLineParser {
    public record CleanResult(String text, boolean unclosedThink) {}

    public record ParseResult(List<String> lines, int matchedCount, int missingCount) {}

    private static final Pattern CLOSED_THINK = Pattern.compile("(?is)<think>.*?</think>");
    private static final Pattern OPEN_THINK = Pattern.compile("(?i)<think>");
    private static final Pattern NUMBERED_LINE = Pattern.compile(
            "^\\s*\\*{0,2}(?:\\[(\\d+)]|(\\d+)(?:\\s*[|):：、]|\\.(?!\\d)|\\s+-))\\*{0,2}[ \\t]*(.+)$");
    private static final Pattern CODE_FENCE_START = Pattern.compile("^```[^\\n]*\\n");
    private static final Pattern CODE_FENCE_END = Pattern.compile("\\n```\\s*$");

    private BatchLineParser() {}

    public static CleanResult stripThinkAndFences(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new CleanResult("", false);
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n');
        text = CLOSED_THINK.matcher(text).replaceAll("");
        boolean unclosedThink = false;
        Matcher open = OPEN_THINK.matcher(text);
        if (open.find()) {
            unclosedThink = true;
            text = text.substring(0, open.start());
        }
        text = text.trim();
        if (text.startsWith("```")) {
            Matcher start = CODE_FENCE_START.matcher(text);
            if (start.find()) {
                String inner = text.substring(start.end());
                Matcher end = CODE_FENCE_END.matcher(inner);
                if (end.find()) {
                    text = inner.substring(0, end.start()).trim();
                } else {
                    text = inner.trim();
                }
            }
        }
        return new CleanResult(text, unclosedThink);
    }

    /**
     * Parses numbered output strictly without filling missing slots with source text.
     * Unmatched entries are {@code null}.
     */
    public static ParseResult parseStrict(String reply, int expectedCount) {
        List<String> lines = new ArrayList<>(Math.max(0, expectedCount));
        for (int i = 0; i < expectedCount; i++) {
            lines.add(null);
        }
        if (reply == null || reply.isBlank() || expectedCount <= 0) {
            return new ParseResult(lines, 0, Math.max(0, expectedCount));
        }

        String normalized = reply.replace("\r\n", "\n").replace('\r', '\n');
        int matched = 0;
        for (String rawLine : normalized.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = NUMBERED_LINE.matcher(line);
            if (!matcher.matches()) {
                continue;
            }
            String numText = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            String body = matcher.group(3).trim();
            if (body.isEmpty()) {
                continue;
            }
            try {
                int idx = Integer.parseInt(numText) - 1;
                if (idx >= 0 && idx < expectedCount) {
                    if (lines.get(idx) == null) {
                        matched++;
                    }
                    lines.set(idx, body);
                }
            } catch (NumberFormatException ignored) {
                // Ignore overflow numbers.
            }
        }

        if (matched == 0) {
            List<String> nonBlank = new ArrayList<>();
            boolean looksRefusalOrHeader = false;
            for (String rawLine : normalized.split("\n")) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (looksLikeHeaderOrRefusal(line)) {
                    looksRefusalOrHeader = true;
                }
                nonBlank.add(line);
            }
            if (nonBlank.size() == expectedCount && !looksRefusalOrHeader) {
                for (int i = 0; i < expectedCount; i++) {
                    lines.set(i, nonBlank.get(i));
                }
                matched = expectedCount;
            }
        }

        return new ParseResult(lines, matched, expectedCount - matched);
    }

    /** Legacy non-strict helper for proofreading fallback: fills missing entries from originals. */
    public static List<String> parseWithFallback(String reply, List<SubtitleCorrector.Cue> original) {
        if (original == null || original.isEmpty()) {
            return List.of();
        }
        CleanResult clean = stripThinkAndFences(reply);
        ParseResult parsed = parseStrict(clean.text(), original.size());
        List<String> out = new ArrayList<>(original.size());
        for (int i = 0; i < original.size(); i++) {
            String candidate = parsed.lines().get(i);
            out.add((candidate != null && !candidate.isBlank()) ? candidate : original.get(i).text());
        }
        return out;
    }

    private static boolean looksLikeHeaderOrRefusal(String line) {
        if (line.startsWith("#")) {
            return true;
        }
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.startsWith("here is")
                || lower.startsWith("here are")
                || lower.startsWith("sure,")
                || lower.startsWith("sure!")
                || lower.startsWith("i cannot")
                || lower.startsWith("i'm sorry")
                || lower.startsWith("sorry,")
                || line.startsWith("抱歉")
                || line.startsWith("无法翻译")
                || line.startsWith("以下是");
    }
}
