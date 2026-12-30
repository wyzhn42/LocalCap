package org.offlinecaptions.ai;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SubtitleLanguagesTest {
    @Test
    public void mapsPresetAndCustomLanguagesToBcp47Tags() {
        assertEquals("zh-CN", SubtitleLanguages.bcp47Tag("Simplified Chinese"));
        assertEquals("zh-TW", SubtitleLanguages.bcp47Tag("Traditional Chinese"));
        assertEquals("en-US", SubtitleLanguages.bcp47Tag("English"));
        assertEquals("ja-JP", SubtitleLanguages.bcp47Tag("Japanese"));
        assertEquals("ko-KR", SubtitleLanguages.bcp47Tag("Korean"));
        assertEquals("fr-FR", SubtitleLanguages.bcp47Tag("French"));
        assertEquals("de-DE", SubtitleLanguages.bcp47Tag("German"));
        assertEquals("es-ES", SubtitleLanguages.bcp47Tag("Spanish"));
        assertEquals("zh-HK", SubtitleLanguages.bcp47Tag("粤语"));
        assertEquals("pt-BR", SubtitleLanguages.bcp47Tag("pt_br"));
        assertEquals("en-GB", SubtitleLanguages.bcp47Tag("en-gb"));
    }

    @Test
    public void stripsOldSuffixesWithoutDroppingYearsAndDetectsTargetLoop() {
        assertEquals("Movie (2024)", SubtitleLanguages.stripKnownLanguageSuffix("Movie (2024).en-US.srt"));
        assertEquals("Episode 01", SubtitleLanguages.stripKnownLanguageSuffix("Episode 01.translated (3).srt"));
        assertEquals("Episode 01", SubtitleLanguages.stripKnownLanguageSuffix("Episode 01.en-US_zh-CN.srt"));
        assertEquals("en-US", SubtitleLanguages.extractLanguageTagFromFileName("Show S01E01.en-US.srt"));
        assertEquals("zh-CN", SubtitleLanguages.extractLanguageTagFromFileName("Show S01E01.en-US_zh-CN.srt"));
        assertTrue(SubtitleLanguages.isAlreadyTargetLanguage("Show.zh-CN.srt", "zh-CN"));
        assertTrue(SubtitleLanguages.isAlreadyTargetLanguage("Show.en-US_zh-CN.srt", "zh-CN"));
        assertTrue(SubtitleLanguages.isAlreadyTargetLanguage("Show.translated (2).srt", "zh-CN"));
        assertFalse(SubtitleLanguages.isAlreadyTargetLanguage("Show.en-US.srt", "zh-CN"));
    }

    @Test
    public void buildsSingleAndUnderscoreBilingualOutputSuffixes() {
        assertEquals("zh-CN", SubtitleLanguages.buildOutputSuffix("en-US", "zh-CN", false));
        assertEquals("en-US_zh-CN", SubtitleLanguages.buildOutputSuffix("en-US", "zh-CN", true));
        assertEquals("orig_zh-CN", SubtitleLanguages.buildOutputSuffix("", "zh-CN", true));
        assertEquals("zh-CN", SubtitleLanguages.buildOutputSuffix("zh-CN", "zh-CN", true));
    }
}
