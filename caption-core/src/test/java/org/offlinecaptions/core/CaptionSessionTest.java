package org.offlinecaptions.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.offlinecaptions.core.CaptionUpdate.WaitingState.LISTENING;
import static org.offlinecaptions.core.CaptionUpdate.WaitingState.NO_AUDIO;

import org.junit.Test;

import java.io.EOFException;
import java.util.ArrayList;
import java.util.List;

public class CaptionSessionTest {
    @Test
    public void emitsInterimAndFinalTextWithoutRepeatingUnchangedUpdates() {
        assertEquals(List.of(
                new CaptionUpdate("welcome", LISTENING),
                new CaptionUpdate("welcome to the test", LISTENING),
                new CaptionUpdate("", NO_AUDIO)), process(
                new Frame(50, false, false, ""),
                new Frame(200, true, false, " welcome "),
                new Frame(220, true, false, "welcome"),
                new Frame(240, true, true, "welcome to the test"),
                new Frame(700, false, false, ""),
                new Frame(5500, false, false, "")));
    }

    @Test
    public void resumesAfterSilence() {
        assertEquals(List.of(
                new CaptionUpdate("", NO_AUDIO),
                new CaptionUpdate("", LISTENING),
                new CaptionUpdate("hello", LISTENING)), process(
                new Frame(200, false, false, ""),
                new Frame(5000, false, false, ""),
                new Frame(5200, true, false, ""),
                new Frame(5400, true, false, "hello")));
    }

    @Test
    public void clearsAnOldFinalCaptionDuringContinuingNonSpeechAudio() {
        assertEquals(List.of(
                new CaptionUpdate("hello", LISTENING),
                new CaptionUpdate("", LISTENING)), process(
                new Frame(200, true, true, "hello"),
                new Frame(2000, true, false, ""),
                new Frame(5200, true, false, "")));
    }

    @Test
    public void clearsOldCaptionAndResetsRecognizerAfterDroppedAudio() {
        ScriptedAudio stream = new ScriptedAudio(new Frame[] {
                new Frame(200, true, true, "before the gap"),
                new Frame(400, true, false, "", true),
                new Frame(420, true, false, "after the gap")
        });
        CaptionSession session = new CaptionSession(320, stream::elapsedMillis);
        List<CaptionUpdate> updates = new ArrayList<>();
        assertThrows(EOFException.class, () -> session.run(stream, stream, updates::add));
        assertEquals(1, stream.resets);
        assertEquals(List.of(new CaptionUpdate("before the gap", LISTENING),
                new CaptionUpdate("", LISTENING), new CaptionUpdate("after the gap", LISTENING)), updates);
    }

    @Test
    public void twoPassDoesNotReplaceCorrectedCaptionWithRawReplay() {
        assertEquals(List.of(
                new CaptionUpdate("What did you", LISTENING),
                new CaptionUpdate("What did you mean?", LISTENING),
                new CaptionUpdate("I can explain", LISTENING),
                new CaptionUpdate("I can explain.", LISTENING)), process(true,
                new Frame(100, true, false, "WHAT DID YOU"),
                new Frame(300, true, true, "What did you mean?", false, "WHAT DID YOU MEAN"),
                new Frame(360, true, false, "WHAT DID YOU MEAN"),
                new Frame(480, true, false, ""),
                new Frame(1300, true, false, "WHAT DID YOU"),
                new Frame(1400, true, false, "I CAN"),
                new Frame(1580, true, false, "I CAN EXPLAIN"),
                new Frame(1710, true, false, ""),
                new Frame(1900, true, true, "I can explain.", false, "I CAN EXPLAIN")));
    }

    @Test
    public void twoPassDoesNotDowngradeSameFinalWordsButAllowsLaterSpeech() {
        assertEquals(List.of(
                new CaptionUpdate("Let's keep going.", LISTENING),
                new CaptionUpdate("Lets keep going", LISTENING)), process(true,
                new Frame(200, true, true, "Let's keep going.", false, "LETS KEEP GOING"),
                new Frame(550, true, true, "LETS KEEP GOING"),
                new Frame(2450, true, false, "LETS KEEP GOING"),
                new Frame(2640, true, false, "LETS KEEP GOING")));
    }

    @Test
    public void twoPassEmptyInterimDoesNotBounceBackToPreviousFinal() {
        assertEquals(List.of(
                new CaptionUpdate("It is ready.", LISTENING),
                new CaptionUpdate("We should leave", LISTENING),
                new CaptionUpdate("We should leave.", LISTENING)), process(true,
                new Frame(200, true, true, "It is ready."),
                new Frame(1100, true, false, "WE SHOULD"),
                new Frame(1300, true, false, "WE SHOULD LEAVE"),
                new Frame(1400, true, false, ""),
                new Frame(1480, true, false, "WE SHOULD LEAVE"),
                new Frame(1800, true, true, "We should leave.")));
    }

    @Test
    public void anAlreadySuppressedReplayCannotFlashWhenItsWindowExpires() {
        assertEquals(List.of(
                new CaptionUpdate("That makes sense.", LISTENING),
                new CaptionUpdate("Now try again", LISTENING)), process(true,
                new Frame(200, true, true, "That makes sense."),
                new Frame(400, true, false, "THAT MAKES SENSE"),
                new Frame(2480, true, false, "THAT MAKES SENSE"),
                new Frame(2680, true, false, "THAT MAKES SENSE"),
                new Frame(2820, true, false, "NOW TRY"),
                new Frame(3020, true, false, "NOW TRY AGAIN")));
    }

