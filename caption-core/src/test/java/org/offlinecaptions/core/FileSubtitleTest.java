package org.offlinecaptions.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class FileSubtitleTest {
    @Test
    public void resamplesStereoAcrossCodecBufferBoundaries() {
        PcmResampler resampler = new PcmResampler(48_000, 16_000, 2, false);
        assertArrayEquals(new short[0], resampler.convert(pcm(600, 200)));
        assertArrayEquals(new short[] {400}, resampler.convert(pcm(800, 0, 800, 0)));
    }

    @Test
    public void preservesDurationAtFractionalSampleRate() {
        PcmResampler resampler = new PcmResampler(44_100, 16_000, 1, false);
        int frames = 0;
        for (int index = 0; index < 100; index++) {
            frames += resampler.convert(ByteBuffer.allocate(441 * Short.BYTES)).length;
        }
        assertEquals(16_000, frames);
    }

    @Test
    public void writesOrderedSrtCuesWithMillisecondTimestamps() throws Exception {
        StringWriter output = new StringWriter();
        SrtWriter writer = new SrtWriter(output);
        writer.append(1_110_900, 2_000_000, "  First cue.\n");
        writer.append(1_950_000, 3_400_200, "Second  cue.");
        writer.append(3_500_000, 3_900_000, " ");
        assertEquals(2, writer.count());
        assertEquals("1\n00:00:01,110 --> 00:00:02,000\nFirst cue.\n\n"
                + "2\n00:00:02,000 --> 00:00:03,400\nSecond cue.\n\n", output.toString());
    }

    @Test
    public void splitsChineseAndEnglishSentencesWithoutDroppingPunctuation() throws Exception {
        StringWriter output = new StringWriter();
        SrtWriter writer = new SrtWriter(output);
        writer.append(0, 9_000_000, "第一句没有空格。第二句说“好了！” Dr. Lee measured 3.5 cm. Next sentence.");
        assertEquals(4, writer.count());
        String srt = output.toString();
        assertTrue(srt.contains("\n第一句没有空格。\n\n"));
        assertTrue(srt.contains("\n第二句说“好了！”\n\n"));
        assertTrue(srt.contains("\nDr. Lee measured 3.5 cm.\n\n"));
        assertTrue(srt.endsWith("Next sentence.\n\n"));
    }

    @Test
    public void wrapsAndSplitsUnpunctuatedCjkAndEnglishWithoutLosingText() throws Exception {
        for (String text : new String[] {"我们现在测试没有标点而且没有空格的长字幕".repeat(7),
                "one two three four five six seven eight nine ten eleven twelve ".repeat(5).trim()}) {
            StringWriter output = new StringWriter();
            SrtWriter writer = new SrtWriter(output);
            writer.append(1_000_000, 31_000_000, text);
            StringBuilder combined = new StringBuilder();
            long previous = 1_000;
            assertTrue(writer.count() > 3);
            for (String block : output.toString().trim().split("\n\n")) {
                String[] lines = block.split("\n");
                assertTrue(lines.length >= 3 && lines.length <= 4);
                String[] timestamps = lines[1].split(" --> ");
                long start = millis(timestamps[0]);
                long end = millis(timestamps[1]);
                assertEquals(previous, start);
                assertTrue(end > start);
                assertTrue(end - start < 7_500);
                previous = end;
                for (int i = 2; i < lines.length; i++) {
                    int max = text.contains(" ") ? 42 : 21;
                    assertTrue(lines[i].length() <= max);
                    combined.append(lines[i].replace(" ", ""));
                }
            }
            assertEquals(31_000L, previous);
            assertEquals(text.replace(" ", ""), combined.toString());
        }
    }

    @Test
    public void resumedWriterContinuesCueNumbersAndClipsOverlap() throws Exception {
        StringWriter output = new StringWriter();
        SrtWriter writer = new SrtWriter(output, 6, 2_300);
        writer.append(2_100_000, 3_200_000, "Resumed caption.");
        assertEquals(7, writer.count());
        assertEquals(3_200L, writer.lastEndMs());
        assertEquals("7\n00:00:02,300 --> 00:00:03,200\nResumed caption.\n\n", output.toString());
    }

    @Test
    public void subCueDurationNeverProducesZeroLengthOrDropsText() throws Exception {
        StringWriter output = new StringWriter();
        SrtWriter writer = new SrtWriter(output);
        writer.append(0, 1_000, "一。二。三。");
        assertEquals(1, writer.count());
        assertEquals("1\n00:00:00,000 --> 00:00:00,001\n一。\n二。\n三。\n\n", output.toString());
    }

    @Test
    public void groupsVeryShortAdjacentSentencesInsteadOfFlashing() throws Exception {
        StringWriter output = new StringWriter();
        SrtWriter writer = new SrtWriter(output);
        writer.append(0, 1_000_000, "嗯。对。");
        assertEquals(1, writer.count());
        assertEquals("1\n00:00:00,000 --> 00:00:01,000\n嗯。\n对。\n\n", output.toString());
    }

    @Test
    public void liveSentenceLinesKeepOriginalScriptsAndDecimalPoints() {
        assertEquals("第一句。\nこんにちは！\nDr. Lee measured 3.5 cm.\nمرحبا؟",
                SrtWriter.sentenceLines("第一句。こんにちは！ Dr. Lee measured 3.5 cm. مرحبا؟"));
        assertEquals("原样输出", SrtWriter.sentenceLines("原样输出"));
        assertEquals("", SrtWriter.sentenceLines(" "));
    }

    private static long millis(String timestamp) {
        String[] values = timestamp.split("[:,]");
        return Long.parseLong(values[0]) * 3_600_000L + Long.parseLong(values[1]) * 60_000L
                + Long.parseLong(values[2]) * 1_000L + Long.parseLong(values[3]);
    }

    private static ByteBuffer pcm(int... samples) {
        ByteBuffer buffer = ByteBuffer.allocate(samples.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (int sample : samples) {
            buffer.putShort((short) sample);
        }
        return buffer.flip();
    }
}
