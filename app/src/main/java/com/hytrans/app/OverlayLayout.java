package com.hytrans.app;

import java.util.ArrayList;
import java.util.List;

/**
 * 原位译文块几何解析（纯逻辑，可 JVM 单测；来自 longmaotrans 悬浮显示经验）。
 *
 * <p>思路（文档/阅读式原位覆盖，参考 PlayTranslate 的覆盖层布局）：
 * <ul>
 *   <li>每个原文块拥有一个“可放置区域” {@code Slot.bounds}：完整包含原文块，只向块间空白处有限扩展；</li>
 *   <li>避让所有其他原文块（不能盖住别的待译/原文文字）与已放置的译文面板；</li>
 *   <li>按阅读顺序依次处理，先放置者优先占用空白，保证译文面板互不重叠；</li>
 *   <li>对齐方式跟随原文：多行按左/中/右边缘一致性判断；单行默认左对齐（文档正文习惯），
 *       仅当该行在屏幕水平居中且明显窄于页面时按居中标题处理。</li>
 * </ul>
 */
public final class OverlayLayout {
    private OverlayLayout() {}

    public enum Align { LEFT, CENTER, RIGHT }

    public interface MinWidth {
        float get(int index);
    }

    public static final class Block {
        public final FRect src;
        public final List<FRect> lineRects;
        /** OCR 行高中位数（px）；旧调用方可省略。 */
        public final float glyphPx;
        /** 原文文本（语义分类用；旧调用方可省略）。 */
        public final String text;

        public Block(FRect src, List<FRect> lineRects) {
            this(src, lineRects, 0f, "");
        }

        public Block(FRect src, List<FRect> lineRects, float glyphPx) {
            this(src, lineRects, glyphPx, "");
        }

        public Block(FRect src, List<FRect> lineRects, float glyphPx, String text) {
            this.src = src;
            this.lineRects = lineRects;
            this.glyphPx = glyphPx;
            this.text = text == null ? "" : text;
        }
    }

    public static final class Slot {
        /** 面板允许占用的区域（完整包含原文块 src，且已避开其他块与已放置面板）。 */
        public final FRect bounds;
        /** 期望宽度（含内边距）。 */
        public final float prefW;
        public final float anchorCx;
        public final float anchorCy;
        public final Align align;

        public Slot(FRect bounds, float prefW, float anchorCx, float anchorCy, Align align) {
            this.bounds = bounds;
            this.prefW = prefW;
            this.anchorCx = anchorCx;
            this.anchorCy = anchorCy;
            this.align = align;
        }
    }

    public static Align inferAlign(List<FRect> lineRects) {
        return inferAlign(lineRects, 0f);
    }

    /**
     * 推断对齐方式。{@code viewW > 0} 时，单行块只有**严格**在屏幕水平居中且明显窄于页面
     * 才按居中标题/图注处理：容差收紧到页宽 0.6%（平板双栏里靠近屏幕中线的列表行常会落入
     * 旧 3.5% 容差而被误判为居中，居中扩张时面板会大幅向左偏移盖住图标/越过分栏）。
     * 其余单行默认左对齐（正文/列表项）。
     */
    public static Align inferAlign(List<FRect> lineRects, float viewW) {
        if (lineRects == null || lineRects.isEmpty()) return Align.LEFT;
        if (lineRects.size() == 1) {
            FRect r = lineRects.get(0);
            if (viewW > 0f) {
                float tol = Math.max(viewW * 0.006f, Math.min(r.height() * 0.18f, viewW * 0.01f));
                boolean centeredOnScreen = Math.abs(r.cx() - viewW * 0.5f) <= tol;
                boolean narrow = r.width() <= viewW * 0.55f;
                if (centeredOnScreen && narrow) return Align.CENTER;
            }
            return Align.LEFT;
        }
        return inferAlignByEdges(lineRects);
    }

    /**
     * 只看多行行边缘（左缘/右缘/中线各自的离散度）判断对齐；单行始终按起点（左）处理。
     * 用于正文/列表/表格单元格/标签等块，避免单行靠近屏幕中线被误判为居中后向两侧扩宽。
     */
    public static Align inferAlignByEdges(List<FRect> lineRects) {
        if (lineRects == null || lineRects.isEmpty()) return Align.LEFT;
        if (lineRects.size() == 1) return Align.LEFT;
        float minL = Float.MAX_VALUE, maxL = -Float.MAX_VALUE;
        float minR = Float.MAX_VALUE, maxR = -Float.MAX_VALUE;
        float minC = Float.MAX_VALUE, maxC = -Float.MAX_VALUE;
        for (FRect r : lineRects) {
            if (r == null || r.width() <= 1f || r.height() <= 1f) continue;
            minL = Math.min(minL, r.left); maxL = Math.max(maxL, r.left);
            minR = Math.min(minR, r.right); maxR = Math.max(maxR, r.right);
            minC = Math.min(minC, r.cx()); maxC = Math.max(maxC, r.cx());
        }
        if (minL == Float.MAX_VALUE) return Align.LEFT;
        float leftSpread = maxL - minL;
        float rightSpread = maxR - minR;
        float centerSpread = maxC - minC;
        float best = Math.min(leftSpread, Math.min(rightSpread, centerSpread));
        if (centerSpread <= best + 0.5f) return Align.CENTER;
        if (leftSpread <= best + 0.5f) return Align.LEFT;
        return Align.RIGHT;
    }

