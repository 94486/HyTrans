package com.hytrans.app;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ServerPromptTest {
    @Test
    public void generalPromptMatchesAppFormat() {
        String p = ServerPrompt.build("你好", "en", null, null);
        assertEquals("将以下文本翻译为英语，注意只需要输出翻译后的结果，不要额外解释：\n\n你好", p);
        assertEquals(p, ServerPrompt.build("你好", "en", "general", null));
        assertEquals(p, ServerPrompt.build("你好", "en", "", null));
    }

    @Test
    public void builtInStyleAndCustomStyle() {
        assertEquals("请将以下文本翻译为简体中文。\n注意翻译的风格要严格符合【法律合同】。\n\nHello",
                ServerPrompt.build("Hello", "zh-CN", "legal", null));
        assertEquals("请将以下文本翻译为日语。\n注意翻译的风格要严格符合【科技评测】。\n\nHello",
                ServerPrompt.build("Hello", "ja", "科技评测", null));
        assertTrue(ServerPrompt.isAcceptableStyle("legal"));
        assertTrue(ServerPrompt.isAcceptableStyle("科技评测"));
        assertFalse(ServerPrompt.isAcceptableStyle("123456789012345678901234567890123"));
        assertTrue(ServerPrompt.isAcceptableStyle(null));
    }

    @Test
    public void glossaryIsLimitedTo40AndFormattedLikeApp() {
        List<String[]> glossary = new ArrayList<>();
        for (int i = 0; i < 45; i++) glossary.add(new String[]{"源" + i, "dst" + i});
        String p = ServerPrompt.build("文本", "fr", null, glossary);
        assertTrue(p.startsWith("参考下面的翻译：\n源0 翻译成 dst0\n"));
        assertTrue(p.contains("源39 翻译成 dst39\n\n将以下文本翻译为法语"));
        assertFalse(p.contains("源40"));
        // 40 条后的换行处理：第 40 条后直接是两行空行前缀
        assertFalse(p.contains("dst39\n将以下文本"));
    }

    @Test
    public void styleCombinesWithGlossary() {
        List<String[]> g = new ArrayList<>();
        g.add(new String[]{"模型", "model"});
        String p = ServerPrompt.build("文本", "en", "academic", g);
        assertEquals("参考下面的翻译：\n模型 翻译成 model\n\n请将以下文本翻译为英语。\n注意翻译的风格要严格符合【学术论文】。\n\n文本", p);
    }
}
