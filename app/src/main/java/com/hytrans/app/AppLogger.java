package com.hytrans.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 轻量应用日志：追加写入、按大小轮转、读取尾部。 */
public final class AppLogger {
    private AppLogger() {
    }

    public static void append(File file, String text, long maxBytes) {
        if (file == null || text == null) return;
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (file.exists() && maxBytes > 0 && file.length() + text.length() > maxBytes) {
                File old = new File(file.getAbsolutePath() + ".old");
                if (old.exists()) old.delete();
                file.renameTo(old);
            }
            try (FileOutputStream fos = new FileOutputStream(file, true)) {
                fos.write(text.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }

    public static String formatCrash(Thread thread, Throwable error) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        String threadName = thread == null ? "?" : thread.getName();
        StringWriter sw = new StringWriter();
        sw.append("=== ").append(time).append(" thread=").append(threadName).append(" ===\n");
        if (error != null) {
            PrintWriter pw = new PrintWriter(sw);
            error.printStackTrace(pw);
            pw.flush();
        }
        sw.append('\n');
        return sw.toString();
    }

    public static String tail(File file, int maxChars) {
        if (file == null || !file.isFile()) return "";
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            byte[] all = bos.toByteArray();
            int start = Math.max(0, all.length - Math.max(256, maxChars * 3));
            String s = new String(all, start, all.length - start, StandardCharsets.UTF_8);
            if (s.length() > maxChars) s = s.substring(s.length() - maxChars);
            return s;
        } catch (Throwable e) {
            return "";
        }
    }
}
