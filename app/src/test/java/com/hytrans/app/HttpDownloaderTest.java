package com.hytrans.app;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class HttpDownloaderTest {
    private static int serveOnce(final byte[] body, final int status) throws IOException {
        final ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            try (Socket s = ss.accept()) {
                InputStream in = s.getInputStream();
                ByteArrayOutputStream hdr = new ByteArrayOutputStream();
                int b;
                while ((b = in.read()) >= 0) {
                    hdr.write(b);
                    if (hdr.size() >= 4) {
                        byte[] h = hdr.toByteArray();
                        int n = h.length;
                        if (h[n - 4] == '\r' && h[n - 3] == '\n' && h[n - 2] == '\r' && h[n - 1] == '\n') break;
                    }
                }
                OutputStream out = s.getOutputStream();
                String head = "HTTP/1.1 " + status + " X\r\nContent-Length: " + body.length
                        + "\r\nConnection: close\r\n\r\n";
                out.write(head.getBytes(StandardCharsets.US_ASCII));
                out.write(body);
                out.flush();
            } catch (Exception ignored) {
            } finally {
                try {
                    ss.close();
                } catch (Exception ignored) {
                }
            }
        }, "test-http-server");
        t.setDaemon(true);
        t.start();
        return ss.getLocalPort();
    }

    private static String sha(byte[] data) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    @Test
    public void downloadsVerifiesAndRenames() throws Exception {
        File dir = Files.createTempDirectory("dl-test").toFile();
        File dst = new File(dir, "model.bin");
        byte[] body = "hello-model-data".getBytes(StandardCharsets.UTF_8);
        final String expectedSha = sha(body);
        int port = serveOnce(body, 200);
        List<Long> progress = new ArrayList<>();
        HttpDownloader.download("http://127.0.0.1:" + port + "/model", dst, 0, "HyTrans/test",
                f -> ModelStore.sha256Matches(f, expectedSha) ? "" : "sha mismatch",
                System::currentTimeMillis, (c, total) -> progress.add(c));
        assertTrue(dst.isFile());
        assertFalse(new File(dst.getAbsolutePath() + ".part").exists());
        try {
            assertEquals(new String(body, StandardCharsets.UTF_8),
                    new String(Files.readAllBytes(dst.toPath()), StandardCharsets.UTF_8));
        } finally {
            dst.delete();
            dir.delete();
        }
    }

    @Test
    public void cleansUpTemporaryFileWhenValidatorFails() throws Exception {
        File dir = Files.createTempDirectory("dl-test").toFile();
        File dst = new File(dir, "bad.bin");
        int port = serveOnce("data".getBytes(StandardCharsets.UTF_8), 200);
        IOException ex = assertThrows(IOException.class, () ->
                HttpDownloader.download("http://127.0.0.1:" + port + "/bad", dst, 0, "HyTrans/test",
                        f -> "校验失败", System::currentTimeMillis, null));
        assertTrue(ex.getMessage().contains("校验失败"));
        assertFalse(dst.exists());
        assertFalse(new File(dst.getAbsolutePath() + ".part").exists());
        dir.delete();
    }

    @Test
    public void reportsHttpError() throws Exception {
        File dir = Files.createTempDirectory("dl-test").toFile();
        File dst = new File(dir, "absent.bin");
        int port = serveOnce(new byte[0], 404);
        IOException ex = assertThrows(IOException.class, () ->
                HttpDownloader.download("http://127.0.0.1:" + port + "/absent", dst, 0, "HyTrans/test", null));
        assertTrue(ex.getMessage().contains("HTTP 404"));
        assertFalse(dst.exists());
        dir.delete();
    }
}
