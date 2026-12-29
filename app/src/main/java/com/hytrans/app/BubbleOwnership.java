package com.hytrans.app;

/**
 * 邻近气泡归属标注的纯几何计算（可 JVM 单测）。
 *
 * <p>P5 邻近气泡离开原文后需要明确的视觉归属：记录原文框、气泡框与方位，
 * 计算连接线两端（原文边缘 → 气泡边缘）与气泡角标位置，供 {@link FloatingOverlay}
 * 在译文层上绘制同色连线、原文外框与序号角标。
 */
public final class BubbleOwnership {
    private BubbleOwnership() {}

    public static final class Link {
        public final float srcX;
        public final float srcY;
        public final float bubbleX;
        public final float bubbleY;
        public final float badgeCx;
        public final float badgeCy;
        public final float radius;

        Link(float srcX, float srcY, float bubbleX, float bubbleY,
             float badgeCx, float badgeCy, float radius) {
            this.srcX = srcX;
            this.srcY = srcY;
            this.bubbleX = bubbleX;
            this.bubbleY = bubbleY;
            this.badgeCx = badgeCx;
            this.badgeCy = badgeCy;
            this.radius = radius;
        }
    }

    /** 依据气泡相对原文的方位，返回连接线两端点与角标位置。 */
    public static Link link(FRect src, FRect bubble, int side, float density) {
        if (src == null || bubble == null) return null;
        float d = density <= 0f ? 1f : density;
        float radius = 7.5f * d;
        float sx, sy, bx, by, cx, cy;
        if (side == AdaptiveLayout.SIDE_ABOVE) {
            sx = clamp(bubble.cx(), src.left, src.right);
            sy = src.top;
            bx = clamp(sx, bubble.left, bubble.right);
            by = bubble.bottom;
            cx = clamp(bubble.left, src.left, src.right);
            cy = bubble.bottom;
        } else if (side == AdaptiveLayout.SIDE_RIGHT) {
            sx = src.right;
            sy = clamp(bubble.cy(), src.top, src.bottom);
            bx = bubble.left;
            by = clamp(sy, bubble.top, bubble.bottom);
            cx = bubble.left;
            cy = clamp(bubble.top, src.top, src.bottom);
        } else if (side == AdaptiveLayout.SIDE_LEFT) {
            sx = src.left;
            sy = clamp(bubble.cy(), src.top, src.bottom);
            bx = bubble.right;
            by = clamp(sy, bubble.top, bubble.bottom);
            cx = bubble.right;
            cy = clamp(bubble.top, src.top, src.bottom);
        } else {
            // 默认 SIDE_BELOW
            sx = clamp(bubble.cx(), src.left, src.right);
            sy = src.bottom;
            bx = clamp(sx, bubble.left, bubble.right);
            by = bubble.top;
            cx = clamp(bubble.left, src.left, src.right);
            cy = bubble.top;
        }
        return new Link(sx, sy, bx, by, cx, cy, radius);
    }

    private static float clamp(float v, float lo, float hi) {
        if (hi < lo) return (lo + hi) * 0.5f;
        return Math.max(lo, Math.min(hi, v));
    }
}