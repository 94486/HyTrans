package com.hytrans.app;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ServerLanguagesTest {
    @Test
    public void countsMatchVariants() {
        assertEquals(78, ServerLanguages.allCount());
        assertEquals(78, ServerLanguages.languagesForVariant(false).size());
        assertEquals(33, ServerLanguages.languagesForVariant(true).size());
        assertEquals("简体中文", ServerLanguages.nameOf("zh-CN"));
        assertEquals("英语", ServerLanguages.nameOf("en"));
    }

    @Test
    public void voxMapAndSupport() {
        assertTrue(ServerLanguages.isSupported(true, "zh-CN"));
        assertTrue(ServerLanguages.isSupported(true, "tl"));
        assertFalse(ServerLanguages.isSupported(true, "yue"));
        assertFalse(ServerLanguages.isSupported(true, "bo"));
        assertTrue(ServerLanguages.isSupported(false, "yue"));
        assertTrue(ServerLanguages.isSupported(false, "bo"));
        assertFalse(ServerLanguages.isSupported(false, "auto"));
        assertEquals("zh-Hans", ServerLanguages.voxCode("zh-CN"));
        assertEquals("zh-Hant", ServerLanguages.voxCode("zh-TW"));
        assertEquals("fil", ServerLanguages.voxCode("tl"));
        assertEquals("en", ServerLanguages.voxCode("en"));
        List<String[]> vox = ServerLanguages.languagesForVariant(true);
        boolean sawTl = false;
        for (String[] l : vox) if ("tl".equals(l[0])) sawTl = true;
        assertTrue(sawTl);
    }
}
