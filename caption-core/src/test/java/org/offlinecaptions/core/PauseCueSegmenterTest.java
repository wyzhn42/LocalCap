package org.offlinecaptions.core;

import org.junit.Test;
import org.offlinecaptions.core.AudioPauses.Pause;
import org.offlinecaptions.core.TimedSpeechRecognizer.TimedText;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class PauseCueSegmenterTest {
    @Test public void splitsUnpunctuatedSpeechAtMeasuredPause() throws Exception {
        String first = "We should take the early train";
        String second = "but we need to buy tickets first";
        String[] pieces = (first + " " + second).split(" ");
        var text = new TimedText(first + " " + second, .12f, 4.65f, pieces,
                new float[]{.12f,.38f,.66f,.9f,1.06f,1.35f,2.82f,3.05f,3.2f,3.48f,3.67f,4.05f,4.65f});
        var buffer = new StringWriter();
        var out = new SrtWriter(buffer);
        PauseCueSegmenter.append(out, 0, 5_100_000, 0, text,
                List.of(new Pause(1_750_000, 2_800_000)));
        assertEquals(2, out.count());
        assertTrue(buffer.toString().contains("00:00:00,000 --> 00:00:02,740\n" + first));
        assertTrue(buffer.toString().contains("00:00:02,740 --> 00:00:05,100\n" + second));
    }

    @Test public void alignsSubwordsAcrossCaseAndPunctuationChanges() {
        assertArrayEquals(new long[]{200_000, 620_000, 1_020_000, 1_500_000},
                PauseCueSegmenter.aligned(new String[]{"hello","lets","go"},
                        new String[]{"▁He","llo","▁LET","'","S","▁go","."},
                        new float[]{.10f,.25f,.52f,.54f,.55f,.92f,1.0f},
                        100_000,100_000,1_500_000));
    }

    @Test public void rejectsUnrelatedOrMalformedTimes() {
        assertNull(PauseCueSegmenter.aligned(new String[]{"hello","there"},new String[]{"hello","world"},
                new float[]{.2f,.8f},0,0,1_000_000));
        assertNull(PauseCueSegmenter.aligned(new String[]{"hello","there"},new String[]{"hello","there"},
                new float[]{.8f,.2f},0,0,1_000_000));
        assertNull(PauseCueSegmenter.aligned(new String[]{"hello","there"},new String[]{"hello","there"},
                new float[]{.2f,Float.NaN},0,0,1_000_000));
    }

    @Test public void doesNotSplitAnArticleFromItsNounOnAWeakPause() throws Exception {
        var buffer = new StringWriter();
        var out = new SrtWriter(buffer);
        var result = new TimedText("Please open the new file", .1f, 2.2f,
                new String[]{"Please","open","the","new","file"}, new float[]{.1f,.5f,1.1f,1.8f,2.2f});
        PauseCueSegmenter.append(out,0,2_700_000,0,result, List.of(new Pause(1_350_000,1_750_000)));
        assertEquals(1,out.count());
        assertTrue(buffer.toString().contains("Please open the new file"));
    }

    @Test public void capsLineWidthAndPreservesWordsWithoutAnyTokenTimestamps() throws Exception {
        String words = "We need to get the work done before the meeting and then we should check all the files "
                + "because nobody has reviewed them since yesterday evening and the team is waiting";
        var buffer = new StringWriter();
        var out = new SrtWriter(buffer, 8, 10_000);
        long end = 20_700_000;
        PauseCueSegmenter.append(out,10_000_000,end,10_000_000,new TimedText(words,Float.NaN,Float.NaN),List.of());
        assertTrue(out.count() > 9);
        assertEquals(end/1000,out.lastEndMs());
        String[] blocks = buffer.toString().strip().split("\n\n");
        var reconstructed = new java.util.ArrayList<String>();
        for (String block : blocks) {
            String[] lines = block.split("\n");
            assertTrue(lines.length <= 4);
            for (int i=2;i<lines.length;i++) {
                assertTrue(SrtWriter.width(lines[i]) <= 42);
                reconstructed.add(lines[i]);
            }
        }
        assertEquals(words,String.join(" ", reconstructed));
        assertTrue(blocks[0].startsWith("9\n00:00:10,000"));
    }

    @Test public void silenceDetectorDoesNotReturnLeadingOrTrailingSilence() {
        AudioPauses detector = new AudioPauses(16_000);
        short[] samples=new short[320];
        for (int i=0;i<100;i++) {
            Arrays.fill(samples, (short)(i < 10 || (i>=35 && i<55) || i>=85 ? 0 : 4000));
            detector.accept(samples,samples.length);
        }
        assertEquals(List.of(new Pause(1_700_000,2_100_000)),detector.take(1_000_000));
        assertTrue(detector.take(3_000_000).isEmpty());
    }
}
