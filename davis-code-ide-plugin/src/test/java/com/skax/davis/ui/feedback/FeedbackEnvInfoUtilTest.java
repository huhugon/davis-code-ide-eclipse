package com.skax.davis.ui.feedback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class FeedbackEnvInfoUtilTest {

    @Test
    public void normalizeArch_mapsAmd64ToX64() {
        assertEquals("x64", FeedbackEnvInfoUtil.normalizeArch());
    }

    @Test
    public void parseWindowsVerOutput_extractsThreePartVersion() {
        String output = "Microsoft Windows [Version 10.0.26100.8246]";
        assertEquals("10.0.26100", FeedbackEnvInfoUtil.parseWindowsVerOutput(output));
    }

    @Test
    public void parseWindowsVerOutput_returnsNullForEmptyInput() {
        assertNull(FeedbackEnvInfoUtil.parseWindowsVerOutput(""));
        assertNull(FeedbackEnvInfoUtil.parseWindowsVerOutput(null));
    }

    @Test
    public void buildOsInfo_matchesNodeFormatShape() {
        String osInfo = FeedbackEnvInfoUtil.buildOsInfo();
        assertTrue(osInfo.contains("(") && osInfo.contains(")"));
        assertTrue(osInfo.matches(".*\\(.+\\)$"));
    }
}
