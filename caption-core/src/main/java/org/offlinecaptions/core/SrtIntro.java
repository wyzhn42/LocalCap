package org.offlinecaptions.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adds an optional title cue to finalized SRT without shifting its speech timestamps. */
public final class SrtIntro {
    private static final long MAX_INTRO_MS = 2_000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(
            "uuuu-MM-dd HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final Pattern SRT_START = Pattern.compile(
            "^(\\d+):(\\d{2}):(\\d{2}),(\\d{3}) --> ");

    private SrtIntro() {}

    public static void write(BufferedReader speech, Writer output, Instant generatedAt, String model,
                             String executionDevice)
            throws IOException {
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
        line(output, "TonSentence | " + TIME.format(generatedAt) + " | " + singleLine(model)
                + " | " + singleLine(executionDevice));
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

    private static String singleLine(String value) {
        return value.replaceAll("[\\p{C}\\p{Z}]+", " ").trim();
    }

    private static void line(Writer output, String value) throws IOException {
        output.write(value);
        output.write('\n');
    }
}
