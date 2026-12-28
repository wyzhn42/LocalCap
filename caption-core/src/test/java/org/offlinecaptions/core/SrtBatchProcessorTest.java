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

    @Test
    public void translatesBilingualMultiLineSrtWithBomAndProgress() {
        String input = "\uFEFF" + """
                1
                00:00:01,000 --> 00:00:03,000
                Hello world

                2
                00:00:03,500 --> 00:00:05,000
                Nice to meet you
                """;
        SubtitleCorrector.Options opts = new SubtitleCorrector.Options(false, "Simplified Chinese", true);
        SubtitleCorrector translator = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) {
                List<String> out = new ArrayList<>();
                for (Cue cue : cues) {
                    String zh = cue.text().equals("Hello world") ? "你好，世界" : "很高兴见到你";
                    out.add(SubtitleCorrector.applyBilingual(cue.text(), zh, opts));
                }
                return out;
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        List<String> ticks = new ArrayList<>();
        String output = SrtBatchProcessor.correctSrt(input, translator, 1,
                (done, total) -> ticks.add(done + "/" + total));
        assertEquals(List.of("0/2", "1/2", "2/2"), ticks);
        List<SubtitleCorrector.Cue> parsed = SrtBatchProcessor.parse(output);
        assertEquals(2, parsed.size());
        assertEquals("Hello world\n你好，世界", parsed.get(0).text());
        assertEquals("Nice to meet you\n很高兴见到你", parsed.get(1).text());
    }

    @Test
    public void reportsFailedBatchesAndParsesFlexibleSrt() {
        String input = "100:00:01.000 --> 100:00:02.500\nOver hundred hours\n   \n"
                + "2\n100:00:03,000 --> 100:00:04,000\nSecond\n";
        List<SubtitleCorrector.Cue> parsed = SrtBatchProcessor.parse(input);
        assertEquals(2, parsed.size());
        assertEquals("Over hundred hours", parsed.get(0).text());
        assertEquals("Second", parsed.get(1).text());

        SubtitleCorrector broken = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                throw new IOException("unauthorized");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        SrtBatchProcessor.BatchResult result = SrtBatchProcessor.correctSrtDetailed(input, broken, 1, null);
        assertEquals(2, result.totalBatches());
        assertEquals(2, result.failedBatches());
        assertEquals(true, result.allFailed());
    }

    @Test
    public void strictModePropagatesErrorsAndCancellation() {
        String input = """
                1
                00:00:01,000 --> 00:00:03,000
                Hello world

                2
                00:00:03,500 --> 00:00:05,000
                Second line
                """;
        SubtitleCorrector failing = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                throw new IOException("HTTP 401");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        boolean threwIo = false;
        try {
            SrtBatchProcessor.correctSrtStrict(input, failing, 1, null);
        } catch (IOException expected) {
            threwIo = true;
        } catch (InterruptedException unexpected) {
            throw new AssertionError(unexpected);
        }
        org.junit.Assert.assertTrue(threwIo);

        SubtitleCorrector interrupted = new SubtitleCorrector() {
            int calls = 0;

            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                if (++calls == 1) {
                    Thread.currentThread().interrupt();
                    return List.of("你好，世界");
                }
                throw new AssertionError("Should not process batch 2 after interrupt");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        boolean threwInterrupted = false;
        try {
            SrtBatchProcessor.correctSrtStrict(input, interrupted, 1, null);
        } catch (InterruptedException expected) {
            threwInterrupted = true;
        } catch (IOException unexpected) {
            throw new AssertionError(unexpected);
        } finally {
            Thread.interrupted();
        }
        org.junit.Assert.assertTrue(threwInterrupted);
    }

    @Test
    public void socketTimeoutPropagatesAsIoExceptionWithoutInterruptingThread() {
        String input = "1\n00:00:00,000 --> 00:00:01,000\nHello world\n";
        SubtitleCorrector timeout = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                throw new java.net.SocketTimeoutException("Read timed out");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        boolean threwTimeout = false;
        try {
            SrtBatchProcessor.correctSrtStrict(input, timeout, 1, null);
        } catch (java.net.SocketTimeoutException expected) {
            threwTimeout = true;
        } catch (IOException | InterruptedException unexpected) {
            throw new AssertionError(unexpected);
        }
        org.junit.Assert.assertTrue(threwTimeout);
        org.junit.Assert.assertFalse(Thread.currentThread().isInterrupted());

        SrtBatchProcessor.BatchResult detailed = SrtBatchProcessor.correctSrtDetailed(input, timeout, 1, null);
        org.junit.Assert.assertEquals(1, detailed.failedBatches());
        org.junit.Assert.assertFalse(Thread.currentThread().isInterrupted());
    }
}
