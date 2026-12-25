package com.hytrans.app;

import java.util.List;
import java.util.Map;

/**
 * 服务端翻译提示词构建，语义与 app.js buildPrompt 保持一致（纯 Java，可单测）。
 */
public final class ServerPrompt {
    private ServerPrompt() {}

    private static final Map<String, String> STYLE_NAMES = new java.util.HashMap<>();

    static {
        STYLE_NAMES.put("legal", "法律合同");
        STYLE_NAMES.put("business", "商务公文");
        STYLE_NAMES.put("casual", "日常口语");
        STYLE_NAMES.put("academic", "学术论文");
    }

    public static final String STYLE_GENERAL = "general";

    /**
     * @param text       原文
     * @param targetCode 目标语言代码（必须为当前版本支持的语言）
     * @param style      风格：null/空/general 为通用；内置键 legal/business/casual/academic；其余作为自定义风格名
     * @param glossary   术语表（每项 [src, dst]），可为 null；仅取前 40 条
     */
    public static String build(String text, String targetCode, String style, List<String[]> glossary) {
        String target = ServerLanguages.nameOf(targetCode);
        StringBuilder preface = new StringBuilder();
        if (glossary != null && !glossary.isEmpty()) {
            preface.append("参考下面的翻译：\n");
            int n = Math.min(glossary.size(), 40);
            for (int i = 0; i < n; i++) {
                String[] pair = glossary.get(i);
                String src = pair == null || pair.length < 1 ? "" : pair[0];
                String dst = pair == null || pair.length < 2 ? "" : pair[1];
                preface.append(src).append(" 翻译成 ").append(dst);
                if (i < n - 1) preface.append('\n');
            }
            preface.append("\n\n");
        }
        String s = style == null ? "" : style.trim();
        if (!s.isEmpty() && !STYLE_GENERAL.equals(s)) {
            String styleName = STYLE_NAMES.get(s);
            if (styleName == null) styleName = s;
            return preface + "请将以下文本翻译为" + target + "。\n注意翻译的风格要严格符合【" + styleName + "】。\n\n" + text;
        }
        return preface + "将以下文本翻译为" + target + "，注意只需要输出翻译后的结果，不要额外解释：\n\n" + text;
    }

    /** 是否为合法风格参数（general、内置风格或非空自定义 <=32 字符）。 */
    public static boolean isAcceptableStyle(String style) {
        if (style == null) return true;
        String s = style.trim();
        if (s.isEmpty()) return true;
        if (STYLE_GENERAL.equals(s) || STYLE_NAMES.containsKey(s)) return true;
        return s.length() <= 32;
    }
}
