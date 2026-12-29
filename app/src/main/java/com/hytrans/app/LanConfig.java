package com.hytrans.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;
import java.util.Locale;

/** 每个 App 独立持久化的局域网服务配置（SharedPreferences: lan_server）。 */
public class LanConfig {
    private static final String PREFS = "lan_server";
    private static final String K_PORT = "port";
    private static final String K_IDLE_MIN = "idleStopMin";
    private static final String K_API_KEY_ENABLED = "apiKeyEnabled";
    private static final String K_API_KEY = "apiKey";
    /** 旧版本遗留键：局域网服务已改为免鉴权，读取配置时顺手清理。 */
    private static final String K_LEGACY_TOKEN = "token";
    private static final String K_LEGACY_PAIR_CODE = "pairCode";
    private static final char[] KEY_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();

    private final Context app;
    private final boolean voxVariant;
    private final SharedPreferences prefs;

    public LanConfig(Context context) {
        this.app = context.getApplicationContext();
        this.voxVariant = "voxnexus".equals(app.getString(R.string.variant_mode));
        this.prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.contains(K_LEGACY_TOKEN) || prefs.contains(K_LEGACY_PAIR_CODE)) {
            prefs.edit().remove(K_LEGACY_TOKEN).remove(K_LEGACY_PAIR_CODE).apply();
        }
    }

    public boolean isVoxVariant() {
        return voxVariant;
    }

    public int defaultPort() {
        return voxVariant ? 8081 : 8080;
    }

    public int getPort() {
        int p = prefs.getInt(K_PORT, defaultPort());
        if (p < 1024 || p > 65535) p = defaultPort();
        return p;
    }

    /** 仅在服务停止时调用；返回 false 表示端口范围非法。 */
    public boolean setPort(int port) {
        if (port < 1024 || port > 65535) return false;
        prefs.edit().putInt(K_PORT, port).apply();
        return true;
    }

    public int getIdleStopMin() {
        return prefs.getInt(K_IDLE_MIN, 30);
    }

    public void setIdleStopMin(int minutes) {
        int v = Math.max(0, Math.min(1440, minutes));
        prefs.edit().putInt(K_IDLE_MIN, v).apply();
    }

    /** 可选 API Key 访问保护：默认关闭，保持可信局域网免鉴权直连体验。 */
    public boolean isApiKeyEnabled() {
        return prefs.getBoolean(K_API_KEY_ENABLED, false);
    }

    /** 返回当前 Key；若尚未生成则自动生成并持久化，保证开启保护后始终有可用密钥。 */
    public synchronized String getApiKey() {
        String key = prefs.getString(K_API_KEY, "");
        if (key == null || key.length() < 12) {
            key = generateKey();
            prefs.edit().putString(K_API_KEY, key).apply();
        }
        return key;
    }

    public void setApiKeyEnabled(boolean enabled) {
        if (enabled) getApiKey();
        prefs.edit().putBoolean(K_API_KEY_ENABLED, enabled).apply();
    }

    public synchronized String regenerateApiKey() {
        String key = generateKey();
        prefs.edit().putString(K_API_KEY, key).apply();
        return key;
    }

    private static String generateKey() {
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder("ht_");
        for (int i = 0; i < 28; i++) {
            sb.append(KEY_ALPHABET[rnd.nextInt(KEY_ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** 常量时间比较，避免逐字符提前返回泄露密钥前缀。 */
    public static boolean keyMatches(String expected, String supplied) {
        if (expected == null || supplied == null) return false;
        byte[] a = expected.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] b = supplied.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return java.security.MessageDigest.isEqual(a, b);
    }

    public static String maskKey(String key) {
        if (key == null || key.isEmpty()) return "";
        String k = key.trim();
        if (k.length() <= 8) return "••••";
        return k.substring(0, 4) + "…" + k.substring(k.length() - 4);
    }

    public static String normalizeBearer(String authHeader) {
        if (authHeader == null) return "";
        String h = authHeader.trim();
        if (h.toLowerCase(Locale.ROOT).startsWith("bearer ")) return h.substring(7).trim();
        return "";
    }
}
