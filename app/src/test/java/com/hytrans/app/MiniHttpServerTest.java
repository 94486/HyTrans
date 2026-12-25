package com.hytrans.app;

import org.junit.Test;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class MiniHttpServerTest {
    private MiniHttpServer newServer(MiniHttpServer.Handler h) throws Exception {
        MiniHttpServer s = new MiniHttpServer("127.0.0.1", 0, h);
        s.start();
        return s;
    }

    @Test
    public void getJsonAndHeaders() throws Exception {
        MiniHttpServer s = newServer((req, resp) -> {
            resp.setHeader("X-Test", "1");
            resp.sendJson(200, "{\"ok\":true,\"path\":\"" + req.path + "\"}");
        });
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + s.getPort() + "/health?x=1").openConnection();
            c.setConnectTimeout(2000);
            c.setReadTimeout(2000);
            assertEquals(200, c.getResponseCode());
            assertEquals("1", c.getHeaderField("X-Test"));
            assertEquals("*", c.getHeaderField("Access-Control-Allow-Origin"));
            String body = new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(body.contains("\"ok\":true"));
            assertTrue(body.contains("/health"));
        } finally {
            s.stop();
        }
    }

    @Test
    public void postBodyParsedAndTooLargeRejected() throws Exception {
        MiniHttpServer s = newServer((req, resp) -> {
            resp.sendJson(200, "{\"len\":" + req.body.length() + ",\"method\":\"" + req.method + "\"}");
        });
        try {
            URL u = new URL("http://127.0.0.1:" + s.getPort() + "/v1/translate");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json");
            byte[] body = "{\"text\":\"你好\"}".getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = c.getOutputStream()) {
                os.write(body);
            }
            assertEquals(200, c.getResponseCode());
            String resp = new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(resp, resp.contains("\"len\":" + "{\"text\":\"你好\"}".length()));
            assertTrue(resp, resp.contains("POST"));

            // 超限请求体（Content-Length > 256KB）应直接 413
            HttpURLConnection c2 = (HttpURLConnection) u.openConnection();
            c2.setDoOutput(true);
            c2.setRequestMethod("POST");
            c2.setFixedLengthStreamingMode(300 * 1024);
            c2.setRequestProperty("Content-Type", "application/json");
            try {
                OutputStream os = c2.getOutputStream();
                os.write(new byte[300 * 1024]);
                os.close();
            } catch (Exception ignored) {
            }
            int code2;
            try {
                code2 = c2.getResponseCode();
            } catch (Exception e) {
                code2 = -1;
            }
            // 服务端可能提前返回 413 并关闭连接，客户端写可能失败；只要未返回 200 即符合预期
            assertTrue("expected 413 or connection failure, got " + code2, code2 != 200);
        } finally {
            s.stop();
        }
    }

    @Test
    public void sseStreamsEvents() throws Exception {
        MiniHttpServer s = newServer((req, resp) -> {
            resp.startSse();
            resp.sseEvent("delta", "{\"text\":\"Hello\"}");
            resp.sseEvent("done", "{\"translation\":\"Hello\"}");
        });
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + s.getPort() + "/v1/translate").openConnection();
            c.setConnectTimeout(2000);
            c.setReadTimeout(2000);
            assertEquals(200, c.getResponseCode());
            assertTrue(c.getContentType().startsWith("text/event-stream"));
            String body = new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(body.contains("event: delta"));
            assertTrue(body.contains("data: {\"text\":\"Hello\"}"));
            assertTrue(body.contains("event: done"));
        } finally {
            s.stop();
        }
    }

    @Test
    public void handlerHttpErrorIsWrittenAsJson() throws Exception {
        MiniHttpServer s = newServer((req, resp) -> {
            throw new MiniHttpServer.HttpError(401, "unauthorized", "bad token");
        });
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + s.getPort() + "/v1/models").openConnection();
            assertEquals(401, c.getResponseCode());
            String body = new String(c.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(body.contains("\"code\":\"unauthorized\""));
            assertTrue(body.contains("bad token"));
        } finally {
            s.stop();
        }
    }
}
