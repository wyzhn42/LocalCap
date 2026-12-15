package org.offlinecaptions.files;

import org.junit.Test;
import org.offlinecaptions.files.FileAudioDecoder.AudioTrackInfo;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FileAudioTrackSelectionTest {
    @Test
    public void autoPrefersEnglishTrackForEnglishModels() {
        List<AudioTrackInfo> tracks = List.of(
                new AudioTrackInfo(0, 0, "jpn", 2, 48_000, "audio/mp4a-latm"),
                new AudioTrackInfo(1, 1, "eng", 2, 48_000, "audio/mp4a-latm")
        );
        assertEquals(1, FileAudioDecoder.selectTrack(tracks, "auto", "nemotron").index());
        assertEquals(1, FileAudioDecoder.selectTrack(tracks, "auto", "whisper").index());
        assertEquals(0, FileAudioDecoder.selectTrack(tracks, "auto", "qwen").index());
    }

    @Test
    public void explicitLanguageAndFirstOverrideWorkWithFallback() {
        List<AudioTrackInfo> tracks = List.of(
                new AudioTrackInfo(2, 0, "zho", 2, 48_000, "audio/mp4a-latm"),
                new AudioTrackInfo(3, 1, "en-US", 2, 48_000, "audio/mp4a-latm")
        );
        assertEquals(2, FileAudioDecoder.selectTrack(tracks, "first", "nemotron").index());
        assertEquals(3, FileAudioDecoder.selectTrack(tracks, "en", "qwen").index());
        assertEquals(2, FileAudioDecoder.selectTrack(tracks, "ja", "qwen").index());
    }

    @Test
    public void qwenLanguageHintNormalizesIsoCodes() {
        assertEquals("English", FileAudioDecoder.qwenLanguageHint("eng"));
        assertEquals("Chinese", FileAudioDecoder.qwenLanguageHint("zh-CN"));
        assertEquals("Japanese", FileAudioDecoder.qwenLanguageHint("jpn"));
        assertNull(FileAudioDecoder.qwenLanguageHint("und"));
        assertNull(FileAudioDecoder.qwenLanguageHint(""));
    }
}
