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

    /**
     * 悬浮翻译批处理提示词：把多条短 UI 文本按 [1]..[N] 编号一次请求翻译，
     * 要求逐条输出且保持编号；解析失败时调用方会回退逐块翻译，保证正确性。
     */
    public static String buildBatch(List<String> texts, String targetCode, String style, List<String[]> glossary) {
        String target = ServerLanguages.nameOf(targetCode);
        StringBuilder sb = new StringBuilder();
        if (glossary != null && !glossary.isEmpty()) {
            sb.append("参考下面的翻译：\n");
            int n = Math.min(glossary.size(), 40);
            for (int i = 0; i < n; i++) {
                String[] pair = glossary.get(i);
                String src = pair == null || pair.length < 1 ? "" : pair[0];
                String dst = pair == null || pair.length < 2 ? "" : pair[1];
                sb.append(src).append(" 翻译成 ").append(dst);
                if (i < n - 1) sb.append('\n');
            }
            sb.append("\n\n");
        }
        String s = style == null ? "" : style.trim();
        sb.append("请将下面带编号的文本逐条翻译为").append(target).append("。");
        if (!s.isEmpty() && !STYLE_GENERAL.equals(s)) {
            String styleName = STYLE_NAMES.get(s);
            if (styleName == null) styleName = s;
            sb.append("翻译风格要严格符合【").append(styleName).append("】。");
        }
        sb.append("\n要求：保持每条编号、顺序和条数完全一致，每条单独翻译成一行，只输出翻译结果，");
        sb.append("不要合并、不要遗漏、不要额外解释。格式示例：\n[1] 第一条译文\n[2] 第二条译文\n\n");
        if (texts != null) {
            for (int i = 0; i < texts.size(); i++) {
                String t = texts.get(i) == null ? "" : texts.get(i).replace('\n', ' ').trim();
                sb.append('[').append(i + 1).append("] ").append(t).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * 解析批处理译文：接受 {@code [N] 译文} 或 {@code N. 译文} 两种编号行；
     * 编号行之间没有编号的续行并入上一条（多行译文）。必须 1..count 条全部非空且不重复，否则返回 null。
     */
    public static List<String> parseBatchResult(int count, String raw) {
        if (count <= 0 || raw == null) return null;
        String[] out = new String[count];
        int current = -1;
        String[] lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "^\\s*(?:\\[(\\d{1,3})\\]|(\\d{1,3})[.、)）])\\s*(.*)$");
        for (String line : lines) {
            String trimmed = line == null ? "" : line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("```")) continue;
            java.util.regex.Matcher m = p.matcher(trimmed);
            if (m.matches()) {
                int idx;
                String content;
                try {
                    idx = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
                } catch (Exception e) {
                    continue;
                }
                content = m.group(3) == null ? "" : m.group(3).trim();
                if (idx < 1 || idx > count) {
                    current = -1;
                    continue;
                }
                if (out[idx - 1] == null) out[idx - 1] = content;
                else return null; // 同一编号重复出现：无法确定对应关系，交给逐块回退
                current = idx - 1;
            } else if (current >= 0) {
                String prev = out[current] == null ? "" : out[current];
                out[current] = (prev + " " + trimmed).trim();
            }
        }
        List<String> res = new java.util.ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (out[i] == null || out[i].trim().isEmpty()) return null;
            res.add(out[i].trim());
        }
        return res;
    }
}
