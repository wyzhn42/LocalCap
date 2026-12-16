package org.offlinecaptions.recognition.models;

import net.ladenthin.llama.LlamaModel;
import net.ladenthin.llama.parameters.InferenceParameters;
import net.ladenthin.llama.parameters.ModelParameters;

import org.offlinecaptions.core.SubtitleCorrector;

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

    private LocalLlmCorrector(LlamaModel model) {
        this.model = model;
    }

    public static boolean isRuntimeAvailable() {
        return true;
    }

    public static LocalLlmCorrector open(Path verifiedAssets) throws IOException {
        Path modelPath = verifiedAssets.resolve(MODEL_FILE);
        if (!Files.isRegularFile(modelPath)) {
            throw new IOException("Missing local LLM asset: " + modelPath);
        }
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        try {
            ModelParameters modelParams = new ModelParameters()
                    .setModel(modelPath.toString())
                    .setCtxSize(2048)
                    .setThreads(threads)
                    .setReasoningBudget(0)
                    .disableLog();
            return new LocalLlmCorrector(new LlamaModel(modelParams));
        } catch (UnsatisfiedLinkError | RuntimeException failure) {
            throw new IOException("Unable to initialize local GGUF runtime: " + failure.getMessage(), failure);
        }
    }

    @Override
    public List<String> correctBatch(List<Cue> cues, String priorContext) throws IOException {
        if (cues.isEmpty()) {
            return List.of();
        }
        StringBuilder user = new StringBuilder();
        if (priorContext != null && !priorContext.isBlank()) {
            user.append("Context:\n").append(priorContext.trim()).append("\n\n");
        }
        user.append("Correct ASR typos, punctuation, and entity consistency. Return exactly ")
            .append(cues.size())
            .append(" numbered lines (1..").append(cues.size()).append("), keeping meaning and order:\n");
        for (int i = 0; i < cues.size(); i++) {
            user.append(i + 1).append("| ").append(cues.get(i).text().replace('\n', ' ')).append('\n');
        }
        String reply = generate(chatMlPrompt(user.toString()), Math.min(1024, cues.size() * 48));
        return parseNumberedLines(reply, cues);
    }

    @Override
    public String correctLive(String utterance, String recentContext) throws IOException {
        if (utterance == null || utterance.isBlank()) {
            return utterance;
        }
        StringBuilder user = new StringBuilder();
        if (recentContext != null && !recentContext.isBlank()) {
            user.append("Previous:\n").append(recentContext.trim()).append("\n\n");
        }
        user.append("Fix ASR typos and punctuation only. Output only the corrected subtitle line:\n")
            .append(utterance.trim());
        String reply = cleanReply(generate(chatMlPrompt(user.toString()), 128));
        return reply.isEmpty() ? utterance : reply;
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
            throw new IOException("Local LLM inference failed: " + error.getMessage(), error);
        }
    }

    private static String chatMlPrompt(String userMessage) {
        // /no_think disables Qwen3 thinking mode so correction stays concise and fast.
        return "<|im_start|>system\nYou are a subtitle proofreader. Fix speech recognition errors, punctuation, and proper noun consistency without translating or adding explanations. /no_think<|im_end|>\n"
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

    static String cleanReply(String raw) {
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
        text = text.replaceAll("(?s)<think>.*?</think>", "").trim();
        if (text.startsWith("<think>")) {
            text = text.substring("<think>".length());
        }
        return text.trim();
    }

    public static List<String> parseNumberedLines(String reply, List<Cue> original) {
        List<String> out = new ArrayList<>(original.size());
        for (Cue cue : original) {
            out.add(cue.text());
        }
        if (reply == null || reply.isBlank()) {
            return out;
        }
        for (String line : reply.replace("\r\n", "\n").split("\n")) {
            String trimmed = line.trim();
            int sep = trimmed.indexOf('|');
            if (sep <= 0) sep = trimmed.indexOf('.');
            if (sep <= 0) continue;
            try {
                int idx = Integer.parseInt(trimmed.substring(0, sep).trim()) - 1;
                String text = trimmed.substring(sep + 1).trim();
                if (idx >= 0 && idx < out.size() && !text.isEmpty()) {
                    out.set(idx, text);
                }
            } catch (NumberFormatException ignored) {
                // Ignore non-numbered lines.
            }
        }
        return out;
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
