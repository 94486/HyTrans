package com.hytrans.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 把 OCR 行框合并成「文档段落块」（纯逻辑，可 JVM 单测）。
 *
 * <p>悬浮翻译按段落块翻译并原位覆盖显示译文。面向文档/阅读场景的合并规则
 * （参考 PlayTranslate 的段落布局分析思路，替换早期偏漫画气泡的宽松合并）：
 * <ul>
 *   <li>字号（行高）接近，行间竖向间隔不超过 0.90 倍行高（兼容 1.5 倍行距等宽松正文排版）；</li>
 *   <li>候选行与块的水平并集有足够重叠（同一栏），且两行之间没有其他 OCR 行夹在中间；</li>
 *   <li>块内行距已稳定（≥2 行）时，候选行相对上一行的步进不超过平均行距的 1.45 倍，否则视为换段；</li>
 *   <li>候选行相对块左缘有首行缩进（≥0.9 倍行高，且非居中/右对齐排版）时视为新段落；</li>
 *   <li>块内末行明显未占满行宽且以句末标点结束（候选行不是小写西文续行）时，视为段落结束；</li>
 *   <li>全大写西文标题行与下方含小写的正文不合并。</li>
 * </ul>
 */
public final class OcrBlockGrouper {
    private OcrBlockGrouper() {}

    public static final float MIN_CONFIDENCE = 0.30f;
    public static final int MAX_LINES = 12;
    public static final int MAX_CHARS = 600;

    /** 相邻行最大竖向间隔（相对行高）。 */
    public static final float MAX_LINE_GAP_RATIO = 0.90f;
    /** 块内行距稳定后允许的步进倍率，超出视为换段/换节。 */
    public static final float MAX_PITCH_RATIO = 1.45f;
    /** 末行短于块宽该比例且以句末标点结束时，视为段落结束。 */
    public static final float SHORT_LAST_LINE_RATIO = 0.72f;
    /** 首行缩进判定（相对行高）。 */
    public static final float FIRST_LINE_INDENT_RATIO = 0.90f;
    /** 同栏水平重叠下限（相对较窄行宽）。 */
    public static final float MIN_OVERLAP_RATIO = 0.35f;

    public static final class OcrLine {
        public final String text;
        public final float confidence;
        public final FRect rect;

        public OcrLine(String text, float confidence, float x, float y, float w, float h) {
            this.text = text == null ? "" : text;
            this.confidence = confidence;
            this.rect = new FRect(x, y, x + w, y + h);
        }
    }

    public static final class TextBlock {
        public FRect rect;
        public final List<FRect> lineRects = new ArrayList<>();
        public final List<String> lineTexts = new ArrayList<>();
        public String text = "";
        float sumH = 0f;

        float avgH() {
            int n = lineRects.size();
            return n == 0 ? 1f : sumH / n;
        }
    }

    public static List<TextBlock> group(List<OcrLine> rawLines) {
        List<OcrLine> lines = new ArrayList<>();
        if (rawLines != null) {
            for (OcrLine l : rawLines) {
                if (l == null) continue;
                String t = l.text == null ? "" : l.text.trim();
                if (t.isEmpty()) continue;
                if (l.rect.width() < 2f || l.rect.height() < 2f) continue;
                if (l.confidence < MIN_CONFIDENCE) continue;
                lines.add(new OcrLine(t, l.confidence, l.rect.left, l.rect.top, l.rect.width(), l.rect.height()));
            }
        }
        lines = dropIconGlyphNoise(lines);
        lines = mergeSameLineFragments(lines);
        Collections.sort(lines, new Comparator<OcrLine>() {
            @Override
            public int compare(OcrLine a, OcrLine b) {
                int c = Float.compare(a.rect.top, b.rect.top);
                if (Math.abs(a.rect.top - b.rect.top) <= 1f) c = Float.compare(a.rect.left, b.rect.left);
                return c;
            }
        });
        List<TextBlock> blocks = new ArrayList<>();
        for (OcrLine line : lines) {
            TextBlock best = null;
            float bestGap = Float.MAX_VALUE;
            for (int i = blocks.size() - 1; i >= 0; i--) {
                TextBlock b = blocks.get(i);
                if (!canMerge(b, line, lines)) continue;
                FRect last = b.lineRects.get(b.lineRects.size() - 1);
                float gap = line.rect.top - last.bottom;
                if (gap < bestGap) {
                    bestGap = gap;
                    best = b;
                }
            }
            if (best == null) {
                TextBlock b = new TextBlock();
                b.rect = line.rect;
                b.lineRects.add(line.rect);
                b.lineTexts.add(line.text);
                b.sumH = line.rect.height();
                b.text = line.text;
                blocks.add(b);
            } else {
                bAppend(best, line);
            }
        }
        return blocks;
    }

