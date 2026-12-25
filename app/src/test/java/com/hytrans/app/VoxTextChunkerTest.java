package com.hytrans.app;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VoxTextChunkerTest {
    @Test
    public void splitsLongLineAtPunctuation() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 20; i++) sb.append("这是一段测试文本，");
        List<String> parts = VoxTextChunker.splitLine(sb.toString());
        assertTrue(parts.size() > 1);
        for (String p : parts) assertTrue(p.length() <= VoxTextChunker.MAX_LEN);
        assertEquals(sb.toString(), String.join("", parts));
    }

    @Test
    public void hardCutsWithoutPunctuation() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append('字');
        List<String> parts = VoxTextChunker.splitLine(sb.toString());
        assertEquals(3, parts.size());
        assertEquals(120, parts.get(0).length());
        assertEquals(120, parts.get(1).length());
        assertEquals(60, parts.get(2).length());
    }

    @Test
    public void shortLineAndEmptyLine() {
        List<String> one = VoxTextChunker.splitLine("  hello world  ");
        assertEquals(1, one.size());
        assertEquals("hello world", one.get(0));
        assertTrue(VoxTextChunker.splitLine("   ").isEmpty());
    }

    @Test
    public void joinSpaceRules() {
        assertFalse(VoxTextChunker.needsJoinSpace("zh-CN"));
        assertFalse(VoxTextChunker.needsJoinSpace("zh-TW"));
        assertFalse(VoxTextChunker.needsJoinSpace("yue"));
        assertFalse(VoxTextChunker.needsJoinSpace("ja"));
        assertTrue(VoxTextChunker.needsJoinSpace("en"));
        assertTrue(VoxTextChunker.needsJoinSpace("ko"));
        assertTrue(VoxTextChunker.needsJoinSpace("fr"));
    }

    @Test
    public void linesNormalize() {
        List<String> ls = VoxTextChunker.lines(" a \r\n\r\n b \n c");
        assertEquals(3, ls.size());
        assertEquals("a", ls.get(0));
        assertEquals("b", ls.get(1));
        assertEquals("c", ls.get(2));
    }
}
