package com.hytrans.app;

import android.content.Context;

import java.io.File;

/**
 * 高通 Hexagon NPU 后端（llama.cpp 官方 Snapdragon 原生包的 ggml-hexagon 后端）。
 *
 * 判定条件：骁龙 SoC + APK 打包了 libggml-hexagon.so 与对应架构的 libggml-htp-v*.so。
 * 启动参数由 MainActivity.startServer 传入：-ngl 99 --device HTP0，
 * 并通过环境变量 GGML_HEXAGON_DEVICES=HTP0、GGML_HEXAGON_LIBHTP_DIR=nativeLibraryDir 指定 HTP。
 */
public final class HexagonBackend {
    public static final String BACKEND_ID = EngineCapabilities.BACKEND_HEXAGON;
    public static final String HEXAGON_LIB = "libggml-hexagon.so";

    private HexagonBackend() {
    }

    public static boolean isRuntimePackaged(Context context) {
        if (context == null) return false;
        try {
            File f = new File(context.getApplicationInfo().nativeLibraryDir, HEXAGON_LIB);
            return f.isFile();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasHtpLib(Context context) {
        if (context == null) return false;
        try {
            File dir = new File(context.getApplicationInfo().nativeLibraryDir);
            File[] files = dir.listFiles();
            if (files == null) return false;
            for (File f : files) {
                String n = f.getName();
                if (n.startsWith("libggml-htp-v") && n.endsWith(".so") && f.length() > 100 * 1024) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isAvailable(Context context) {
        return EngineCapabilities.isQualcomm() && isRuntimePackaged(context) && hasHtpLib(context);
    }

    public static String unavailableReason(Context context) {
        if (!EngineCapabilities.isQualcomm()) {
            return "Hexagon NPU 仅适用于高通骁龙设备（当前 SoC：" + EngineCapabilities.socModel() + "），非骁龙设备使用 CPU 通用";
        }
        if (!isRuntimePackaged(context)) {
            return "APK 未打包 Hexagon 后端库 " + HEXAGON_LIB;
        }
        if (!hasHtpLib(context)) {
            return "未找到 Hexagon HTP 内核库（libggml-htp-v*.so）";
        }
        return "";
    }
}
