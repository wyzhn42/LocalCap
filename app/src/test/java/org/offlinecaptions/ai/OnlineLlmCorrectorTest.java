package org.offlinecaptions.ai;

import org.junit.Test;
import org.offlinecaptions.core.SubtitleCorrector.ChatMessage;
import org.offlinecaptions.core.TranslationException.ErrorCode;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OnlineLlmCorrectorTest {
    @Test
    public void normalizesEndpointAndUsesDefaultModelFallback() {
        OnlineLlmCorrector bare = new OnlineLlmCorrector("api.example.com", "", "");
        assertEquals("https://api.example.com/v1/chat/completions", bare.endpointUrl());
        assertEquals("gpt-4o-mini", bare.model());
        assertEquals(10, bare.preferredBatchSize());

        OnlineLlmCorrector direct = new OnlineLlmCorrector("http://localhost:11434/api/chat", "key", "qwen3:0.6b");
        assertEquals("http://localhost:11434/api/chat", direct.endpointUrl());
        assertEquals("qwen3:0.6b", direct.model());
    }

    @Test
    public void trimsHistoryAndSummarizesLongErrorBodies() {
        List<ChatMessage> history = new ArrayList<>();
        for (int i = 1; i <= 14; i++) {
            history.add(new ChatMessage("user", "m" + i));
        }
        List<ChatMessage> trimmed = OnlineLlmCorrector.trimHistory(history, 10);
        assertEquals(10, trimmed.size());
        assertEquals("m5", trimmed.get(0).content());
        assertEquals("m14", trimmed.get(9).content());
        assertTrue(OnlineLlmCorrector.trimHistory(null, 10).isEmpty());

        String longHtml = "<html>\n  <body> " + "x".repeat(300) + " </body></html>";
        String summarized = OnlineLlmCorrector.summarizeErrorBody(longHtml);
        assertEquals(241, summarized.length());
        assertTrue(summarized.endsWith("…"));
    }

    @Test
    public void mapsHttpStatusAndParsesRetryAfterSafely() {
        assertEquals(ErrorCode.TR_401, OnlineLlmCorrector.mapHttpStatus(401));
        assertEquals(ErrorCode.TR_401, OnlineLlmCorrector.mapHttpStatus(403));
        assertEquals(ErrorCode.TR_404, OnlineLlmCorrector.mapHttpStatus(400));
        assertEquals(ErrorCode.TR_404, OnlineLlmCorrector.mapHttpStatus(404));
        assertEquals(ErrorCode.TR_429, OnlineLlmCorrector.mapHttpStatus(429));
        assertEquals(ErrorCode.TR_5XX, OnlineLlmCorrector.mapHttpStatus(408));
        assertEquals(ErrorCode.TR_5XX, OnlineLlmCorrector.mapHttpStatus(503));
        assertEquals(5, OnlineLlmCorrector.parseRetryAfterSeconds("5"));
        assertEquals(30, OnlineLlmCorrector.parseRetryAfterSeconds("120"));
        assertEquals(0, OnlineLlmCorrector.parseRetryAfterSeconds("invalid"));
    }
}
