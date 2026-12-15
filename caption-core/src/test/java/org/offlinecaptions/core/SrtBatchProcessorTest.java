package org.offlinecaptions.core;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class SrtBatchProcessorTest {
    @Test
    public void preservesTimingsAndFallsBackOnCountMismatch() {
        String input = """
                1
                00:00:01,000 --> 00:00:03,000
                helo world

                2
                00:00:03,500 --> 00:00:05,000
                second line
                """;
        SubtitleCorrector good = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) {
                List<String> out = new ArrayList<>();
                for (Cue cue : cues) {
                    out.add(cue.text().replace("helo", "Hello"));
                }
                return out;
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        String corrected = SrtBatchProcessor.correctSrt(input, good, 1);
        List<SubtitleCorrector.Cue> parsed = SrtBatchProcessor.parse(corrected);
        assertEquals(2, parsed.size());
        assertEquals("00:00:01,000 --> 00:00:03,000", parsed.get(0).timing());
        assertEquals("Hello world", parsed.get(0).text());
        assertEquals("second line", parsed.get(1).text());

        SubtitleCorrector broken = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                throw new IOException("network error");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        String fallback = SrtBatchProcessor.correctSrt(input, broken, 2);
        List<SubtitleCorrector.Cue> fallbackParsed = SrtBatchProcessor.parse(fallback);
        assertEquals("helo world", fallbackParsed.get(0).text());
    }
}
