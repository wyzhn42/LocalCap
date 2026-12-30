package org.offlinecaptions.recognition.models;

import net.ladenthin.llama.LlamaModel;
import net.ladenthin.llama.parameters.InferenceParameters;
import net.ladenthin.llama.parameters.ModelParameters;

import org.offlinecaptions.core.BatchLineParser;
import org.offlinecaptions.core.SubtitleCorrector;
import org.offlinecaptions.core.TranslationException;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Local GGUF subtitle corrector backed by the bundled llama.cpp Android JNI runtime.
 * Disables Qwen3 thinking mode for low-latency, deterministic subtitle correction.
 */
public final class LocalLlmCorrector implements SubtitleCorrector, Closeable {
    public static final String QWEN3_LLM_ID = "qwen3-llm-v1";
    private static final String MODEL_FILE = "llm/Qwen3-0.6B-Q4_K_M.gguf";

    private final LlamaModel model;
    private final Options options;

    private LocalLlmCorrector(LlamaModel model, Options options) {
        this.model = model;
        this.options = options == null ? Options.PROOFREAD_ONLY : options;
    }

    public static boolean isRuntimeAvailable() {
        return true;
    }

    public static LocalLlmCorrector open(Path verifiedAssets) throws IOException {
        return open(verifiedAssets, Options.PROOFREAD_ONLY);
    }

    public static LocalLlmCorrector open(Path verifiedAssets, Options options) throws IOException {
        Path modelPath = verifiedAssets.resolve(MODEL_FILE);
        if (!Files.isRegularFile(modelPath)) {
            throw new IOException("Missing local LLM asset: " + modelPath);
        }
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        try {
            ModelParameters modelParams = new ModelParameters()
                    .setModel(modelPath.toString())
                    .setCtxSize(3072)
                    .setThreads(threads)
                    .setReasoningBudget(0)
                    .disableLog();
            return new LocalLlmCorrector(new LlamaModel(modelParams), options);
        } catch (UnsatisfiedLinkError | RuntimeException failure) {
            throw new TranslationException(TranslationException.ErrorCode.TR_301,
                    "Unable to initialize local GGUF runtime: " + failure.getMessage(), failure);
        }
    }

    @Override
    public int preferredBatchSize() {
        return 8;
    }

    @Override
    public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
        return correctBatch(cues, priorContext, 1);
    }

    @Override
    public List<String> correctBatch(List<Cue> cues, String priorContext, int tokenBoost) throws IOException {
        if (cues.isEmpty()) {
            return List.of();
        }
        String user = SubtitleCorrector.batchUserPrompt(cues, priorContext, options);
        int perCue = options.translates() ? 128 : 80;
        int maxTokens = Math.min(2048, cues.size() * perCue * Math.max(1, tokenBoost));
        String raw = stripStopTokens(generate(chatMlPrompt(user, options), maxTokens));
        BatchLineParser.CleanResult cleaned = BatchLineParser.stripThinkAndFences(raw);
        if (cleaned.unclosedThink()) {
            throw new TranslationException(TranslationException.ErrorCode.TR_202,
                    "Local LLM output truncated inside think block");
        }
        if (cleaned.text().isBlank()) {
            throw new TranslationException(TranslationException.ErrorCode.TR_201,
                    "Local LLM returned empty reply");
        }
        BatchLineParser.ParseResult parsed = BatchLineParser.parseStrict(cleaned.text(), cues.size());
        if (options.translates() && parsed.missingCount() > 0) {
            throw new TranslationException(TranslationException.ErrorCode.TR_203,
                    "Local LLM returned " + parsed.matchedCount() + "/" + cues.size() + " lines");
        }
        List<String> resolved = new ArrayList<>(cues.size());
        for (int i = 0; i < cues.size(); i++) {
            String candidate = parsed.lines().get(i);
            resolved.add((candidate != null && !candidate.isBlank()) ? candidate : cues.get(i).text());
        }
        if (!options.translates() || !options.bilingual()) {
            return resolved;
        }
        List<String> combined = new ArrayList<>(cues.size());
        for (int i = 0; i < cues.size(); i++) {
            combined.add(SubtitleCorrector.applyBilingual(cues.get(i).text(), resolved.get(i), options));
        }
        return combined;
    }

    @Override
    public String correctLive(String utterance, String recentContext) throws IOException {
        if (utterance == null || utterance.isBlank()) {
            return utterance;
        }
        String user = SubtitleCorrector.liveUserPrompt(utterance, recentContext, options);
        String reply = cleanReply(generate(chatMlPrompt(user, options), options.translates() ? 192 : 128));
        if (reply.isEmpty()) {
            return utterance;
        }
        return SubtitleCorrector.applyBilingual(utterance, reply, options);
    }

    @Override
    public String chat(List<ChatMessage> history) throws IOException {
        if (history == null || history.isEmpty()) {
            return "";
        }
        return cleanReply(generate(chatMlConversationPrompt(history), 256));
    }

    private String generate(String prompt, int maxTokens) throws IOException {
        try {
            InferenceParameters params = new InferenceParameters(prompt)
                    .withNPredict(maxTokens)
                    .withTemperature(0.2f)
                    .withStopStrings("<|im_end|>", "<|endoftext|>");
            String result = model.complete(params);
            return result == null ? "" : result;
        } catch (RuntimeException error) {
            throw new TranslationException(TranslationException.ErrorCode.TR_302,
                    "Local LLM inference failed: " + error.getMessage(), error);
        }
    }

    private static String chatMlPrompt(String userMessage, Options options) {
        // /no_think disables Qwen3 thinking mode so correction and translation stay concise and fast.
        return "<|im_start|>system\n" + SubtitleCorrector.systemPrompt(options) + " /no_think<|im_end|>\n"
                + "<|im_start|>user\n" + userMessage + "<|im_end|>\n"
                + "<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    static String chatMlConversationPrompt(List<ChatMessage> history) {
        StringBuilder sb = new StringBuilder();
        sb.append("<|im_start|>system\nYou are a helpful, concise assistant. /no_think<|im_end|>\n");
        int start = Math.max(0, history.size() - 6);
        for (int i = start; i < history.size(); i++) {
            ChatMessage msg = history.get(i);
            String role = "assistant".equals(msg.role()) ? "assistant" : "user";
            String content = msg.content() == null ? "" : msg.content();
            sb.append("<|im_start|>").append(role).append('\n')
                    .append(content).append("<|im_end|>\n");
        }
        sb.append("<|im_start|>assistant\n<think>\n\n</think>\n\n");
        return sb.toString();
    }

    private static String stripStopTokens(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw;
        int endIdx = text.indexOf("<|im_end|>");
        int eotIdx = text.indexOf("<|endoftext|>");
        if (eotIdx >= 0 && (endIdx < 0 || eotIdx < endIdx)) {
            endIdx = eotIdx;
        }
        if (endIdx >= 0) {
            text = text.substring(0, endIdx);
        }
        return text;
    }

    static String cleanReply(String raw) {
        if (raw == null) {
            return "";
        }
        String text = stripStopTokens(raw);
        text = text.replaceAll("(?s)<think>.*?</think>", "").trim();
        if (text.startsWith("<think>")) {
            text = text.substring("<think>".length());
        }
        return text.trim();
    }

    public static List<String> parseNumberedLines(String reply, List<Cue> original) {
        return BatchLineParser.parseWithFallback(reply, original);
    }

    @Override
    public void close() {
        try {
            model.close();
        } catch (Exception ignored) {
            // Best-effort native release.
        }
    }
}
