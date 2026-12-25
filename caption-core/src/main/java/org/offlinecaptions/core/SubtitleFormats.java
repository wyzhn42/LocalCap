package org.offlinecaptions.core;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads and writes the common subtitle file formats. Every format is converted to SRT text so the
 * existing {@link SrtBatchProcessor} pipeline can translate it, then converted back to the format
 * of the input file.
 */
public final class SubtitleFormats {
    /** Lower-case extensions (without the dot) that can be used as existing subtitle input. */
    public static final List<String> EXTENSIONS = List.of("srt", "vtt", "ass", "ssa", "lrc", "sbv");

    private static final Pattern SRT_TIMING = Pattern.compile(
            "^(\\d{2,}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s+-->\\s+(\\d{2,}):(\\d{2}):(\\d{2})[,.](\\d{1,3}).*$");
    private static final Pattern VTT_TIMING = Pattern.compile(
            "^(?:(\\d{1,}):)?(\\d{2}):(\\d{2})[.,](\\d{1,3})\\s+-->\\s+(?:(\\d{1,}):)?(\\d{2}):(\\d{2})[.,](\\d{1,3}).*$");
    private static final Pattern SBV_TIMING = Pattern.compile(
            "^(\\d+):(\\d{2}):(\\d{2})\\.(\\d{1,3}),(\\d+):(\\d{2}):(\\d{2})\\.(\\d{1,3})\\s*$");
    private static final Pattern ASS_TIME = Pattern.compile("^(\\d+):(\\d{2}):(\\d{2})[.:](\\d{1,3})$");
    private static final Pattern LRC_STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]");
    private static final long LRC_LAST_CUE_MS = 5_000;

    private SubtitleFormats() {}

    private record Cue(long startMs, long endMs, String text) {}

    public static String extension(String name) {
        if (name == null) return "";
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        int dot = name.lastIndexOf('.');
        return dot > slash ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    public static boolean isSubtitleName(String name) {
        return EXTENSIONS.contains(extension(name));
    }

    /** Extension to write for an output derived from {@code name}; unknown names produce SRT. */
    public static String outputExtension(String name) {
        String extension = extension(name);
        return EXTENSIONS.contains(extension) ? extension : "srt";
    }

    public static String mimeType(String name) {
        return switch (outputExtension(name)) {
            case "srt" -> "application/x-subrip";
            case "vtt" -> "text/vtt";
            default -> "application/octet-stream";
        };
    }

    /** Decodes subtitle bytes using a byte order mark, then UTF-8, then GB18030 as a legacy fallback. */
    public static String decode(byte[] data) {
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, StandardCharsets.UTF_8);
        }
        if (data.length >= 4 && data[0] == 0x00 && data[1] == 0x00
                && (data[2] & 0xFF) == 0xFE && (data[3] & 0xFF) == 0xFF) {
            return new String(data, 4, data.length - 4, Charset.forName("UTF-32BE"));
        }
        if (data.length >= 4 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE
                && data[2] == 0x00 && data[3] == 0x00) {
            return new String(data, 4, data.length - 4, Charset.forName("UTF-32LE"));
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16BE);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException error) {
            Charset legacy = Charset.isSupported("GB18030") ? Charset.forName("GB18030")
                    : StandardCharsets.ISO_8859_1;
            return new String(data, legacy);
        }
    }

    /** Converts subtitle text of the format implied by {@code name} to SRT text. */
    public static String toSrt(String raw, String name) {
        if (raw == null) return "";
        String text = normalize(raw);
        List<Cue> cues = switch (extension(name)) {
            case "vtt" -> parseVtt(text);
            case "ass", "ssa" -> parseAss(text).stream().map(AssCue::cue).toList();
            case "lrc" -> parseLrc(text);
            case "sbv" -> parseSbv(text);
            default -> null;
        };
        return cues == null ? text : formatSrt(cues);
    }

    /**
     * Converts processed SRT text back to the format implied by {@code name}. {@code original} is the
     * untouched input file and lets styled formats keep their headers.
     */
    public static String fromSrt(String srt, String name, String original) {
        String extension = extension(name);
        if (!EXTENSIONS.contains(extension) || "srt".equals(extension) || srt == null) return srt;
        List<Cue> cues = parseSrt(normalize(srt));
        return switch (extension) {
            case "vtt" -> formatVtt(cues);
            case "ass", "ssa" -> formatAss(cues, original == null ? "" : normalize(original), "ssa".equals(extension));
            case "lrc" -> formatLrc(cues, original == null ? "" : normalize(original));
            case "sbv" -> formatSbv(cues);
            default -> srt;
        };
    }

    // ── Parsing ────────────────────────────────────────────────────────────────────────────────

    private static String normalize(String raw) {
        String text = raw.startsWith("\uFEFF") ? raw.substring(1) : raw;
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static List<Cue> parseSrt(String text) {
        List<Cue> cues = new ArrayList<>();
        for (String block : text.split("\n[ \\t]*\n+")) {
            String[] lines = block.trim().split("\n");
            for (int i = 0; i < Math.min(2, lines.length); i++) {
                Matcher timing = SRT_TIMING.matcher(lines[i].trim());
                if (!timing.matches()) continue;
                StringBuilder body = new StringBuilder();
                for (int j = i + 1; j < lines.length; j++) {
                    if (body.length() > 0) body.append('\n');
                    body.append(lines[j]);
                }
                cues.add(new Cue(millis(timing.group(1), timing.group(2), timing.group(3), timing.group(4)),
                        millis(timing.group(5), timing.group(6), timing.group(7), timing.group(8)),
                        body.toString()));
                break;
            }
        }
        return cues;
    }

    private static List<Cue> parseVtt(String text) {
        List<Cue> cues = new ArrayList<>();
        for (String block : text.split("\n[ \\t]*\n+")) {
            String trimmed = block.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.startsWith("NOTE") && (trimmed.length() == 4 || Character.isWhitespace(trimmed.charAt(4)))) {
                continue;
            }
            if (trimmed.startsWith("STYLE") || trimmed.startsWith("REGION")) {
                continue;
            }
            String[] lines = trimmed.split("\n");
            for (int i = 0; i < Math.min(2, lines.length); i++) {
                Matcher timing = VTT_TIMING.matcher(lines[i].trim());
                if (!timing.matches()) continue;
                StringBuilder body = new StringBuilder();
                for (int j = i + 1; j < lines.length; j++) {
                    if (body.length() > 0) body.append('\n');
                    body.append(lines[j]);
                }
                String clean = unescapeMarkup(body.toString().replaceAll("<[^>]*>", "")).trim();
                if (!clean.isEmpty()) {
                    cues.add(new Cue(millis(timing.group(1), timing.group(2), timing.group(3), timing.group(4)),
                            millis(timing.group(5), timing.group(6), timing.group(7), timing.group(8)), clean));
                }
                break;
            }
        }
        return cues;
    }

    private static List<Cue> parseSbv(String text) {
        List<Cue> cues = new ArrayList<>();
        for (String block : text.split("\n[ \\t]*\n+")) {
            String[] lines = block.trim().split("\n");
            if (lines.length < 2) continue;
            Matcher timing = SBV_TIMING.matcher(lines[0].trim());
            if (!timing.matches()) continue;
            StringBuilder body = new StringBuilder();
            for (int j = 1; j < lines.length; j++) {
                if (body.length() > 0) body.append('\n');
                body.append(lines[j]);
            }
            cues.add(new Cue(millis(timing.group(1), timing.group(2), timing.group(3), timing.group(4)),
                    millis(timing.group(5), timing.group(6), timing.group(7), timing.group(8)), body.toString()));
        }
        return cues;
    }

    private static List<Cue> parseLrc(String text) {
        record Stamp(long ms, String text) {}
        List<Stamp> stamps = new ArrayList<>();
        for (String line : text.split("\n")) {
            Matcher matcher = LRC_STAMP.matcher(line);
            List<Long> times = new ArrayList<>();
            int end = 0;
            while (matcher.find() && matcher.start() == end) {
                String fraction = matcher.group(3);
                times.add(Long.parseLong(matcher.group(1)) * 60_000 + Long.parseLong(matcher.group(2)) * 1_000
                        + (fraction == null ? 0 : fraction(fraction)));
                end = matcher.end();
            }
            String body = line.substring(end).trim();
            if (times.isEmpty() || body.isEmpty()) continue;
            for (long time : times) stamps.add(new Stamp(time, body));
        }
        stamps.sort((a, b) -> Long.compare(a.ms(), b.ms()));
        List<Cue> cues = new ArrayList<>();
        for (int i = 0; i < stamps.size(); i++) {
            long start = stamps.get(i).ms();
            long end = i + 1 < stamps.size() ? stamps.get(i + 1).ms() : start + LRC_LAST_CUE_MS;
            if (end <= start) end = start + 1_000;
            cues.add(new Cue(start, end, stamps.get(i).text()));
        }
        return cues;
    }

    private record AssCue(Cue cue, int lineIndex, String prefix) {}

    /** Reads dialogue events in file order. Dialogues without visible text are skipped. */
    private static List<AssCue> parseAss(String text) {
        List<AssCue> cues = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        boolean events = false;
        String[] columns = {"Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text"};
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.startsWith("[")) {
                events = line.equalsIgnoreCase("[Events]");
                continue;
            }
            if (!events) continue;
            if (line.regionMatches(true, 0, "Format:", 0, 7)) {
                columns = line.substring(7).trim().split("\\s*,\\s*");
                continue;
            }
            if (!line.regionMatches(true, 0, "Dialogue:", 0, 9)) continue;
            String[] fields = line.substring(9).trim().split(",", columns.length);
            if (fields.length < columns.length) continue;
            int start = -1;
            int end = -1;
            int body = -1;
            for (int c = 0; c < columns.length; c++) {
                String column = columns[c].trim();
                if (column.equalsIgnoreCase("Start")) start = c;
                else if (column.equalsIgnoreCase("End")) end = c;
                else if (column.equalsIgnoreCase("Text")) body = c;
            }
            if (start < 0 || end < 0 || body != columns.length - 1) continue;
            Matcher startTime = ASS_TIME.matcher(fields[start].trim());
            Matcher endTime = ASS_TIME.matcher(fields[end].trim());
            if (!startTime.matches() || !endTime.matches()) continue;
            if (ASS_DRAWING.matcher(fields[body]).find()) continue;
            String clean = fields[body].replaceAll("\\{[^}]*}", "")
                    .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ").trim();
            if (clean.isEmpty()) continue;
            StringBuilder prefix = new StringBuilder();
            for (int c = 0; c < body; c++) prefix.append(fields[c]).append(',');
            cues.add(new AssCue(new Cue(
                    millis(startTime.group(1), startTime.group(2), startTime.group(3), startTime.group(4)),
                    millis(endTime.group(1), endTime.group(2), endTime.group(3), endTime.group(4)), clean),
                    i, prefix.toString()));
        }
        return cues;
    }

    private static final Pattern ASS_DRAWING = Pattern.compile("\\\\p[1-9](?:[^0-9]|$)");

    // ── Writing ────────────────────────────────────────────────────────────────────────────────

    private static String formatSrt(List<Cue> cues) {
        StringBuilder out = new StringBuilder();
        int index = 1;
        for (Cue cue : cues) {
            if (cue.text().isBlank()) continue;
            long end = Math.max(cue.endMs(), cue.startMs() + 1);
            out.append(index++).append('\n').append(timestamp(cue.startMs(), ',')).append(" --> ")
                    .append(timestamp(end, ',')).append('\n').append(cue.text()).append("\n\n");
        }
        return out.toString();
    }

    private static String formatVtt(List<Cue> cues) {
        StringBuilder out = new StringBuilder("WEBVTT\n\n");
        for (Cue cue : cues) {
            out.append(timestamp(cue.startMs(), '.')).append(" --> ").append(timestamp(cue.endMs(), '.'))
                    .append('\n').append(escapeMarkup(cue.text())).append("\n\n");
        }
        return out.toString();
    }

    private static String formatSbv(List<Cue> cues) {
        StringBuilder out = new StringBuilder();
        for (Cue cue : cues) {
            out.append(sbvStamp(cue.startMs())).append(',').append(sbvStamp(cue.endMs())).append('\n')
                    .append(cue.text()).append("\n\n");
        }
        return out.toString();
    }

    private static String formatLrc(List<Cue> cues, String original) {
        StringBuilder out = new StringBuilder();
        for (String line : original.split("\n")) {
            String trimmed = line.trim();
            // Keep metadata tags such as [ar:Artist] and drop timed lyrics.
            if (trimmed.startsWith("[") && !LRC_STAMP.matcher(trimmed).lookingAt() && trimmed.contains(":")) {
                out.append(trimmed).append('\n');
            }
        }
        for (Cue cue : cues) {
            long centis = (cue.startMs() + 5) / 10;
            String stamp = String.format(Locale.ROOT, "[%02d:%02d.%02d]", centis / 6000,
                    centis / 100 % 60, centis % 100);
            for (String line : cue.text().split("\n")) {
                if (!line.isBlank()) out.append(stamp).append(line.trim()).append('\n');
            }
        }
        return out.toString();
    }

    private static String formatAss(List<Cue> processed, String original, boolean ssa) {
        List<AssCue> source = parseAss(original);
        if (source.isEmpty() || source.size() != processed.size()) {
            return minimalAss(processed, ssa);
        }
        String[] lines = original.split("\n", -1);
        for (int i = 0; i < source.size(); i++) {
            AssCue cue = source.get(i);
            String text = processed.get(i).text().replace("\n", "\\N");
            lines[cue.lineIndex()] = "Dialogue: " + cue.prefix() + text;
        }
        return String.join("\n", lines);
    }

    private static String minimalAss(List<Cue> cues, boolean ssa) {
        StringBuilder out = new StringBuilder("[Script Info]\n");
        out.append(ssa ? "ScriptType: v4.00\n" : "ScriptType: v4.00+\n").append("\n");
        out.append(ssa ? "[V4 Styles]\n" : "[V4+ Styles]\n");
        out.append(ssa
                ? "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, "
                + "Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n"
                + "Style: Default,Arial,20,16777215,65535,0,0,0,0,1,2,0,2,10,10,10,0\n\n"
                : "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, "
                + "Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, "
                + "Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n"
                + "Style: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,0,2,"
                + "10,10,10,1\n\n");
        out.append("[Events]\n");
        out.append(ssa ? "Format: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                : "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");
        for (Cue cue : cues) {
            out.append("Dialogue: ").append(ssa ? "Marked=0," : "0,").append(assStamp(cue.startMs())).append(',')
                    .append(assStamp(cue.endMs())).append(",Default,,0,0,0,,")
                    .append(cue.text().replace("\n", "\\N")).append('\n');
        }
        return out.toString();
    }

    // ── Helpers ────────────────────────────────────────────────────────────────────────────────

    private static long fraction(String digits) {
        String padded = (digits + "00").substring(0, 3);
        return Long.parseLong(padded);
    }

    private static long millis(String hours, String minutes, String seconds, String fraction) {
        return (hours == null ? 0 : Long.parseLong(hours)) * 3_600_000
                + Long.parseLong(minutes) * 60_000 + Long.parseLong(seconds) * 1_000 + fraction(fraction);
    }

    private static String timestamp(long ms, char separator) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d", ms / 3_600_000, ms / 60_000 % 60,
                ms / 1_000 % 60, separator, ms % 1_000);
    }

    private static String sbvStamp(long ms) {
        return String.format(Locale.ROOT, "%d:%02d:%02d.%03d", ms / 3_600_000, ms / 60_000 % 60,
                ms / 1_000 % 60, ms % 1_000);
    }

    private static String assStamp(long ms) {
        return String.format(Locale.ROOT, "%d:%02d:%02d.%02d", ms / 3_600_000, ms / 60_000 % 60,
                ms / 1_000 % 60, ms % 1_000 / 10);
    }

    private static String escapeMarkup(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String unescapeMarkup(String text) {
        return text.replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&amp;", "&");
    }
}
