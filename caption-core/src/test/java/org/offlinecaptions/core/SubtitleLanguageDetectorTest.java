package org.offlinecaptions.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SubtitleLanguageDetectorTest {
    @Test
    public void detectsScriptsAndLatinLanguages() {
        assertEquals("en-US", SubtitleLanguageDetector.detectBcp47(
                "1\n00:00:02,000 --> 00:00:04,000\nWe gotta get to school and you know it.\n"));
        assertEquals("zh-CN", SubtitleLanguageDetector.detectBcp47(
                "我们现在去学校吧，别让大家等太久了。"));
        assertEquals("zh-TW", SubtitleLanguageDetector.detectBcp47(
                "我們現在去學校吧，別讓大家等太久了。"));
        assertEquals("ja-JP", SubtitleLanguageDetector.detectBcp47(
                "今日はいい天気ですね、散歩しましょう。"));
        assertEquals("ko-KR", SubtitleLanguageDetector.detectBcp47(
                "오늘 날씨가 정말 좋아요, 같이 산책해요."));
        assertEquals("ru-RU", SubtitleLanguageDetector.detectBcp47(
                "Привет, как дела сегодня?"));
        assertEquals("fr-FR", SubtitleLanguageDetector.detectBcp47(
                "C'est une très bonne idée pour nous et vous."));
        assertEquals("de-DE", SubtitleLanguageDetector.detectBcp47(
                "Das ist nicht möglich, wir haben keine Zeit für das."));
        assertEquals("es-ES", SubtitleLanguageDetector.detectBcp47(
                "Hola, ¿cómo estás? Vamos para la casa con todos."));
    }

    @Test
    public void mapsIsoCodesAndSkipsLocalCapIntro() {
        assertEquals("en-US", SubtitleLanguageDetector.isoToDefaultBcp47("eng", ""));
        assertEquals("zh-CN", SubtitleLanguageDetector.isoToDefaultBcp47("zho", "这是简体中文"));
        assertEquals("zh-TW", SubtitleLanguageDetector.isoToDefaultBcp47("zh", "這是繁體中文"));
        assertEquals("ja-JP", SubtitleLanguageDetector.isoToDefaultBcp47("jpn", ""));
        assertEquals("pt-BR", SubtitleLanguageDetector.isoToDefaultBcp47("pt_br", ""));
        assertEquals("zh-HK", SubtitleLanguageDetector.isoToDefaultBcp47("yue", ""));

        String srt = "1\n00:00:00,000 --> 00:00:02,000\nLocalCap | 2026-12-27 15:37 UTC | Nemotron | CPU\n\n"
                + "2\n00:00:05,000 --> 00:00:07,000\n今日はいい天気ですね\n";
        assertEquals("ja-JP", SubtitleLanguageDetector.detectBcp47(srt));
    }
}
