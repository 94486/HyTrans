package com.hytrans.app;

import java.util.Locale;

/**
 * 悬浮排版质量指标（纯逻辑，可 JVM 单测）。
 *
 * <p>每次整屏排版结束后由 {@link TranslationRenderer.Session} 汇总并写入日志/状态，
 * 也是回归集（FloatingLayoutRegressionTest）的量化验收依据：
 * 可读字号展示率、完整展示率、截断率、气泡率、平均缩字比、同级字号差异（peerSpread）与平均位移。
 */
public final class FloatingLayoutMetrics {
    private FloatingLayoutMetrics() {}

    public static final class Snapshot {
        public final int total;
        public final int complete;
        public final int truncated;
        public final int nearby;
        /** 译文面板完整覆盖原文框（原位覆盖，无位移/气泡）的块数。 */
        public final int inPlace;
        public final int readable;
        public final float minFontSp;
        public final float avgFontSp;
        public final float avgTargetSp;
        public final float avgShrinkRatio;
        public final float avgShiftPx;
        /** 同级字号最大相对差：(max−min)/max，按标题/正文/辅助三级分别统计完整面板后取最大；单块级为 0。 */
        public final float peerSpread;

        Snapshot(int total, int complete, int truncated, int nearby, int inPlace, int readable,
                 float minFontSp, float avgFontSp, float avgTargetSp, float avgShrinkRatio,
                 float avgShiftPx, float peerSpread) {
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
            this.peerSpread = peerSpread;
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

        /** 紧凑 JSON（字段名稳定，供日志与状态快照使用）。 */
        public String toJson() {
            return String.format(Locale.US,
                    "{\"total\":%d,\"complete\":%d,\"truncated\":%d,\"nearby\":%d,\"inPlace\":%d,\"readable\":%d,"
                            + "\"completeRate\":%.3f,\"truncationRate\":%.3f,\"nearbyRate\":%.3f,\"inPlaceRate\":%.3f,"
                            + "\"readableRate\":%.3f,\"minFontSp\":%.2f,\"avgFontSp\":%.2f,"
                            + "\"avgTargetSp\":%.2f,\"avgShrinkRatio\":%.3f,\"peerSpread\":%.3f,"
                            + "\"avgShiftPx\":%.1f}",
                    total, complete, truncated, nearby, inPlace, readable,
                    completeRate(), truncationRate(), nearbyRate(), inPlaceRate(), readableRate(),
                    minFontSp, avgFontSp, avgTargetSp, avgShrinkRatio, peerSpread, avgShiftPx);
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
        private float minFontSp = Float.MAX_VALUE;
        private double sumFontSp;
        private double sumTargetSp;
        private double sumShift;
        private double sumShrink;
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
            return add(level, fontSp, targetSp, minReadableSp, truncated, nearby, !nearby, shiftPx);
        }

        public Builder add(int level, float fontSp, float targetSp, float minReadableSp,
                           boolean truncated, boolean nearby, boolean inPlace, float shiftPx) {
            total++;
            if (truncated) this.truncated++;
            else complete++;
            if (nearby) this.nearby++;
            if (inPlace) this.inPlace++;
            if (!truncated && fontSp + 0.05f >= minReadableSp) readable++;
            if (fontSp > 0f) minFontSp = Math.min(minFontSp, fontSp);
            sumFontSp += Math.max(0f, fontSp);
            sumTargetSp += Math.max(0f, targetSp);
            sumShrink += targetSp > 0f ? Math.max(0f, Math.min(1f, fontSp / targetSp)) : 0f;
            sumShift += Math.max(0f, shiftPx);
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
                    spread);
        }
    }

    /** 回归门禁阈值：低可读字号占比、截断率、气泡率与同级字号相对差上限。 */
    public static boolean passesRegressionGate(Snapshot s) {
        if (s == null) return true;
        if (s.total <= 0) return true;
        return s.readableRate() >= 0.90f
                && s.truncationRate() <= 0.25f
                && s.nearbyRate() <= 0.50f
                && s.inPlaceRate() >= 0.95f
                && s.peerSpread <= 0.12f
                && s.minFontSp + 0.05f >= FloatingTypography.EMERGENCY_MIN_SP;
    }
}