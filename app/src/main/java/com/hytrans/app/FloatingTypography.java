package com.hytrans.app;

import java.util.Arrays;

/**
 * 悬浮译文字号体系（纯逻辑，可 JVM 单测）。
 *
 * <p>同级文字必须视觉上成组，才能避免整屏译文大小忽大忽小造成排版杂乱。这里把整屏块收敛为
 * 三级字号阶梯：
 * <ul>
 *   <li><b>标题级</b>：{@link FloatingSemantics.Kind#TITLE}，按基准字号约 1.10 倍并至少高出正文 1.5sp；</li>
 *   <li><b>正文级</b>：正文、列表项、表格单元格与按钮，统一取全屏基准字号；</li>
 *   <li><b>辅助级</b>：标签、图注，统一按基准约 0.92 倍并至少低于正文 1sp。</li>
 * </ul>
 * 同一级内所有块共享同一个目标字号，不再按 OCR 字高逐块抖动；三级之间只保留轻量层级差，
 * 字号彼此接近，避免标题/正文/辅助过度悬殊导致整屏像拼贴。若排版时同级部分块只能以更小
 * 字号放下，用 {@link #consensusSp} 把整级目标统一降到同级可行字号（不低于原始字号
 * {@link #MIN_CONSENSUS_RATIO} 倍，避免个别异常块把整级拖到过小）；每块的收缩下限由
 * {@link #peerFitFloorSp} 限制在同级共识字号的 {@link #PEER_FIT_FLOOR_RATIO} 倍，仍放不下时
 * 走邻近气泡或带省略号的截断预览，而不是静默变成小字。
 */
public final class FloatingTypography {
    private FloatingTypography() {}

    /** 视觉层级：标题级 / 正文级（正文、列表、表格单元格、按钮）/ 辅助级（标签、图注）。 */
    public enum Level {
        TITLE, BODY, SECONDARY
    }

    /**
     * 排版阶段最小可读字号（sp）：正文/列表/表格单元格不低于 9.5sp，标题/按钮不低于 9.0sp，
     * 辅助标签/图注不低于 8.5sp；都显著高于旧的 5.5sp 下限，保证真实可读。
     */
    public static final float PREFERRED_MIN_SP = 9.0f;
    /** 正文类块的最小可读字号（sp）。 */
    public static final float BODY_MIN_SP = 9.5f;
    /** 小字号标签/图注的最小可读字号（sp）。 */
    public static final float LABEL_MIN_SP = 8.5f;
    /** 极端小框（高度不足以容纳一行 8.5sp 以上）的保底字号（sp），仅用于强制截断兜底。 */
    public static final float EMERGENCY_MIN_SP = 7.5f;
    /** 全屏最大字号上限（sp）。 */
    public static final float MAX_SP = 24f;
    /** 标题级相对正文基准的放大比例（轻量层级差，与正文接近）。 */
    public static final float TITLE_SCALE = 1.10f;
    /** 辅助级相对正文基准的缩小比例（轻量层级差，与正文接近）。 */
    public static final float SECONDARY_SCALE = 0.92f;
    /** 同级共识字号相对原始字号的绝对下限比例，防止个别异常块拖垮整级字号。 */
    public static final float MIN_CONSENSUS_RATIO = 0.78f;
    /** 同级块完整放下的最大字号低于当前目标的该比例时，触发整级字号共识下调。 */
    public static final float CONSENSUS_TRIGGER_RATIO = 0.93f;
    /** 同级块排版时的收缩下限：不得低于同级共识字号的该比例（95% → 同级字号差 ≤5%）。 */
    public static final float PEER_FIT_FLOOR_RATIO = 0.95f;
    /** 共识下调采用的可行字号分位（0.25 分位，排除少数极端受限块）。 */
    public static final float PEER_QUANTILE = 0.25f;

    /** 语义分类 → 视觉层级映射。 */
    public static Level levelOf(FloatingSemantics.Kind kind) {
        if (kind == FloatingSemantics.Kind.TITLE) return Level.TITLE;
        if (kind == FloatingSemantics.Kind.LABEL || kind == FloatingSemantics.Kind.CAPTION) {
            return Level.SECONDARY;
        }
        return Level.BODY;
    }

    /** 各视觉层级的可读字号下限（sp）。 */
    public static float minSpOfLevel(Level level) {
        if (level == Level.TITLE) return PREFERRED_MIN_SP;
        if (level == Level.SECONDARY) return LABEL_MIN_SP;
        return BODY_MIN_SP;
    }

