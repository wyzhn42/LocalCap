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
}
