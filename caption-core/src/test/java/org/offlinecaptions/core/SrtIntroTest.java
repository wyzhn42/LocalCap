package org.offlinecaptions.core;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.StringReader;
import java.io.StringWriter;
import java.time.Instant;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SrtIntroTest {
    @Test
    public void keepsSpeechTimestampsAndUsesLabeledNoSeparatorMetadata() throws Exception {
        String input = "1\n00:00:08,100 --> 00:00:09,300\n第一句\n第二行\n\n"
                + "2\n00:00:10,000 --> 00:00:11,800\n123\n\n";
        String out = apply(input, "Nemotron\n600M");
        assertEquals("1\n00:00:00,000 --> 00:00:02,000\n"
                        + "Subtitle tool: LocalCap\n"
                        + "2026-12-07 12:34 UTC  Speech model: Nemotron 600M  Hardware acceleration: Off (CPU)\n\n"
                        + "2\n00:00:08,100 --> 00:00:09,300\n第一句\n第二行\n\n"
                        + "3\n00:00:10,000 --> 00:00:11,800\n123\n\n",
                out);
        assertFalse(out.contains("|"));
        assertFalse(out.contains("·"));
        assertFalse(out.contains("/"));
    }

    @Test
    public void writesChineseMetadataWithMediaFileAndLanguageAndParsesBack() throws Exception {
        String input = "1\n00:00:05,000 --> 00:00:07,000\n你好\n\n";
        SrtIntro.Metadata meta = new SrtIntro.Metadata(
                Instant.parse("2026-12-30T01:06:00Z"),
                "/folder/sample_movie.mp4",
                SrtIntro.formatLanguageDisplay("en-US", "zh-CN", true, SrtIntro.Labels.CHINESE),
                "Nemotron",
                "NNAPI / CPU",
                SrtIntro.Labels.CHINESE);
        StringWriter output = new StringWriter();
        try (var reader = new BufferedReader(new StringReader(input))) {
            SrtIntro.write(reader, output, meta);
        }
        String result = output.toString();
        assertTrue(result.contains("字幕生成工具：LocalCap  字幕语言：en-US、zh-CN\n"));
        assertTrue(result.contains("视频文件：sample_movie.mp4\n"));
        assertTrue(result.contains("2026-12-30 01:06 UTC  识别模型：Nemotron  硬件加速：NNAPI + CPU\n"));
        assertFalse(result.contains("|"));
        assertFalse(result.contains("/"));

        List<SubtitleCorrector.Cue> cues = SrtBatchProcessor.parse(result);
        assertEquals(2, cues.size());
        assertTrue(SrtIntro.isIntroCue(cues.get(0)));
        SrtIntro.ParsedIntro parsed = SrtIntro.parseIntro(cues.get(0));
        assertNotNull(parsed);
        assertEquals("sample_movie.mp4", parsed.sourceMediaName());
        assertEquals("Nemotron", parsed.speechModel());
        assertEquals("NNAPI + CPU", parsed.executionDevice());
        assertEquals("en-US、zh-CN", parsed.languageTag());
    }

    @Test
    public void stripsLegacyPipeIntroAndReplacesWithCleanMetadata() throws Exception {
        String legacy = "1\n00:00:00,000 --> 00:00:02,000\n"
                + "LocalCap | 2026-12-27 15:37 UTC | Nemotron | CPU\n\n"
                + "2\n00:00:05,000 --> 00:00:07,000\nHello\n\n";
        SrtIntro.StripResult stripped = SrtIntro.stripIntro(legacy);
        assertTrue(stripped.hadIntro());
        assertNotNull(stripped.intro());
        assertEquals("Nemotron", stripped.intro().speechModel());
        assertEquals("CPU", stripped.intro().executionDevice());
        assertEquals(1, SrtBatchProcessor.parse(stripped.dialogueSrt()).size());

        String replaced = SrtIntro.replaceIntro(stripped.dialogueSrt(),
                new SrtIntro.Metadata(stripped.intro().generatedAt(), "ep01.mkv", "zh-CN",
                        stripped.intro().speechModel(), stripped.intro().executionDevice(),
                        SrtIntro.Labels.CHINESE));
        assertTrue(replaced.contains("字幕生成工具：LocalCap  字幕语言：zh-CN"));
        assertTrue(replaced.contains("视频文件：ep01.mkv"));
        assertFalse(replaced.contains("|"));
    }

    @Test
    public void omitsIntroForImmediateOrAbsentSpeechAndLeavesExternalAlone() throws Exception {
        String immediate = "1\n00:00:00,000 --> 00:00:02,000\nHello\n\n";
        assertEquals(immediate, apply(immediate, "Nemotron"));
        assertEquals("", apply("", "Nemotron"));
        SrtIntro.StripResult external = SrtIntro.stripIntro(immediate);
        assertFalse(external.hadIntro());
    }

    @Test
    public void shortensIntroToFitBeforeFirstSpeech() throws Exception {
        assertEquals("1\n00:00:00,000 --> 00:00:00,320\n"
                        + "Subtitle tool: LocalCap\n"
                        + "2026-12-07 12:34 UTC  Speech model: Whisper  Hardware acceleration: Off (CPU)\n\n"
                        + "2\n00:00:00,320 --> 00:00:02,000\nHello\n\n",
                apply("1\n00:00:00,320 --> 00:00:02,000\nHello\n\n", "Whisper"));
    }

    private static String apply(String srt, String model) throws Exception {
        StringWriter output = new StringWriter();
        try (var input = new BufferedReader(new StringReader(srt))) {
            SrtIntro.write(input, output, Instant.parse("2026-12-07T12:34:56Z"), model, "CPU");
        }
        return output.toString();
    }
}
