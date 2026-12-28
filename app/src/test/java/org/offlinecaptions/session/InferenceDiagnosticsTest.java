package org.offlinecaptions.session;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class InferenceDiagnosticsTest {
    @Test
    public void trimLogKeepsNewestCompleteLinesWithinLimit() {
        String input = "line1\nline2\nline3\nline4\n";
        assertEquals(input, InferenceDiagnostics.trimLog(input, 100));
        String trimmed = InferenceDiagnostics.trimLog(input, 12);
        assertEquals("line4\n", trimmed);
    }

    @Test
    public void trimLogRespectsUtf8CharBoundaries() {
        String input = "第一行测试\n第二行测试\n第三行\n";
        String trimmed = InferenceDiagnostics.trimLog(input, 20);
        assertTrue(trimmed.endsWith("第三行\n"));
        assertFalse(trimmed.contains("\uFFFD"));
    }

    @Test
    public void exitReasonNamesIncludePreviouslyFilteredReasons() {
        assertEquals("EXCESSIVE_RESOURCE_USAGE", InferenceDiagnostics.exitReasonName(9));
        assertEquals("USER_REQUESTED", InferenceDiagnostics.exitReasonName(10));
        assertEquals("OTHER", InferenceDiagnostics.exitReasonName(13));
        assertEquals("FREEZER", InferenceDiagnostics.exitReasonName(14));
        assertEquals("LOW_MEMORY", InferenceDiagnostics.exitReasonName(3));
        assertEquals("CRASH_NATIVE", InferenceDiagnostics.exitReasonName(5));
        assertEquals("CODE_99", InferenceDiagnostics.exitReasonName(99));
    }

    @Test
    public void formatExitLineIncludesDiagnosticMetricsAndNoDescription() {
        String line = InferenceDiagnostics.formatExitLine(123456L, 4857, 9, 0, 125, 450000L, 620000L);
        assertEquals("exit t=123456 pid=4857 reason=EXCESSIVE_RESOURCE_USAGE status=0 importance=125 pss_kib=450000 rss_kib=620000",
                line);
    }

    @Test
    public void thermalStatusNamesMapSafely() {
        assertEquals("none", InferenceDiagnostics.thermalStatusName(0));
        assertEquals("severe", InferenceDiagnostics.thermalStatusName(3));
        assertEquals("unknown", InferenceDiagnostics.thermalStatusName(-1));
    }
}
