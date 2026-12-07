package org.offlinecaptions.core;

import org.junit.Test;
import java.io.BufferedReader;
import java.io.StringReader;
import java.io.StringWriter;
import java.time.Instant;
import static org.junit.Assert.assertEquals;

public class SrtIntroTest {
    @Test public void keepsSpeechTimestampsAndRenumbersMultipleCues() throws Exception {
        String input = "1\n00:00:08,100 --> 00:00:09,300\n第一句\n第二行\n\n"
                + "2\n00:00:10,000 --> 00:00:11,800\n123\n\n";
        assertEquals("1\n00:00:00,000 --> 00:00:02,000\n"
                        + "TonSentence | 2026-12-07 12:34 UTC | Nemotron 600M | CPU\n\n"
                        + "2\n00:00:08,100 --> 00:00:09,300\n第一句\n第二行\n\n"
                        + "3\n00:00:10,000 --> 00:00:11,800\n123\n\n",
                apply(input, "Nemotron\n600M"));
    }

    @Test public void shortensIntroToFitBeforeFirstSpeech() throws Exception {
        assertEquals("1\n00:00:00,000 --> 00:00:00,320\n"
                        + "TonSentence | 2026-12-07 12:34 UTC | Whisper | CPU\n\n"
                        + "2\n00:00:00,320 --> 00:00:02,000\nHello\n\n",
                apply("1\n00:00:00,320 --> 00:00:02,000\nHello\n\n", "Whisper"));
    }

    @Test public void omitsIntroForImmediateOrAbsentSpeech() throws Exception {
        String immediate = "1\n00:00:00,000 --> 00:00:02,000\nHello\n\n";
        assertEquals(immediate, apply(immediate, "Nemotron"));
        assertEquals("", apply("", "Nemotron"));
    }

    private static String apply(String srt, String model) throws Exception {
        StringWriter output = new StringWriter();
        try (var input = new BufferedReader(new StringReader(srt))) {
            SrtIntro.write(input, output, Instant.parse("2026-12-07T12:34:56Z"), model, "CPU");
        }
        return output.toString();
    }
}