    /**
     * 过滤图标误识别噪声：WLAN 等系统图标常被 OCR 认成一个低置信度的孤立汉字（实测把 Wi‑Fi 图标认成「川」，
     * 随后与同行 SSID 合并翻译成 "CHUAN CMCC-…"）。规则保守：仅删「单汉字 + 置信度 < 0.93 + 同一行紧邻
     * 另一条高置信度多字符文本」的行，不误伤正常短标签。
     */
    private static List<OcrLine> dropIconGlyphNoise(List<OcrLine> lines) {
        if (lines == null || lines.size() < 2) return lines;
        List<OcrLine> out = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            OcrLine a = lines.get(i);
            String s = a.text == null ? "" : a.text.trim();
            if (s.codePointCount(0, s.length()) == 1 && isHan(s.codePointAt(0))
                    && a.confidence < 0.93f && hasStrongSameRowNeighbor(a, lines)) {
                continue;
            }
            out.add(a);
        }
        return out;
    }

    private static boolean isHan(int cp) {
        return Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN;
    }

    private static boolean hasStrongSameRowNeighbor(OcrLine a, List<OcrLine> lines) {
        float hA = Math.max(1f, a.rect.height());
        for (OcrLine b : lines) {
            if (b == a) continue;
            String bs = b.text == null ? "" : b.text.trim();
            if (bs.length() < 2 || b.confidence < 0.97f) continue;
            float maxH = Math.max(hA, Math.max(1f, b.rect.height()));
            if (Math.abs(a.rect.cy() - b.rect.cy()) > 0.45f * maxH) continue;
            float gap = Math.max(b.rect.left - a.rect.right, a.rect.left - b.rect.right);
            if (gap <= 2.5f * maxH) return true;
        }
        return false;
    }

    /**
     * 同一基线上间距很小的 OCR 碎片（典型如 WLAN SSID「HomeWiFi 2.4G/5G」被拆成三块）先合并成一条，
     * 避免逐片翻译后出现多个零碎译文面板和错位。只合并间距 ≤ 0.60 倍行高、竖向重叠充分的碎片
     * （可覆盖 SSID 与右侧「2.4G/5G」频段徽标这类 0.4 倍行高间距）；表格列/左右栏通常间距更大，不会被误并。
     */
    private static List<OcrLine> mergeSameLineFragments(List<OcrLine> input) {
        List<OcrLine> lines = new ArrayList<>(input);
        boolean changed = true;
        while (changed) {
            changed = false;
            Collections.sort(lines, new Comparator<OcrLine>() {
                @Override
                public int compare(OcrLine a, OcrLine b) {
                    int c = Float.compare(a.rect.left, b.rect.left);
                    if (Math.abs(a.rect.left - b.rect.left) <= 1f) c = Float.compare(a.rect.top, b.rect.top);
                    return c;
                }
            });
            outer:
            for (int i = 0; i < lines.size(); i++) {
                OcrLine a = lines.get(i);
                for (int j = i + 1; j < lines.size(); j++) {
                    OcrLine b = lines.get(j);
                    if (b.rect.left - a.rect.left > Math.max(a.rect.width(), b.rect.width()) * 4f + 200f) break;
                    float hA = a.rect.height();
                    float hB = b.rect.height();
                    float maxH = Math.max(hA, hB);
                    float minH = Math.min(hA, hB);
                    if (minH <= 0f) continue;
                    boolean badge = isBandBadge(a.text) || isBandBadge(b.text);
                    if (maxH / minH > (badge ? 3.0f : 2.4f)) continue;
                    float gap = b.rect.left - a.rect.right;
                    float gapLimit = (badge ? 1.10f : 0.60f) * maxH;
                    if (gap < -0.20f * minH || gap > gapLimit) continue;
                    float overlap = Math.min(a.rect.bottom, b.rect.bottom) - Math.max(a.rect.top, b.rect.top);
                    float cyDiff = Math.abs(a.rect.cy() - b.rect.cy());
                    if (overlap < (badge ? 0.20f : 0.50f) * minH || cyDiff > (badge ? 0.45f : 0.35f) * maxH) continue;
                    if (a.text.length() + b.text.length() + 1 > MAX_CHARS) continue;
                    String mergedText = joinFragments(a.text.trim(), b.text.trim());
                    FRect r = new FRect(Math.min(a.rect.left, b.rect.left), Math.min(a.rect.top, b.rect.top),
                            Math.max(a.rect.right, b.rect.right), Math.max(a.rect.bottom, b.rect.bottom));
                    lines.set(i, new OcrLine(mergedText, Math.min(a.confidence, b.confidence),
                            r.left, r.top, r.width(), r.height()));
                    lines.remove(j);
                    changed = true;
                    break outer;
                }
            }
        }
        return lines;
    }

    /** WLAN 频段徽标（5G / 2.4G / 2.4G/5G）；OCR 在徽标上常只截到窄窄一段或偏低，单独放宽同行合并条件。 */
    private static boolean isBandBadge(String text) {
        if (text == null) return false;
        String s = text.trim();
        return s.matches("(?i)^\\d+(\\.\\d+)?\\s*G(\\s*/\\s*\\d+(\\.\\d+)?\\s*G)?$");
    }

    private static String joinFragments(String a, String b) {
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        char ca = a.charAt(a.length() - 1);
        char cb = b.charAt(0);
        boolean wordA = (ca >= 'A' && ca <= 'Z') || (ca >= 'a' && ca <= 'z') || (ca >= '0' && ca <= '9');
        boolean wordB = (cb >= 'A' && cb <= 'Z') || (cb >= 'a' && cb <= 'z') || (cb >= '0' && cb <= '9');
        return wordA && wordB ? a + " " + b : a + b;
    }

    /**
     * 过滤被 OCR 误认成单个字符的小图标噪声（如 WiFi 图标 →「川」、信息图标 ⓘ →「8」）。
     * 仅当单字符、框接近方形且明显小于正文行高、置信度偏低时才判定为图标，避免误伤真实单字标签。
     */
    public static boolean isLikelyIconNoise(String text, float conf, float w, float h, float screenH) {
        if (text == null || screenH <= 0f) return false;
        String t = text.trim();
        if (t.length() != 1) return false;
        char c = t.charAt(0);
        boolean cjk = c >= 0x4E00 && c <= 0x9FFF;
        boolean digit = c >= '0' && c <= '9';
        boolean letter = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
        if (!cjk && !digit && !letter) return false;
        float ratio = w / Math.max(1f, h);
        if (ratio < 0.40f || ratio > 1.80f) return false;
        if (h > screenH * 0.050f) return false;
        // 小方框里的单个拉丁字母几乎都是图标误识（刷新图标→C、底部图标→P），直接过滤；
        // 单个数字/CJK 只有在偏小且低置信度时才过滤，避免误伤真实单字标签。
        if (letter) return h <= screenH * 0.045f;
        return conf < 0.86f;
    }

    private static boolean canMerge(TextBlock b, OcrLine line, List<OcrLine> all) {
        if (b.lineRects.size() >= MAX_LINES) return false;
        if (b.text.length() + line.text.length() > MAX_CHARS) return false;
        FRect last = b.lineRects.get(b.lineRects.size() - 1);
        float h = line.rect.height();
        float lastH = last.height();
        float maxH = Math.max(h, lastH);
        float minH = Math.min(h, lastH);
        if (minH <= 0f || maxH / minH > 1.6f) return false;
        float avgH = b.avgH();
        if (h / avgH < 0.62f || h / avgH > 1.6f) return false;
        float gap = line.rect.top - last.bottom;
        if (gap < -0.35f * maxH) return false;
        if (gap > MAX_LINE_GAP_RATIO * maxH) return false;
        // 同一行内被水平间隔分开的两个片段不应合并（gap 为负且竖直重叠很大）
        if (gap < 0f && Math.abs(line.rect.cy() - last.cy()) < 0.3f * minH) return false;

        // 候选行与块的水平并集重叠（同一栏）
        float groupLeft = b.rect.left;
        float groupRight = b.rect.right;
        float groupW = groupRight - groupLeft;
        float overlap = Math.min(line.rect.right, groupRight) - Math.max(line.rect.left, groupLeft);
        float minW = Math.min(line.rect.width(), groupW);
        if (minW <= 0f || overlap / minW < MIN_OVERLAP_RATIO) return false;

        int n = b.lineRects.size();
        // 中间夹着其他 OCR 行时不得跨行合并
        if (isInterposed(b, last, line, all)) return false;

        // 首行缩进：新段落首行相对栏左缘缩进（居中/右对齐排版除外）
        float indent = line.rect.left - groupLeft;
        if (indent >= FIRST_LINE_INDENT_RATIO * avgH) {
            boolean centered = Math.abs(line.rect.cx() - b.rect.cx()) <= 0.6f * avgH
                    && line.rect.width() < groupW - 1f;
            boolean blockRightAligned = n >= 2 && blockRightAligned(b, avgH);
            boolean rightAligned = blockRightAligned
                    && Math.abs(line.rect.right - groupRight) <= 0.6f * avgH;
            if (!centered && !rightAligned) return false;
        }

        // 块内行距稳定时，步进突然变大视为换段/换节
        if (n >= 2) {
            float pitch = (last.cy() - b.lineRects.get(0).cy()) / (n - 1);
            if (pitch > 1f) {
                float advance = line.rect.cy() - last.cy();
                if (advance > MAX_PITCH_RATIO * pitch) return false;
            }
        }

        // 末行明显未占满行宽且以句末标点结束 → 段落结束
        String prevText = b.lineTexts.get(b.lineTexts.size() - 1);
        if (n >= 2 && last.width() < SHORT_LAST_LINE_RATIO * groupW
                && endsSentence(prevText) && !startsLowercaseContinuation(line.text)) {
            return false;
        }
        // 全大写西文标题行与下方含小写正文不合并
        if (isAllCapsHeading(prevText) && hasLowercase(line.text)) return false;
        return true;
    }

    private static boolean blockRightAligned(TextBlock b, float avgH) {
        float minL = Float.MAX_VALUE, maxL = -Float.MAX_VALUE;
        float minR = Float.MAX_VALUE, maxR = -Float.MAX_VALUE;
        for (FRect r : b.lineRects) {
            minL = Math.min(minL, r.left);
            maxL = Math.max(maxL, r.left);
            minR = Math.min(minR, r.right);
            maxR = Math.max(maxR, r.right);
        }
        float leftSpread = maxL - minL;
        float rightSpread = maxR - minR;
        return rightSpread < leftSpread && rightSpread <= 0.6f * avgH;
    }

    private static boolean isInterposed(TextBlock b, FRect last, OcrLine candidate, List<OcrLine> all) {
        for (OcrLine other : all) {
            if (other == candidate) continue;
            FRect r = other.rect;
            boolean inBlock = false;
            for (FRect br : b.lineRects) {
                if (br == r) {
                    inBlock = true;
                    break;
                }
            }
            if (inBlock) continue;
            float cy = r.cy();
            if (cy <= last.cy() + 1f || cy >= candidate.rect.cy() - 1f) continue;
            float overlap = Math.min(r.right, candidate.rect.right) - Math.max(r.left, candidate.rect.left);
            float minW = Math.min(r.width(), candidate.rect.width());
            if (minW > 0f && overlap / minW >= 0.25f) return true;
        }
        return false;
    }

    static boolean endsSentence(String s) {
        if (s == null) return false;
        int i = s.length() - 1;
        while (i >= 0) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'' || c == '\u201D' || c == '\u2019' || c == '）' || c == ')'
                    || c == '」' || c == '』' || c == '】' || c == '》') {
                i--;
                continue;
            }
            return c == '。' || c == '！' || c == '？' || c == '…' || c == '.' || c == '!' || c == '?';
        }
        return false;
    }

    private static boolean startsLowercaseContinuation(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t') continue;
            return c >= 'a' && c <= 'z';
        }
        return false;
    }

    private static boolean isAllCapsHeading(String s) {
        int letters = 0, lower = 0;
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') letters++;
            else if (c >= 'a' && c <= 'z') {
                letters++;
                lower++;
            }
        }
        return letters >= 2 && lower == 0;
    }

    private static boolean hasLowercase(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') return true;
        }
        return false;
    }

    private static void bAppend(TextBlock b, OcrLine line) {
        String prev = b.lineTexts.get(b.lineTexts.size() - 1);
        b.lineRects.add(line.rect);
        b.lineTexts.add(line.text);
        b.sumH += line.rect.height();
        b.rect = b.rect.union(line.rect);
        b.text = joinLine(b.text, prev, line.text);
    }

    /** 行拼接：CJK 之间不加空格；西文之间加空格；行尾连字符断词直接拼接。 */
    static String joinLine(String acc, String prev, String next) {
        if (acc == null || acc.isEmpty()) return next;
        String p = prev == null ? "" : prev;
        String n = next == null ? "" : next;
        if (p.endsWith("-") && p.length() > 1 && !isCjk(p.charAt(p.length() - 2))
                && !n.isEmpty() && isLatinLetter(n.charAt(0))) {
            return acc.substring(0, acc.length() - 1) + n;
        }
        char last = acc.charAt(acc.length() - 1);
        char first = n.isEmpty() ? ' ' : n.charAt(0);
        boolean noSpace = isCjk(last) || isCjk(first)
                || isCjkPunct(last) || isCjkPunct(first);
        return noSpace ? acc + n : acc + " " + n;
    }

    static boolean isCjk(char ch) {
        int code = ch;
        return (code >= 0x3040 && code <= 0x30FF) || (code >= 0x3400 && code <= 0x4DBF)
                || (code >= 0x4E00 && code <= 0x9FFF) || (code >= 0xF900 && code <= 0xFAFF)
                || (code >= 0xAC00 && code <= 0xD7AF);
    }

    static boolean isCjkPunct(char ch) {
        int code = ch;
        return (code >= 0x3000 && code <= 0x303F) || (code >= 0xFF00 && code <= 0xFFEF);
    }

    static boolean isLatinLetter(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
    }
}