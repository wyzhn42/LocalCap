package org.offlinecaptions.settings;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class UpdateCheckerTest {
    @Test
    public void comparesSemanticVersionsCorrectly() {
        assertTrue(UpdateChecker.isNewerVersion("0.1.14", "v0.1.15"));
        assertTrue(UpdateChecker.isNewerVersion("0.1.14", "0.2.0"));
        assertTrue(UpdateChecker.isNewerVersion("0.1.14", "v1.0.0"));
        assertFalse(UpdateChecker.isNewerVersion("0.1.15", "v0.1.15"));
        assertFalse(UpdateChecker.isNewerVersion("0.2.0", "v0.1.99"));
    }

    @Test
    public void parsesGithubLatestReleaseJson() {
        String sample = "{\"html_url\":\"https://github.com/wyzhn42/TonSentence-Subtitle/releases/tag/v0.1.15\","
                + "\"tag_name\":\"v0.1.15\","
                + "\"body\":\"- Add LLM correction\\n- Fix minor issues\"}";
        UpdateChecker.ReleaseInfo info = UpdateChecker.parseLatestReleaseJson(sample);
        assertNotNull(info);
        assertEquals("v0.1.15", info.tagName());
        assertEquals("https://github.com/wyzhn42/TonSentence-Subtitle/releases/tag/v0.1.15", info.htmlUrl());
        assertEquals("- Add LLM correction\n- Fix minor issues", info.body());
    }
}