    /**
     * 按起始边锚定计算面板水平矩形（返回 y=0 的 FRect，仅 left/right 有效）：
     * LEFT 固定 left=src.left 只向右扩；RIGHT 固定 right=src.right 只向左扩；CENTER 对称扩且不越界。
     * 宽度受限时收窄面板而不是把左对齐面板向左平移。
     */
    public static FRect anchorRect(FRect src, Align align, float prefW, float freeL, float freeR) {
        float w = Math.max(src.width(), prefW);
        float left;
        if (align == Align.RIGHT) {
            w = Math.min(w, Math.max(src.width(), src.right - freeL));
            left = src.right - w;
        } else if (align == Align.CENTER) {
            w = Math.min(w, Math.max(src.width(), 2f * Math.min(src.cx() - freeL, freeR - src.cx())));
            left = src.cx() - w * 0.5f;
            left = Math.max(freeL, Math.min(Math.max(freeL, freeR - w), left));
        } else {
            w = Math.min(w, Math.max(src.width(), freeR - src.left));
            left = src.left;
        }
        return new FRect(left, 0f, left + w, 0f);
    }

    public static List<Slot> resolve(List<Block> blocks, float viewW, float viewH, float margin,
                                     float padX, float padY, float gap, MinWidth minWidth) {
        int n = blocks.size();
        List<Slot> out = new ArrayList<>(n);
        List<FRect> obstacles = new ArrayList<>(n * 2);
        for (Block b : blocks) obstacles.add(b.src);
        float leftBound = margin;
        float rightBound = viewW - margin;
        float topBound = margin;
        float bottomBound = viewH - margin;

        for (int i = 0; i < n; i++) {
            Block b = blocks.get(i);
            FRect src = b.src;
            float cx = src.cx();
            float cy = src.cy();

            // 1) 水平自由区间：只被与原文竖向带相交的障碍限制
            float freeL = leftBound;
            float freeR = rightBound;
            for (FRect obs : obstacles) {
                if (obs == src) continue;
                if (!obs.overlapsY(src, gap)) continue;
                if (obs.right <= cx + 0.01f) {
                    if (obs.right + gap > freeL) freeL = obs.right + gap;
                } else if (obs.left >= cx - 0.01f) {
                    if (obs.left - gap < freeR) freeR = obs.left - gap;
                }
            }
            if (freeL > src.left) freeL = src.left;
            if (freeR < src.right) freeR = src.right;
            if (freeR - freeL < src.width()) {
                freeL = Math.max(leftBound, src.left);
                freeR = Math.min(rightBound, src.right);
            }

            float maxW = Math.max(src.width(), freeR - freeL);
            float mw = minWidth == null ? 0f : minWidth.get(i);
            float wantW = Math.max(src.width() + 2f * padX, Math.max(src.width(), mw));
            float prefW = Math.min(wantW, maxW);
            Align align = inferAlign(b.lineRects, viewW);
            // 起始边锚定：左对齐贴原文左缘向右扩展、右对齐贴原文右缘向左扩展、居中才对称扩展；
            // 不再以源框中心向两侧扩宽（旧实现会让长译文大幅左移盖住图标/跨分栏）。
            FRect anchored = anchorRect(src, align, prefW, freeL, freeR);
            float left = anchored.left;
            float right = anchored.right;
            prefW = anchored.width();

            // 2) 竖向自由区间：在面板水平范围内，被上下障碍限制
            float freeT = topBound;
            float freeB = bottomBound;
            FRect band = new FRect(left, 0f, right, 0f);
            for (FRect obs : obstacles) {
                if (obs == src) continue;
                if (!obs.overlapsX(band, gap)) continue;
                if (obs.bottom <= cy + 0.01f) {
                    if (obs.bottom + gap > freeT) freeT = obs.bottom + gap;
                } else if (obs.top >= cy - 0.01f) {
                    if (obs.top - gap < freeB) freeB = obs.top - gap;
                }
            }
            if (freeT > src.top) freeT = src.top;
            if (freeB < src.bottom) freeB = src.bottom;
            if (freeB - freeT < src.height()) {
                freeT = Math.min(freeT, src.top);
                freeB = Math.max(freeB, src.bottom);
            }

            out.add(new Slot(new FRect(freeL, freeT, freeR, freeB), prefW, cx, cy, inferAlign(b.lineRects, viewW)));

            // 3) 预留本块在 [bounds.top, bounds.bottom] 内的整条竖向空间，避免后续块重叠
            obstacles.add(new FRect(left, freeT, right, freeB));
        }
        return out;
    }
}