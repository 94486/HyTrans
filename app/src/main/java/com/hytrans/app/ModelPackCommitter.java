package com.hytrans.app;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 模型包落盘提交（纯 Java，可单测）：
 * 先把已有目标文件改名为 .packbak，再逐个把 .packpart 移入目标位置；任一步失败则回滚并恢复旧文件。
 */
public final class ModelPackCommitter {
    interface Renamer {
        boolean rename(File from, File to);
    }

    private ModelPackCommitter() {
    }

    public static void commit(List<ModelPackPlan.Entry> active) throws IOException {
        commit(active, File::renameTo);
    }

    static void commit(List<ModelPackPlan.Entry> active, Renamer renamer) throws IOException {
        if (active == null || active.isEmpty()) return;
        for (ModelPackPlan.Entry e : active) {
            if (!e.verified) throw new IOException("模型包缺少文件：" + e.path);
            if (e.dst == null || e.tmp == null) throw new IOException("模型包目标路径无效：" + e.path);
            if (!e.tmp.isFile()) throw new IOException("保存文件失败：" + e.dst.getAbsolutePath());
        }
        for (ModelPackPlan.Entry e : active) {
            File parent = e.dst.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw new IOException("无法创建目录：" + parent.getAbsolutePath());
            }
        }
        List<ModelPackPlan.Entry> backedUp = new ArrayList<>();
        List<ModelPackPlan.Entry> placed = new ArrayList<>();
        try {
            for (ModelPackPlan.Entry e : active) {
                if (!e.dst.exists()) continue;
                File backup = new File(e.dst.getParentFile(), e.dst.getName() + ".packbak");
                if (backup.exists() && !backup.delete()) throw new IOException("无法清理旧备份：" + backup.getName());
                if (!renamer.rename(e.dst, backup)) throw new IOException("无法备份已有文件：" + e.dst.getName());
                e.backup = backup;
                backedUp.add(e);
            }
            for (ModelPackPlan.Entry e : active) {
                if (!renamer.rename(e.tmp, e.dst)) throw new IOException("保存文件失败：" + e.dst.getAbsolutePath());
                placed.add(e);
            }
            for (ModelPackPlan.Entry e : backedUp) {
                if (e.backup != null && e.backup.exists()) {
                    try {
                        e.backup.delete();
                    } catch (Throwable ignored) {
                    }
                }
                e.backup = null;
            }
        } catch (IOException ex) {
            rollback(placed, backedUp);
            throw ex;
        } catch (RuntimeException ex) {
            rollback(placed, backedUp);
            throw new IOException("保存模型包失败：" + ex.getMessage());
        }
    }

    private static void rollback(List<ModelPackPlan.Entry> placed, List<ModelPackPlan.Entry> backedUp) {
        for (int i = placed.size() - 1; i >= 0; i--) {
            ModelPackPlan.Entry e = placed.get(i);
            try {
                if (e.dst != null && e.dst.exists()) e.dst.delete();
            } catch (Throwable ignored) {
            }
        }
        for (int i = backedUp.size() - 1; i >= 0; i--) {
            ModelPackPlan.Entry e = backedUp.get(i);
            try {
                if (e.backup != null && e.backup.exists()) {
                    if (e.dst.exists()) e.dst.delete();
                    e.backup.renameTo(e.dst);
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
