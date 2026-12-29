package com.hytrans.app;

import java.util.Locale;

/**
 * 目标语言脚本与书写方向判定（纯逻辑，可 JVM 单测）。
 *
 * <p>用于悬浮译文排版：阿拉伯语/希伯来语/波斯语/乌尔都语等 RTL 语言需要
 * RTL paragraph direction、相对起点对齐换算与单行默认右对齐；混排文本按
 * Unicode 首个强方向字符判定段落基准方向（与 Android FIRSTSTRONG 规则一致）。
 */
public final class FloatingScript {
    private FloatingScript() {}

    /** 常见 RTL 目标语言代码（兼容带地区后缀，如 ar-SA / fa-IR / he-IL）。 */
    public static boolean isRtlLanguage(String lang) {
        if (lang == null) return false;
        String c = lang.trim().toLowerCase(Locale.ROOT);
        int dash = c.indexOf('-');
        if (dash > 0) c = c.substring(0, dash);
        int under = c.indexOf('_');
        if (under > 0) c = c.substring(0, under);
        switch (c) {
            case "ar":   // Arabic
            case "fa":   // Persian
            case "he":   // Hebrew
            case "iw":   // legacy Hebrew
            case "ur":   // Urdu
            case "ps":   // Pashto
            case "sd":   // Sindhi
            case "ug":   // Uyghur
            case "yi":   // Yiddish
            case "dv":   // Divehi / Thaana
            case "ckb":  // Central Kurdish (Sorani)
            case "ku":   // Kurdish
            case "arc":  // Aramaic
            case "syr":  // Syriac
            case "nqo":  // N'Ko
                return true;
            default:
                return false;
        }
    }

    /**
     * 文本基准方向：从左到右扫描，遇到首个强方向字符即判定；
     * RTL 字母（Hebrew/Arabic/Syriac 等）→ true；LTR 字母/CJK 等 → false；
     * 纯数字、标点、空白或无强方向字符按 LTR（false）。
     */
    public static boolean isRtlText(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            byte d = Character.getDirectionality(cp);
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) {
                return true;
            }
        }
        return false;
    }
}