    /** 会话基准字号允许范围：9.5dp ~ 22sp（按系统字体缩放换算成 px）。 */
    public static float sessionBasePx(float[] glyphPx, int[] weights, float density, float scaledDensity) {
        float median = weightedMedian(glyphPx, weights);
        if (median <= 0f) median = 12f * density;
        return clamp(median * 0.96f, 9.5f * density, 22f * scaledDensity);
    }

    /**
     * 某视觉层级的初始统一字号（sp）。同一层级所有块共用此值；三级之间保持明确且稳定的层级差。
     */
    public static float initialLevelSp(Level level, float baseSp) {
        if (baseSp <= 0f) baseSp = 12f;
        float body = clamp(baseSp, BODY_MIN_SP, MAX_SP);
        if (level == Level.TITLE) {
            float minTitle = Math.min(MAX_SP, body + 0.5f);
            float want = Math.max(body * TITLE_SCALE, body + 1.5f);
            return clamp(want, Math.max(PREFERRED_MIN_SP, minTitle), MAX_SP);
        }
        if (level == Level.SECONDARY) {
            float want = Math.min(body * SECONDARY_SCALE, body - 1f);
            float hi = Math.max(LABEL_MIN_SP, body - 0.5f);
            return clamp(want, LABEL_MIN_SP, hi);
        }
        return body;
    }

    /**
     * 同级字号共识：给定该级各块「完整放下的最大字号」，取 {@link #PEER_QUANTILE} 分位；
     * 若分位字号仍接近当前目标（≥当前目标 × {@link #CONSENSUS_TRIGGER_RATIO}）则保持当前目标；
     * 否则把整级目标下调到分位字号，且不低于
     * {@code max(minReadableSp, canonicalSp × MIN_CONSENSUS_RATIO)}。
     *
     * @param currentSp      当前该级目标字号（sp）
     * @param canonicalSp    该级初始统一字号（sp），用于计算绝对下限
     * @param feasibleSp     该级各块完整放下时的最大字号（sp，无效值忽略）
     * @param minReadableSp  该级最小可读字号（sp）
     */
    public static float consensusSp(float currentSp, float canonicalSp, float[] feasibleSp,
                                    float minReadableSp) {
        if (currentSp <= 0f) return currentSp;
        if (feasibleSp == null || feasibleSp.length == 0) return currentSp;
        int n = 0;
        float[] vals = new float[feasibleSp.length];
        for (float v : feasibleSp) {
            if (v > 0f && !Float.isNaN(v) && !Float.isInfinite(v)) vals[n++] = v;
        }
        if (n == 0) return currentSp;
        Arrays.sort(vals, 0, n);
        int idx = Math.max(0, (int) Math.floor((n - 1) * PEER_QUANTILE));
        float q = vals[idx];
        if (q >= currentSp * CONSENSUS_TRIGGER_RATIO) return currentSp;
        float base = canonicalSp > 0f ? canonicalSp : currentSp;
        float lo = Math.min(currentSp, Math.max(minReadableSp, base * MIN_CONSENSUS_RATIO));
        return clamp(q, lo, currentSp);
    }

    /** 同级块的排版收缩下限（sp）：同级共识字号的 {@link #PEER_FIT_FLOOR_RATIO} 倍与类型下限取大。 */
    public static float peerFitFloorSp(float consensusSp, float kindMinSp) {
        return Math.max(kindMinSp, Math.max(0f, consensusSp) * PEER_FIT_FLOOR_RATIO);
    }

    /** 按权重（块行数）求加权中位数；空数组或总权重 <=0 返回 0。 */
    public static float weightedMedian(float[] values, int[] weights) {
        if (values == null || values.length == 0) return 0f;
        int n = values.length;
        long total = 0L;
        for (int i = 0; i < n; i++) {
            int w = weights != null && i < weights.length ? Math.max(0, weights[i]) : 1;
            total += w;
        }
        if (total <= 0L) return 0f;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Float.compare(values[a], values[b]));
        long half = (total + 1L) / 2L;
        long acc = 0L;
        for (int idx : order) {
            int w = weights != null && idx < weights.length ? Math.max(0, weights[idx]) : 1;
            acc += w;
            if (acc >= half) return values[idx];
        }
        return values[order[n - 1]];
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}