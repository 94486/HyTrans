package com.hytrans.app;

import java.util.Locale;

/**
 * 悬浮排版质量指标（纯逻辑，可 JVM 单测）。
 *
 * <p>每次整屏排版结束后由 {@link TranslationRenderer.Session} 汇总并写入日志/状态，
 * 也是回归集（FloatingLayoutRegressionTest）的量化验收依据。除原有的可读率、截断率、
 * 气泡率、同级字号差异外，新增严格指标：
 * <ul>
 *   <li><b>起始边偏移</b> {@code maxEdgeShiftPx}/{@code avgEdgeShiftPx}：面板起点/中心相对原文起点的偏移，
 *       修正旧 inPlaceRate 只看「几何上盖住原框」、译文大幅左移仍判 1.000 的假绿；</li>
 *   <li><b>容器越界</b> {@code containerOverflow}：面板越过屏幕安全边距或分栏/列容器边界；</li>
 *   <li><b>重叠原文</b> {@code sourceOverlap}：面板盖住其它原文块（图标/邻居控件/底部导航）；</li>
 *   <li><b>词中断行</b> {@code midWordBreak}：拉丁等按词文字在单词内部硬拆；</li>
 *   <li><b>不透明覆盖</b> {@code windowAlpha}/{@code opaqueRate}：窗口与面板必须完全不透明（≥0.999）；</li>
 *   <li><b>耗时</b> {@code ocrMs}/{@code translateMs}/{@code layoutMs}/{@code totalMs}。</li>
 * </ul>
 */
public final class FloatingLayoutMetrics {
    private FloatingLayoutMetrics() {}

    public static final float MIN_OPAQUE_ALPHA = 0.999f;
    /** 单次整屏排版允许的最大起始边偏移（px）。正常起始边锚定结果为 0。 */
    public static final float MAX_EDGE_SHIFT_PX = 6f;
    public static final long MAX_OCR_MS = 5000L;
    public static final long MAX_LAYOUT_MS = 2500L;
    public static final long MAX_TOTAL_MS = 15000L;

    public static final class Snapshot {
        public final int total;
        public final int complete;
        public final int truncated;
        public final int nearby;
        /** 译文面板严格原位覆盖（盖住原框、起始边偏移 ≤2dp 等效阈值、无容器越界、无压其它原文）的块数。 */
        public final int inPlace;
        public final int readable;
        public final float minFontSp;
        public final float avgFontSp;
        public final float avgTargetSp;
        public final float avgShrinkRatio;
        public final float avgShiftPx;
        public final float maxShiftPx;
        /** 同级字号最大相对差：(max−min)/max，按标题/正文/辅助三级分别统计完整面板后取最大；单块级为 0。 */
        public final float peerSpread;
        /** 起始边（左对齐左缘 / 右对齐右缘 / 居中中心）相对原文的最大与平均偏移。 */
        public final float maxEdgeShiftPx;
        public final float avgEdgeShiftPx;
        public final int containerOverflow;
        public final int sourceOverlap;
        public final int midWordBreak;
        public final int opaque;
        public final float windowAlpha;
        public final long ocrMs;
        public final long translateMs;
        public final long layoutMs;
        public final long totalMs;

        Snapshot(int total, int complete, int truncated, int nearby, int inPlace, int readable,
                 float minFontSp, float avgFontSp, float avgTargetSp, float avgShrinkRatio,
                 float avgShiftPx, float maxShiftPx, float peerSpread,
                 float maxEdgeShiftPx, float avgEdgeShiftPx, int containerOverflow,
                 int sourceOverlap, int midWordBreak, int opaque, float windowAlpha,
                 long ocrMs, long translateMs, long layoutMs) {
            this.total = total;
            this.complete = complete;
            this.truncated = truncated;
            this.nearby = nearby;
            this.inPlace = inPlace;
            this.readable = readable;
            this.minFontSp = minFontSp;
            this.avgFontSp = avgFontSp;
            this.avgTargetSp = avgTargetSp;
            this.avgShrinkRatio = avgShrinkRatio;
            this.avgShiftPx = avgShiftPx;
            this.maxShiftPx = maxShiftPx;
            this.peerSpread = peerSpread;
            this.maxEdgeShiftPx = maxEdgeShiftPx;
            this.avgEdgeShiftPx = avgEdgeShiftPx;
            this.containerOverflow = containerOverflow;
            this.sourceOverlap = sourceOverlap;
            this.midWordBreak = midWordBreak;
            this.opaque = opaque;
            this.windowAlpha = windowAlpha;
            this.ocrMs = ocrMs;
            this.translateMs = translateMs;
            this.layoutMs = layoutMs;
            this.totalMs = ocrMs + translateMs + layoutMs;
        }

        public float completeRate() {
            return total <= 0 ? 0f : complete / (float) total;
        }

