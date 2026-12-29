package com.hytrans.app;

import java.util.List;

/**
 * 悬浮译文静态帧的屏幕内容变化检测（纯逻辑，可 JVM 单测）。
 *
 * <p>译文层不跟随底层页面滚动，内容变化后旧译文会错位停留。这里把持续镜像的最新帧与抓屏时的
 * 干净基准帧降采样为亮度网格，屏蔽自家译文面板/原文标记/悬浮球区域后比较有效单元格差异：
 * 差异比例超过阈值即判定底层内容已滚动或切换，由服务清除旧译文并提示重译。
 */
public final class FrameChangeDetector {
    private FrameChangeDetector() {}

    public static final float CELL_LUMA_DIFF = 18f;
    public static final float CHANGE_THRESHOLD = 0.055f;
    public static final float MIN_VALID_RATIO = 0.30f;

    public static final class Grid {
        public final int cols;
        public final int rows;
        public final float[] luma;
        public final boolean[] valid;
        public final int validCount;

        Grid(int cols, int rows, float[] luma, boolean[] valid) {
            this.cols = cols;
            this.rows = rows;
            this.luma = luma;
            this.valid = valid;
            int c = 0;
            for (boolean v : valid) if (v) c++;
            this.validCount = c;
        }
    }

    /**
     * @param argb  小尺寸采样帧（通常 36×64 以内），长度为 w*h
     * @param masks 需要屏蔽的矩形（与采样帧同坐标系），可为 null
     */
    public static Grid sample(int[] argb, int w, int h, int cols, int rows, List<FRect> masks) {
        if (argb == null || w <= 0 || h <= 0 || cols <= 0 || rows <= 0) {
            return new Grid(0, 0, new float[0], new boolean[0]);
        }
        int n = cols * rows;
        float[] luma = new float[n];
        boolean[] valid = new boolean[n];
        float sx = w / (float) cols;
        float sy = h / (float) rows;
        for (int r = 0; r < rows; r++) {
            int y = Math.min(h - 1, (int) ((r + 0.5f) * sy));
            for (int c = 0; c < cols; c++) {
                int x = Math.min(w - 1, (int) ((c + 0.5f) * sx));
                int idx = r * cols + c;
                float cx = x + 0.5f;
                float cy = y + 0.5f;
                boolean masked = false;
                if (masks != null) {
                    for (FRect m : masks) {
                        if (m == null) continue;
                        if (cx >= m.left && cx <= m.right && cy >= m.top && cy <= m.bottom) {
                            masked = true;
                            break;
                        }
                    }
                }
                valid[idx] = !masked;
                if (!masked) {
                    int p = argb[y * w + x];
                    luma[idx] = 0.299f * ((p >> 16) & 0xFF)
                            + 0.587f * ((p >> 8) & 0xFF)
                            + 0.114f * (p & 0xFF);
                }
            }
        }
        return new Grid(cols, rows, luma, valid);
    }

    /** 有效单元格中亮度变化明显的比例（0~1）；两帧尺寸不一致或有效格不足返回 -1。 */
    public static float diff(Grid base, Grid cur) {
        if (base == null || cur == null) return -1f;
        if (base.cols != cur.cols || base.rows != cur.rows || base.cols == 0) return -1f;
        int valid = 0;
        int changed = 0;
        for (int i = 0; i < base.luma.length; i++) {
            if (!base.valid[i] || !cur.valid[i]) continue;
            valid++;
            if (Math.abs(base.luma[i] - cur.luma[i]) >= CELL_LUMA_DIFF) changed++;
        }
        float total = base.luma.length;
        if (valid < total * MIN_VALID_RATIO || valid == 0) return -1f;
        return changed / (float) valid;
    }

    public static boolean isContentChanged(float diff) {
        return diff >= 0f && diff >= CHANGE_THRESHOLD;
    }
}