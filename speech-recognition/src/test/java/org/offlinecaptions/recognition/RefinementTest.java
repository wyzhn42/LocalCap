package org.offlinecaptions.recognition;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RefinementTest {
    @Test
    public void acceptsOrdinarySpeechAndShortRepetitions() {
        assertTrue(SherpaSpeechRecognizer.usefulRefinement("Wait, wait, that's my flight."));
        assertTrue(SherpaSpeechRecognizer.usefulRefinement("[music] Let's go."));
    }

    @Test
    public void rejectsOnlySoundCuesWhitespaceAndPunctuation() {
        assertFalse(SherpaSpeechRecognizer.usefulRefinement("(music) [applause]"));
        assertFalse(SherpaSpeechRecognizer.usefulRefinement("   "));
        assertFalse(SherpaSpeechRecognizer.usefulRefinement("..."));
    }

    @Test
    public void rejectsLoopingWhisperOutputIgnoringCaseAndPunctuation() {
        assertFalse(SherpaSpeechRecognizer.usefulRefinement("Get, get, GET get!"));
    }
}