        public float truncationRate() {
            return total <= 0 ? 0f : truncated / (float) total;
        }

        public float nearbyRate() {
            return total <= 0 ? 0f : nearby / (float) total;
        }

        public float inPlaceRate() {
            return total <= 0 ? 0f : inPlace / (float) total;
        }

        public float readableRate() {
            return total <= 0 ? 0f : readable / (float) total;
        }

        public float opaqueRate() {
            return total <= 0 ? 1f : opaque / (float) total;
        }

        /** 紧凑 JSON（字段名稳定，供日志与状态快照使用）。 */
        public String toJson() {
            return String.format(Locale.US,
                    "{\"total\":%d,\"complete\":%d,\"truncated\":%d,\"nearby\":%d,\"inPlace\":%d,\"readable\":%d,"
                            + "\"completeRate\":%.3f,\"truncationRate\":%.3f,\"nearbyRate\":%.3f,\"inPlaceRate\":%.3f,"
                            + "\"readableRate\":%.3f,\"minFontSp\":%.2f,\"avgFontSp\":%.2f,"
                            + "\"avgTargetSp\":%.2f,\"avgShrinkRatio\":%.3f,\"peerSpread\":%.3f,"
                            + "\"avgShiftPx\":%.1f,\"maxShiftPx\":%.1f,"
                            + "\"maxEdgeShiftPx\":%.1f,\"avgEdgeShiftPx\":%.1f,"
                            + "\"containerOverflow\":%d,\"sourceOverlap\":%d,\"midWordBreak\":%d,"
                            + "\"opaque\":%d,\"opaqueRate\":%.3f,\"windowAlpha\":%.3f,"
                            + "\"ocrMs\":%d,\"translateMs\":%d,\"layoutMs\":%d,\"totalMs\":%d}",
                    total, complete, truncated, nearby, inPlace, readable,
                    completeRate(), truncationRate(), nearbyRate(), inPlaceRate(), readableRate(),
                    minFontSp, avgFontSp, avgTargetSp, avgShrinkRatio, peerSpread,
                    avgShiftPx, maxShiftPx, maxEdgeShiftPx, avgEdgeShiftPx,
                    containerOverflow, sourceOverlap, midWordBreak,
                    opaque, opaqueRate(), windowAlpha, ocrMs, translateMs, layoutMs, totalMs);
        }
    }

    public static final class Builder {
        private static final int LEVEL_COUNT = FloatingTypography.Level.values().length;
        private int total;
        private int complete;
        private int truncated;
        private int nearby;
        private int inPlace;
        private int readable;
        private int containerOverflow;
        private int sourceOverlap;
        private int midWordBreak;
        private int opaque;
        private float windowAlpha = 1f;
        private float minFontSp = Float.MAX_VALUE;
        private double sumFontSp;
        private double sumTargetSp;
        private double sumShift;
        private float maxShiftPx;
        private double sumEdgeShift;
        private float maxEdgeShiftPx;
        private double sumShrink;
        private long ocrMs;
        private long translateMs;
        private long layoutMs;
        private final float[] levelMin = new float[LEVEL_COUNT];
        private final float[] levelMax = new float[LEVEL_COUNT];
        private final boolean[] levelHas = new boolean[LEVEL_COUNT];

        /** 记录一个实际渲染出的译文面板（不带层级，仅用于既有指标与门禁测试）。 */
        public Builder add(float fontSp, float targetSp, float minReadableSp,
                           boolean truncated, boolean nearby, float shiftPx) {
            return add(-1, fontSp, targetSp, minReadableSp, truncated, nearby, shiftPx);
        }

        /**
         * 记录一个实际渲染出的译文面板。
         *
         * @param level 视觉层级 {@link FloatingTypography.Level#ordinal()}；负数表示不参与同级字号统计
         */
        public Builder add(int level, float fontSp, float targetSp, float minReadableSp,
                           boolean truncated, boolean nearby, float shiftPx) {
            return addDetailed(level, fontSp, targetSp, minReadableSp, truncated, nearby, !nearby,
                    shiftPx, 0f, false, false, false, true);
        }

        public Builder add(int level, float fontSp, float targetSp, float minReadableSp,
                           boolean truncated, boolean nearby, boolean inPlace, float shiftPx) {
            return addDetailed(level, fontSp, targetSp, minReadableSp, truncated, nearby, inPlace,
                    shiftPx, 0f, false, false, false, true);
        }

