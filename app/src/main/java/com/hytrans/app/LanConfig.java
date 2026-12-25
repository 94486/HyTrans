package com.hytrans.app;

import android.content.Context;
import android.content.SharedPreferences;

/** 每个 App 独立持久化的局域网服务配置（SharedPreferences: lan_server）。 */
public class LanConfig {
    private static final String PREFS = "lan_server";
    private static final String K_PORT = "port";
    private static final String K_IDLE_MIN = "idleStopMin";
    /** 旧版本遗留键：局域网服务已改为免鉴权，读取配置时顺手清理。 */
    private static final String K_LEGACY_TOKEN = "token";
    private static final String K_LEGACY_PAIR_CODE = "pairCode";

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
}
