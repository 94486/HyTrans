package com.hytrans.app;

/**
 * 自适应配色（纯逻辑，可 JVM 单测；来自 longmaotrans 悬浮显示经验）。
 *
 * <p>目标：贴合原画面的底色/极性（浅底深字或深底浅字），同时把最终目标色收敛到
 * 0.8 透明穿透窗口的“安全反解区间” [51,204]，保证逐像素亮度预补偿后成屏颜色
 * 与目标色一致、不出现原文残影。所有参与绘制的颜色（底、字、描边、边框）都落在该区间内。
 */
public final class ColorAdapt {
    private ColorAdapt() {}

    public static final int SAFE_MIN = PrecompMath.SAFE_MIN;
    public static final int SAFE_MAX = PrecompMath.SAFE_MAX;

    /** 浅色面板：深字 + 近白描边（按底色亮度选择）。 */
    private static final int DARK_TEXT = 0xFF343842;   // (52,56,66)
    private static final int LIGHT_HALO = 0xFFCCCCCC;  // (204,204,204)
    /** 深色面板：浅字 + 深色描边。 */
    private static final int LIGHT_TEXT = 0xFFC4C8CC;  // (196,200,204)
    private static final int DARK_HALO = 0xFF33353D;   // (51,53,61)

    /** 高噪声背景回退：深墨底板。 */
    public static final Palette FALLBACK_DARK = new Palette(
            0xFF333848, LIGHT_TEXT, DARK_HALO, 0xFF4C5266, false);

    /** 背景采样杂乱（亮度标准差超过该值）时不再自适应，回退深墨底板。 */
    public static final float BUSY_STD = 32f;

    /** 悬浮翻译统一浅色底：所有译文块共用同一暖纸色底 + 深墨字，避免逐块采样造成深浅不一。 */
    public static final Palette UNIFIED_LIGHT = new Palette(
            0xFFCAC9C3, 0xFF363940, LIGHT_HALO, 0xFF8C8E8B, true);

    /** 悬浮翻译统一深色底：所有译文块共用同一深灰蓝底 + 浅字，适合暗色界面/夜间阅读。 */
    public static final Palette UNIFIED_DARK = new Palette(
            0xFF383B44, 0xFFC4C7CC, DARK_HALO, 0xFF676B78, false);

    /** 悬浮翻译统一底色：darkBg=false 浅色底，darkBg=true 深色底（均落在安全色域内）。 */
    public static Palette unified(boolean darkBg) {
        return darkBg ? UNIFIED_DARK : UNIFIED_LIGHT;
    }

    public static final class Palette {
        public final int bg;
        public final int text;
        public final int outline;
        public final int border;
        public final boolean lightBg;

        public Palette(int bg, int text, int outline, int border, boolean lightBg) {
            this.bg = bg;
            this.text = text;
            this.outline = outline;
            this.border = border;
            this.lightBg = lightBg;
        }

        public Palette withBg(int newBg, int newBorder) {
            return new Palette(newBg, text, outline, newBorder, lightBg);
        }

        public Palette withText(int newText) {
            return new Palette(bg, newText, outline, border, lightBg);
        }
    }

    public static int red(int c) { return (c >> 16) & 0xFF; }
    public static int green(int c) { return (c >> 8) & 0xFF; }
    public static int blue(int c) { return c & 0xFF; }

