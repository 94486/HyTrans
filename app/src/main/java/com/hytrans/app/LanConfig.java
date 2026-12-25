package com.hytrans.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/** 每个 App 独立持久化的局域网服务配置（SharedPreferences: lan_server）。 */
public class LanConfig {
    private static final String PREFS = "lan_server";
    private static final String K_PORT = "port";
    private static final String K_TOKEN = "token";
    private static final String K_IDLE_MIN = "idleStopMin";

    private final Context app;
    private final boolean voxVariant;
    private final SharedPreferences prefs;

    public LanConfig(Context context) {
        this.app = context.getApplicationContext();
        this.voxVariant = "voxnexus".equals(app.getString(R.string.variant_mode));
        this.prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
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

    public String getToken() {
        synchronized (LanConfig.class) {
            String t = prefs.getString(K_TOKEN, "");
            if (t == null || t.isEmpty()) {
                t = generateToken();
                prefs.edit().putString(K_TOKEN, t).apply();
            }
            return t;
        }
    }

    public String regenerateToken() {
        synchronized (LanConfig.class) {
            String t = generateToken();
            prefs.edit().putString(K_TOKEN, t).apply();
            return t;
        }
    }

    private String generateToken() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder(voxVariant ? "vx_" : "hy_");
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    public int getIdleStopMin() {
        return prefs.getInt(K_IDLE_MIN, 30);
    }

    public void setIdleStopMin(int minutes) {
        int v = Math.max(0, Math.min(1440, minutes));
        prefs.edit().putInt(K_IDLE_MIN, v).apply();
    }
}
