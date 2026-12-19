package org.offlinecaptions.recognition;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class MultilingualSegmentTest {
    private static final int RATE = 16_000;
    private static final short[] QUIET = new short[RATE / 10];
    private static final short[] VOICE = voice();

    @Test
    public void boundsLeadSilenceAndSkipsItWithoutDecoding() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        for (int i = 0; i < 11; i++) {
            assertFalse(segment.accept(QUIET, QUIET.length));
        }
        assertTrue(segment.accept(QUIET, QUIET.length));
        assertNull(segment.speech());
        segment.reset();
        assertFalse(segment.accept(VOICE, VOICE.length));
        assertEquals(0.0, segment.speech().firstSeconds(), 0.0001);
    }

    @Test
    public void endsAtNaturalPauseAndReturnsTimesInOriginalPcm() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        assertFalse(segment.accept(QUIET, QUIET.length));
        assertFalse(segment.accept(VOICE, VOICE.length));
        for (int i = 0; i < 5; i++) {
            assertFalse(segment.accept(QUIET, QUIET.length));
        }
        assertTrue(segment.accept(QUIET, QUIET.length));
        var speech = segment.speech();
        assertEquals(0.1, speech.firstSeconds(), 0.0001);
        assertEquals(0.2, speech.lastSeconds(), 0.0001);
        assertEquals(RATE * 300 / 1000, speech.audio().length);
    }

    @Test
    public void maxSegmentAndFileTailDoNotNeedSilence() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        for (int i = 0; i < 119; i++) {
            assertFalse(segment.accept(VOICE, VOICE.length));
        }
        assertTrue(segment.accept(VOICE, VOICE.length));
        assertEquals(12.0, segment.speech().lastSeconds(), 0.0001);
        segment.reset();
        assertFalse(segment.accept(VOICE, VOICE.length));
        assertFalse(segment.accept(VOICE, VOICE.length / 2));
        assertEquals(0.15, segment.speech().lastSeconds(), 0.0001);
    }

    @Test
    public void livePrefersAnEarlierPauseButDoesNotCutOnSyllableGaps() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        segment.beginLive();
        for (int i = 0; i < 17; i++) assertFalse(segment.accept(VOICE, VOICE.length));
        assertFalse(segment.accept(QUIET, QUIET.length));
        assertFalse(segment.accept(VOICE, VOICE.length));
        for (int i = 0; i < 2; i++) assertFalse(segment.accept(QUIET, QUIET.length));
        assertTrue(segment.accept(QUIET, QUIET.length));
        assertEquals(1.9, segment.speech().lastSeconds(), 0.0001);
    }

    @Test
    public void uninterruptedLiveSpeechIsBoundedAndProfileSurvivesReset() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        segment.beginLive();
        for (int run = 0; run < 2; run++) {
            for (int i = 0; i < 74; i++) assertFalse(segment.accept(VOICE, VOICE.length));
            assertTrue(segment.accept(VOICE, VOICE.length));
            assertEquals(7.5, segment.speech().lastSeconds(), 0.0001);
            segment.reset();
        }
    }

    @Test
    public void briefLiveNoiseDoesNotGetDecoded() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        segment.beginLive();
        assertFalse(segment.accept(VOICE, RATE / 50));
        for (int i = 0; i < 5; i++) assertFalse(segment.accept(QUIET, QUIET.length));
        assertTrue(segment.accept(QUIET, QUIET.length));
        assertNull(segment.speech());
    }

    @Test
    public void acceptsMultipleScriptsAndRejectsEmptyOutputs() {
        assertTrue(SherpaSpeechRecognizer.usefulMultilingualText("你好，世界！"));
        assertTrue(SherpaSpeechRecognizer.usefulMultilingualText("こんにちは。"));
        assertTrue(SherpaSpeechRecognizer.usefulMultilingualText("مرحبا"));
        assertTrue(SherpaSpeechRecognizer.usefulMultilingualText("Hi, 上海。"));
        assertFalse(SherpaSpeechRecognizer.usefulMultilingualText(" [音乐]（ ）"));
        assertFalse(SherpaSpeechRecognizer.usefulMultilingualText("。！？"));
        assertFalse(SherpaSpeechRecognizer.usefulMultilingualText(""));
    }

    @Test
    public void quietSpeechPassesInSilenceAndNoiseFloorAdapts() {
        MultilingualSegment segment = new MultilingualSegment(RATE);
        segment.beginLive();
        short[] quietSpeech = new short[RATE / 10];
        Arrays.fill(quietSpeech, (short) 140);
        // In true silence, threshold stays at ACTIVE_RMS (110), so 140 RMS speech is accepted.
        assertFalse(segment.accept(quietSpeech, quietSpeech.length));
        assertEquals(0.0, segment.speech().firstSeconds(), 0.0001);
        segment.reset();

        short[] hum = new short[RATE / 10];
        Arrays.fill(hum, (short) 105);
        for (int i = 0; i < 60; i++) {
            segment.accept(hum, hum.length);
            segment.reset();
        }
        for (int i = 0; i < 11; i++) {
            assertFalse(segment.accept(hum, hum.length));
        }
        assertTrue(segment.accept(hum, hum.length));
        assertNull(segment.speech());
    }

    private static short[] voice() {
        short[] data = new short[RATE / 10];
        Arrays.fill(data, (short) 2000);
        return data;
    }
}
