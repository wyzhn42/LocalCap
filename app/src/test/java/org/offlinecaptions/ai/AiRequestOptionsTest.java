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
                "# comment\nX-Title: TS Captions\nx-opencode-session: custom-{{session_id}}\nAuthorization: Token {{api_key}}\nX-Req: {{request_id}}",
                "ses_abc",
                "req_xyz");
        assertEquals("TS Captions", lineHeaders.get("X-Title"));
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
}
