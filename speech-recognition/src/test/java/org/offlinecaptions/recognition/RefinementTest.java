package org.offlinecaptions.recognition;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RefinementTest {
    @Test
    public void acceptsOrdinarySpeechAndShortRepetitions() {
        assertTrue(TwoPassSpeechRecognizer.usefulRefinement("Wait, wait, that's my flight."));
        assertTrue(TwoPassSpeechRecognizer.usefulRefinement("[music] Let's go."));
    }

    @Test
    public void rejectsOnlySoundCuesWhitespaceAndPunctuation() {
        assertFalse(TwoPassSpeechRecognizer.usefulRefinement("(music) [applause]"));
        assertFalse(TwoPassSpeechRecognizer.usefulRefinement("   "));
        assertFalse(TwoPassSpeechRecognizer.usefulRefinement("..."));
    }

    @Test
    public void rejectsLoopingWhisperOutputIgnoringCaseAndPunctuation() {
        assertFalse(TwoPassSpeechRecognizer.usefulRefinement("Get, get, GET get!"));
    }
}
