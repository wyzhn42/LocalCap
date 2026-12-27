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
}
