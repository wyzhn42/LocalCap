package org.offlinecaptions.files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.offlinecaptions.ai.SubtitleLanguages;
import org.offlinecaptions.files.FileSubtitleService.BatchOptions;

public class BatchOptionsTest {
    @Test
    public void sourceLanguageStillTranslatesExistingSubtitlesWhenTranslationIsOn() {
        BatchOptions opts = BatchOptions.forInputs(SubtitleLanguages.EXPORT_SOURCE, true, false);
        assertTrue(opts.generateOriginal());
        assertFalse(opts.generateTranslated());
        assertTrue(opts.translateExisting());
    }

    @Test
    public void subtitlesAreNotTranslatedWhenTranslationIsOff() {
        BatchOptions opts = BatchOptions.forInputs(SubtitleLanguages.EXPORT_SOURCE, false, false);
        assertFalse(opts.translateExisting());
    }

    @Test
    public void mergedExportWritesOneBilingualFile() {
        BatchOptions opts = BatchOptions.forInputs(SubtitleLanguages.EXPORT_MERGED, true, false);
        assertTrue(opts.bilingual());
        assertFalse(opts.generateOriginal());
        assertTrue(opts.generateTranslated());
    }

    @Test
    public void bothExportKeepsSourceAndTranslation() {
        BatchOptions opts = BatchOptions.forInputs(SubtitleLanguages.EXPORT_BOTH, true, false);
        assertTrue(opts.generateOriginal());
        assertTrue(opts.generateTranslated());
        assertFalse(opts.bilingual());
    }

    @Test
    public void removingSubtitlesSkipsTranslatingThem() {
        BatchOptions opts = BatchOptions.forInputs(SubtitleLanguages.EXPORT_TARGET, true, true);
        assertFalse(opts.translateExisting());
        assertTrue(opts.removeSubtitles());
        assertEquals(true, opts.onlyRemove() || opts.hasMediaAction());
    }

    @Test
    public void filterActionableSkipsUnconfiguredFileTypes() {
        var video = new FileSubtitleService.Input(null, "clip.mp4", "clip.mp4");
        var sub = new FileSubtitleService.Input(null, "clip.srt", "clip.srt");
        var mixed = java.util.List.of(video, sub);

        var mediaOnly = BatchOptions.forInputs(SubtitleLanguages.EXPORT_SOURCE, false, false);
        assertEquals(java.util.List.of(video), FileSubtitleService.filterActionable(mixed, mediaOnly));

        var mixedTranslate = BatchOptions.forInputs(SubtitleLanguages.EXPORT_SOURCE, true, false);
        assertEquals(mixed, FileSubtitleService.filterActionable(mixed, mixedTranslate));

        var removeOnly = new BatchOptions(false, false, false, true, false);
        assertEquals(java.util.List.of(sub), FileSubtitleService.filterActionable(mixed, removeOnly));

        var nothing = new BatchOptions(false, false, false, false, false);
        assertTrue(FileSubtitleService.filterActionable(mixed, nothing).isEmpty());
    }
}
