package org.offlinecaptions.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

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

    private static ByteBuffer pcm(int... samples) {
        ByteBuffer buffer = ByteBuffer.allocate(samples.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (int sample : samples) {
            buffer.putShort((short) sample);
        }
        return buffer.flip();
    }
}
