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

    private static List<CaptionUpdate> process(Frame... frames) {
        ScriptedAudio stream = new ScriptedAudio(frames);
        CaptionSession session = new CaptionSession(1600, stream::elapsedMillis);
        List<CaptionUpdate> updates = new ArrayList<>();
        assertThrows(EOFException.class, () -> session.run(stream, stream, updates::add));
        return updates;
    }

    private record Frame(long at, boolean audible, boolean completed, String text, boolean gap) {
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
            return frames[index].text();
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
