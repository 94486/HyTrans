package com.hytrans.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * HyTrans 上游：通过本机 llama-server（127.0.0.1:动态端口）的 OpenAI 兼容流式接口生成。
 * 支持：结构化翻译（由服务端构造提示词）与 /v1/chat/completions 原始消息透传。
 */
public class HyTransBackend implements GatewayCore.Backend {
    private final EngineHost host;

    public HyTransBackend(EngineHost host) {
        this.host = host;
    }

    @Override
    public String modelId() {
        return "hy-mt3";
    }

    @Override
    public boolean isReady() {
        return host != null && !host.isVoxVariant() && host.isReady() && host.getPort() > 0;
    }

    @Override
    public GatewayCore.Job start(final GatewayCore.TranslateRequest req, final GatewayCore.Events events) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final HttpURLConnection[] connRef = new HttpURLConnection[1];
        final InputStream[] inRef = new InputStream[1];

        Thread t = new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                int port = host.getPort();
                if (port <= 0 || !host.isReady()) {
                    events.error("engine_not_ready", "翻译引擎未就绪");
                    return;
                }
                String bodyText = buildBody(req);
                byte[] body = bodyText.getBytes(StandardCharsets.UTF_8);
                URL u = new URL("http://127.0.0.1:" + port + "/v1/chat/completions");
                conn = (HttpURLConnection) u.openConnection();
                connRef[0] = conn;
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(70000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("Accept", "text/event-stream");
                conn.setFixedLengthStreamingMode(body.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body);
                    os.flush();
                }
                if (cancelled.get()) return;
                int code = conn.getResponseCode();
                if (code != 200) {
                    String detail = "";
                    try (InputStream es = conn.getErrorStream()) {
                        if (es != null) {
                            ByteArrayOutputStream bos = new ByteArrayOutputStream();
                            byte[] buf = new byte[1024];
                            int n, total = 0;
                            while ((n = es.read(buf)) > 0 && total < 2048) {
                                bos.write(buf, 0, n);
                                total += n;
                            }
                            detail = new String(bos.toByteArray(), StandardCharsets.UTF_8).trim();
                        }
                    } catch (Exception ignored) {
                    }
                    events.error("upstream_error", "上游推理服务错误（HTTP " + code + "）"
                            + (detail.isEmpty() ? "" : "：" + detail));
                    return;
                }
                InputStream in = conn.getInputStream();
                inRef[0] = in;
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                StringBuilder full = new StringBuilder();
                int promptTokens = 0, completionTokens = 0;
                String line;
                while ((line = reader.readLine()) != null) {
                    if (cancelled.get()) return;
                    if (!line.startsWith("data:")) continue;
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty()) continue;
                    if ("[DONE]".equals(payload)) break;
                    try {
                        JSONObject obj = new JSONObject(payload);
                        JSONObject usage = obj.optJSONObject("usage");
                        if (usage != null) {
                            if (usage.has("prompt_tokens")) promptTokens = usage.optInt("prompt_tokens", promptTokens);
                            if (usage.has("completion_tokens")) completionTokens = usage.optInt("completion_tokens", completionTokens);
                        }
                        JSONArray choices = obj.optJSONArray("choices");
                        if (choices != null && choices.length() > 0) {
                            JSONObject c0 = choices.optJSONObject(0);
                            if (c0 != null) {
                                JSONObject delta = c0.optJSONObject("delta");
                                if (delta != null && !delta.isNull("content")) {
                                    Object cv = delta.opt("content");
                                    if (cv instanceof String) {
                                        String piece = (String) cv;
                                        if (!piece.isEmpty()) {
                                            full.append(piece);
                                            events.delta(piece);
                                        }
                                    }
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (cancelled.get()) return;
                events.done(full.toString(), promptTokens, completionTokens);
            } catch (Exception e) {
                if (cancelled.get()) return;
                events.error("upstream_error", "上游调用失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()));
            } finally {
                if (conn != null) {
                    try {
                        conn.disconnect();
                    } catch (Exception ignored) {
                    }
                }
            }
        }, "lan-hy-upstream");
        t.setDaemon(true);
        t.start();

        return () -> {
            cancelled.set(true);
            HttpURLConnection c = connRef[0];
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Exception ignored) {
                }
            }
            InputStream in = inRef[0];
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        };
    }

    private String buildBody(GatewayCore.TranslateRequest req) throws Exception {
        if (req.chat && req.rawChatBody != null) return req.rawChatBody;
        JSONObject body = new JSONObject();
        body.put("model", "hy-mt3");
        JSONObject msg = new JSONObject();
        msg.put("role", "user");
        msg.put("content", ServerPrompt.build(req.text, req.target, req.style, req.glossary));
        JSONArray msgs = new JSONArray();
        msgs.put(msg);
        body.put("messages", msgs);
        body.put("temperature", 0.7);
        body.put("top_p", 0.6);
        body.put("top_k", 20);
        body.put("repeat_penalty", 1.05);
        body.put("max_tokens", 2048);
        body.put("stream", true);
        if (!req.chat) {
            JSONObject opts = new JSONObject();
            opts.put("include_usage", true);
            body.put("stream_options", opts);
        }
        return body.toString();
    }
}
