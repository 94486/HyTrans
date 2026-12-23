package com.hytrans.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

/**
 * 推理加速能力探测（纯框架实现，无第三方依赖）。
 *
 * 后端约定：
 *  - cpu     : llama.cpp CPU（默认，所有设备通用兜底）
 *  - hexagon : 高通 Hexagon NPU（llama.cpp 官方 Snapdragon 后端 ggml-hexagon + HTP 内核库）
 */
public final class EngineCapabilities {
    public static final String BACKEND_CPU = "cpu";
    public static final String BACKEND_HEXAGON = "hexagon";

    private EngineCapabilities() {
    }

    public static String socManufacturer() {
        String v = "";
        if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MANUFACTURER != null) {
            v = Build.SOC_MANUFACTURER;
        }
        if (v.isEmpty()) v = Build.HARDWARE == null ? "" : Build.HARDWARE;
        return v;
    }

    public static String socModel() {
        String v = "";
        if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null) {
            v = Build.SOC_MODEL;
        }
        if (v.isEmpty()) v = Build.HARDWARE == null ? "" : Build.HARDWARE;
        return v;
    }

    public static boolean isQualcomm() {
        String s = (socManufacturer() + " " + socModel() + " " + safe(Build.HARDWARE)).toLowerCase(Locale.ROOT);
        return s.contains("qualcomm") || s.contains("qcom") || s.contains("snapdragon") || s.contains("sm8");
    }

    public static boolean isMediaTek() {
        String s = (socManufacturer() + " " + socModel() + " " + safe(Build.HARDWARE)).toLowerCase(Locale.ROOT);
        return s.contains("mediatek") || s.contains("mt6") || s.contains("mt8") || s.contains("mt9");
    }

    /** 仅用于界面展示的 GPU 家族估计。 */
    public static String gpuFamily() {
        String hw = safe(Build.HARDWARE).toLowerCase(Locale.ROOT);
        if (hw.contains("qcom") || isQualcomm()) return "Adreno";
        if (hw.contains("mali") || isMediaTek()) return "Mali / Immortalis";
        return hw.isEmpty() ? "未知" : hw;
    }

    public static JSONObject toJson(Context ctx) {
        JSONObject o = new JSONObject();
        try {
            o.put("schema", "hytrans.engine.v2");
            o.put("manufacturer", safe(Build.MANUFACTURER));
            o.put("model", safe(Build.MODEL));
            o.put("device", safe(Build.DEVICE));
            o.put("hardware", safe(Build.HARDWARE));
            o.put("socManufacturer", socManufacturer());
            o.put("socModel", socModel());
            o.put("gpuFamily", gpuFamily());
            o.put("isQualcomm", isQualcomm());
            o.put("isMediaTek", isMediaTek());

            int cores = Runtime.getRuntime().availableProcessors();
            o.put("cores", cores);
            JSONObject tuned = new JSONObject();
            // 按可见核心预算下发翻译线程（8 核 4 / 6 核 3），与并发 ASR 预算配套
            tuned.put("threads", ThreadBudget.translationThreads(cores, 4));
            tuned.put("ctx", 2048);
            tuned.put("temperature", 0.7);
            tuned.put("topP", 0.6);
            tuned.put("topK", 20);
            tuned.put("repeatPenalty", 1.05);
            tuned.put("maxTokens", 2048);
            o.put("tuned", tuned);

            JSONObject hx = new JSONObject();
            hx.put("available", HexagonBackend.isAvailable(ctx));
            hx.put("packaged", HexagonBackend.isRuntimePackaged(ctx));
            hx.put("htpLib", HexagonBackend.hasHtpLib(ctx));
            hx.put("reason", HexagonBackend.unavailableReason(ctx));
            o.put("hexagon", hx);

            JSONArray backends = new JSONArray();
            JSONObject cpu = new JSONObject();
            cpu.put("id", BACKEND_CPU);
            cpu.put("label", "CPU 通用");
            cpu.put("available", true);
            backends.put(cpu);
            JSONObject h = new JSONObject();
            h.put("id", BACKEND_HEXAGON);
            h.put("label", "Hexagon NPU");
            h.put("available", HexagonBackend.isAvailable(ctx));
            backends.put(h);
            o.put("backends", backends);
        } catch (Exception ignored) {
        }
        return o;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
