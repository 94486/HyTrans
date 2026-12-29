package com.hytrans.app;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;

/**
 * 译文排版用到的纯文本工具（可 JVM 单测；来自 longmaotrans 悬浮显示经验）。
 * 行首/行尾禁则 + 均衡折行，避免末行只剩一字或标点落单。
 */
public final class OverlayText {
    private OverlayText() {}

    public interface Measure {
        float measure(String s);
    }

    /** 行首禁则：这些标点不能出现在新行开头，需粘在前一个词/字上（含阿拉伯/波斯/乌尔都语逗号、分号、问号、句号、千分号）。 */
    private static final String CLOSING = "，。、；：！？）］｝」』】〉》”’…—～·,.!?;:)]}%％‰℃°"
            + "،؛؟۔٪";
    /** 行尾禁则：这些标点不能留在行尾，需粘在后一个词/字上。 */
    private static final String OPENING = "（［｛「『【〈《“‘([{￥$¥";
    /** 小假名/长音等：日文排版里不宜出现在行首或列首的字符，同样粘到前一个字符。 */
    private static final String SMALL_KANA = "っゃゅょぁぃぅぇぉゎッャュョァィゥェォヮー";

    public static boolean isClosingPunct(char ch) { return CLOSING.indexOf(ch) >= 0; }
    public static boolean isOpeningPunct(char ch) { return OPENING.indexOf(ch) >= 0; }

    private static final class Tok {
        final String text;
        final float width;
        Tok(String text, float width) { this.text = text; this.width = width; }
    }

    private static boolean isCjk(int code) {
        return (code >= 0x3040 && code <= 0x30FF) || (code >= 0x3400 && code <= 0x4DBF)
                || (code >= 0x4E00 && code <= 0x9FFF) || (code >= 0xF900 && code <= 0xFAFF)
                || (code >= 0xAC00 && code <= 0xD7AF);
    }

    private static boolean isWordChar(char ch) {
        return Character.isLetterOrDigit(ch) && !isCjk(ch) && ch < 0x2E80;
    }

    private static List<Tok> tokenizeParagraph(String p, Measure measure) {
        List<Tok> out = new ArrayList<>();
        StringBuilder openPrefix = new StringBuilder();
        boolean spacePending = false;
        int i = 0;
        int n = p.length();
        while (i < n) {
            char ch = p.charAt(i);
            if (Character.isWhitespace(ch)) {
                spacePending = true;
                i++;
                continue;
            }
            if (spacePending) {
                if (!out.isEmpty()) out.add(new Tok(" ", measure.measure(" ")));
                spacePending = false;
            }
            // 行尾禁则：先记作前缀，粘到下一个 token
            if (isOpeningPunct(ch)) {
                openPrefix.append(ch);
                i++;
                continue;
            }
            // 行首禁则 / 小假名：粘到前一个非空格 token
            if (isClosingPunct(ch) || SMALL_KANA.indexOf(ch) >= 0) {
                Tok last = out.isEmpty() ? null : out.get(out.size() - 1);
                if (last != null && !" ".equals(last.text)) {
                    String merged = last.text + ch;
                    out.set(out.size() - 1, new Tok(merged, measure.measure(merged)));
                } else {
                    String full = openPrefix.length() > 0 ? openPrefix.toString() + ch : String.valueOf(ch);
                    openPrefix.setLength(0);
                    out.add(new Tok(full, measure.measure(full)));
                }
                i++;
                continue;
            }
            if (isCjk(ch)) {
                push(out, openPrefix, String.valueOf(ch), measure);
                i++;
                continue;
            }
            if (Character.isHighSurrogate(ch) && i + 1 < n && Character.isLowSurrogate(p.charAt(i + 1))) {
                push(out, openPrefix, p.substring(i, i + 2), measure);
                i += 2;
                continue;
            }
            if (isWordChar(ch)) {
                StringBuilder sb = new StringBuilder();
                sb.append(ch);
                i++;
                while (i < n) {
                    char c = p.charAt(i);
                    if (isWordChar(c)) {
                        sb.append(c);
                        i++;
                    } else if ((c == '\'' || c == '’' || c == '-' || c == '.') && i + 1 < n
                            && isWordChar(p.charAt(i + 1))
                            && (c != '.' || (sb.length() > 0 && Character.isDigit(sb.charAt(sb.length() - 1)) && Character.isDigit(p.charAt(i + 1))))) {
                        sb.append(c);
                        i++;
                    } else {
                        break;
                    }
                }
                push(out, openPrefix, sb.toString(), measure);
                continue;
            }
            // 其余符号单独成 token
            push(out, openPrefix, String.valueOf(ch), measure);
            i++;
        }
        if (openPrefix.length() > 0) push(out, openPrefix, "", measure);
        while (!out.isEmpty() && " ".equals(out.get(out.size() - 1).text)) out.remove(out.size() - 1);
        return out;
    }

    private static void push(List<Tok> out, StringBuilder openPrefix, String text, Measure measure) {
        String full = openPrefix.length() > 0 ? openPrefix.toString() + text : text;
        openPrefix.setLength(0);
        if (!full.isEmpty()) out.add(new Tok(full, measure.measure(full)));
    }

