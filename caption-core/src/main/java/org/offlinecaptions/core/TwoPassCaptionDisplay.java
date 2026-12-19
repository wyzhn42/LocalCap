package org.offlinecaptions.core;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Presentation policy for streaming drafts followed by a slower corrected transcript. */
final class TwoPassCaptionDisplay {
    private static final long FINAL_HOLD_MS = 950;
    private static final long REPLAY_WINDOW_MS = 2_200;
    private static final long DRAFT_STABILITY_MS = 160;
    private static final long DRAFT_IDLE_MS = 5_000;
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern APOSTROPHES = Pattern.compile("['’]");

    private static final Pattern DRAFT_WORD = Pattern.compile("(?<![\\p{L}\\p{M}])[A-Z]+(?:['’][A-Z]+)*(?![\\p{L}\\p{M}])");
    private static final Pattern SENTENCE_GAP = Pattern.compile("[.!?][\\p{Pe}\\p{Pf}\"']*\\s+");
    private static final Set<String> KEPT_UPPERCASE = Set.of(
            "AI", "API", "CPU", "GPU", "GPS", "HTTP", "HTTPS", "ID", "NASA", "NATO", "PDF", "AM", "PM",
            "RAM", "SRT", "TV", "UK", "UN", "URL", "USA", "USB", "VPN", "WIFI");

    private long finalizedAt;
    private long draftStartedAt;
    private long draftVisibleAt;
    private String finalKey = "";
    private String previousRawKey = "";
    private String draftKey = "";
    private String visibleDraft = "";
    private String replayKey = "";
    private String lastPartial = "";
    private String lastPartialKey = "";

    void finalizeText(String completed, String raw, long now) {
        finalKey = key(completed);
        previousRawKey = key(raw);
        finalizedAt = now;
        clearDraft();
        visibleDraft = "";
        replayKey = "";
    }

    String present(String finalText, String partial, long now) {
        if (partial.isEmpty()) {
            clearDraft();
            replayKey = "";
            if (now - draftVisibleAt >= DRAFT_IDLE_MS) visibleDraft = "";
            return visibleDraft.isEmpty() ? finalText : visibleDraft;
        }
        String words = draftKey(partial);
        long sinceFinal = now - finalizedAt;
        boolean replay = !replayKey.isEmpty() && replayKey.equals(words);
        if (replay || (!finalText.isEmpty() && sinceFinal < REPLAY_WINDOW_MS
                && (looksLikeReplay(words, previousRawKey) || looksLikeReplay(words, finalKey)))) {
            replayKey = words;
            clearDraft();
            return visibleDraft.isEmpty() ? finalText : visibleDraft;
        }
        replayKey = "";
        if (finalText.isEmpty()) {
            visibleDraft = readableDraft(partial);
            draftVisibleAt = now;
            return visibleDraft;
        }
        if (words.isEmpty()) {
            clearDraft();
            return visibleDraft.isEmpty() ? finalText : visibleDraft;
        }
        if (!extendsDraft(draftKey, words)) {
            draftStartedAt = now;
        }
        draftKey = words;
        if (sinceFinal >= FINAL_HOLD_MS && now - draftStartedAt >= DRAFT_STABILITY_MS) {
            visibleDraft = readableDraft(partial);
            draftVisibleAt = now;
        }
        return visibleDraft.isEmpty() ? finalText : visibleDraft;
    }

    /** A raw repeat of the same words should not erase already-corrected capitalization or punctuation. */
    boolean isImmediateDowngrade(String previousFinal, String completed, String raw, long now) {
        return !previousFinal.isEmpty() && now - finalizedAt < REPLAY_WINDOW_MS
                && completed.equals(raw) && !completed.equals(previousFinal)
                && !finalKey.isEmpty() && finalKey.equals(key(completed))
                && (wordStyle(previousFinal) > wordStyle(completed));
    }

    void reset() {
        finalKey = "";
        previousRawKey = "";
        replayKey = "";
        visibleDraft = "";
        finalizedAt = 0;
        clearDraft();
    }

    void clearVisibleDraft() {
        visibleDraft = "";
        draftVisibleAt = 0;
        clearDraft();
    }

    private void clearDraft() {
        draftKey = "";
        draftStartedAt = 0;
    }

    private static boolean extendsDraft(String previous, String current) {
        return !previous.isEmpty() && (previous.equals(current) || current.startsWith(previous + " "));
    }

    private static boolean looksLikeReplay(String candidate, String prior) {
        if (candidate.indexOf(' ') < 0 || prior.isEmpty()) return false;
        if (candidate.equals(prior) || prior.startsWith(candidate + " ")) return true;
        // A decoder may briefly emit an overlapping tail rather than the whole previous phrase.
        return candidate.indexOf(' ', candidate.indexOf(' ') + 1) >= 0
                && prior.endsWith(" " + candidate);
    }

    static String readableDraft(String text) {
        if (text.codePoints().anyMatch(Character::isLowerCase)) return text;
        Matcher words = DRAFT_WORD.matcher(text);
        StringBuilder styled = new StringBuilder(text.length());
        int previous = 0;
        while (words.find()) {
            String word = words.group();
            String gap = text.substring(previous, words.start());
            boolean atSentenceStart = previous == 0 || SENTENCE_GAP.matcher(gap).find();
            boolean initials = word.length() == 1 && (adjacentInitial(text, words.start() - 2)
                    || adjacentInitial(text, words.end() + 1));
            boolean identifier = words.start() > 0 && Character.isDigit(text.charAt(words.start() - 1))
                    || words.end() < text.length() && Character.isDigit(text.charAt(words.end()));
            if (!KEPT_UPPERCASE.contains(word) && !initials && !identifier) {
                word = word.toLowerCase(Locale.ROOT);
                if (atSentenceStart || word.equals("i") || word.startsWith("i'") || word.startsWith("i’")) {
                    word = Character.toUpperCase(word.charAt(0)) + word.substring(1);
                }
            }
            styled.append(gap).append(word);
            previous = words.end();
        }
        return styled.append(text, previous, text.length()).toString();
    }

    private static boolean adjacentInitial(String text, int index) {
        if (index < 0 || index >= text.length() || !Character.isUpperCase(text.charAt(index))) return false;
        return index > 0 && text.charAt(index - 1) == '.' || index + 1 < text.length()
                && text.charAt(index + 1) == '.';
    }

    private static int wordStyle(String text) {
        int style = 0;
        if (text.codePoints().anyMatch(Character::isLowerCase)) style++;
        if (text.endsWith(".") || text.endsWith("?") || text.endsWith("!")) style++;
        return style;
    }

    private String draftKey(String text) {
        if (!text.equals(lastPartial)) {
            lastPartial = text;
            lastPartialKey = key(text);
        }
        return lastPartialKey;
    }

    private static String key(String text) {
        String untied = APOSTROPHES.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("");
        return SEPARATORS.matcher(untied).replaceAll(" ").trim();
    }
}
