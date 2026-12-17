package com.hytrans.app;

import android.app.Activity;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 释放 APK 内置的基础模型（SenseVoice、PP-OCRv6 small，VoxTrans 另含 VoxNexus-MT 0.6B）。
 * 首次启动或文件缺失时原子复制到应用目录，已有有效文件不覆盖，保留用户自行导入的模型。
 */
public final class BundledModels {
    public static final String ASSET_SENSE_MODEL = "bundled/sensevoice/model.int8.onnx";
    public static final String ASSET_SENSE_TOKENS = "bundled/sensevoice/tokens.txt";
    public static final String ASSET_OCR_DET = "bundled/ocr/PP-OCRv6_det_small.onnx";
    public static final String ASSET_OCR_REC = "bundled/ocr/PP-OCRv6_rec_small.onnx";
    public static final String ASSET_OCR_DICT = "bundled/ocr/ppocrv6_dict.txt";
    public static final String ASSET_OCR_CLS = "bundled/ocr/ch_ppocr_mobile_v2.0_cls_mobile.onnx";
    public static final String ASSET_VOX_MODEL = "bundled/voxnexus/" + ModelStore.BUNDLED_VOX_MODEL_NAME;

    private BundledModels() {
    }

    public static final class Result {
        public boolean changed;
        public boolean asrChanged;
        public boolean ocrChanged;
        public boolean modelChanged;
        public String modelName = "";
        public String error = "";
    }

    private static final class Spec {
        final String asset;
        final File dst;
        final long minSize;
        final int kind;
        Spec(String asset, File dst, long minSize, int kind) {
            this.asset = asset;
            this.dst = dst;
            this.minSize = minSize;
            this.kind = kind;
        }
    }

    public static Result syncAll(Activity activity, ModelStore store) {
        Result result = new Result();
        List<Spec> specs = new ArrayList<>();
        specs.add(new Spec(ASSET_SENSE_MODEL, store.asrModelFile(), 50_000_000L, 1));
        specs.add(new Spec(ASSET_SENSE_TOKENS, store.asrTokensFile(), 1_000L, 1));
        specs.add(new Spec(ASSET_OCR_DET, store.ocrDetFile(), 5_000_000L, 2));
        specs.add(new Spec(ASSET_OCR_REC, store.ocrRecFile(), 10_000_000L, 2));
        specs.add(new Spec(ASSET_OCR_DICT, store.ocrDictFile(), 10_000L, 2));
        specs.add(new Spec(ASSET_OCR_CLS, store.ocrClsFile(), 100_000L, 2));
        if ("voxnexus".equals(activity.getString(R.string.variant_mode))) {
            specs.add(new Spec(ASSET_VOX_MODEL, new File(store.externalModelsDir(), ModelStore.BUNDLED_VOX_MODEL_NAME), 100_000_000L, 3));
        }
        AssetManager am = activity.getAssets();
        List<Spec> pending = new ArrayList<>();
        long needed = 0;
        for (Spec spec : specs) {
            try {
                if (!assetExists(am, spec.asset)) continue;
                if (spec.kind == 3) result.modelName = spec.dst.getName();
                if (spec.dst.isFile() && spec.dst.length() >= spec.minSize) continue;
                pending.add(spec);
                needed += assetLength(am, spec.asset);
            } catch (Throwable e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                if (result.error.isEmpty()) result.error = spec.dst.getName() + "：" + msg;
            }
        }
        if (!pending.isEmpty()) {
            long usable = activity.getFilesDir().getUsableSpace();
            if (usable > 0 && usable < needed + 32_000_000L) {
                result.error = "内部存储空间不足：释放内置模型约需 " + (needed / 1_000_000L)
                        + " MB，当前可用 " + (usable / 1_000_000L) + " MB";
                return result;
            }
        }
        for (Spec spec : pending) {
            try {
                if (!copyAsset(am, spec.asset, spec.dst)) continue;
                if (spec.kind == 1) result.asrChanged = true;
                else if (spec.kind == 2) result.ocrChanged = true;
                else if (spec.kind == 3) result.modelChanged = true;
            } catch (Throwable e) {
                String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                if (result.error.isEmpty()) result.error = spec.dst.getName() + "：" + msg;
            }
        }
        result.changed = result.asrChanged || result.ocrChanged || result.modelChanged;
        return result;
    }

    private static long assetLength(AssetManager am, String asset) {
        try (android.content.res.AssetFileDescriptor afd = am.openFd(asset)) {
            if (afd.getLength() > 0) return afd.getLength();
        } catch (Throwable ignored) {
        }
        long total = 0;
        try (InputStream in = am.open(asset)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) total += n;
        } catch (Throwable ignored) {
        }
        return total;
    }

    private static boolean assetExists(AssetManager am, String asset) {
        try (InputStream in = am.open(asset)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean copyAsset(AssetManager am, String asset, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(dst.getAbsolutePath() + ".part");
        try (InputStream in = am.open(asset); OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1024 * 1024];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
            }
            out.flush();
            if (total <= 0) throw new IOException("内置模型为空");
        } catch (IOException e) {
            if (tmp.exists()) tmp.delete();
            throw e;
        }
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) {
            if (tmp.exists()) tmp.delete();
            throw new IOException("无法保存到 " + dst.getAbsolutePath());
        }
        return true;
    }
}
