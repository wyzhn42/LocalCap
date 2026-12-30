package org.offlinecaptions.core;

import java.io.IOException;
import java.util.List;

/** Optional post-processing corrector/translator for file SRT batches and committed live utterances. */
public interface SubtitleCorrector {
    record Cue(int index, String timing, String text) {}

    record ChatMessage(String role, String content) {}

    record Options(boolean proofread, String targetLanguage, boolean bilingual) {
        public static final Options PROOFREAD_ONLY = new Options(true, "", false);

        public Options {
            targetLanguage = targetLanguage == null ? "" : targetLanguage.trim();
        }

        public boolean translates() {
            return !targetLanguage.isEmpty();
        }

        public boolean active() {
            return proofread || translates();
        }
    }

    static String systemPrompt(Options options) {
        Options effective = options == null ? Options.PROOFREAD_ONLY : options;
        if (!effective.translates()) {
            return "You are a subtitle proofreader. Fix speech recognition typos, punctuation, and proper noun "
                    + "consistency across lines without translating or adding explanations.";
        }
        if (effective.proofread()) {
            return "You are a subtitle editor and translator. Using the provided context for consistency, "
                    + "fix speech recognition errors and translate subtitles naturally into "
                    + effective.targetLanguage()
                    + ". Output only the translated text without explanations.";
        }
        return "You are a subtitle translator. Using the provided context for terminology and tone consistency, "
                + "translate subtitles naturally into " + effective.targetLanguage()
                + ". Output only the translated text without explanations.";
    }

    static String batchUserPrompt(List<Cue> cues, String priorContext, Options options) {
        Options effective = options == null ? Options.PROOFREAD_ONLY : options;
        StringBuilder user = new StringBuilder();
        if (priorContext != null && !priorContext.isBlank()) {
            user.append("Context:\n").append(priorContext.trim()).append("\n\n");
        }
        if (effective.translates()) {
            user.append(effective.proofread()
                            ? "Fix ASR errors and translate into "
                            : "Translate into ")
                    .append(effective.targetLanguage())
                    .append(". Return exactly ").append(cues.size())
                    .append(" lines using the [1]..[").append(cues.size())
                    .append("] prefix format (one subtitle per line), keeping meaning, tone, and order:\n");
        } else {
            user.append("Correct ASR typos, punctuation, and entity consistency. Return exactly ")
                    .append(cues.size())
                    .append(" lines using the [1]..[").append(cues.size())
                    .append("] prefix format (one subtitle per line), keeping meaning and order:\n");
        }
        for (int i = 0; i < cues.size(); i++) {
            user.append('[').append(i + 1).append("] ").append(cues.get(i).text().replace('\n', ' ')).append('\n');
        }
        return user.toString();
    }

    static String liveUserPrompt(String utterance, String recentContext, Options options) {
        Options effective = options == null ? Options.PROOFREAD_ONLY : options;
        StringBuilder user = new StringBuilder();
        if (recentContext != null && !recentContext.isBlank()) {
            user.append("Previous:\n").append(recentContext.trim()).append("\n\n");
        }
        if (effective.translates()) {
            user.append(effective.proofread()
                            ? "Fix ASR errors and translate into "
                            : "Translate into ")
                    .append(effective.targetLanguage())
                    .append(". Output only the translated subtitle line:\n");
        } else {
            user.append("Fix ASR typos and punctuation only. Output only the corrected subtitle line:\n");
        }
        user.append(utterance.trim());
        return user.toString();
    }

    static String applyBilingual(String original, String processed, Options options) {
        if (options == null || !options.translates() || !options.bilingual()) {
            return processed;
        }
        String orig = original == null ? "" : original.trim();
        String trans = processed == null ? "" : processed.trim();
        if (trans.isEmpty() || trans.equalsIgnoreCase(orig)) {
            return orig;
        }
        return orig + "\n" + trans;
    }

    /** Preferred batch size for file-subtitle processing. */
    default int preferredBatchSize() {
        return 10;
    }

    /**
     * Corrects/translates a batch of subtitle cues while preserving their count and order.
     * Returned list must have the exact same size as {@code cues}.
     */
    List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException;

    /**
     * Variant that allows callers to request an expanded output token budget when retrying
     * after a truncation or empty reasoning response.
     */
    default List<String> correctBatch(List<Cue> cues, String priorContext, int tokenBoost) throws IOException {
        return correctBatch(cues, priorContext);
    }

    /**
     * Corrects/translates a single finalized live-caption utterance using recent context.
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
