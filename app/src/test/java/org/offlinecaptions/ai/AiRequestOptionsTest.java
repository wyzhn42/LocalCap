package org.offlinecaptions.ai;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AiRequestOptionsTest {
    @Test
    public void detectsOpenCodeHostsAndInjectsSessionHeaderAutomatically() {
        assertTrue(AiRequestOptions.isOpenCodeUrl("https://opencode.ai/zen/go/v1/chat/completions"));
        assertTrue(AiRequestOptions.isOpenCodeUrl("https://api.opencode.ai/v1/chat/completions"));
        assertFalse(AiRequestOptions.isOpenCodeUrl("https://api.openai.com/v1/chat/completions"));

        Map<String, String> headers = AiRequestOptions.resolveHeaders(
                "https://opencode.ai/zen/go/v1/chat/completions", "sk-test", "", "ses_123", "req_456");
        assertEquals("Bearer sk-test", headers.get("Authorization"));
        assertEquals("ses_123", headers.get("x-opencode-session"));
    }

    @Test
    public void parsesLineAndJsonCustomHeadersWithPlaceholdersAndOverrides() {
        Map<String, String> lineHeaders = AiRequestOptions.resolveHeaders(
                "https://opencode.ai/zen/go/v1/chat/completions",
                "sk-secret",
                "# comment\nX-Title: LocalCap\nx-opencode-session: custom-{{session_id}}\nAuthorization: Token {{api_key}}\nX-Req: {{request_id}}",
                "ses_abc",
                "req_xyz");
        assertEquals("LocalCap", lineHeaders.get("X-Title"));
        assertEquals("custom-ses_abc", lineHeaders.get("x-opencode-session"));
        assertEquals("Token sk-secret", lineHeaders.get("Authorization"));
        assertEquals("req_xyz", lineHeaders.get("X-Req"));

        Map<String, String> jsonHeaders = AiRequestOptions.parseHeaders(
                "{\"HTTP-Referer\": \"https://example.com\", \"x-session\": \"{{session_id}}\"}",
                "ses_json", "req_1", "k");
        assertEquals("https://example.com", jsonHeaders.get("HTTP-Referer"));
        assertEquals("ses_json", jsonHeaders.get("x-session"));
    }

    @Test
    public void enforcesHttpsForRemoteApiKeysAndRedactsSecrets() throws Exception {
        AiRequestOptions.ensureTransportSafe("https://api.openai.com/v1/chat/completions", "sk-secret123456");
        AiRequestOptions.ensureTransportSafe("http://192.168.1.10:11434/api/chat", "sk-secret123456");
        AiRequestOptions.ensureTransportSafe("http://localhost:11434/api/chat", "sk-secret123456");

        boolean blocked = false;
        try {
            AiRequestOptions.ensureTransportSafe("http://api.openai.com/v1/chat/completions", "sk-secret123456");
        } catch (java.io.IOException expected) {
            blocked = true;
        }
        assertTrue(blocked);

        assertEquals("Invalid key [REDACTED] provided",
                AiRequestOptions.redactSecret("Invalid key sk-secret123456 provided", "sk-secret123456"));
    }

    @Test
    public void rejectsDomainPrefixSpoofingAndSupportsIpv6Loopback() throws Exception {
        assertFalse(AiRequestOptions.isLocalHost("http://10.attacker.example/v1/chat/completions"));
        assertFalse(AiRequestOptions.isLocalHost("http://192.168.attacker.example/v1/chat/completions"));
        assertFalse(AiRequestOptions.isLocalHost("http://172.16.attacker.example/v1/chat/completions"));
        assertTrue(AiRequestOptions.isLocalHost("http://[::1]:11434/api/chat"));
        assertTrue(AiRequestOptions.isLocalHost("http://172.20.1.5:11434/api/chat"));
        assertFalse(AiRequestOptions.isLocalHost("http://172.32.1.5:11434/api/chat"));

        boolean blockedSpoof = false;
        try {
            AiRequestOptions.ensureTransportSafe("http://10.attacker.example/v1/chat/completions", "sk-secret123456");
        } catch (java.io.IOException expected) {
            blockedSpoof = true;
        }
        assertTrue(blockedSpoof);
        AiRequestOptions.ensureTransportSafe("http://[::1]:11434/api/chat", "sk-secret123456");
    }

    @Test
    public void blocksRemoteHttpCustomAuthHeadersRedactsCustomSecretsAndRejectsCrlf() {
        Map<String, String> authHeaders = AiRequestOptions.resolveHeaders(
                "http://api.openai.com/v1/chat/completions", "",
                "Authorization: Bearer sk-custom-secret-999999\nX-API-Key: key-custom-888888", "s", "r");
        boolean blocked = false;
        try {
            AiRequestOptions.ensureTransportSafe("http://api.openai.com/v1/chat/completions", "", authHeaders);
        } catch (java.io.IOException expected) {
            blocked = true;
        }
        assertTrue(blocked);

        String redacted = AiRequestOptions.redactSecrets(
                "Bad token sk-custom-secret-999999 and key-custom-888888", "",
                "Authorization: Bearer sk-custom-secret-999999\nX-API-Key: key-custom-888888");
        assertEquals("Bad token [REDACTED] and [REDACTED]", redacted);

        Map<String, String> parsed = AiRequestOptions.parseHeaders(
                "{\"X-Test\": \"val1\\r\\nX-Injected: evil\", \"X-Safe\": \"ok\"}", "s", "r", "k");
        assertFalse(parsed.containsKey("X-Test"));
        assertEquals("ok", parsed.get("X-Safe"));
    }
}
