package com.hytrans.app;

import java.util.ArrayList;
import java.util.List;

/**
 * 悬浮译文块的语义分类（纯逻辑，可 JVM 单测）。
 *
 * <p>排版不只依赖字号/居中，还结合 OCR 文本与几何特征识别标题、按钮、正文、列表项、表格单元格、
 * 标签与图注，使译文保持原有的视觉层级与控件边界：
 * <ul>
 *   <li><b>标题</b>：居中或显著大字号，允许对称扩展、保持居中；</li>
 *   <li><b>按钮</b>：单行短文本、无句末标点，限制横向扩张，优先留在原位/附近；</li>
 *   <li><b>表格单元格</b>：同一水平带内并排的窄单行块，限制宽度不跨列；</li>
 *   <li><b>列表项</b>：以项目符号/序号开头，保持左对齐与缩进；</li>
 *   <li><b>标签/图注</b>：小字号单行，低优先级、紧凑宽度。</li>
 * </ul>
 */
public final class FloatingSemantics {
    private FloatingSemantics() {}

    public enum Kind {
        TITLE, BUTTON, BODY, LIST_ITEM, TABLE_CELL, LABEL, CAPTION
    }

    /** 分类结果：与输入 blocks 一一对应。 */
    public static Kind[] classifyAll(List<OverlayLayout.Block> blocks, float baseGlyphPx,
                                     float viewW, float viewH) {
        int n = blocks == null ? 0 : blocks.size();
        Kind[] out = new Kind[n];
        if (n == 0) return out;
        if (baseGlyphPx <= 0f) baseGlyphPx = 24f;

        boolean[] singleNarrow = new boolean[n];
        for (int i = 0; i < n; i++) {
            OverlayLayout.Block b = blocks.get(i);
            int lines = b.lineRects == null ? 0 : b.lineRects.size();
            singleNarrow[i] = lines <= 1 && b.src.width() <= Math.max(viewW * 0.34f, 8f)
                    && b.src.height() <= Math.max(baseGlyphPx * 2.4f, 8f);
        }
        boolean[] cell = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (!singleNarrow[i]) continue;
            OverlayLayout.Block bi = blocks.get(i);
            for (int j = 0; j < n; j++) {
                if (i == j || !singleNarrow[j]) continue;
                OverlayLayout.Block bj = blocks.get(j);
                float overlap = Math.min(bi.src.bottom, bj.src.bottom) - Math.max(bi.src.top, bj.src.top);
                float minH = Math.max(1f, Math.min(bi.src.height(), bj.src.height()));
                boolean sameBand = overlap >= minH * 0.5f;
                boolean separated = bi.src.right <= bj.src.left + 0.5f || bj.src.right <= bi.src.left + 0.5f;
                if (sameBand && separated) {
                    cell[i] = true;
                    cell[j] = true;
                }
            }
        }