        /**
         * 完整指标记录入口：额外记录起始边偏移、容器越界、压原文、断词与不透明覆盖。
         * 旧调用方不传这些参数时默认为 0/false/true，保持兼容。
         */
        public Builder addDetailed(int level, float fontSp, float targetSp, float minReadableSp,
                                   boolean truncated, boolean nearby, boolean inPlace, float shiftPx,
                                   float edgeShiftPx, boolean containerOverflow, boolean sourceOverlap,
                                   boolean midWordBreak, boolean opaquePanel) {
            total++;
            if (truncated) this.truncated++;
            else complete++;
            if (nearby) this.nearby++;
            if (inPlace) this.inPlace++;
            if (!truncated && fontSp + 0.05f >= minReadableSp) readable++;
            if (containerOverflow) this.containerOverflow++;
            if (sourceOverlap) this.sourceOverlap++;
            if (midWordBreak) this.midWordBreak++;
            if (opaquePanel) this.opaque++;
            if (fontSp > 0f) minFontSp = Math.min(minFontSp, fontSp);
            sumFontSp += Math.max(0f, fontSp);
            sumTargetSp += Math.max(0f, targetSp);
            sumShrink += targetSp > 0f ? Math.max(0f, Math.min(1f, fontSp / targetSp)) : 0f;
            float sh = Math.max(0f, shiftPx);
            sumShift += sh;
            if (sh > maxShiftPx) maxShiftPx = sh;
            float es = Math.max(0f, edgeShiftPx);
            sumEdgeShift += es;
            if (es > maxEdgeShiftPx) maxEdgeShiftPx = es;
            if (!truncated && fontSp > 0f && level >= 0 && level < LEVEL_COUNT) {
                if (!levelHas[level]) {
                    levelHas[level] = true;
                    levelMin[level] = fontSp;
                    levelMax[level] = fontSp;
                } else {
                    levelMin[level] = Math.min(levelMin[level], fontSp);
                    levelMax[level] = Math.max(levelMax[level], fontSp);
                }
            }
            return this;
        }

        public Builder setWindowAlpha(float alpha) {
            this.windowAlpha = alpha;
            return this;
        }

        public Builder setTimings(long ocrMs, long translateMs, long layoutMs) {
            this.ocrMs = Math.max(0L, ocrMs);
            this.translateMs = Math.max(0L, translateMs);
            this.layoutMs = Math.max(0L, layoutMs);
            return this;
        }

        public Snapshot build() {
            int n = total;
            float min = n == 0 || minFontSp == Float.MAX_VALUE ? 0f : minFontSp;
            float spread = 0f;
            for (int lv = 0; lv < LEVEL_COUNT; lv++) {
                if (!levelHas[lv] || levelMax[lv] <= 0f) continue;
                float s = (levelMax[lv] - levelMin[lv]) / levelMax[lv];
                if (s > spread) spread = s;
            }
            return new Snapshot(n, complete, truncated, nearby, inPlace, readable, min,
                    n == 0 ? 0f : (float) (sumFontSp / n),
                    n == 0 ? 0f : (float) (sumTargetSp / n),
                    n == 0 ? 0f : (float) (sumShrink / n),
                    n == 0 ? 0f : (float) (sumShift / n),
                    maxShiftPx, spread,
                    maxEdgeShiftPx,
                    n == 0 ? 0f : (float) (sumEdgeShift / n),
                    containerOverflow, sourceOverlap, midWordBreak, opaque, windowAlpha,
                    ocrMs, translateMs, layoutMs);
        }
    }

    /**
     * 严格回归门禁：可读率 ≥90%、截断率 ≤25%、气泡率 ≤5%、严格原位覆盖率 ≥95%、
     * 同级字号差 ≤5%、起始边偏移 ≤6px、容器越界/压原文/词中断行均为 0、
     * 窗口与面板完全不透明（≥0.999）、最小字号不低于保底 7.5sp；
     * 耗时只在调用方提供（>0）时检查：OCR ≤5s、排版 ≤2.5s、总耗时 ≤15s。
     */
    public static boolean passesRegressionGate(Snapshot s) {
        if (s == null) return true;
        if (s.total <= 0) return true;
        boolean ok = s.readableRate() >= 0.90f
                && s.truncationRate() <= 0.25f
                && s.nearbyRate() <= 0.05f
                && s.inPlaceRate() >= 0.95f
                && s.peerSpread <= 0.05f
                && s.maxEdgeShiftPx <= MAX_EDGE_SHIFT_PX
                && s.containerOverflow == 0
                && s.sourceOverlap == 0
                && s.midWordBreak == 0
                && s.opaqueRate() >= MIN_OPAQUE_ALPHA
                && s.windowAlpha >= MIN_OPAQUE_ALPHA
                && s.minFontSp + 0.05f >= FloatingTypography.EMERGENCY_MIN_SP;
        if (!ok) return false;
        if (s.ocrMs > 0L && s.ocrMs > MAX_OCR_MS) return false;
        if (s.layoutMs > 0L && s.layoutMs > MAX_LAYOUT_MS) return false;
        if (s.totalMs > 0L && s.totalMs > MAX_TOTAL_MS) return false;
        return true;
    }
}