package com.hytrans.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.function.LongSupplier;

/**
 * 统一的模型文件下载器（纯 Java）：.part 临时文件 → 校验 → 原子重命名，失败清理临时文件。
 * 校验失败/大小不符等由调用方通过 Validator 提供可读错误信息。
 */
public final class HttpDownloader {
    public interface Validator {
        /** 返回 null 或空字符串表示通过，否则返回错误信息。 */
        String validate(File downloadedFile) throws IOException;
    }

    public static final int CONNECT_TIMEOUT_MS = 20_000;
    public static final int READ_TIMEOUT_MS = 60_000;
    public static final int BUFFER_SIZE = 128 * 1024;
    public static final long PROGRESS_INTERVAL_MS = 180;

    private HttpDownloader() {
    }

    public static void download(String url, File dst, long expectedSize, String userAgent, Validator validator)
            throws IOException {
        download(url, dst, expectedSize, userAgent, validator, System::currentTimeMillis, null);
    }

    public static void download(String url, File dst, long expectedSize, String userAgent, Validator validator,
                                LongSupplier clock, TransferIO.ProgressListener listener) throws IOException {
        HttpURLConnection conn = null;
        File tmp = new File(dst.getAbsolutePath() + ".part");
        boolean ok = false;
        try {
            URL u = new URL(url);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            if (userAgent != null && !userAgent.isEmpty()) conn.setRequestProperty("User-Agent", userAgent);
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLengthLong();
            if (total <= 0) total = expectedSize;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                TransferIO.copy(in, out, total, BUFFER_SIZE, PROGRESS_INTERVAL_MS, clock, listener);
            }
            if (validator != null) {
                String err = validator.validate(tmp);
                if (err != null && !err.isEmpty()) throw new IOException(err);
            }
            if (dst.exists() && !dst.delete()) throw new IOException("无法替换已有文件：" + dst.getName());
            if (!tmp.renameTo(dst)) throw new IOException("保存失败：" + dst.getName());
            ok = true;
        } finally {
            if (conn != null) conn.disconnect();
            if (!ok && tmp.exists()) {
                try {
                    tmp.delete();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
