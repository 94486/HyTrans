package com.hytrans.app;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.LongSupplier;

/**
 * 流复制与节流进度回调（纯 Java，便于 JVM 单测）。
 * 统一承担模型下载 / 导入的拷贝循环，避免 MainActivity 中多份重复实现。
 */
public final class TransferIO {
    public interface ProgressListener {
        void onProgress(long copied, long total);
    }

    private TransferIO() {
    }

    public static long copy(InputStream in, OutputStream out, long total, ProgressListener listener) throws IOException {
        return copy(in, out, total, 1024 * 1024, 180, System::currentTimeMillis, listener);
    }

    public static long copy(InputStream in, OutputStream out, long total, int bufferSize, long intervalMs,
                            LongSupplier clock, ProgressListener listener) throws IOException {
        if (in == null) throw new IOException("输入流为空");
        if (out == null) throw new IOException("输出流为空");
        byte[] buf = new byte[Math.max(1024, bufferSize)];
        long copied = 0;
        long lastEmit = Long.MIN_VALUE / 2;
        int len;
        while ((len = in.read(buf)) > 0) {
            out.write(buf, 0, len);
            copied += len;
            if (listener != null) {
                long now = clock == null ? System.currentTimeMillis() : clock.getAsLong();
                if (lastEmit == Long.MIN_VALUE / 2 || now - lastEmit > intervalMs) {
                    lastEmit = now;
                    listener.onProgress(copied, total);
                }
            }
        }
        return copied;
    }
}
