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
        String sample = "{\"html_url\":\"https://github.com/wyzhn42/LocalCap/releases/tag/v0.1.15\","
                + "\"tag_name\":\"v0.1.15\","
                + "\"prerelease\":false,"
                + "\"body\":\"- Add LLM correction\\n- Fix minor issues \\u2014 done\"}";
        UpdateChecker.ReleaseInfo info = UpdateChecker.parseLatestReleaseJson(sample);
        assertNotNull(info);
        assertEquals("v0.1.15", info.tagName());
        assertEquals("https://github.com/wyzhn42/LocalCap/releases/tag/v0.1.15", info.htmlUrl());
        assertFalse(info.prerelease());
        assertEquals("- Add LLM correction\n- Fix minor issues — done", info.body());
    }

    @Test
    public void detectsPrereleaseTagsAndFlags() {
        assertTrue(UpdateChecker.isPrereleaseTag("v1.1.1b5"));
        assertTrue(UpdateChecker.isPrereleaseTag("1.2.0-rc1"));
        assertTrue(UpdateChecker.isPrereleaseTag("1.2.0a1"));
        assertFalse(UpdateChecker.isPrereleaseTag("v1.1.1"));
        assertFalse(UpdateChecker.isPrereleaseTag("1.1.1"));

        String preJson = "{\"html_url\":\"https://github.com/wyzhn42/LocalCap/releases/tag/v1.1.2\","
                + "\"tag_name\":\"v1.1.2\",\"prerelease\":true,\"body\":\"beta\"}";
        UpdateChecker.ReleaseInfo info = UpdateChecker.parseLatestReleaseJson(preJson);
        assertNotNull(info);
        assertTrue(info.prerelease());
    }

    @Test
    public void ignoresThirdPartyRepoUrlsAndDecodesUnicodeEscapes() {
        String thirdParty = "{\"tag_name\":\"v9.9.9\","
                + "\"html_url\":\"https://github.com/evil-org/fake-localcap/releases/tag/v9.9.9\","
                + "\"body\":\"- Add \\u4e2d\\u6587 support\\u2026\"}";
        UpdateChecker.ReleaseInfo info = UpdateChecker.parseLatestReleaseJson(thirdParty);
        assertNotNull(info);
        assertEquals("", info.htmlUrl());
        assertEquals("- Add 中文 support…", info.body());
    }
}
