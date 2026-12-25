package com.hytrans.app;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 模型包 manifest 的纯逻辑校验与安装规划（可 JVM 单测）。
 * 负责：路径穿越/重复/目标目录/大小/SHA 格式校验、设备约束匹配、按设备跳过与安装空间估算。
 */
public final class ModelPackPlan {
    public static final long DEFAULT_HEADROOM_BYTES = 32_000_000L;
    private static final Set<String> TARGETS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "models", "asr", "ocr", "parakeet", "parakeet_qnn_internal")));

    private ModelPackPlan() {
    }

    /** 设备特征快照（与 Android Build 解耦，便于测试）。 */
    public static final class DeviceProfile {
        private final String hardware;
        private final String soc;

        public DeviceProfile(String hardware, String socModel, String board) {
            this.hardware = hardware == null ? "" : hardware.toLowerCase(Locale.ROOT);
            String s = socModel == null ? "" : socModel;
            if (s.isEmpty()) s = board == null ? "" : board;
            this.soc = s;
        }

        public boolean matches(boolean requireQualcomm, List<String> socModels) {
            String socU = soc.toUpperCase(Locale.ROOT);
            if (requireQualcomm) {
                boolean q = hardware.contains("qcom") || hardware.contains("qualcomm")
                        || socU.contains("SM8") || socU.contains("SM7");
                if (!q) return false;
            }
            if (socModels != null && !socModels.isEmpty()) {
                boolean matched = false;
                for (String m : socModels) {
                    if (m == null) continue;
                    String mu = m.toUpperCase(Locale.ROOT);
                    if (!mu.isEmpty() && socU.contains(mu)) {
                        matched = true;
                        break;
                    }
                }
                if (!matched) return false;
            }
            return true;
        }
    }

    /** manifest 中单个文件的声明信息。 */
    public static final class FileSpec {
        public final String path;
        public final String kind;
        public final String target;
        public final String destName;
        public final String sha256;
        public final long size;
        public final long extraRequiredBytes;
        public final boolean required;
        public final boolean deviceSupported;

        public FileSpec(String path, String kind, String target, long size, String sha256,
                        boolean required, boolean deviceSupported, long extraRequiredBytes) {
            this.path = path == null ? "" : path.replace('\\', '/');
            this.kind = kind == null ? "" : kind;
            this.target = target == null ? "" : target;
            this.size = size;
            this.sha256 = sha256 == null ? "" : sha256.trim().toLowerCase(Locale.ROOT);
            this.required = required;
            this.deviceSupported = deviceSupported;
            this.extraRequiredBytes = Math.max(0, extraRequiredBytes);
            int slash = this.path.lastIndexOf('/');
            this.destName = this.path.substring(slash + 1);
        }
    }

    /** 规划后的待安装条目（含运行时状态 tmp/dst/verified/backup）。 */
    public static final class Entry {
        public final String path;
        public final String kind;
        public final String target;
        public final String destName;
        public final String sha256;
        public final long size;
        public final boolean required;
        public final boolean skipped;
        public boolean verified;
        public File tmp;
        public File dst;
        public File backup;

        private Entry(FileSpec spec, boolean skipped) {
            this.path = spec.path;
            this.kind = spec.kind;
            this.target = spec.target;
            this.destName = spec.destName;
            this.sha256 = spec.sha256;
            this.size = spec.size;
            this.required = spec.required;
            this.skipped = skipped;
        }
    }

    public static final class Plan {
        public final List<Entry> entries;
        public final List<Entry> active;
        public final int skipped;
        public final long installBytes;
        public final long extraBytes;
        private final Map<String, Entry> byPath;

        private Plan(List<Entry> entries, List<Entry> active, int skipped, long installBytes, long extraBytes) {
            this.entries = Collections.unmodifiableList(entries);
            this.active = Collections.unmodifiableList(active);
            this.skipped = skipped;
            this.installBytes = installBytes;
            this.extraBytes = extraBytes;
            Map<String, Entry> map = new LinkedHashMap<>();
            for (Entry e : entries) map.put(e.path, e);
            this.byPath = Collections.unmodifiableMap(map);
        }

        public Entry entry(String path) {
            return byPath.get(path);
        }

        public long requiredBytes(long headroomBytes) {
            return installBytes + extraBytes + Math.max(0, headroomBytes);
        }
    }

    public static boolean isSafePackPath(String p) {
        if (p == null || p.isEmpty() || p.startsWith("/") || p.contains("\\") || p.contains("..")) return false;
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) return false;
        }
        return true;
    }

    public static boolean isValidSha256(String sha) {
        if (sha == null || sha.length() != 64) return false;
        for (int i = 0; i < sha.length(); i++) {
            char c = sha.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) return false;
        }
        return true;
    }

    public static boolean isValidDestName(String destName) {
        return destName != null && !destName.isEmpty() && !destName.contains("/")
                && !destName.contains("\\") && !destName.contains("..");
    }

    public static Plan build(List<FileSpec> specs) throws IOException {
        if (specs == null || specs.isEmpty()) throw new IOException("manifest 缺少 files");
        List<Entry> entries = new ArrayList<>();
        List<Entry> active = new ArrayList<>();
        Map<String, Entry> seen = new LinkedHashMap<>();
        int skipped = 0;
        long installBytes = 0;
        long extraBytes = 0;
        for (FileSpec s : specs) {
            if (s == null) continue;
            if (!isSafePackPath(s.path)) throw new IOException("manifest 文件路径非法：" + s.path);
            if (seen.containsKey(s.path)) throw new IOException("manifest 文件路径重复：" + s.path);
            if (!TARGETS.contains(s.target)) throw new IOException("模型包包含未知目标目录：" + s.target);
            if (!isValidDestName(s.destName)) throw new IOException("非法的模型文件名：" + s.destName);
            if (s.size <= 0 || !isValidSha256(s.sha256)) {
                throw new IOException("manifest 文件校验信息无效：" + s.path);
            }
            Entry e = new Entry(s, !s.deviceSupported);
            seen.put(s.path, e);
            entries.add(e);
            if (e.skipped) {
                skipped++;
            } else {
                active.add(e);
                installBytes += s.size;
                extraBytes += s.extraRequiredBytes;
            }
        }
        if (active.isEmpty()) throw new IOException("模型包没有适用于当前设备的模型文件");
        return new Plan(entries, active, skipped, installBytes, extraBytes);
    }
}
