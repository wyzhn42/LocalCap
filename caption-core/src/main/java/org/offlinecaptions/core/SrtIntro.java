package org.offlinecaptions.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds, detects, strips, and updates human-readable LocalCap metadata cues without pipe,
 * centered-dot, or slash separators while keeping speech timestamps intact.
 */
public final class SrtIntro {
    private static final long MAX_INTRO_MS = 2_000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(
            "uuuu-MM-dd HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final Pattern SRT_START = Pattern.compile(
            "^(\\d+):(\\d{2}):(\\d{2}),(\\d{3}) --> ");
    private static final Pattern SRT_INTRO_TIMING = Pattern.compile(
            "^00:00:00,000 --> 00:00:0([0-2]),(\\d{3})(?:\\s.*)?$");
    private static final Pattern TIMESTAMP_PATTERN = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} UTC");

    public record Labels(String toolLabel, String languageLabel, String mediaLabel,
                         String modelLabel, String accelLabel, String accelOffCpu,
                         String languageJoiner) {
        public static final Labels ENGLISH = new Labels(
                "Subtitle tool: ",
                "Language: ",
                "Source video: ",
                "Speech model: ",
                "Hardware acceleration: ",
                "Off (CPU)",
                ", ");

        public static final Labels CHINESE = new Labels(
                "字幕生成工具：",
                "字幕语言：",
                "视频文件：",
                "识别模型：",
                "硬件加速：",
                "关闭（CPU）",
                "、");
    }

    public record Metadata(Instant generatedAt, String sourceMediaName, String languageTag,
                           String speechModel, String executionDevice, Labels labels) {
        public Metadata {
            generatedAt = generatedAt == null ? Instant.EPOCH : generatedAt;
            sourceMediaName = sourceMediaName == null ? "" : sourceMediaName;
            languageTag = languageTag == null ? "" : languageTag;
            speechModel = speechModel == null ? "" : speechModel;
            executionDevice = executionDevice == null ? "" : executionDevice;
            labels = labels == null ? Labels.ENGLISH : labels;
        }
    }

    public record ParsedIntro(Instant generatedAt, String sourceMediaName, String languageTag,
                              String speechModel, String executionDevice) {}

    public record StripResult(String dialogueSrt, ParsedIntro intro, boolean hadIntro) {}

    private SrtIntro() {}

    public static void write(BufferedReader speech, Writer output, Instant generatedAt, String model,
                             String executionDevice) throws IOException {
        write(speech, output, new Metadata(generatedAt, "", "", model, executionDevice, Labels.ENGLISH));
    }

    public static void write(BufferedReader speech, Writer output, Metadata meta) throws IOException {
        String firstNumber = speech.readLine();
        if (firstNumber == null) return;
        String firstTiming = speech.readLine();
        if (firstTiming == null) throw new IOException("Missing SRT timing");
        Matcher matcher = SRT_START.matcher(firstTiming);
        if (!matcher.find()) throw new IOException("Invalid first SRT timing");
        long firstStart = ((Long.parseLong(matcher.group(1)) * 60
                + Long.parseLong(matcher.group(2))) * 60 + Long.parseLong(matcher.group(3))) * 1_000
                + Long.parseLong(matcher.group(4));
        long introEnd = Math.min(MAX_INTRO_MS, firstStart);
        if (introEnd == 0) {
            // SRT has no metadata lane: an intro here would hide or overlap the first words.
            line(output, firstNumber);
            line(output, firstTiming);
            for (String value; (value = speech.readLine()) != null;) line(output, value);
            return;
        }
        output.write(String.format(Locale.ROOT, "1\n00:00:00,000 --> 00:00:%02d,%03d\n",
                introEnd / 1_000, introEnd % 1_000));
        line(output, formatIntroText(meta));
        line(output, "");
        line(output, "2");
        line(output, firstTiming);
        int cue = 2;
        boolean nextCue = false;
        for (String value; (value = speech.readLine()) != null;) {
            if (nextCue && !value.isEmpty()) {
                line(output, Integer.toString(++cue));
                nextCue = false;
            } else {
                line(output, value);
                nextCue = value.isEmpty();
            }
        }
    }

    public static String formatIntroText(Metadata meta) {
        Labels labels = meta.labels();
        StringBuilder sb = new StringBuilder();
        sb.append(labels.toolLabel()).append("LocalCap");
        String lang = singleLine(meta.languageTag());
        if (!lang.isEmpty()) {
            sb.append("  ").append(labels.languageLabel()).append(lang);
        }
        String media = singleLine(basenameOnly(meta.sourceMediaName()));
        if (!media.isEmpty()) {
            sb.append('\n').append(labels.mediaLabel()).append(media);
        }
        StringBuilder bottom = new StringBuilder();
        bottom.append(TIME.format(meta.generatedAt()));
        String model = singleLine(meta.speechModel());
        if (!model.isEmpty()) {
            bottom.append("  ").append(labels.modelLabel()).append(model);
        }
        String accel = formatAccel(meta.executionDevice(), labels);
        if (!accel.isEmpty()) {
            bottom.append("  ").append(labels.accelLabel()).append(accel);
        }
        sb.append('\n').append(bottom);
        return sb.toString();
    }

    public static String formatLanguageDisplay(String sourceLang, String targetLang, boolean bilingual, Labels labels) {
        Labels effective = labels == null ? Labels.ENGLISH : labels;
        String src = singleLine(sourceLang);
        String dst = singleLine(targetLang);
        if (!bilingual) {
            return dst.isEmpty() ? src : dst;
        }
        if (!src.isEmpty() && !dst.isEmpty() && !src.equalsIgnoreCase(dst)) {
            return src + effective.languageJoiner() + dst;
        }
        return dst.isEmpty() ? src : dst;
    }

    public static boolean isIntroCue(SubtitleCorrector.Cue cue) {
        if (cue == null || cue.timing() == null || cue.text() == null) {
            return false;
        }
        Matcher timing = SRT_INTRO_TIMING.matcher(cue.timing().trim());
        if (!timing.matches()) {
            return false;
        }
        long endMs = Long.parseLong(timing.group(1)) * 1_000 + Long.parseLong(timing.group(2));
        if (endMs == 0 || endMs > MAX_INTRO_MS) {
            return false;
        }
        String trimmed = cue.text().trim();
        return trimmed.startsWith("LocalCap | ")
                || trimmed.startsWith(Labels.CHINESE.toolLabel() + "LocalCap")
                || trimmed.startsWith(Labels.ENGLISH.toolLabel() + "LocalCap");
    }

    public static ParsedIntro parseIntro(SubtitleCorrector.Cue cue) {
        if (!isIntroCue(cue)) {
            return null;
        }
        String text = cue.text().replace("\r\n", "\n").trim();
        if (text.startsWith("LocalCap | ")) {
            String[] parts = text.split("\\s*\\|\\s*");
            Instant at = parts.length > 1 ? parseTimestamp(parts[1]) : Instant.EPOCH;
            String model = parts.length > 2 ? parts[2].trim() : "";
            String device = parts.length > 3 ? normalizeAccelValue(parts[3].trim()) : "";
            return new ParsedIntro(at, "", "", model, device);
        }
        Instant at = Instant.EPOCH;
        String media = "";
        String lang = "";
        String model = "";
        String device = "";
        for (String rawLine : text.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            Matcher ts = TIMESTAMP_PATTERN.matcher(line);
            if (ts.find()) {
                at = parseTimestamp(ts.group());
            }
            if (line.startsWith(Labels.CHINESE.mediaLabel())) {
                media = line.substring(Labels.CHINESE.mediaLabel().length()).trim();
                continue;
            }
            if (line.startsWith(Labels.ENGLISH.mediaLabel())) {
                media = line.substring(Labels.ENGLISH.mediaLabel().length()).trim();
                continue;
            }
            String extractedLang = extractField(line, Labels.CHINESE.languageLabel(), Labels.ENGLISH.languageLabel());
            if (!extractedLang.isEmpty()) {
                lang = extractedLang;
            }
            String extractedModel = extractField(line, Labels.CHINESE.modelLabel(), Labels.ENGLISH.modelLabel(),
                    Labels.CHINESE.accelLabel(), Labels.ENGLISH.accelLabel());
            if (!extractedModel.isEmpty()) {
                model = extractedModel;
            }
            String extractedAccel = extractField(line, Labels.CHINESE.accelLabel(), Labels.ENGLISH.accelLabel());
            if (!extractedAccel.isEmpty()) {
                device = normalizeAccelValue(extractedAccel);
            }
        }
        return new ParsedIntro(at, media, lang, model, device);
    }

    public static StripResult stripIntro(String srtContent) {
        if (srtContent == null || srtContent.isBlank()) {
            return new StripResult("", null, false);
        }
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(srtContent);
        if (cues.isEmpty() || !isIntroCue(cues.get(0))) {
            return new StripResult(srtContent, null, false);
        }
        ParsedIntro intro = parseIntro(cues.get(0));
        List<SubtitleCorrector.Cue> dialogue = new ArrayList<>(Math.max(0, cues.size() - 1));
        List<String> texts = new ArrayList<>(Math.max(0, cues.size() - 1));
        for (int i = 1; i < cues.size(); i++) {
            SubtitleCorrector.Cue cue = cues.get(i);
            dialogue.add(new SubtitleCorrector.Cue(i, cue.timing(), cue.text()));
            texts.add(cue.text());
        }
        return new StripResult(SrtBatchProcessor.format(dialogue, texts), intro, true);
    }

    public static String replaceIntro(String dialogueSrt, Metadata updatedMeta) throws IOException {
        if (dialogueSrt == null || dialogueSrt.isBlank()) {
            return "";
        }
        StripResult stripped = stripIntro(dialogueSrt);
        StringWriter output = new StringWriter();
        try (BufferedReader input = new BufferedReader(new StringReader(stripped.dialogueSrt()))) {
            write(input, output, updatedMeta);
        }
        return output.toString();
    }

    private static String extractField(String line, String zhLabel, String enLabel, String... stopLabels) {
        int start = -1;
        String used = "";
        int idxZh = line.indexOf(zhLabel);
        if (idxZh >= 0) {
            start = idxZh + zhLabel.length();
            used = zhLabel;
        } else {
            int idxEn = line.indexOf(enLabel);
            if (idxEn >= 0) {
                start = idxEn + enLabel.length();
                used = enLabel;
            }
        }
        if (start < 0 || used.isEmpty()) {
            return "";
        }
        String rest = line.substring(start);
        int end = rest.length();
        int doubleSpace = rest.indexOf("  ");
        if (doubleSpace >= 0 && doubleSpace < end) {
            end = doubleSpace;
        }
        for (String stop : stopLabels) {
            int idx = rest.indexOf(stop);
            if (idx >= 0 && idx < end) {
                end = idx;
            }
        }
        return rest.substring(0, end).trim();
    }

    private static Instant parseTimestamp(String raw) {
        try {
            return LocalDateTime.parse(raw.trim(), TIME).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {
            return Instant.EPOCH;
        }
    }

    private static String normalizeAccelValue(String raw) {
        if (raw.equalsIgnoreCase(Labels.CHINESE.accelOffCpu())
                || raw.equalsIgnoreCase(Labels.ENGLISH.accelOffCpu())
                || raw.equalsIgnoreCase("CPU")) {
            return "CPU";
        }
        return raw.replace(" / ", " + ").trim();
    }

    private static String formatAccel(String raw, Labels labels) {
        String clean = singleLine(raw);
        if (clean.isEmpty()) {
            return "";
        }
        if ("CPU".equalsIgnoreCase(clean)) {
            return labels.accelOffCpu();
        }
        return clean.replace(" / ", " + ");
    }

    private static String basenameOnly(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return slash >= 0 && slash + 1 < name.length() ? name.substring(slash + 1) : name;
    }

    private static String singleLine(String value) {
        if (value == null) return "";
        return value.replaceAll("[\\p{C}\\p{Z}]+", " ").trim();
    }

    private static void line(Writer output, String value) throws IOException {
        output.write(value);
        output.write('\n');
    }
}
