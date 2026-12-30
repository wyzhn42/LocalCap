package org.offlinecaptions.ai;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AiEndpointProberTest {
    @Test
    public void normalizesBareDomainsAndLocalHosts() {
        assertEquals("https://api.openai.com", AiEndpointProber.normalizeBase("api.openai.com/"));
        assertEquals("http://192.168.1.5:11434", AiEndpointProber.normalizeBase("192.168.1.5:11434"));
        assertEquals("http://localhost:8080", AiEndpointProber.normalizeBase("localhost:8080/"));
    }

    @Test
    public void generatesExpectedEndpointCandidates() {
        List<String> candidates = AiEndpointProber.candidateChatEndpoints("api.example.com");
        assertEquals(List.of(
                "https://api.example.com/v1/chat/completions",
                "https://api.example.com/chat/completions",
                "https://api.example.com/api/v1/chat/completions",
                "https://api.example.com/api/chat"), candidates);

        List<String> direct = AiEndpointProber.candidateChatEndpoints("https://api.example.com/v1/chat/completions");
        assertEquals(List.of("https://api.example.com/v1/chat/completions"), direct);
    }

    @Test
    public void parsesOpenAiAndOllamaModelLists() {
        assertEquals(List.of("gpt-4o-mini", "qwen-plus"),
                AiEndpointProber.parseModelList("{\"data\":[{\"id\":\"gpt-4o-mini\"},{\"id\":\"qwen-plus\"}]}"));
        assertEquals(List.of("qwen3:0.6b"),
                AiEndpointProber.parseModelList("{\"models\":[{\"name\":\"qwen3:0.6b\"}]}"));
        assertTrue(AiEndpointProber.parseModelList("not json").isEmpty());
    }

    @Test
    public void keepsHttpsForRemotePrefixDomainsAndHandlesIpv6AndUppercaseScheme() {
        assertEquals("https://localhost.attacker.example", AiEndpointProber.normalizeBase("localhost.attacker.example"));
        assertEquals("https://10.attacker.example", AiEndpointProber.normalizeBase("10.attacker.example"));
        assertEquals("https://192.168.attacker.example", AiEndpointProber.normalizeBase("192.168.attacker.example"));
        assertEquals("http://[::1]:11434", AiEndpointProber.normalizeBase("[::1]:11434"));
        assertEquals("https://api.openai.com", AiEndpointProber.normalizeBase("HTTPS://api.openai.com/"));
    }

    @Test
    public void rejectsOversizedResponseBodiesInReadStream() {
        boolean threw = false;
        try {
            AiEndpointProber.readStream(new java.io.ByteArrayInputStream(new byte[128]), 64);
        } catch (java.io.IOException expected) {
            threw = true;
        }
        assertTrue(threw);
    }

    @Test
    public void mapsThinkingDisableSchemeIdsAndOrdersCandidatesByEndpointAndModel() {
        for (ThinkingDisableScheme scheme : ThinkingDisableScheme.values()) {
            assertEquals(scheme, ThinkingDisableScheme.fromId(scheme.id()));
        }
        assertEquals(ThinkingDisableScheme.NONE, ThinkingDisableScheme.fromId("unknown_id"));
        assertEquals(ThinkingDisableScheme.NONE, ThinkingDisableScheme.fromId(""));

        assertEquals(List.of(ThinkingDisableScheme.OLLAMA_THINK_FALSE),
                ThinkingDisableScheme.candidatesFor(AiEndpointProber.FORMAT_OLLAMA, "qwen3:8b"));

        List<ThinkingDisableScheme> gpt5 = ThinkingDisableScheme.candidatesFor(
                AiEndpointProber.FORMAT_OPENAI, "gpt-5-mini");
        assertEquals(ThinkingDisableScheme.REASONING_EFFORT_NONE, gpt5.get(0));
        assertEquals(6, gpt5.size());

        List<ThinkingDisableScheme> gemini = ThinkingDisableScheme.candidatesFor(
                AiEndpointProber.FORMAT_OPENAI, "gemini-2.5-flash");
        assertEquals(ThinkingDisableScheme.REASONING_EFFORT_NONE, gemini.get(0));

        List<ThinkingDisableScheme> glm = ThinkingDisableScheme.candidatesFor(
                AiEndpointProber.FORMAT_OPENAI, "glm-4.5");
        assertEquals(ThinkingDisableScheme.THINKING_DISABLED, glm.get(0));

        List<ThinkingDisableScheme> doubao = ThinkingDisableScheme.candidatesFor(
                AiEndpointProber.FORMAT_OPENAI, "doubao-seed-1.6");
        assertEquals(ThinkingDisableScheme.THINKING_DISABLED, doubao.get(0));

        List<ThinkingDisableScheme> qwen = ThinkingDisableScheme.candidatesFor(
                AiEndpointProber.FORMAT_OPENAI, "qwen3-8b");
        assertEquals(ThinkingDisableScheme.ENABLE_THINKING_FALSE, qwen.get(0));
        assertEquals(ThinkingDisableScheme.CHAT_TEMPLATE_KWARGS, qwen.get(1));
    }

    @Test
    public void detectsExplicitThinkingConfigAndComputesStableConfigHash() {
        assertTrue(ThinkingDisableScheme.hasExplicitThinkingConfig("{\"enable_thinking\": false}"));
        assertTrue(ThinkingDisableScheme.hasExplicitThinkingConfig("{\"reasoning_effort\":\"low\"}"));
        assertTrue(ThinkingDisableScheme.hasExplicitThinkingConfig("{\"chat_template_kwargs\":{}}"));
        assertTrue(!ThinkingDisableScheme.hasExplicitThinkingConfig("{\"temperature\": 0.1}"));
        assertTrue(!ThinkingDisableScheme.hasExplicitThinkingConfig(""));

        String h1 = ThinkingDisableScheme.configHash("api.example.com/", "sk-1", "qwen3", "", "");
        String h2 = ThinkingDisableScheme.configHash("https://api.example.com", " sk-1 ", " qwen3 ", "", "");
        String h3 = ThinkingDisableScheme.configHash("https://api.example.com", "sk-2", "qwen3", "", "");
        String h4 = ThinkingDisableScheme.configHash("https://api.example.com", "sk-1", "qwen3", "", "{\"a\":1}");
        assertEquals(h1, h2);
        assertEquals(64, h1.length());
        assertTrue(!h1.equals(h3));
        assertTrue(!h1.equals(h4));
    }
}
