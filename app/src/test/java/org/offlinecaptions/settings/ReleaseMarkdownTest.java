package org.offlinecaptions.settings;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ReleaseMarkdownTest {
    @Test
    public void parsesHeadingsBulletsTablesAndStripsDetails() {
        String md = """
                ## What's Changed

                - Add Multi-format **subtitle** import
                - Fix `UpdateChecker` parsing

                ## Downloads

                | Type | Name | Version | Size | Description | Download |
                | --- | --- | --- | ---: | --- | --- |
                | APK | Lite | 1.1.1 | 85.2 MiB | No bundled models | [Download](https://example.com/lite.apk) |

                <details>
                <summary>SHA-256 Checksums</summary>

                ~~~text
                abc123  LocalCap-v1.1.1-Lite.apk
                ~~~

                </details>
                """;
        List<ReleaseMarkdown.Block> blocks = ReleaseMarkdown.parseBlocks(md);
        assertTrue(blocks.stream().anyMatch(b ->
                b.type() == ReleaseMarkdown.BlockType.HEADING && b.level() == 2 && b.text().equals("What's Changed")));
        assertTrue(blocks.stream().anyMatch(b ->
                b.type() == ReleaseMarkdown.BlockType.BULLET && b.text().equals("Add Multi-format **subtitle** import")));
        assertTrue(blocks.stream().anyMatch(b ->
                b.type() == ReleaseMarkdown.BlockType.TABLE_ROW
                        && b.text().contains("Lite")
                        && b.text().contains("85.2 MiB")
                        && b.text().contains("[Download](https://example.com/lite.apk)")
                        && !b.text().contains("|")));
        assertFalse(blocks.stream().anyMatch(b -> b.text().contains("SHA-256") || b.text().contains("abc123")));
    }

    @Test
    public void parsesOrderedListAndCodeFence() {
        String md = "1. First step\n\n```sh\necho hi\n```";
        List<ReleaseMarkdown.Block> blocks = ReleaseMarkdown.parseBlocks(md);
        assertEquals(ReleaseMarkdown.BlockType.ORDERED, blocks.get(0).type());
        assertEquals("1.", blocks.get(0).label());
        assertEquals(ReleaseMarkdown.BlockType.SPACER, blocks.get(1).type());
        assertEquals(ReleaseMarkdown.BlockType.CODE, blocks.get(2).type());
        assertEquals("echo hi", blocks.get(2).text());
    }
}
