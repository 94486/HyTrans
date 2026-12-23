package com.hytrans.app;

/**
 * 多模型驻留的内存准入与预热门槛（纯逻辑，便于 JVM 单测）。
 * 估算值为 docs/RUNTIME_TEST_MATRIX.md 实测区间的保守上限。
 */
public final class MemoryBudget {
    private MemoryBudget() {
    }

    public static final long SENSEVOICE_MB = 512;
    public static final long PARAKEET_CPU_MB = 800;
    public static final long PARAKEET_QNN_MB = 1200;
    public static final long OCR_MB = 256;

    /** 预热门槛：模型需求之外额外保留的系统余量，余量不足时放弃主动预热，避免挤压系统。 */
    public static final long PREWARM_RESERVE_MB = 512;

    /** 用户主动加载前的余量：不足时先驱逐可驱逐档；驱逐后仍继续，不阻断用户操作。 */
    public static final long LOAD_HEADROOM_MB = 256;

    public static long estimateAsrMb(boolean parakeet, boolean qnn) {
        if (!parakeet) return SENSEVOICE_MB;
        return qnn ? PARAKEET_QNN_MB : PARAKEET_CPU_MB;
    }

    /** availMemMb < 0 表示读取失败，此时不因门槛禁用预热。 */
    public static boolean canPrewarm(long availMemMb, long needMb) {
        if (availMemMb < 0) return true;
        return availMemMb >= needMb + PREWARM_RESERVE_MB;
    }

    public static boolean needEvictBeforeLoad(long availMemMb, long needMb) {
        if (availMemMb < 0) return false;
        return availMemMb < needMb + LOAD_HEADROOM_MB;
    }
}