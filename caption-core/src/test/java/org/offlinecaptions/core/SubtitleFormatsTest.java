package org.offlinecaptions.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class SubtitleFormatsTest {
    @Test
    public void recognizesSupportedExtensions() {
        assertTrue(SubtitleFormats.isSubtitleName("Folder/Episode 1.ASS"));
        assertTrue(SubtitleFormats.isSubtitleName("a.vtt"));
        assertTrue(SubtitleFormats.isSubtitleName("a.lrc"));
        assertFalse(SubtitleFormats.isSubtitleName("a.mp4"));
        assertFalse(SubtitleFormats.isSubtitleName("srt"));
        assertEquals("srt", SubtitleFormats.outputExtension("movie.mkv"));
    }

    @Test
    public void srtPassesThroughUnchanged() {
        String srt = "1\n00:00:01,000 --> 00:00:02,000\nHi\n\n";
        assertEquals(srt, SubtitleFormats.toSrt(srt, "a.srt"));
        assertEquals(srt, SubtitleFormats.fromSrt(srt, "a.srt", srt));
    }

    @Test
    public void vttRoundTrip() {
        String vtt = "WEBVTT\n\nNOTE comment\n\nintro\n00:01.000 --> 00:02.500 align:start\n<v Bob>Hello &amp; welcome</v>\n\n"
                + "01:00:03.000 --> 01:00:04.000\nSecond\n";
        String srt = SubtitleFormats.toSrt(vtt, "a.vtt");
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(srt);
        assertEquals(2, cues.size());
        assertEquals("00:00:01,000 --> 00:00:02,500", cues.get(0).timing());
        assertEquals("Hello & welcome", cues.get(0).text());
        assertEquals("01:00:03,000 --> 01:00:04,000", cues.get(1).timing());

        String back = SubtitleFormats.fromSrt(srt, "a.vtt", vtt);
        assertTrue(back.startsWith("WEBVTT\n\n00:00:01.000 --> 00:00:02.500\nHello &amp; welcome"));
    }

    @Test
    public void vttSkipsNoteStyleAndRegionBlocksContainingArrow() {
        String vtt = "WEBVTT\n\nNOTE\n00:00.000 --> 00:01.000\nComment line\n \nSTYLE\n::cue { color: white; }\n\n"
                + "REGION\nid:r1\n\n00:02.000 --> 00:03.000\nReal cue\n";
        String srt = SubtitleFormats.toSrt(vtt, "a.vtt");
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(srt);
        assertEquals(1, cues.size());
        assertEquals("Real cue", cues.get(0).text());
    }

    @Test
    public void assKeepsHeadersAndReplacesDialogueText() {
        String ass = "[Script Info]\nTitle: Demo\n\n[V4+ Styles]\nFormat: Name\nStyle: Default\n\n[Events]\n"
                + "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                + "Comment: 0,0:00:00.00,0:00:01.00,Default,,0,0,0,,ignored\n"
                + "Dialogue: 0,0:00:01.50,0:00:03.00,Default,,0,0,0,,{\\an8}Hello, world\\Nsecond line\n"
                + "Dialogue: 0,0:00:03.10,0:00:03.90,Default,,0,0,0,,{\\p1}m 0 0 l 100 0 100 100{\\p0}\n"
                + "Dialogue: 0,0:00:04.00,0:00:05.25,Default,,0,0,0,,{\\i1}{\\i0}\n"
                + "Dialogue: 1,0:00:06.00,0:00:07.00,Default,,0,0,0,,Bye\n";
        String srt = SubtitleFormats.toSrt(ass, "a.ass");
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(srt);
        assertEquals(2, cues.size());
        assertEquals("00:00:01,500 --> 00:00:03,000", cues.get(0).timing());
        assertEquals("Hello, world\nsecond line", cues.get(0).text());
        assertEquals("Bye", cues.get(1).text());

        String edited = srt.replace("Bye", "Bye\n再见");
        String back = SubtitleFormats.fromSrt(edited, "a.ass", ass);
        assertTrue(back.contains("Title: Demo"));
        assertTrue(back.contains("Comment: 0,0:00:00.00,0:00:01.00,Default,,0,0,0,,ignored"));
        assertTrue(back.contains("{\\p1}m 0 0 l 100 0 100 100{\\p0}"));
        assertTrue(back.contains("Dialogue: 0,0:00:01.50,0:00:03.00,Default,,0,0,0,,Hello, world\\Nsecond line"));
        assertTrue(back.contains("Dialogue: 1,0:00:06.00,0:00:07.00,Default,,0,0,0,,Bye\\N再见"));
        assertTrue(back.contains("{\\i1}{\\i0}"));
    }

    @Test
    public void assWithChangedCueCountFallsBackToMinimalFile() {
        String ass = "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                + "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,One\n";
        String srt = "1\n00:00:01,000 --> 00:00:02,000\nOne\n\n2\n00:00:03,000 --> 00:00:04,000\nTwo\n\n";
        String back = SubtitleFormats.fromSrt(srt, "a.ass", ass);
        assertTrue(back.contains("[V4+ Styles]"));
        assertTrue(back.contains("Dialogue: 0,0:00:03.00,0:00:04.00,Default,,0,0,0,,Two"));
    }

    @Test
    public void lrcUsesNextLineAsCueEndAndWritesBilingualLines() {
        String lrc = "[ar:Singer]\n[00:01.00]First\n[00:03.50][00:09.00]Second\n";
        String srt = SubtitleFormats.toSrt(lrc, "a.lrc");
        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(srt);
        assertEquals(3, cues.size());
        assertEquals("00:00:01,000 --> 00:00:03,500", cues.get(0).timing());
        assertEquals("00:00:09,000 --> 00:00:14,000", cues.get(2).timing());

        String back = SubtitleFormats.fromSrt(
                "1\n00:00:01,236 --> 00:00:03,500\nFirst\n第一\n\n", "a.lrc", lrc);
        assertTrue(back.startsWith("[ar:Singer]\n"));
        assertTrue(back.contains("[00:01.24]First\n[00:01.24]第一\n"));
    }

    @Test
    public void sbvRoundTripAndMimeTypes() {
        String sbv = "0:00:01.000,0:00:02.000\nHello\n  \n0:00:03.000,0:00:04.500\nWorld\n";
        String srt = SubtitleFormats.toSrt(sbv, "a.sbv");
        assertEquals(2, SrtBatchProcessor.parse(srt).size());
        assertEquals("0:00:01.000,0:00:02.000\nHello\n\n0:00:03.000,0:00:04.500\nWorld\n\n",
                SubtitleFormats.fromSrt(srt, "a.sbv", sbv));
        assertEquals("application/x-subrip", SubtitleFormats.mimeType("a.srt"));
        assertEquals("text/vtt", SubtitleFormats.mimeType("a.vtt"));
        assertEquals("application/octet-stream", SubtitleFormats.mimeType("a.ass"));
        assertEquals("application/octet-stream", SubtitleFormats.mimeType("a.ssa"));
        assertEquals("application/octet-stream", SubtitleFormats.mimeType("a.lrc"));
        assertEquals("application/octet-stream", SubtitleFormats.mimeType("a.sbv"));
    }

    @Test
    public void decodeHandlesBomsAndLegacyEncodings() {
        assertEquals("你好", SubtitleFormats.decode(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF,
                (byte) 0xE4, (byte) 0xBD, (byte) 0xA0, (byte) 0xE5, (byte) 0xA5, (byte) 0xBD}));
        byte[] utf16 = "你好".getBytes(StandardCharsets.UTF_16LE);
        byte[] withBom = new byte[utf16.length + 2];
        withBom[0] = (byte) 0xFF;
        withBom[1] = (byte) 0xFE;
        System.arraycopy(utf16, 0, withBom, 2, utf16.length);
        assertEquals("你好", SubtitleFormats.decode(withBom));
        byte[] utf32 = "你好".getBytes(Charset.forName("UTF-32LE"));
        byte[] utf32Bom = new byte[utf32.length + 4];
        utf32Bom[0] = (byte) 0xFF;
        utf32Bom[1] = (byte) 0xFE;
        System.arraycopy(utf32, 0, utf32Bom, 4, utf32.length);
        assertEquals("你好", SubtitleFormats.decode(utf32Bom));
        assertEquals("你好", SubtitleFormats.decode("你好".getBytes(Charset.forName("GB18030"))));
    }
}
