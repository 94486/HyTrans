package com.hytrans.app;

/**
 * 0.8 透明穿透窗口的亮度预补偿数学（纯逻辑，可 JVM 单测）。
 *
 * <p>窗口成屏：显示 = 0.8×输出 + 0.2×底层帧 F（8bit 下 0.8≈204/255，0.2≈51/255）。
 * 反解：输出 = (目标×255 - 51×F) / 204。
 * 当目标通道限制在 [51, 204] 时，对任意 F∈[0,255] 输出都在 [0,255] 内，成屏可精确还原目标色。
 *
 * <p>来源：longmaotrans 悬浮显示经验。译文覆盖层窗口固定 alpha=0.8 + FLAG_NOT_TOUCHABLE
 * （触摸天然穿透；Android 16 也会把不可触摸窗口强制降到 0.8），逐像素按底层捕获帧反解，
 * 成屏颜色仍为目标色且不留原文残影。
 */
public final class PrecompMath {
    private PrecompMath() {}

    public static final float WINDOW_ALPHA = 0.8f;
    public static final int SAFE_MIN = 51;
    public static final int SAFE_MAX = 204;
    private static final int A = 204;    // round(0.8 * 255)
    private static final int LEAK = 51;  // 255 - A

    /** 目标通道 T 与底层原始帧通道 F → 需要绘制到悬浮层的通道值 C。 */
    public static int encode(int targetChannel, int underlyingChannel) {
        int t = Math.max(0, Math.min(255, targetChannel));
        int f = Math.max(0, Math.min(255, underlyingChannel));
        int num = t * 255 - LEAK * f;
        if (num <= 0) return 0;
        int c = (num + A / 2) / A;
        return Math.min(c, 255);
    }

    /** 仅用于测试/校验：按 8bit alpha 合成模型计算成屏通道值。 */
    public static int composite(int encodedChannel, int underlyingChannel) {
        int c = Math.max(0, Math.min(255, encodedChannel));
        int f = Math.max(0, Math.min(255, underlyingChannel));
        return (A * c + LEAK * f + 127) / 255;
    }

    /** 把任意目标色收敛到安全反解区间 [51,204]，避免出现无法消除的残影通道。 */
    public static int clampTargetChannel(int v) {
        return Math.max(SAFE_MIN, Math.min(SAFE_MAX, v));
    }
}