    /** 贪心按 width 折行，遵守禁则（token 已粘合），不在行首/行尾留空格。 */
    private static List<String> greedy(List<Tok> tokens, float width, float spaceW) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        float curW = 0f;
        for (Tok tk : tokens) {
            if (" ".equals(tk.text)) {
                if (cur.length() > 0) {
                    cur.append(' ');
                    curW += spaceW;
                }
                continue;
            }
            if (cur.length() > 0 && curW + tk.width > width + 0.01f) {
                String line = trimEnd(cur.toString());
                if (!line.isEmpty()) lines.add(line);
                cur.setLength(0);
                cur.append(tk.text);
                curW = tk.width;
            } else {
                cur.append(tk.text);
                curW += tk.width;
            }
        }
        String last = trimEnd(cur.toString());
        if (!last.isEmpty()) lines.add(last);
        return lines;
    }

    private static String trimEnd(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) <= ' ') end--;
        return s.substring(0, end);
    }

    /**
     * 均衡折行（中文排版“避孤字/末行过短”）：在不超过原贪心折行数的前提下，
     * 二分寻找最小行宽，使各行宽度尽量接近，且遵守行首/行尾禁则。
     *
     * @return 用 '\n' 显式断行后的文本；若存在单个不可断片段宽于 maxWidth 或仅一行则原样返回。
     */
    public static String wrapBalanced(String text, float maxWidth, Measure measure) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) return text == null ? "" : text;
        float spaceW = measure.measure(" ");
        String[] paragraphs = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<String> outParas = new ArrayList<>(paragraphs.length);
        boolean changed = false;
        for (String raw : paragraphs) {
            String para = raw.trim();
            if (para.isEmpty()) {
                outParas.add("");
                continue;
            }
            List<Tok> tokens = tokenizeParagraph(para, measure);
            if (tokens.isEmpty()) {
                outParas.add("");
                continue;
            }
            float maxTokW = 0f;
            for (Tok t : tokens) maxTokW = Math.max(maxTokW, t.width);
            if (maxTokW > maxWidth + 0.01f) {
                outParas.add(para);
                continue;
            }
            List<String> greedyLines = greedy(tokens, maxWidth, spaceW);
            if (greedyLines.size() <= 1) {
                outParas.add(para);
                continue;
            }
            int targetCount = greedyLines.size();
            float lo = maxTokW;
            float hi = maxWidth;
            int guard = 0;
            while (hi - lo > 0.5f && guard < 20) {
                float mid = (lo + hi) * 0.5f;
                if (greedy(tokens, mid, spaceW).size() <= targetCount) hi = mid; else lo = mid;
                guard++;
            }
            List<String> balanced = greedy(tokens, hi, spaceW);
            String result = (balanced.size() <= targetCount && !balanced.isEmpty())
                    ? join(balanced, "\n") : join(greedyLines, "\n");
            if (!result.equals(para)) changed = true;
            outParas.add(result);
        }
        return changed ? join(outParas, "\n") : text;
    }

    private static String join(List<String> list, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    /** 拉丁/西里尔等按词断行的文字字符（CJK 逐字换行不算断词）。 */
    public static boolean isWordLikeChar(char ch) {
        return Character.isLetterOrDigit(ch) && !isCjk(ch) && ch < 0x2E80;
    }

    /**
     * 统计相邻两行之间「单词内部被硬拆」的次数：上一行末与下一行首都是按词文字字符，
     * 且两者之间没有空白/显式换行（wrapBalanced 插入的 '\n' 属显式换行，不算硬拆）。
     */
    public static int countMidWordBreaks(CharSequence text, int[] lineStarts, int[] lineEnds) {
        if (text == null || lineStarts == null || lineEnds == null) return 0;
        int n = Math.min(lineStarts.length, lineEnds.length);
        int count = 0;
        for (int i = 1; i < n; i++) {
            int prevStart = lineStarts[i - 1];
            int prevEnd = Math.min(lineEnds[i - 1], text.length());
            int nextStart = Math.max(0, lineStarts[i]);
            int nextEnd = Math.min(lineEnds[i], text.length());
            if (prevStart < 0 || prevEnd <= prevStart || nextEnd <= nextStart) continue;
            int p = prevEnd - 1;
            while (p >= prevStart && Character.isWhitespace(text.charAt(p))) p--;
            int q = nextStart;
            while (q < nextEnd && Character.isWhitespace(text.charAt(q))) q++;
            if (p < prevStart || q >= nextEnd) continue;
            boolean separated = false;
            for (int k = p + 1; k < q; k++) {
                if (Character.isWhitespace(text.charAt(k))) {
                    separated = true;
                    break;
                }
            }
            if (separated) continue;
            if (isWordLikeChar(text.charAt(p)) && isWordLikeChar(text.charAt(q))) count++;
        }
        return count;
    }

    /**
     * 按 BreakIterator 的行断规则切出“不可跨行拆分的片段”：西文按单词、CJK 按单字、泰文按词典段。
     * 用于限制最大字号，避免竖向空间富余时把英文长词从中间折断。
     */
    public static List<String> unbreakableRuns(String text) {
        String t = text == null ? "" : text.trim();
        List<String> fallback = new ArrayList<>();
        if (t.isEmpty()) return fallback;
        try {
            BreakIterator iter = BreakIterator.getLineInstance();
            iter.setText(t);
            List<String> out = new ArrayList<>();
            int s = iter.first();
            int e = iter.next();
            while (e != BreakIterator.DONE) {
                String run = trimEnd(t.substring(s, e));
                if (!run.isEmpty()) out.add(run);
                s = e;
                e = iter.next();
            }
            if (out.isEmpty()) out.add(t);
            return out;
        } catch (Throwable ignored) {
            fallback.add(t);
            return fallback;
        }
    }
}