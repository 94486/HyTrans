package com.hytrans.app;

import android.app.Activity;
import android.content.Context;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 模型目录、文件命名与完整性校验的统一入口。
 * 翻译模型位于 externalFilesDir/models，ASR 模型分别位于 files/asr 与 files/parakeet。
 */
public class ModelStore {
    public static final String ASR_MODEL_NAME = "model.int8.onnx";
    public static final String ASR_TOKENS_NAME = "tokens.txt";
    public static final String PARAKEET_MODEL_NAME = "parakeet-tdt-0.6b-v3-Q4_K_M.gguf";
    public static final long PARAKEET_MIN_SIZE = 400_000_000L;
    public static final String PARAKEET_QNN_ENCODER_NAME = "libencoder.so";
    public static final String PARAKEET_QNN_DECODER_NAME = "libdecoder.so";
    public static final String PARAKEET_QNN_JOINER_NAME = "libjoiner.so";
    public static final String PARAKEET_QNN_TOKENS_NAME = "tokens.txt";
    public static final String OCR_DET_NAME = "PP-OCRv6_det_small.onnx";
    public static final String OCR_REC_NAME = "PP-OCRv6_rec_small.onnx";
    public static final String OCR_DICT_NAME = "ppocrv6_dict.txt";
    public static final String OCR_CLS_NAME = "ch_ppocr_mobile_v2.0_cls_mobile.onnx";

    private final Activity activity;

    public ModelStore(Activity activity) {
        this.activity = activity;
    }

    /** getExternalFilesDir 可能为 null（存储未挂载等），回退到内部 filesDir，避免拼出相对路径。 */
    private File externalRoot() {
        File ext = activity.getExternalFilesDir(null);
        return ext != null ? ext : activity.getFilesDir();
    }

