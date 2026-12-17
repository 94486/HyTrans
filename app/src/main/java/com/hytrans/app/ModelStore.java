package com.hytrans.app;

import android.app.Activity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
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
    public static final String OCR_DET_NAME = "PP-OCRv6_det_small.onnx";
    public static final String OCR_REC_NAME = "PP-OCRv6_rec_small.onnx";
    public static final String OCR_DICT_NAME = "ppocrv6_dict.txt";
    public static final String OCR_CLS_NAME = "ch_ppocr_mobile_v2.0_cls_mobile.onnx";

    private final Activity activity;

    public ModelStore(Activity activity) {
        this.activity = activity;
    }

    public File externalModelsDir() {
        File d = new File(activity.getExternalFilesDir(null), "models");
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

    public JSONObject modelJson(File f) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", f.getName());
        o.put("path", f.getAbsolutePath());
        o.put("size", f.length());
        o.put("modified", f.lastModified());
        o.put("source", f.getAbsolutePath().contains("/external/") || f.getAbsolutePath().contains("Android/data") ? "external" : "internal");
        return o;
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
        File d = new File(activity.getExternalFilesDir(null), "asr");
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
        File d = new File(activity.getExternalFilesDir(null), "parakeet");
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

    public File ocrDir() {
        File d = new File(activity.getExternalFilesDir(null), "ocr");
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
}
