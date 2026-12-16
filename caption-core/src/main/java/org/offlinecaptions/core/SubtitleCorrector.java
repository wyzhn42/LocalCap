package org.offlinecaptions.core;

import java.io.IOException;
import java.util.List;

/** Optional post-processing corrector for file SRT batches and committed live utterances. */
public interface SubtitleCorrector {
    record Cue(int index, String timing, String text) {}

    record ChatMessage(String role, String content) {}

    /**
     * Corrects a batch of subtitle cues while preserving their count and order.
     * Returned list must have the exact same size as {@code cues}.
     */
    List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException;

    /**
     * Corrects a single finalized live-caption utterance using recent context.
     */
    String correctLive(String utterance, String recentContext) throws IOException;

    /**
     * Sends a multi-turn chat test history and returns the model's reply.
     */
    default String chat(List<ChatMessage> history) throws IOException {
        if (history == null || history.isEmpty()) {
            return "";
        }
        return correctLive(history.get(history.size() - 1).content(), "");
    }
}