        for (int i = 0; i < n; i++) {
            OverlayLayout.Block b = blocks.get(i);
            String text = b.text == null ? "" : b.text.trim();
            int lines = b.lineRects == null || b.lineRects.isEmpty() ? 1 : b.lineRects.size();
            float glyph = b.glyphPx > 0f ? b.glyphPx : baseGlyphPx;
            OverlayLayout.Align align = OverlayLayout.inferAlign(b.lineRects, viewW);
            Kind k;
            if (cell[i]) {
                k = Kind.TABLE_CELL;
            } else if (isTitleLike(text, lines, glyph, align, baseGlyphPx)) {
                k = Kind.TITLE;
            } else if (glyph <= baseGlyphPx * 0.88f && lines <= 1) {
                k = align == OverlayLayout.Align.CENTER ? Kind.CAPTION : Kind.LABEL;
            } else if (looksLikeListItem(text, b.lineRects, glyph)) {
                k = Kind.LIST_ITEM;
            } else if (lines == 1 && looksLikeButton(text)) {
                k = Kind.BUTTON;
            } else if (lines <= 1 && text.endsWith(":") || text.endsWith("：")) {
                k = Kind.LABEL;
            } else {
                k = Kind.BODY;
            }
            out[i] = k;
        }
        return out;
    }

    /** 单块保守分类（没有整屏上下文时用于 priority 兼容路径）。 */
    public static Kind classifyOne(OverlayLayout.Block b, float baseGlyphPx, float viewW) {
        if (b == null) return Kind.BODY;
        if (baseGlyphPx <= 0f) baseGlyphPx = 24f;
        String text = b.text == null ? "" : b.text.trim();
        int lines = b.lineRects == null || b.lineRects.isEmpty() ? 1 : b.lineRects.size();
        float glyph = b.glyphPx > 0f ? b.glyphPx : baseGlyphPx;
        OverlayLayout.Align align = OverlayLayout.inferAlign(b.lineRects, viewW);
        if (text.isEmpty()) {
            // 兼容无文本的几何调用：沿用原有优先级规则
            if (align == OverlayLayout.Align.CENTER || glyph >= baseGlyphPx * 1.15f) return Kind.TITLE;
            if (lines <= 1 && glyph <= baseGlyphPx * 0.92f) return Kind.LABEL;
            return Kind.BODY;
        }
        if (isTitleLike(text, lines, glyph, align, baseGlyphPx)) return Kind.TITLE;
        if (glyph <= baseGlyphPx * 0.88f && lines <= 1) {
            return align == OverlayLayout.Align.CENTER ? Kind.CAPTION : Kind.LABEL;
        }
        if (looksLikeListItem(text, b.lineRects, glyph)) return Kind.LIST_ITEM;
        if (lines == 1 && looksLikeButton(text)) return Kind.BUTTON;
        return Kind.BODY;
    }

    /** 优先级：标题/按钮=2，正文/列表/表格单元格=1，标签/图注=0。 */
    public static int priorityOf(Kind kind) {
        if (kind == Kind.TITLE || kind == Kind.BUTTON) return 2;
        if (kind == Kind.LABEL || kind == Kind.CAPTION) return 0;
        return 1;
    }

    /** 各语义类型的最小可读字号（sp）。 */
    public static float minSpOf(Kind kind) {
        if (kind == Kind.BODY || kind == Kind.LIST_ITEM || kind == Kind.TABLE_CELL) {
            return FloatingTypography.BODY_MIN_SP;
        }
        if (kind == Kind.TITLE || kind == Kind.BUTTON) {
            return FloatingTypography.PREFERRED_MIN_SP;
        }
        return FloatingTypography.LABEL_MIN_SP;
    }

    /** 是否限制横向扩张（控件/标签/表格列不能侵占邻居）。 */
    public static boolean isCompact(Kind kind) {
        return kind == Kind.BUTTON || kind == Kind.LABEL || kind == Kind.CAPTION || kind == Kind.TABLE_CELL;
    }

    /** 是否允许作为邻近气泡远离原文（表格单元格/按钮仅允许短距离）。 */
    public static float nearbyMaxDistanceScale(Kind kind) {
        if (kind == Kind.TABLE_CELL) return 0.55f;
        if (kind == Kind.BUTTON || kind == Kind.LABEL) return 0.75f;
        return 1f;
    }

    private static boolean isTitleLike(String text, int lines, float glyph,
                                       OverlayLayout.Align align, float base) {
        if (glyph >= base * 1.18f && lines <= 2) return true;
        if (align == OverlayLayout.Align.CENTER && glyph >= base * 1.02f && lines <= 2) return true;
        return false;
    }

    private static boolean looksLikeButton(String text) {
        if (text == null) return false;
        String s = text.trim();
        if (s.isEmpty() || s.length() > 24) return false;
        if (visualUnits(s) > 30f) return false;
        if (s.startsWith("http://") || s.startsWith("https://") || s.startsWith("www.")) return false;
        char last = s.charAt(s.length() - 1);
        if (last == '.' || last == '。' || last == '!' || last == '！' || last == '?' || last == '？'
                || last == ';' || last == '；' || last == ':' || last == '：') return false;
        // 含明显句内标点（逗号/句号）通常是正文片段而非按钮
        for (int i = 0; i < s.length() - 1; i++) {
            char c = s.charAt(i);
            if (c == '，' || c == ',' || c == '。' || c == '；' || c == ';') return false;
        }
        return true;
    }

    private static boolean looksLikeListItem(String text, List<FRect> lines, float glyph) {
        if (text != null && !text.isEmpty()) {
            String s = text.trim();
            if (s.length() >= 2) {
                char c0 = s.charAt(0);
                if ("•·▪◦‣∙●○◆◇■□➤➢→".indexOf(c0) >= 0) return true;
                if ((c0 == '-' || c0 == '*' || c0 == '–' || c0 == '—') && s.length() > 1
                        && Character.isWhitespace(s.charAt(1))) return true;
                int i = 0;
                while (i < Math.min(s.length(), 4) && Character.isDigit(s.charAt(i))) i++;
                if (i > 0 && i < s.length()) {
                    char c = s.charAt(i);
                    if (c == '.' || c == ')' || c == '）' || c == '、' || c == '．') return true;
                }
            }
        }
        // 悬挂缩进：首行明显短且后续行左缘更靠左，同时首行较短
        if (lines != null && lines.size() >= 2 && glyph > 0f) {
            FRect first = lines.get(0);
            float minLeft = first.left;
            float maxRight = first.right;
            for (int i = 1; i < lines.size(); i++) {
                FRect r = lines.get(i);
                minLeft = Math.min(minLeft, r.left);
                maxRight = Math.max(maxRight, r.right);
            }
            return first.left - minLeft >= glyph * 0.9f && first.width() < (maxRight - minLeft) * 0.8f;
        }
        return false;
    }

    /** 视觉宽度单位：CJK 字符计 2，其他字符计 1（粗略估计长短）。 */
    static float visualUnits(String s) {
        float u = 0f;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            u += (c >= 0x2E80 && c <= 0x9FFF) || (c >= 0xAC00 && c <= 0xD7AF) ? 2f : 1f;
        }
        return u;
    }
}