package com.hytrans.app;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 悬浮翻译的配置存储（SharedPreferences）：与 OCR 页当前选择的源/目标语言、翻译风格、术语表保持同步，
 * 由前端在开启前与切换语言时通过 {@code Android.setFloatingTranslateConfig(...)} 写入。
 * 译文底色（浅色/深色）独立保存，可由前端悬浮翻译卡片或长按悬浮球弹出的设置面板修改。
 */
public final class FloatingTranslateConfig {
    private FloatingTranslateConfig() {}

    public static final String PREFS = "floating_translate";
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    private static final String KEY_SOURCE = "source";
    private static final String KEY_TARGET = "target";
    private static final String KEY_STYLE = "style";
    private static final String KEY_GLOSSARY = "glossary";
    private static final String KEY_BG_THEME = "bg_theme";

    public static String normalizeBgTheme(String theme) {
        return THEME_DARK.equals(theme) ? THEME_DARK : THEME_LIGHT;
    }

    public static void setBgTheme(Context ctx, String theme) {
        prefs(ctx).edit().putString(KEY_BG_THEME, normalizeBgTheme(theme)).apply();
    }

    public static String bgTheme(Context ctx) {
        return normalizeBgTheme(prefs(ctx).getString(KEY_BG_THEME, THEME_LIGHT));
    }

    public static boolean isDarkBg(Context ctx) {
        return THEME_DARK.equals(bgTheme(ctx));
    }

    public static void set(Context ctx, String source, String target, String style, String glossaryJson) {
        SharedPreferences p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        p.edit()
                .putString(KEY_SOURCE, source == null ? "auto" : source)
                .putString(KEY_TARGET, target == null ? "" : target)
                .putString(KEY_STYLE, style == null || style.isEmpty() ? "general" : style)
                .putString(KEY_GLOSSARY, glossaryJson == null ? "" : glossaryJson)
                .apply();
    }

    public static String source(Context ctx) {
        return prefs(ctx).getString(KEY_SOURCE, "auto");
    }

    public static String target(Context ctx) {
        return prefs(ctx).getString(KEY_TARGET, "zh-CN");
    }

    public static String style(Context ctx) {
        return prefs(ctx).getString(KEY_STYLE, "general");
    }

    public static String glossaryJson(Context ctx) {
        return prefs(ctx).getString(KEY_GLOSSARY, "");
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}