    public File externalModelsDir() {
        File d = new File(externalRoot(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public File internalModelsDir() {
        File d = new File(activity.getFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public void ensureModelDir() {
        externalModelsDir();
        internalModelsDir();
    }

    /** 计算文件 SHA-256（小写十六进制）；失败返回空字符串。 */
    public static String sha256(File file) {
        if (file == null || !file.isFile()) return "";
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            return sb.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    public static boolean sha256Matches(File file, String expected) {
        if (expected == null || expected.isEmpty()) return true;
        String actual = sha256(file);
        return !actual.isEmpty() && actual.equalsIgnoreCase(expected);
    }

    /** 读取 assets 下的文本配置；失败返回空字符串。 */
    public String readAssetText(String name) {
        try (InputStream in = activity.getAssets().open(name);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return "";
        }
    }

    public JSONObject modelJson(File f) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", f.getName());
        o.put("path", f.getAbsolutePath());
        o.put("size", f.length());
        o.put("modified", f.lastModified());
        o.put("source", f.getAbsolutePath().contains("/external/") || f.getAbsolutePath().contains("Android/data") ? "external" : "internal");
        return o;
    }

    public boolean isPackageInstalled(String pkg) {
        try {
            activity.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 通知同一设备上的 HyTrans 停止引擎，避免 VoxTrans QNN 与 Hexagon 翻译同时占用 HTP；仅对端已安装时发送。 */
    public boolean requestStopHyTransEngine() {
        if (!"voxnexus".equals(activity.getString(R.string.variant_mode))) return false;
        if (!isPackageInstalled("com.hytrans.app")) return false;
        try {
            android.content.Intent i = new android.content.Intent("com.hytrans.app.action.STOP_ENGINE");
            i.setPackage("com.hytrans.app");
            activity.sendBroadcast(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 通知同一设备上的 VoxTrans 释放 Parakeet QNN；仅对端已安装时发送。 */
    public boolean requestReleaseVoxQnn() {
        if (!"hymt".equals(activity.getString(R.string.variant_mode))) return false;
        if (!isPackageInstalled("com.hytrans.vox")) return false;
        try {
            android.content.Intent i = new android.content.Intent("com.hytrans.vox.action.RELEASE_QNN");
            i.setPackage("com.hytrans.vox");
            activity.sendBroadcast(i);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public JSONArray collectModels() {
        JSONArray arr = new JSONArray();
        List<File> all = new ArrayList<>();
        File[] a = externalModelsDir().listFiles();
        if (a != null) Collections.addAll(all, a);
        File[] b = internalModelsDir().listFiles();
        if (b != null) Collections.addAll(all, b);
        all.sort(Comparator.comparing(File::getName));
        for (File f : all) {
            if (!f.isFile() || !f.getName().toLowerCase(Locale.ROOT).endsWith(".gguf")) continue;
            try {
                arr.put(modelJson(f));
            } catch (Exception ignored) {
            }
        }
        return arr;
    }

    public boolean isGgufFile(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] head = new byte[4];
            if (in.read(head) != 4) return false;
            return head[0] == 'G' && head[1] == 'G' && head[2] == 'U' && head[3] == 'F';
        } catch (Exception e) {
            return false;
        }
    }

    public File asrDir() {
        File d = new File(externalRoot(), "asr");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public File asrModelFile() {
        return new File(asrDir(), ASR_MODEL_NAME);
    }

    public File asrTokensFile() {
        return new File(asrDir(), ASR_TOKENS_NAME);
    }

    public boolean asrReady() {
        File m = asrModelFile();
        File t = asrTokensFile();
        return m.isFile() && m.length() > 50_000_000L && t.isFile() && t.length() > 1000L;
    }

    public File parakeetDir() {
        File d = new File(externalRoot(), "parakeet");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public File parakeetModelFile() {
        return new File(parakeetDir(), PARAKEET_MODEL_NAME);
    }

    public boolean parakeetReady() {
        File m = parakeetModelFile();
        return m.isFile() && m.length() >= PARAKEET_MIN_SIZE && isGgufFile(m);
    }

    public boolean isElfFile(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] head = new byte[4];
            if (in.read(head) != 4) return false;
            return head[0] == 0x7F && head[1] == 'E' && head[2] == 'L' && head[3] == 'F';
        } catch (Exception e) {
            return false;
        }
    }

    /** QNN 模型必须位于应用内部 filesDir，Android linker 才允许 dlopen。 */
    public File parakeetQnnDir() {
        File d = new File(activity.getFilesDir(), "parakeet_qnn");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public File parakeetQnnEncoderFile() { return new File(parakeetQnnDir(), PARAKEET_QNN_ENCODER_NAME); }
    public File parakeetQnnDecoderFile() { return new File(parakeetQnnDir(), PARAKEET_QNN_DECODER_NAME); }
    public File parakeetQnnJoinerFile() { return new File(parakeetQnnDir(), PARAKEET_QNN_JOINER_NAME); }
    public File parakeetQnnTokensFile() { return new File(parakeetQnnDir(), PARAKEET_QNN_TOKENS_NAME); }

    public boolean parakeetQnnReady() {
        File enc = parakeetQnnEncoderFile();
        File dec = parakeetQnnDecoderFile();
        File joi = parakeetQnnJoinerFile();
        File tok = parakeetQnnTokensFile();
        return enc.isFile() && enc.length() >= 400_000_000L && isElfFile(enc)
                && dec.isFile() && dec.length() >= 10_000_000L && isElfFile(dec)
                && joi.isFile() && joi.length() >= 1_000_000L && isElfFile(joi)
                && tok.isFile() && tok.length() >= 10_000L;
    }

    public long parakeetQnnSize() {
        long total = 0;
        for (File f : new File[]{parakeetQnnEncoderFile(), parakeetQnnDecoderFile(), parakeetQnnJoinerFile(), parakeetQnnTokensFile(),
                new File(parakeetQnnDir(), "encoder.bin"), new File(parakeetQnnDir(), "decoder.bin"), new File(parakeetQnnDir(), "joiner.bin")}) {
            if (f.isFile()) total += f.length();
        }
        return total;
    }

    public boolean parakeetQnnContextReady() {
        File dir = parakeetQnnDir();
        File enc = new File(dir, "encoder.bin");
        File dec = new File(dir, "decoder.bin");
        File joi = new File(dir, "joiner.bin");
        return enc.isFile() && enc.length() > 10_000_000L && dec.isFile() && dec.length() > 1_000_000L
                && joi.isFile() && joi.length() > 100_000L;
    }

    public String nativeLibDir() {
        return activity.getApplicationInfo().nativeLibraryDir;
    }

    /** 仅 VoxTrans + 骁龙 SM8650/8s Gen3 系列（HTP v75）+ 已打包 QNN 运行库时启用。 */
    public boolean parakeetQnnSupported() {
        return parakeetQnnSupportReason().isEmpty();
    }

    public String parakeetQnnSupportReason() {
        if (!"voxnexus".equals(activity.getString(R.string.variant_mode))) return "仅 VoxTrans 支持 QNN 加速";
        String hw = Build.HARDWARE == null ? "" : Build.HARDWARE.toLowerCase(Locale.ROOT);
        String soc = "";
        try {
            if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null) soc = Build.SOC_MODEL;
        } catch (Throwable ignored) {
        }
        if (soc == null || soc.isEmpty()) soc = Build.BOARD == null ? "" : Build.BOARD;
        String socU = soc.toUpperCase(Locale.ROOT);
        boolean qualcomm = hw.contains("qcom") || hw.contains("qualcomm") || socU.contains("SM8") || socU.contains("SM7");
        if (!qualcomm) return "非骁龙设备，使用 CPU 兜底";
        boolean v75 = socU.contains("SM8650") || socU.contains("SM8635") || socU.contains("SM7675");
        if (!v75) return "当前骁龙平台未打包对应 HTP 库，使用 CPU 兜底";
        File libDir = new File(nativeLibDir());
        for (String name : new String[]{"libQnnHtp.so", "libQnnHtpPrepare.so", "libQnnSystem.so", "libQnnHtpV75Stub.so", "libQnnHtpV75Skel.so"}) {
            if (!new File(libDir, name).isFile()) return "QNN 运行库缺失：" + name + "，使用 CPU 兜底";
        }
        return "";
    }

    public boolean parakeetAvailable() {
        return parakeetReady() || (parakeetQnnSupported() && parakeetQnnReady());
    }

    public File ocrDir() {
        File d = new File(externalRoot(), "ocr");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public File ocrDetFile() {
        return new File(ocrDir(), OCR_DET_NAME);
    }

    public File ocrRecFile() {
        return new File(ocrDir(), OCR_REC_NAME);
    }

    public File ocrDictFile() {
        return new File(ocrDir(), OCR_DICT_NAME);
    }

    public File ocrClsFile() {
        return new File(ocrDir(), OCR_CLS_NAME);
    }

    public boolean ocrReady() {
        return ocrDetFile().isFile() && ocrDetFile().length() > 5_000_000L
                && ocrRecFile().isFile() && ocrRecFile().length() > 10_000_000L
                && ocrDictFile().isFile() && ocrDictFile().length() > 10_000L;
    }

    // ---------------- 无 Activity 场景（悬浮翻译前台服务）的 OCR 路径/就绪判断 ----------------

    /** 与实例 {@link #ocrDir()} 相同的目录规则，供 Service 等非 Activity 组件使用。 */
    public static File ocrDir(Context ctx) {
        File ext = ctx.getExternalFilesDir(null);
        File root = ext != null ? ext : ctx.getFilesDir();
        File d = new File(root, "ocr");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File ocrDetFile(Context ctx) {
        return new File(ocrDir(ctx), OCR_DET_NAME);
    }

    public static File ocrRecFile(Context ctx) {
        return new File(ocrDir(ctx), OCR_REC_NAME);
    }

    public static File ocrDictFile(Context ctx) {
        return new File(ocrDir(ctx), OCR_DICT_NAME);
    }

    public static File ocrClsFile(Context ctx) {
        return new File(ocrDir(ctx), OCR_CLS_NAME);
    }

    public static boolean ocrReady(Context ctx) {
        return ocrDetFile(ctx).isFile() && ocrDetFile(ctx).length() > 5_000_000L
                && ocrRecFile(ctx).isFile() && ocrRecFile(ctx).length() > 10_000_000L
                && ocrDictFile(ctx).isFile() && ocrDictFile(ctx).length() > 10_000L;
    }
}