    @Test
    public void aTransientDifferentPartialDoesNotReplaceTwoPassFinal() {
        assertEquals(List.of(
                new CaptionUpdate("This is the answer.", LISTENING),
                new CaptionUpdate("Next question", LISTENING)), process(true,
                new Frame(200, true, true, "This is the answer."),
                new Frame(1200, true, false, "OTHER"),
                new Frame(1220, true, false, ""),
                new Frame(1250, true, false, "NEXT"),
                new Frame(1450, true, false, "NEXT QUESTION")));
    }

    @Test
    public void twoPassKeepsSentenceCaseWhenRefinementReturnsTheDraft() {
        assertEquals(List.of(new CaptionUpdate("I saw NASA on TV.", LISTENING)), process(true,
                new Frame(100, true, false, "I SAW NASA ON TV."),
                new Frame(300, true, true, "I SAW NASA ON TV.")));
    }

    @Test
    public void twoPassUsesFinalPunctuationAndCaseVerbatim() {
        assertEquals(List.of(new CaptionUpdate("I saw NASA", LISTENING),
                new CaptionUpdate("I saw NASA!", LISTENING)), process(true,
                new Frame(100, true, false, "I SAW NASA"),
                new Frame(300, true, true, "I saw NASA!", false, "I SAW NASA")));
        assertEquals("We use iOS and NASA", TwoPassCaptionDisplay.readableDraft("We use iOS and NASA"));
        assertEquals("We are in the U.S. I’ll go at 5 PM.",
                TwoPassCaptionDisplay.readableDraft("WE ARE IN THE U.S. I’LL GO AT 5 PM."));
    }

    @Test
    public void streamingOnlyDoesNotDelayDraftUpdates() {
        assertEquals(List.of(
                new CaptionUpdate("Hello.", LISTENING),
                new CaptionUpdate("next", LISTENING)), process(false,
                new Frame(200, true, true, "Hello."),
                new Frame(220, true, false, "next")));
    }

    @Test
    public void liveTranslationSurvivesContinuousAudioAndNextPartial() throws Exception {
        java.util.concurrent.CountDownLatch submitted = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        SubtitleCorrector slowTranslator = new SubtitleCorrector() {
            @Override
            public List<String> correctBatch(List<Cue> cues, String priorContext) {
                return cues.stream().map(Cue::text).toList();
            }

            @Override
            public String correctLive(String utterance, String recentContext) {
                submitted.countDown();
                try {
                    release.await(2, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return utterance + "\n你好世界";
            }
        };
        try (AsyncLiveCorrector async = new AsyncLiveCorrector(slowTranslator)) {
            PcmSource stream = new PcmSource() {
                int step;
                @Override
                public int read(short[] samples) throws EOFException {
                    step++;
                    if (step == 1) {
                        samples[0] = 100;
                        return 1;
                    }
                    if (step == 2) {
                        try {
                            submitted.await(2, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        samples[0] = 100;
                        return 1;
                    }
                    if (step == 3) {
                        release.countDown();
                        try {
                            Thread.sleep(60);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        samples[0] = 100;
                        return 1;
                    }
                    throw new EOFException();
                }
                @Override public boolean hasDiscontinuity() { return false; }
                @Override public void close() {}
            };
            int[] call = {0};
            SpeechRecognizer recognizer = new SpeechRecognizer() {
                @Override public void beginLive() {}
                @Override public boolean accept(short[] samples, int count) { return ++call[0] == 1; }
                @Override public String completedText() { return "Hello world"; }
                @Override public String partialText() { return call[0] >= 2 ? "Next line" : ""; }
                @Override public void reset() {}
                @Override public void close() {}
            };
            CaptionSession session = new CaptionSession(1600, () -> 200L, false, async);
            List<CaptionUpdate> updates = new ArrayList<>();
            assertThrows(EOFException.class, () -> session.run(stream, recognizer, updates::add));
            assertEquals(List.of(
                    new CaptionUpdate("Hello world", LISTENING),
                    new CaptionUpdate("Next line", LISTENING),
                    new CaptionUpdate("Next line\n你好世界", LISTENING)), updates);
        }
    }

    private static List<CaptionUpdate> process(Frame... frames) {
        return process(false, frames);
    }

    private static List<CaptionUpdate> process(boolean twoPass, Frame... frames) {
        ScriptedAudio stream = new ScriptedAudio(frames);
        CaptionSession session = new CaptionSession(1600, stream::elapsedMillis, twoPass);
        List<CaptionUpdate> updates = new ArrayList<>();
        assertThrows(EOFException.class, () -> session.run(stream, stream, updates::add));
        return updates;
    }

    private record Frame(long at, boolean audible, boolean completed, String text, boolean gap, String raw) {
        Frame(long at, boolean audible, boolean completed, String text, boolean gap) {
            this(at, audible, completed, text, gap, text);
        }

        Frame(long at, boolean audible, boolean completed, String text) {
            this(at, audible, completed, text, false);
        }
    }

    private static final class ScriptedAudio implements PcmSource, SpeechRecognizer {
        private final Frame[] frames;
        private int index = -1;
        private int resets;

        private ScriptedAudio(Frame[] frames) {
            this.frames = frames;
        }

        private long elapsedMillis() {
            return index < 0 ? 0 : frames[index].at();
        }

        @Override
        public int read(short[] samples) throws EOFException {
            index++;
            if (index == frames.length) {
                throw new EOFException();
            }
            samples[0] = frames[index].audible() ? (short) 100 : 0;
            return 1;
        }

        @Override
        public boolean accept(short[] samples, int count) {
            return frames[index].completed();
        }

        @Override
        public String completedText() {
            return frames[index].text();
        }

        @Override
        public String partialText() {
            return frames[index].raw();
        }

        @Override
        public void reset() {
            resets++;
        }

        @Override
        public boolean hasDiscontinuity() {
            return frames[index].gap();
        }

        @Override
        public void close() {}
    }
}
