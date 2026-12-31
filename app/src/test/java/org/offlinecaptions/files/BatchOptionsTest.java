package org.offlinecaptions.files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.offlinecaptions.ai.SubtitleLanguages;
import org.offlinecaptions.files.FileSubtitleService.BatchOptions;

public class BatchOptionsTest {
    @Test
    public void sourceExportKeepsOriginalOnlyWithoutTranslation() {
        BatchOptions opts = BatchOptions.forExport(SubtitleLanguages.EXPORT_SOURCE);
        assertTrue(opts.generateOriginal());
        assertFalse(opts.generateTranslated());
        assertFalse(opts.needsTranslation());
        assertTrue(opts.hasAction());
        assertTrue(opts.needsOutputFolder());
    }

    @Test
    public void targetExportTranslatesAndDropsTemporaryOriginal() {
        BatchOptions opts = BatchOptions.forExport(SubtitleLanguages.EXPORT_TARGET);
        assertFalse(opts.generateOriginal());
        assertTrue(opts.generateTranslated());
        assertFalse(opts.bilingual());
        assertTrue(opts.needsTranslation());
    }

    @Test
    public void mergedExportWritesOneBilingualFile() {
        BatchOptions opts = BatchOptions.forExport(SubtitleLanguages.EXPORT_MERGED);
        assertTrue(opts.bilingual());
        assertFalse(opts.generateOriginal());
        assertTrue(opts.generateTranslated());
    }

    @Test
    public void bothExportKeepsSourceAndTranslation() {
        BatchOptions opts = BatchOptions.forExport(SubtitleLanguages.EXPORT_BOTH);
        assertTrue(opts.generateOriginal());
        assertTrue(opts.generateTranslated());
        assertFalse(opts.bilingual());
    }

    @Test
    public void filterActionableHandlesMediaAndSubtitlesUniformly() {
        var video = new FileSubtitleService.Input(null, "clip.mp4", "clip.mp4");
        var sub = new FileSubtitleService.Input(null, "clip.srt", "clip.srt");
        var mixed = java.util.List.of(video, sub);

        var sourceOnly = BatchOptions.forExport(SubtitleLanguages.EXPORT_SOURCE);
        assertEquals(mixed, FileSubtitleService.filterActionable(mixed, sourceOnly));

        var withTranslate = BatchOptions.forExport(SubtitleLanguages.EXPORT_TARGET);
        assertEquals(mixed, FileSubtitleService.filterActionable(mixed, withTranslate));

        var nothing = new BatchOptions(false, false, false);
        assertTrue(FileSubtitleService.filterActionable(mixed, nothing).isEmpty());
    }
}
