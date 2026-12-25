package com.hytrans.app;

import java.util.ArrayList;
import java.util.List;

/**
 * VoxNexus 文本切分与拼接规则，与 app.js splitVoxLine / join 规则保持一致（纯 Java，可单测）。
 */
public final class VoxTextChunker {
    private VoxTextChunker() {}

    public static final int MAX_LEN = 120;
    private static final String BREAK_CHARS = "。！？!?；;，,、. ";

    /** 按行内标点切成 <=maxLen 的片段；空行返回空列表。 */
    public static List<String> splitLine(String line, int maxLen) {
        List<String> out = new ArrayList<>();
        String rest = line == null ? "" : line.trim();
        if (rest.isEmpty()) return out;
        if (maxLen < 24) maxLen = 24;
        while (rest.length() > maxLen) {
            int cut = -1;
            for (int i = Math.min(maxLen, rest.length()) - 1; i >= 12; i--) {
                if (BREAK_CHARS.indexOf(rest.charAt(i)) >= 0) {
                    cut = i + 1;
                    break;
                }
            }
            if (cut <= 0) cut = maxLen;
            String head = rest.substring(0, cut).trim();
            if (!head.isEmpty()) out.add(head);
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
        return out;
    }

    public static List<String> splitLine(String line) {
        return splitLine(line, MAX_LEN);
    }

    /** 目标语言为 CJK 类时片段间不加空格（与 app.js 的 zh-CN/zh-TW/yue/ja 规则一致）。 */
    public static boolean needsJoinSpace(String targetCode) {
        if (targetCode == null) return true;
        switch (targetCode) {
            case "zh-CN":
            case "zh-TW":
            case "yue":
            case "ja":
                return false;
            default:
                return true;
        }
    }

    /** 预处理输入为按行列表（去首尾空白、丢弃空行，保留行结构）。 */
    public static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String norm = text.replace("\r\n", "\n").replace('\r', '\n');
        String[] parts = norm.split("\n", -1);
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }
}
