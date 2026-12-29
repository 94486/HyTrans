package com.hytrans.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 自适应排版几何决策（纯逻辑，可 JVM 单测）。
 *
 * <p>配合 {@link TranslationRenderer.Session} 使用：
 * <ul>
 *   <li><b>优先级</b>：标题/按钮（居中或大字号）&gt; 普通正文 &gt; 小字号辅助标签；
 *       同优先级按阅读顺序（上→下、左→右）。高优先级先翻译、先占用空间；</li>
 *   <li><b>原位核心区</b>：{@link #coreRegion} 从原文块出发，向上下左右在不碰其他原文块/
 *       已占译文面板的前提下尽量扩展，返回仍包含原框的最大空白矩形；</li>
 *   <li><b>候选位置</b>：{@link #anchorRegions} 给出「向下扩展 / 四周可用 / 向上扩展」三种
 *       垂直锚点；{@link #nearbyRegions} 在原块附近上下左右找可放完整译文的邻近气泡区域；</li>
 *   <li><b>RTL 对齐</b>：{@link #alignForRtl} 在 RTL 目标下单行默认右对齐（除非原块明显贴左屏边），
 *       多行仍按原块几何对齐，保持居中标题仍居中。</li>
 * </ul>
 */
public final class AdaptiveLayout {
    private AdaptiveLayout() {}

    public static final int ANCHOR_TOP = 0;
    public static final int ANCHOR_FULL = 1;
    public static final int ANCHOR_UP = 2;

    public static final int SIDE_BELOW = 0;
    public static final int SIDE_ABOVE = 1;
    public static final int SIDE_RIGHT = 2;
    public static final int SIDE_LEFT = 3;

    public static final class AnchorRegion {
        public final FRect rect;
        public final int anchor;
        public AnchorRegion(FRect rect, int anchor) {
            this.rect = rect;
            this.anchor = anchor;
        }
    }

    public static final class NearbyRegion {
        public final FRect rect;
        public final int side;
        public final float distance;
        public NearbyRegion(FRect rect, int side, float distance) {
            this.rect = rect;
            this.side = side;
            this.distance = distance;
        }
    }

    /** 优先级：2=高（标题/按钮、大字号），1=中（正文/列表/表格），0=低（小字号辅助标签）。 */
    public static int priority(OverlayLayout.Block b, float baseGlyphPx, float viewW) {
        if (b == null) return 1;
        if (b.text != null && !b.text.isEmpty()) {
            return FloatingSemantics.priorityOf(FloatingSemantics.classifyOne(b, baseGlyphPx, viewW));
        }
        OverlayLayout.Align align = OverlayLayout.inferAlign(b.lineRects, viewW);
        float glyph = b.glyphPx > 0f ? b.glyphPx : baseGlyphPx;
        int lines = b.lineRects == null ? 0 : b.lineRects.size();
        if (align == OverlayLayout.Align.CENTER) return 2;
        if (baseGlyphPx > 0f && glyph >= baseGlyphPx * 1.15f) return 2;
        if (lines <= 1 && baseGlyphPx > 0f && glyph <= baseGlyphPx * 0.92f) return 0;
        return 1;
    }

    /** 结合整屏语义分类（可识别并排表格单元格）的优先级排序。 */
    public static int[] priorityOrder(List<OverlayLayout.Block> blocks, float baseGlyphPx, float viewW) {
        int n = blocks == null ? 0 : blocks.size();
        if (n == 0) return new int[0];
        FloatingSemantics.Kind[] kinds = FloatingSemantics.classifyAll(blocks, baseGlyphPx, viewW, viewW * 2f);
        int[] pri = new int[n];
        for (int i = 0; i < n; i++) pri[i] = FloatingSemantics.priorityOf(kinds[i]);
        return priorityOrderWith(blocks, pri);
    }

    /** 按优先级从高到低、再按阅读顺序返回块索引。 */
    public static int[] priorityOrderWith(List<OverlayLayout.Block> blocks, final int[] pri) {
        int n = blocks == null ? 0 : blocks.size();
        int[] out = new int[n];
        if (n == 0) return out;
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> {
            if (pri[a] != pri[b]) return Integer.compare(pri[b], pri[a]);
            OverlayLayout.Block ba = blocks.get(a);
            OverlayLayout.Block bb = blocks.get(b);
            int c = Float.compare(ba.src.top, bb.src.top);
            if (c != 0) return c;
            c = Float.compare(ba.src.left, bb.src.left);
            if (c != 0) return c;
            return Integer.compare(a, b);
        });
        for (int i = 0; i < n; i++) out[i] = idx[i];
        return out;
    }

    /**
     * 包含原块 src 的最大空白矩形：从 src 出发向四边扩展，与障碍保持 gap，限制在页面 margin 内。
     * 障碍列表不应包含 src 自身。
     */
    public static FRect coreRegion(FRect src, List<FRect> obstacles, float viewW, float viewH,
                                   float margin, float gap) {
        return coreRegion(src, obstacles, viewW, viewH, margin, gap, margin, viewW - margin);
    }

    /**
     * 列/分栏受限版核心区：水平扩展限制在 [boundL, boundR]，竖向避让也只考虑与该列横向相交的障碍。
     * 否则其他分栏里恰好同高的块会挡住本栏块的上下扩展，导致本栏译文被迫缩字或截断。
     */
    public static FRect coreRegion(FRect src, List<FRect> obstacles, float viewW, float viewH,
                                   float margin, float gap, float boundL, float boundR) {
        float minX = Math.max(margin, Math.min(boundL, src.left));
        float maxX = Math.min(Math.max(margin, viewW - margin), Math.max(boundR, src.right));
        if (maxX < minX + 2f) {
            minX = margin;
            maxX = Math.max(margin, viewW - margin);
        }
        float minY = margin;
        float maxY = Math.max(margin, viewH - margin);
        float l = clamp(src.left, minX, maxX);
        float r = clamp(src.right, l, maxX);
        float t = clamp(src.top, minY, maxY);
        float b = clamp(src.bottom, t, maxY);
        if (obstacles == null || obstacles.isEmpty()) {
            return new FRect(minX, minY, maxX, maxY);
        }
        for (int pass = 0; pass < 4; pass++) {
            FRect yBand = new FRect(src.left, t, src.right, b);
            float nl = minX;
            float nr = maxX;
            for (FRect o : obstacles) {
                if (o == null || o == src) continue;
                if (!o.overlapsY(yBand, gap)) continue;
                if (o.right <= src.left + 0.5f) {
                    nl = Math.max(nl, o.right + gap);
                } else if (o.left >= src.right - 0.5f) {
                    nr = Math.min(nr, o.left - gap);
                }
            }
            if (nl > src.left) nl = src.left;
            if (nr < src.right) nr = src.right;
            if (nr - nl < src.width()) {
                nl = Math.min(nl, src.left);
                nr = Math.max(nr, src.right);
            }

            FRect xBand = new FRect(nl, 0f, nr, 0f);
            float nt = minY;
            float nb = maxY;
            for (FRect o : obstacles) {
                if (o == null || o == src) continue;
                if (!o.overlapsX(xBand, gap)) continue;
                if (o.bottom <= src.top + 0.5f) {
                    nt = Math.max(nt, o.bottom + gap);
                } else if (o.top >= src.bottom - 0.5f) {
                    nb = Math.min(nb, o.top - gap);
                }
            }
            if (nt > src.top) nt = src.top;
            if (nb < src.bottom) nb = src.bottom;
            if (nb - nt < src.height()) {
                nt = Math.min(nt, src.top);
                nb = Math.max(nb, src.bottom);
            }
            boolean stable = Math.abs(nl - l) < 0.01f && Math.abs(nr - r) < 0.01f
                    && Math.abs(nt - t) < 0.01f && Math.abs(nb - b) < 0.01f;
            l = nl; r = nr; t = nt; b = nb;
            if (stable) break;
        }
        return new FRect(l, t, r, b);
    }

    /**
     * 原位核心区的三种垂直锚点候选（互不重叠地包含 src）：
     * TOP=从原文顶部向下用空白；FULL=前后整块核心区（可上下同时用）；UP=贴原文底部向上扩展。
     * 顺序即平局时的优先顺序（尽量少移动原阅读位置）。
     */
    public static List<AnchorRegion> anchorRegions(FRect core, FRect src) {
        List<AnchorRegion> out = new ArrayList<>(3);
        if (core == null || src == null) return out;
        FRect top = new FRect(core.left, src.top, core.right, Math.max(src.top, core.bottom));
        out.add(new AnchorRegion(top, ANCHOR_TOP));
        if (Math.abs(core.top - src.top) > 0.5f || Math.abs(core.bottom - src.bottom) > 0.5f) {
            FRect full = new FRect(core.left, core.top, core.right, core.bottom);
            if (!sameRect(full, top)) out.add(new AnchorRegion(full, ANCHOR_FULL));
        }
        FRect up = new FRect(core.left, core.top, core.right, src.bottom);
        boolean dup = sameRect(up, top) || sameRect(up, core);
        if (!dup && !sameRect(up, new FRect(core.left, src.top, core.right, Math.max(src.top, core.bottom)))) {
            out.add(new AnchorRegion(up, ANCHOR_UP));
        }
        return out;
    }

    /**
     * 在原块附近寻找可放译文面板的空白区域（P5 邻近气泡）：
     * 对每个宽度，在原文左右上方/下方的空隙中求不被任何障碍占用、与障碍保持 gap 的矩形；
     * obstacles 必须包含原块 src 自身，使结果不覆盖原文。按距离从近到远返回。
     */
    public static List<NearbyRegion> nearbyRegions(FRect src, List<FRect> obstacles, float[] widths,
                                                   float viewW, float viewH, float margin, float gap,
                                                   float maxDistance) {
        List<NearbyRegion> out = new ArrayList<>();
        if (src == null || widths == null || widths.length == 0) return out;
        float minX = margin;
        float maxX = Math.max(margin, viewW - margin);
        float minY = margin;
        float maxY = Math.max(margin, viewH - margin);
        float maxW = maxX - minX;
        if (maxW <= 8f || maxY - minY <= 8f) return out;

        float bandH = Math.min(maxY - minY,
                Math.max(src.height() * 2.2f, src.height() + 24f));
        float bandTop = clamp(src.cy() - bandH * 0.5f, minY, Math.max(minY, maxY - bandH));

        for (float wRaw : widths) {
            float w = Math.min(wRaw, maxW);
            if (w < 8f) continue;
            float lx = clamp(src.cx() - w * 0.5f, minX, Math.max(minX, maxX - w));
            FRect xBand = new FRect(lx, 0f, lx + w, 0f);
            List<float[]> yGaps = freeIntervalsY(xBand, obstacles, minY, maxY, gap);
            for (float[] g : yGaps) {
                float top = g[0], bottom = g[1];
                if (bottom - top < 8f) continue;
                if (top >= src.bottom - 0.5f) {
                    float dist = top - src.bottom;
                    if (dist >= -0.5f && dist <= maxDistance) {
                        out.add(new NearbyRegion(new FRect(lx, top, lx + w, bottom), SIDE_BELOW, Math.max(0f, dist)));
                    }
                } else if (bottom <= src.top + 0.5f) {
                    float dist = src.top - bottom;
                    if (dist >= -0.5f && dist <= maxDistance) {
                        out.add(new NearbyRegion(new FRect(lx, top, lx + w, bottom), SIDE_ABOVE, Math.max(0f, dist)));
                    }
                }
            }

            FRect yBand = new FRect(0f, bandTop, 0f, bandTop + bandH);
            List<float[]> xGaps = freeIntervalsX(yBand, obstacles, minX, maxX, gap);
            for (float[] g : xGaps) {
                float left = g[0], right = g[1];
                if (right - left < 8f) continue;
                if (left >= src.right - 0.5f) {
                    float dist = left - src.right;
                    if (dist >= -0.5f && dist <= maxDistance) {
                        out.add(new NearbyRegion(new FRect(left, bandTop, right, bandTop + bandH),
                                SIDE_RIGHT, Math.max(0f, dist)));
                    }
                } else if (right <= src.left + 0.5f) {
                    float dist = src.left - right;
                    if (dist >= -0.5f && dist <= maxDistance) {
                        out.add(new NearbyRegion(new FRect(left, bandTop, right, bandTop + bandH),
                                SIDE_LEFT, Math.max(0f, dist)));
                    }
                }
            }
        }
        if (out.isEmpty()) return out;

        Collections.sort(out, new Comparator<NearbyRegion>() {
            @Override
            public int compare(NearbyRegion a, NearbyRegion b) {
                int c = Float.compare(a.distance, b.distance);
                if (c != 0) return c;
                return Integer.compare(a.side, b.side);
            }
        });
        // 去重（相同 side + 近似矩形，保留最近一条）
        List<NearbyRegion> dedup = new ArrayList<>();
        for (NearbyRegion r : out) {
            boolean dup = false;
            for (NearbyRegion k : dedup) {
                if (k.side == r.side
                        && Math.abs(k.rect.left - r.rect.left) < 2f
                        && Math.abs(k.rect.top - r.rect.top) < 2f
                        && Math.abs(k.rect.right - r.rect.right) < 2f
                        && Math.abs(k.rect.bottom - r.rect.bottom) < 2f) {
                    dup = true;
                    break;
                }
            }
            if (!dup) dedup.add(r);
            if (dedup.size() >= 24) break;
        }
        return dedup;
    }

    /**
     * 估算每个原文块的列/分栏容器水平边界 {@code [left, right]}：
     * 在扫描全屏所有原文块的占用桶后，找出「空的竖向通道」（两侧都有内容、宽度 ≥ minGutterPx 的连续空列），
     * 把块限制在其所在栏内，避免译文面板越过分栏线/卡片边界侵占相邻栏。
     * 单栏页面（右侧空白后没有其它内容）不会产生内部通道，边界保持 [margin, viewW-margin]。
     */
    public static float[][] columnBounds(List<FRect> srcs, float viewW, float margin, float minGutterPx) {
        int n = srcs == null ? 0 : srcs.size();
        float[][] out = new float[n][2];
        float safeW = Math.max(1f, viewW);
        for (int i = 0; i < n; i++) {
            out[i][0] = margin;
            out[i][1] = Math.max(margin, safeW - margin);
        }
        if (n == 0) return out;
        float bucket = Math.max(2f, safeW / 512f);
        int nb = Math.max(1, (int) Math.ceil(safeW / bucket));
        boolean[] occ = new boolean[nb];
        for (FRect r : srcs) {
            if (r == null || r.width() <= 0f) continue;
            int a = Math.max(0, (int) Math.floor(r.left / bucket));
            int b = Math.min(nb - 1, (int) Math.floor(Math.max(r.left, r.right - 0.01f) / bucket));
            for (int k = a; k <= b; k++) occ[k] = true;
        }
        List<float[]> gutters = new ArrayList<>();
        int i = 0;
        while (i < nb) {
            if (occ[i]) { i++; continue; }
            int j = i;
            while (j < nb && !occ[j]) j++;
            float gL = i * bucket;
            float gR = Math.min(safeW, j * bucket);
            // 只认内部通道：左右两侧都必须有内容，避免把页面右侧大片留白当成分栏
            if (i > 0 && j < nb && (gR - gL) >= minGutterPx) {
                gutters.add(new float[]{gL, gR});
            }
            i = j;
        }
        if (gutters.isEmpty()) return out;
        for (int k = 0; k < n; k++) {
            FRect r = srcs.get(k);
            if (r == null) continue;
            float l = margin;
            float rr = Math.max(margin, safeW - margin);
            for (float[] g : gutters) {
                if (r.right <= g[0] + 0.5f) {
                    rr = Math.min(rr, g[0]);
                } else if (r.left >= g[1] - 0.5f) {
                    l = Math.max(l, g[1]);
                }
            }
            // 容器边界必须始终包住原块
            out[k][0] = Math.min(l, r.left);
            out[k][1] = Math.max(rr, r.right);
        }
        return out;
    }

    /**
     * RTL 目标对齐修正：居中保持居中；多行按原块几何对齐；单行在 RTL 下默认右对齐
     * （阅读起点），仅当原块明显贴左屏边且右侧仍有大段空白时保留左对齐。
     */
    public static OverlayLayout.Align alignForRtl(OverlayLayout.Align base, FRect src, int lineCount,
                                                  boolean rtl, float viewW, float density) {
        if (!rtl || src == null || base != OverlayLayout.Align.LEFT || lineCount != 1) return base;
        float edge = Math.max(6f * density, viewW * 0.04f);
        boolean flushLeft = src.left <= edge && (viewW - src.right) > viewW * 0.18f;
        return flushLeft ? OverlayLayout.Align.LEFT : OverlayLayout.Align.RIGHT;
    }

    private static boolean sameRect(FRect a, FRect b) {
        return Math.abs(a.left - b.left) < 0.01f && Math.abs(a.top - b.top) < 0.01f
                && Math.abs(a.right - b.right) < 0.01f && Math.abs(a.bottom - b.bottom) < 0.01f;
    }

    private static List<float[]> freeIntervalsY(FRect xBand, List<FRect> obstacles,
                                                float minY, float maxY, float gap) {
        return freeIntervals(xBand, obstacles, true, minY, maxY, gap);
    }

    private static List<float[]> freeIntervalsX(FRect yBand, List<FRect> obstacles,
                                                float minX, float maxX, float gap) {
        return freeIntervals(yBand, obstacles, false, minX, maxX, gap);
    }

    private static List<float[]> freeIntervals(FRect band, List<FRect> obstacles, boolean horizontalBlock,
                                               float lo, float hi, float gap) {
        List<float[]> blocked = new ArrayList<>();
        if (obstacles != null) {
            for (FRect o : obstacles) {
                if (o == null) continue;
                boolean cross = horizontalBlock ? o.overlapsX(band, gap) : o.overlapsY(band, gap);
                if (!cross) continue;
                float a = horizontalBlock ? o.top - gap : o.left - gap;
                float b = horizontalBlock ? o.bottom + gap : o.right + gap;
                blocked.add(new float[]{a, b});
            }
        }
        Collections.sort(blocked, new Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                return Float.compare(a[0], b[0]);
            }
        });
        List<float[]> gaps = new ArrayList<>();
        float cur = lo;
        for (float[] iv : blocked) {
            float a = iv[0], b = iv[1];
            if (b <= cur) continue;
            if (a > cur) {
                float end = Math.min(a, hi);
                if (end > cur) gaps.add(new float[]{cur, end});
            }
            if (a > hi) break;
            cur = Math.max(cur, b);
            if (cur >= hi) break;
        }
        if (cur < hi) gaps.add(new float[]{cur, hi});
        return gaps;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}