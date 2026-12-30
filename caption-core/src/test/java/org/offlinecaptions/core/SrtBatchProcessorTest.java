package org.offlinecaptions.core;

import org.junit.Test;
import org.offlinecaptions.core.TranslationException.ErrorCode;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class SrtBatchProcessorTest {
    private static final SrtBatchProcessor.BackoffSleeper NO_SLEEP = millis -> {};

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
    public void strictParserRejectsMissingLinesAndStripsThinkBlocksAndFences() {
        BatchLineParser.CleanResult cleaned = BatchLineParser.stripThinkAndFences(
                "<think>internal notes</think>\n```\n[1] 你好 | 世界\n2) Dr. 李说 3.14\n```");
        assertFalse(cleaned.unclosedThink());
        BatchLineParser.ParseResult parsed = BatchLineParser.parseStrict(cleaned.text(), 3);
        assertEquals(2, parsed.matchedCount());
        assertEquals(1, parsed.missingCount());
        assertEquals("你好 | 世界", parsed.lines().get(0));
        assertEquals("Dr. 李说 3.14", parsed.lines().get(1));
        assertNull(parsed.lines().get(2));

        BatchLineParser.CleanResult unclosed = BatchLineParser.stripThinkAndFences("<think>cut off mid thought");
        assertTrue(unclosed.unclosedThink());
        assertEquals("", unclosed.text());

        BatchLineParser.ParseResult decimal = BatchLineParser.parseStrict("3.14 is pi\nhello", 2);
        assertEquals("3.14 is pi", decimal.lines().get(0));
        assertEquals("hello", decimal.lines().get(1));
    }

    @Test
    public void strictModeDoesNotRetryAuthFailure() throws Exception {
        String input = "1\n00:00:01,000 --> 00:00:02,000\nHello\n";
        AtomicInteger calls = new AtomicInteger();
        SubtitleCorrector authFail = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                calls.incrementAndGet();
                throw new TranslationException(ErrorCode.TR_401, "HTTP 401");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        try {
            SrtBatchProcessor.correctSrtStrict(input, authFail, 1, null, null, NO_SLEEP);
            fail("Expected TR_401");
        } catch (TranslationException expected) {
            assertEquals(ErrorCode.TR_401, expected.errorCode());
        }
        assertEquals(1, calls.get());
    }

    @Test
    public void strictModeRetriesTransientErrorsAndSplitsTruncatedBatches() throws Exception {
        StringBuilder srt = new StringBuilder();
        for (int i = 1; i <= 4; i++) {
            srt.append(i).append("\n00:00:0").append(i).append(",000 --> 00:00:0").append(i + 1)
                    .append(",000\nLine ").append(i).append("\n\n");
        }
        List<Long> sleeps = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        SubtitleCorrector flaky = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                return correctBatch(cues, priorContext, 1);
            }

            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext, int tokenBoost) throws IOException {
                int n = calls.incrementAndGet();
                if (n == 1) {
                    throw new TranslationException(ErrorCode.TR_429, "HTTP 429", 2, false);
                }
                if (cues.size() > 2) {
                    throw new TranslationException(ErrorCode.TR_202, "finish_reason=length");
                }
                List<String> out = new ArrayList<>();
                for (Cue cue : cues) {
                    out.add("译-" + cue.text());
                }
                return out;
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        String result = SrtBatchProcessor.correctSrtStrict(srt.toString(), flaky, 4, null, null, sleeps::add);
        assertEquals(List.of(2000L), sleeps);
        List<SubtitleCorrector.Cue> parsed = SrtBatchProcessor.parse(result);
        assertEquals(4, parsed.size());
        assertEquals("译-Line 1", parsed.get(0).text());
        assertEquals("译-Line 4", parsed.get(3).text());
    }

    @Test
    public void strictModeResumesFromBatchCheckpoint() throws Exception {
        String input = "1\n00:00:01,000 --> 00:00:02,000\nOne\n\n"
                + "2\n00:00:02,000 --> 00:00:03,000\nTwo\n\n"
                + "3\n00:00:03,000 --> 00:00:04,000\nThree\n\n"
                + "4\n00:00:04,000 --> 00:00:05,000\nFour\n";
        List<String> saved = new ArrayList<>();
        SrtBatchProcessor.BatchCheckpoint checkpoint = new SrtBatchProcessor.BatchCheckpoint() {
            @Override
            public List<String> loadCompleted() {
                return List.copyOf(saved);
            }

            @Override
            public void saveCompleted(List<String> completedTexts) {
                saved.clear();
                saved.addAll(completedTexts);
            }
        };
        AtomicInteger calls = new AtomicInteger();
        SubtitleCorrector failingSecond = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                int c = calls.incrementAndGet();
                if (c == 2) {
                    throw new TranslationException(ErrorCode.TR_401, "fail second batch");
                }
                List<String> out = new ArrayList<>();
                for (Cue cue : cues) out.add("ZH:" + cue.text());
                return out;
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        try {
            SrtBatchProcessor.correctSrtStrict(input, failingSecond, 2, null, checkpoint, NO_SLEEP);
            fail("Expected failure on batch 2");
        } catch (TranslationException expected) {
            assertEquals(ErrorCode.TR_401, expected.errorCode());
        }
        assertEquals(List.of("ZH:One", "ZH:Two"), saved);

        List<String> seenOnResume = new ArrayList<>();
        SubtitleCorrector resuming = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) {
                for (Cue cue : cues) seenOnResume.add(cue.text());
                List<String> out = new ArrayList<>();
                for (Cue cue : cues) out.add("ZH:" + cue.text());
                return out;
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        String output = SrtBatchProcessor.correctSrtStrict(input, resuming, 2, null, checkpoint, NO_SLEEP);
        assertEquals(List.of("Three", "Four"), seenOnResume);
        assertEquals(4, SrtBatchProcessor.parse(output).size());
        assertEquals("ZH:One", SrtBatchProcessor.parse(output).get(0).text());
        assertEquals("ZH:Four", SrtBatchProcessor.parse(output).get(3).text());
    }

    @Test
    public void socketTimeoutRetriesAndPropagatesWithoutInterruptingThread() throws Exception {
        String input = "1\n00:00:00,000 --> 00:00:01,000\nHello world\n";
        AtomicInteger calls = new AtomicInteger();
        SubtitleCorrector timeout = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
                calls.incrementAndGet();
                throw new SocketTimeoutException("Read timed out");
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                return utterance;
            }
        };
        boolean threwTimeout = false;
        try {
            SrtBatchProcessor.correctSrtStrict(input, timeout, 1, null, null, NO_SLEEP);
        } catch (SocketTimeoutException expected) {
            threwTimeout = true;
        }
        assertTrue(threwTimeout);
        assertEquals(4, calls.get());
        assertFalse(Thread.currentThread().isInterrupted());

        SrtBatchProcessor.BatchResult detailed = SrtBatchProcessor.correctSrtDetailed(input, timeout, 1, null);
        assertEquals(1, detailed.failedBatches());
        assertFalse(Thread.currentThread().isInterrupted());
    }

    @Test
    public void strictModePropagatesCancellationImmediately() {
        String input = """
                1
                00:00:01,000 --> 00:00:03,000
                Hello world

                2
                00:00:03,500 --> 00:00:05,000
                Second line
                """;
        SubtitleCorrector interrupted = new SubtitleCorrector() {
            int calls = 0;

            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) {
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
            SrtBatchProcessor.correctSrtStrict(input, interrupted, 1, null, null, NO_SLEEP);
        } catch (InterruptedException expected) {
            threwInterrupted = true;
        } catch (IOException unexpected) {
            throw new AssertionError(unexpected);
        } finally {
            Thread.interrupted();
        }
        assertTrue(threwInterrupted);
    }
}