    public static int rgb(int r, int g, int b) {
        return (0xFF << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    private static int clamp255(int v) { return Math.max(0, Math.min(255, v)); }

    private static double lin(int c) {
        double s = clamp255(c) / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    public static double relativeLuminance(int color) {
        return 0.2126 * lin(red(color)) + 0.7152 * lin(green(color)) + 0.0722 * lin(blue(color));
    }

    public static double contrastRatio(int a, int b) {
        double la = relativeLuminance(a);
        double lb = relativeLuminance(b);
        double hi = Math.max(la, lb);
        double lo = Math.min(la, lb);
        return (hi + 0.05) / (lo + 0.05);
    }

    /** 两色按比例混合，并收敛到安全色域。 */
    public static int mixSafe(int a, int b, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        return rgb(ch(red(a), red(b), k), ch(green(a), green(b), k), ch(blue(a), blue(b), k));
    }

    private static int ch(int x, int y, float k) {
        return Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (x + (y - x) * k)));
    }

    /**
     * 依据采样到的原文周围底色生成安全色域内的面板配色。
     * 亮底 → 浅色面板 + 深字；暗底 → 深色面板 + 浅字；中间调选取更接近原亮度的极性，
     * 并保证文字与面板的 WCAG 对比度 ≥ 4.5。
     */
    public static Palette palette(int sample, Integer inkSample) {
        double lum = relativeLuminance(sample);
        Palette light = lightCandidate(sample);
        Palette dark = darkCandidate(sample);
        double dLight = Math.abs(relativeLuminance(light.bg) - lum);
        double dDark = Math.abs(relativeLuminance(dark.bg) - lum);
        Palette pick = dLight <= dDark ? light : dark;
        Palette base = contrastRatio(pick.bg, pick.text) >= 4.5 ? pick
                : (pick.lightBg ? ensureContrastLight(pick) : ensureContrastDark(pick));
        Integer derived = inkTextOr(base.bg, inkSample, base.lightBg);
        if (derived == null) return base;
        return base.withText(derived);
    }

    /**
     * 用原画面采样到的墨色推导最终文字色：收敛到安全色域、保留色相，并保证与 bg 对比度 ≥ 4.5；
     * 墨色缺失、与底色极性不符或太接近底色时返回 null（调用方使用默认中性字色）。
     */
    public static Integer inkTextOr(int bg, Integer inkSample, boolean lightBg) {
        if (inkSample == null) return null;
        double lumBg = relativeLuminance(bg);
        double lumInk = relativeLuminance(inkSample);
        if (lightBg) {
            if (lumInk >= lumBg * 0.72) return null;
        } else {
            if (lumInk <= lumBg * 1.25) return null;
        }
        int raw = rgb(clampSafe(red(inkSample)), clampSafe(green(inkSample)), clampSafe(blue(inkSample)));
        int target = lightBg ? DARK_TEXT : LIGHT_TEXT;
        for (int step = 0; step <= 8; step++) {
            int cand = mixSafe(raw, target, step * 0.12f);
            if (contrastRatio(bg, cand) >= 4.5) return cand;
        }
        return target;
    }

    private static int clampSafe(int v) { return Math.max(SAFE_MIN, Math.min(SAFE_MAX, v)); }

    private static Palette lightCandidate(int sample) {
        int r = 51 + red(sample) * 153 / 255;
        int g = 51 + green(sample) * 153 / 255;
        int b = 51 + blue(sample) * 153 / 255;
        int bg = rgb(r, g, b);
        int guard = 0;
        while (relativeLuminance(bg) < 0.34 && guard < 12) {
            r = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (r + (204 - r) * 0.22f)));
            g = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (g + (204 - g) * 0.22f)));
            b = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (b + (204 - b) * 0.22f)));
            bg = rgb(r, g, b);
            guard++;
        }
        int border = mixSafe(bg, DARK_TEXT, 0.16f);
        return new Palette(bg, DARK_TEXT, LIGHT_HALO, border, true);
    }

    private static Palette darkCandidate(int sample) {
        int r = 51 + red(sample) * 33 / 255;
        int g = 51 + green(sample) * 33 / 255;
        int b = 51 + blue(sample) * 33 / 255;
        int bg = rgb(r, g, b);
        int guard = 0;
        while (relativeLuminance(bg) > 0.09 && guard < 12) {
            r = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (r + (51 - r) * 0.25f)));
            g = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (g + (51 - g) * 0.25f)));
            b = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (b + (51 - b) * 0.25f)));
            bg = rgb(r, g, b);
            guard++;
        }
        int border = mixSafe(bg, LIGHT_TEXT, 0.22f);
        return new Palette(bg, LIGHT_TEXT, DARK_HALO, border, false);
    }

    private static Palette ensureContrastLight(Palette p) {
        int r = red(p.bg), g = green(p.bg), b = blue(p.bg);
        int guard = 0;
        while (guard < 12 && contrastRatio(rgb(r, g, b), p.text) < 4.5) {
            r = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (r + (204 - r) * 0.3f)));
            g = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (g + (204 - g) * 0.3f)));
            b = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (b + (204 - b) * 0.3f)));
            guard++;
        }
        int bg = rgb(r, g, b);
        return p.withBg(bg, mixSafe(bg, DARK_TEXT, 0.16f));
    }

    private static Palette ensureContrastDark(Palette p) {
        int r = red(p.bg), g = green(p.bg), b = blue(p.bg);
        int guard = 0;
        while (guard < 12 && contrastRatio(rgb(r, g, b), p.text) < 4.5) {
            r = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (r + (51 - r) * 0.3f)));
            g = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (g + (51 - g) * 0.3f)));
            b = Math.max(SAFE_MIN, Math.min(SAFE_MAX, (int) (b + (51 - b) * 0.3f)));
            guard++;
        }
        int bg = rgb(r, g, b);
        return p.withBg(bg, mixSafe(bg, LIGHT_TEXT, 0.22f));
    }
}