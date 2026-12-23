package com.hytrans.app;

/**
 * 多模型并发阶段的 CPU 线程预算（纯逻辑，便于 JVM 单测）。
 *
 * <p>按 {@code Runtime.availableProcessors()} 的实际可见核心核算，不按 SoC 品牌/固定核数硬编码：
 * <ul>
 *   <li>8 核：CPU 翻译 4 + ASR 3 + 预留 1 核给 UI/音频/WebView</li>
 *   <li>6 核（降级版 SoC）：CPU 翻译 3 + ASR 2 + 预留 1 核</li>
 * </ul>
 * 串行阶段不扣核；Hexagon NPU 翻译不占 CPU 核时 ASR 保持单阶段默认线程。
 */
public final class ThreadBudget {
    private ThreadBudget() {
    }

    /** 翻译引擎线程数：>=8 核保持 desired（默认 4）；6 核降为 3 给 ASR/UI 留空间。 */
    public static int translationThreads(int cores, int desired) {
        int c = Math.max(1, cores);
        int d = Math.max(1, desired);
        if (c >= 8) return Math.min(d, 4);
        if (c >= 6) return Math.min(d, 3);
        return Math.max(1, Math.min(d, Math.max(1, c - 2)));
    }

    /**
     * ASR 线程数。
     *
     * @param translationThreads    当前翻译引擎线程预算
     * @param desired               该 ASR 引擎单阶段期望线程数
     * @param cpuTranslationOverlap 是否与占用 CPU 的翻译引擎并发（Hexagon NPU 翻译或串行阶段为 false）
     */
    public static int asrThreads(int cores, int translationThreads, int desired, boolean cpuTranslationOverlap) {
        int c = Math.max(1, cores);
        int d = Math.max(1, desired);
        if (!cpuTranslationOverlap) {
            return Math.max(1, Math.min(d, Math.max(1, c - 1)));
        }
        int trans = Math.max(1, translationThreads);
        int reserve = c >= 6 ? 1 : 0;
        int budget = c - trans - reserve;
        int floor = Math.min(2, Math.max(1, c - trans));
        return Math.max(floor, Math.min(d, Math.max(1, budget)));
    }
}