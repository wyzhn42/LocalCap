package org.offlinecaptions.recognition.models;

import org.junit.Test;
import org.offlinecaptions.core.SubtitleCorrector.ChatMessage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class LocalLlmCorrectorTest {
    @Test
    public void buildsChatMlPromptAndCapsHistoryToLastSixMessages() {
        List<ChatMessage> history = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            history.add(new ChatMessage(i % 2 == 1 ? "user" : "assistant", "msg-" + i));
        }
        String prompt = LocalLlmCorrector.chatMlConversationPrompt(history);
        assertTrue(prompt.startsWith("<|im_start|>system\nYou are a helpful, concise assistant. /no_think<|im_end|>\n"));
        assertFalse(prompt.contains("msg-1"));
        assertFalse(prompt.contains("msg-2"));
        assertTrue(prompt.contains("<|im_start|>user\nmsg-3<|im_end|>\n"));
        assertTrue(prompt.contains("<|im_start|>assistant\nmsg-8<|im_end|>\n"));
        assertTrue(prompt.endsWith("<|im_start|>assistant\n<think>\n\n</think>\n\n"));
    }

    @Test
    public void cleansStopTokensAndThinkBlocks() {
        assertEquals("Hello!", LocalLlmCorrector.cleanReply("<think>reasoning</think>\nHello!<|im_end|>extra"));
        assertEquals("Hi there", LocalLlmCorrector.cleanReply("Hi there<|endoftext|>ignored"));
        assertEquals("Clean reply", LocalLlmCorrector.cleanReply("<think>Clean reply"));
        assertEquals("", LocalLlmCorrector.cleanReply(null));
    }

    @Test
    public void reportsRuntimeAvailableAndRejectsMissingModelAsset() throws IOException {
        assertTrue(LocalLlmCorrector.isRuntimeAvailable());
        Path tempDir = Files.createTempDirectory("local-llm-test");
        try {
            LocalLlmCorrector.open(tempDir);
            fail("Expected IOException when local GGUF asset is missing");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("Missing local LLM asset"));
        } finally {
            Files.deleteIfExists(tempDir);
        }
    }
}
