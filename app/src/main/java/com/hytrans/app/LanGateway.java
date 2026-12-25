package com.hytrans.app;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 局域网翻译网关：HTTP 接入、鉴权、参数校验、/v1/* API、WebUI 静态资源。
 * 推理任务全部交给 GatewayCore（有界队列 + 本机优先 + 取消），不直接触碰 llama-server。
 */
public class LanGateway {
    public static final int HY_TIMEOUT_MS = 60_000;
    public static final int VOX_TIMEOUT_MS = 120_000;
    public static final int QUEUE_WAIT_MAX_MS = 15_000;
    public static final int HY_MAX_TEXT = 4000;
    public static final int HY_MAX_BATCH_TOTAL = 8000;
    public static final int VOX_MAX_TEXT = 2000;
    public static final int VOX_MAX_BATCH_TOTAL = 4000;
    public static final int MAX_BATCH = 8;

    private final Context app;
    private final LanConfig config;
    private final EngineHost host;
    private final String versionName;
    private final boolean vox;
    private final String variant;
    private final AssetManager assets;
    private final int port;
    private final GatewayCore core;
    private final MiniHttpServer server;
    private final String modelId;
    private volatile long lastActivityAt = System.currentTimeMillis();
    private volatile boolean started = false;

    private static class GatewayException extends Exception {
        final int status;
        final String code;
        final int index;

        GatewayException(int status, String code, String message) {
            this(status, code, message, -1);
        }

        GatewayException(int status, String code, String message, int index) {
            super(message);
            this.status = status;
            this.code = code;
            this.index = index;
        }
    }

    public LanGateway(Context app, LanConfig config, EngineHost host, String versionName, int port) {
        this.app = app.getApplicationContext();
        this.config = config;
        this.host = host;
        this.versionName = versionName == null ? "" : versionName;
        this.vox = config.isVoxVariant();
        this.variant = app.getString(R.string.variant_mode);
        this.assets = this.app.getAssets();
        this.port = port;
        this.modelId = vox ? "voxnexus-mt" : "hy-mt3";

        GatewayCore.Backend backend = vox ? new VoxBackend(host) : new HyTransBackend(host);
        GatewayCore.Scheduler scheduler = new GatewayCore.Scheduler() {
            @Override
            public boolean isLocalBusy() {
                return host.isLocalBusy();
            }

            @Override
            public void setLanBusy(boolean busy) {
                host.setLanBusy(busy);
            }
        };
        this.core = new GatewayCore(backend, scheduler, 8);
        this.server = new MiniHttpServer("0.0.0.0", port, this::handle);
    }

    public void start() throws IOException {
        if (started) return;
        server.start();
        core.start();
        started = true;
    }

    public void stop() {
        started = false;
        core.shutdown();
        server.stop();
    }

    public boolean isRunning() {
        return started;
    }

    public long getLastActivityAt() {
        return lastActivityAt;
    }

    public long totalRequests() {
        return core.totalRequests();
    }

    public int activeCount() {
        return core.activeCount();
    }

    public int queuedCount() {
        return core.queuedCount();
    }

    public int clientCount() {
        return server.activeConnections();
    }

    // ---------------- HTTP routing ----------------

    private void handle(MiniHttpServer.HttpRequest req, MiniHttpServer.HttpResponse resp) throws Exception {
        try {
            String path = req.path;
            String method = req.method;
            if ("OPTIONS".equals(method)) {
                resp.setHeader("Access-Control-Max-Age", "600");
                resp.sendEmpty(204);
                return;
            }
            if ("/health".equals(path)) {
                if (!"GET".equals(method)) {
                    sendError(resp, 405, "method_not_allowed", "仅支持 GET");
                    return;
                }
                resp.sendJson(200, healthJson().toString());
                return;
            }
            if ("/v1".equals(path) || path.startsWith("/v1/")) {
                handleV1(req, resp);
                return;
            }
            if ("/".equals(path) || "/index.html".equals(path) || "/app.js".equals(path)
                    || "/style.css".equals(path) || "/favicon.ico".equals(path)) {
                if (!"GET".equals(method) && !"HEAD".equals(method)) {
                    sendError(resp, 405, "method_not_allowed", "仅支持 GET");
                    return;
                }
                serveStatic(path, resp);
                return;
            }
            sendError(resp, 404, "not_found", "接口不存在");
        } catch (GatewayException ge) {
            if (!resp.isCommitted()) {
                sendErrorWithIndex(resp, ge.status, ge.code, ge.getMessage(), ge.index);
            }
        }
    }

    private void handleV1(MiniHttpServer.HttpRequest req, MiniHttpServer.HttpResponse resp) throws Exception {
        if (!authorized(req)) {
            resp.setHeader("WWW-Authenticate", "Bearer");
            sendError(resp, 401, "unauthorized", "缺少或错误的 Token");
            return;
        }
        lastActivityAt = System.currentTimeMillis();
        String path = req.path;
        String method = req.method;

        if ("/v1/models".equals(path)) {
            if (!"GET".equals(method)) {
                sendError(resp, 405, "method_not_allowed", "仅支持 GET");
                return;
            }
            resp.sendJson(200, modelsJson().toString());
            return;
        }
        if (path.startsWith("/v1/models/")) {
            if (!"GET".equals(method)) {
                sendError(resp, 405, "method_not_allowed", "仅支持 GET");
                return;
            }
            String id = path.substring("/v1/models/".length());
            if (!modelId.equals(id)) {
                sendError(resp, 404, "not_found", "模型不存在");
                return;
            }
            JSONObject m = new JSONObject();
            m.put("id", modelId);
            m.put("object", "model");
            m.put("owned_by", vox ? "voxnexus" : "hytrans");
            resp.sendJson(200, m.toString());
            return;
        }
        if ("/v1/translate".equals(path)) {
            if (!"POST".equals(method)) {
                sendError(resp, 405, "method_not_allowed", "仅支持 POST");
                return;
            }
            handleTranslate(req, resp);
            return;
        }
        if ("/v1/chat/completions".equals(path)) {
            if (!"POST".equals(method)) {
                sendError(resp, 405, "method_not_allowed", "仅支持 POST");
                return;
            }
            if (vox) {
                sendError(resp, 501, "unsupported_endpoint", "VoxTrans 仅支持 /v1/translate");
                return;
            }
            handleChat(req, resp);
            return;
        }
        sendError(resp, 404, "not_found", "接口不存在");
    }

    private boolean authorized(MiniHttpServer.HttpRequest req) {
        String provided = null;
        String auth = req.header("authorization");
        if (auth != null) {
            String a = auth.trim();
            if (a.length() > 7 && a.regionMatches(true, 0, "Bearer ", 0, 7)) {
                provided = a.substring(7).trim();
            }
        }
        if (provided == null || provided.isEmpty()) {
            String key = req.header("x-api-key");
            if (key != null) provided = key.trim();
        }
        if (provided == null || provided.isEmpty()) return false;
        String expected = config.getToken();
        try {
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    provided.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private JSONObject healthJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", true);
            o.put("variant", variant);
            o.put("version", versionName);
            o.put("ready", host.isReady());
            o.put("localBusy", host.isLocalBusy());
            o.put("queue", core.queuedCount());
            o.put("active", core.activeCount());
        } catch (Exception ignored) {
        }
        return o;
    }

    private JSONObject modelsJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("object", "list");
            JSONArray data = new JSONArray();
            JSONObject model = new JSONObject();
            model.put("id", modelId);
            model.put("object", "model");
            model.put("owned_by", vox ? "voxnexus" : "hytrans");
            data.put(model);
            o.put("data", data);
            o.put("variant", variant);
            JSONObject caps = new JSONObject();
            caps.put("sourceAuto", !vox);
            caps.put("style", !vox);
            caps.put("glossary", !vox);
            caps.put("stream", true);
            caps.put("batch", true);
            caps.put("chatCompletions", !vox);
            caps.put("maxTextChars", vox ? VOX_MAX_TEXT : HY_MAX_TEXT);
            caps.put("maxBatch", MAX_BATCH);
            caps.put("maxTotalChars", vox ? VOX_MAX_BATCH_TOTAL : HY_MAX_BATCH_TOTAL);
            o.put("capabilities", caps);
            JSONArray langs = new JSONArray();
            for (String[] l : ServerLanguages.languagesForVariant(vox)) {
                JSONObject lo = new JSONObject();
                lo.put("code", l[0]);
                lo.put("name", l[1]);
                langs.put(lo);
            }
            o.put("languages", langs);
        } catch (Exception ignored) {
        }
        return o;
    }

    private void serveStatic(String path, MiniHttpServer.HttpResponse resp) throws Exception {
        if ("/favicon.ico".equals(path)) {
            resp.sendEmpty(204);
            return;
        }
        String file;
        String ct;
        if ("/".equals(path) || "/index.html".equals(path)) {
            file = "index.html";
            ct = "text/html; charset=utf-8";
        } else if ("/app.js".equals(path)) {
            file = "app.js";
            ct = "application/javascript; charset=utf-8";
        } else {
            file = "style.css";
            ct = "text/css; charset=utf-8";
        }
        byte[] data;
        try (InputStream in = assets.open("serverweb/" + file)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            data = bos.toByteArray();
        } catch (Exception e) {
            sendError(resp, 404, "not_found", "资源不存在");
            return;
        }
        resp.setHeader("Content-Security-Policy",
                "default-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self'; img-src 'self' data:");
        resp.setHeader("Referrer-Policy", "no-referrer");
        resp.sendBytes(200, data, ct);
    }

    // ---------------- /v1/translate ----------------

    private void handleTranslate(MiniHttpServer.HttpRequest req, MiniHttpServer.HttpResponse resp) throws Exception {
        JSONObject body;
        try {
            body = new JSONObject(req.body == null ? "" : req.body.trim());
        } catch (Exception e) {
            throw new GatewayException(400, "invalid_json", "请求体不是合法 JSON");
        }
        ParsedTranslate parsed = parseTranslateRequest(body);
        int timeout = vox ? VOX_TIMEOUT_MS : HY_TIMEOUT_MS;
        GatewayCore.JobHandle job;
        try {
            job = core.submit(parsed.req, timeout, QUEUE_WAIT_MAX_MS);
        } catch (GatewayCore.BusyException be) {
            resp.setHeader("Retry-After", "1");
            sendError(resp, 429, "busy", "服务繁忙，请稍后重试");
            return;
        }
        if (parsed.stream) {
            streamTranslate(resp, job, parsed);
        } else {
            collectTranslate(resp, job, parsed);
        }
    }

    private static class ParsedTranslate {
        GatewayCore.TranslateRequest req;
        boolean stream;
        boolean batch;
        String source;
        String target;
        int inputChars;
    }

    private ParsedTranslate parseTranslateRequest(JSONObject body) throws GatewayException {
        ParsedTranslate out = new ParsedTranslate();
        GatewayCore.TranslateRequest tr = new GatewayCore.TranslateRequest();
        out.req = tr;
        int maxText = vox ? VOX_MAX_TEXT : HY_MAX_TEXT;
        int maxTotal = vox ? VOX_MAX_BATCH_TOTAL : HY_MAX_BATCH_TOTAL;

        if (!body.has("text")) throw new GatewayException(400, "invalid_request", "缺少 text");
        Object textObj = body.opt("text");
        boolean batch = false;
        if (textObj instanceof JSONArray) {
            batch = true;
            JSONArray arr = (JSONArray) textObj;
            if (arr.length() == 0) throw new GatewayException(400, "invalid_request", "text 数组不能为空");
            if (arr.length() > MAX_BATCH) throw new GatewayException(413, "batch_too_large", "批量最多 " + MAX_BATCH + " 条");
            List<String> texts = new ArrayList<>();
            int total = 0;
            for (int i = 0; i < arr.length(); i++) {
                Object o = arr.opt(i);
                if (!(o instanceof String)) throw new GatewayException(400, "invalid_request", "text 数组元素必须为字符串", i);
                String t = (String) o;
                if (t.trim().isEmpty()) throw new GatewayException(400, "invalid_request", "text 不能为空", i);
                if (t.length() > maxText) throw new GatewayException(413, "text_too_long", "单条文本超过 " + maxText + " 字符", i);
                total += t.length();
                texts.add(t);
            }
            if (total > maxTotal) throw new GatewayException(413, "batch_too_large", "批量总长度超过 " + maxTotal + " 字符");
            tr.texts = texts;
            out.inputChars = total;
            out.batch = true;
        } else if (textObj instanceof String) {
            String t = (String) textObj;
            if (t.trim().isEmpty()) throw new GatewayException(400, "invalid_request", "text 不能为空");
            if (t.length() > maxText) throw new GatewayException(413, "text_too_long", "文本超过 " + maxText + " 字符");
            tr.text = t;
            out.inputChars = t.length();
        } else {
            throw new GatewayException(400, "invalid_request", "text 必须为字符串或字符串数组");
        }

        boolean stream = body.optBoolean("stream", false);
        if (batch && stream) throw new GatewayException(400, "stream_batch_unsupported", "批量请求不支持流式输出");
        out.stream = stream;

        // target
        String target = body.optString("target", "");
        if (target == null || target.isEmpty()) throw new GatewayException(400, "invalid_request", "缺少 target");
        if (!ServerLanguages.isSupported(vox, target)) {
            throw new GatewayException(400, "unsupported_language", "不支持的目标语言：" + target);
        }
        tr.target = target;
        out.target = target;

        // source
        boolean hasSource = body.has("source") && !body.isNull("source");
        String source = hasSource ? body.optString("source", "") : "";
        if (source == null) source = "";
        source = source.trim();
        if (vox) {
            if (source.isEmpty() || "auto".equals(source)) {
                throw new GatewayException(400, "unsupported_source", "VoxTrans 需要显式指定 source（不支持 auto）");
            }
            if (!ServerLanguages.isSupported(true, source)) {
                throw new GatewayException(400, "unsupported_source", "VoxTrans 不支持的源语言：" + source);
            }
            if (source.equals(target)) {
                throw new GatewayException(400, "unsupported_source", "源语言与目标语言不能相同");
            }
        } else {
            if (source.isEmpty()) source = "auto";
            if (!"auto".equals(source) && !ServerLanguages.isSupported(false, source)) {
                throw new GatewayException(400, "unsupported_source", "不支持的源语言：" + source);
            }
        }
        tr.source = source;
        out.source = source;

        // style
        String style = body.has("style") && !body.isNull("style") ? body.optString("style", "general") : "general";
        if (style == null) style = "general";
        style = style.trim();
        if (style.isEmpty()) style = "general";
        if (vox) {
            if (!"general".equals(style)) {
                throw new GatewayException(400, "unsupported_parameter", "VoxTrans 不支持 style 参数");
            }
        } else if (!ServerPrompt.isAcceptableStyle(style)) {
            throw new GatewayException(400, "invalid_request", "style 过长（最多 32 字符）");
        }
        tr.style = style;

        // glossary
        JSONArray g = body.optJSONArray("glossary");
        if (body.has("glossary") && !body.isNull("glossary") && g == null) {
            throw new GatewayException(400, "invalid_request", "glossary 必须为数组");
        }
        if (g != null && g.length() > 0) {
            if (vox) throw new GatewayException(400, "unsupported_parameter", "VoxTrans 不支持 glossary 参数");
            if (g.length() > 40) throw new GatewayException(400, "invalid_request", "术语表最多 40 条");
            List<String[]> list = new ArrayList<>();
            for (int i = 0; i < g.length(); i++) {
                JSONObject item = g.optJSONObject(i);
                if (item == null) throw new GatewayException(400, "invalid_request", "glossary 元素必须为对象", i);
                String src = item.optString("src", "");
                String dst = item.optString("dst", "");
                if (src.trim().isEmpty() || dst.trim().isEmpty() || src.length() > 64 || dst.length() > 64) {
                    throw new GatewayException(400, "invalid_request", "glossary 条目需 src/dst 非空且不超过 64 字符", i);
                }
                list.add(new String[]{src, dst});
            }
            tr.glossary = list;
        }
        return out;
    }

    private void collectTranslate(MiniHttpServer.HttpResponse resp, GatewayCore.JobHandle job, ParsedTranslate pt) throws Exception {
        boolean terminal = false;
        try {
            while (true) {
                GatewayCore.JobEvent ev = pollEvent(job);
                if (ev == null) {
                    if (job.isFinished() && job.events().isEmpty()) break;
                    continue;
                }
                if (ev.type == GatewayCore.JobEvent.DELTA) continue;
                if (ev.type == GatewayCore.JobEvent.DONE) {
                    terminal = true;
                    JSONObject o = new JSONObject();
                    if (pt.batch) {
                        o.put("object", "translation.list");
                        JSONArray arr = new JSONArray();
                        if (ev.translations != null) for (String t : ev.translations) arr.put(t);
                        o.put("translations", arr);
                    } else {
                        o.put("object", "translation");
                        o.put("translation", ev.text == null ? "" : ev.text);
                    }
                    o.put("model", modelId);
                    o.put("source", pt.source);
                    o.put("target", pt.target);
                    o.put("elapsedMs", ev.elapsedMs);
                    JSONObject usage = new JSONObject();
                    usage.put("promptChars", pt.inputChars);
                    int outChars = 0;
                    if (pt.batch) {
                        if (ev.translations != null) for (String t : ev.translations) outChars += t.length();
                    } else {
                        outChars = ev.text == null ? 0 : ev.text.length();
                    }
                    usage.put("outputChars", outChars);
                    usage.put("promptTokens", ev.promptTokens);
                    usage.put("completionTokens", ev.completionTokens);
                    o.put("usage", usage);
                    resp.sendJson(200, o.toString());
                    return;
                }
                if (ev.type == GatewayCore.JobEvent.ERROR) {
                    terminal = true;
                    sendErrorWithIndex(resp, ev.httpStatus, ev.code, ev.message, ev.index);
                    return;
                }
            }
            if (!terminal) {
                terminal = true;
                sendError(resp, 503, "cancelled", "请求已取消");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            if (!terminal) sendError(resp, 503, "cancelled", "请求已取消");
        } finally {
            if (!terminal) job.cancel();
        }
    }

    private void streamTranslate(MiniHttpServer.HttpResponse resp, GatewayCore.JobHandle job, ParsedTranslate pt) throws Exception {
        boolean terminal = false;
        long lastPing = System.currentTimeMillis();
        try {
            resp.startSse();
            JSONObject start = new JSONObject();
            start.put("model", modelId);
            start.put("source", pt.source);
            start.put("target", pt.target);
            resp.sseEvent("start", start.toString());
            while (true) {
                GatewayCore.JobEvent ev = pollEvent(job);
                if (ev == null) {
                    if (job.isFinished() && job.events().isEmpty()) break;
                    long now = System.currentTimeMillis();
                    if (now - lastPing > 10_000) {
                        resp.sseComment("ping");
                        lastPing = now;
                    }
                    continue;
                }
                if (ev.type == GatewayCore.JobEvent.DELTA) {
                    JSONObject d = new JSONObject();
                    d.put("text", ev.text == null ? "" : ev.text);
                    resp.sseEvent("delta", d.toString());
                } else if (ev.type == GatewayCore.JobEvent.DONE) {
                    terminal = true;
                    JSONObject d = new JSONObject();
                    d.put("translation", ev.text == null ? "" : ev.text);
                    d.put("elapsedMs", ev.elapsedMs);
                    JSONObject usage = new JSONObject();
                    usage.put("promptChars", pt.inputChars);
                    usage.put("outputChars", ev.text == null ? 0 : ev.text.length());
                    usage.put("promptTokens", ev.promptTokens);
                    usage.put("completionTokens", ev.completionTokens);
                    d.put("usage", usage);
                    resp.sseEvent("done", d.toString());
                    return;
                } else if (ev.type == GatewayCore.JobEvent.ERROR) {
                    terminal = true;
                    JSONObject e = new JSONObject();
                    JSONObject er = new JSONObject();
                    er.put("code", ev.code == null ? "error" : ev.code);
                    er.put("message", ev.message == null ? "" : ev.message);
                    e.put("error", er);
                    resp.sseEvent("error", e.toString());
                    return;
                }
            }
            if (!terminal) {
                terminal = true;
                JSONObject e = new JSONObject();
                JSONObject er = new JSONObject();
                er.put("code", "cancelled");
                er.put("message", "请求已取消");
                e.put("error", er);
                resp.sseEvent("error", e.toString());
            }
        } catch (IOException ioe) {
            // 客户端断开：finally 里取消任务
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            if (!terminal) job.cancel();
        }
    }

    // ---------------- /v1/chat/completions (HyTrans only) ----------------

    private void handleChat(MiniHttpServer.HttpRequest req, MiniHttpServer.HttpResponse resp) throws Exception {
        JSONObject body;
        try {
            body = new JSONObject(req.body == null ? "" : req.body.trim());
        } catch (Exception e) {
            throw new GatewayException(400, "invalid_json", "请求体不是合法 JSON");
        }
        String model = body.optString("model", "hy-mt3");
        if (!model.isEmpty() && !"hy-mt3".equals(model)) {
            throw new GatewayException(400, "invalid_request", "model 仅支持 hy-mt3");
        }
        if (body.has("tools") || body.has("functions") || body.has("web_search_options")) {
            throw new GatewayException(400, "unsupported_parameter", "不支持工具调用参数");
        }
        if (body.has("n") && body.optInt("n", 1) > 1) {
            throw new GatewayException(400, "unsupported_parameter", "不支持 n>1");
        }
        JSONArray msgs = body.optJSONArray("messages");
        if (msgs == null || msgs.length() == 0) {
            throw new GatewayException(400, "invalid_request", "缺少 messages");
        }
        boolean clientStream = body.optBoolean("stream", false);
        int maxTok = 2048;
        if (body.has("max_tokens")) maxTok = body.optInt("max_tokens", 2048);
        else if (body.has("max_completion_tokens")) maxTok = body.optInt("max_completion_tokens", 2048);
        if (maxTok <= 0 || maxTok > 2048) maxTok = 2048;
        try {
            body.remove("max_completion_tokens");
            body.put("model", "hy-mt3");
            body.put("max_tokens", maxTok);
            body.put("stream", true);
            JSONObject so = new JSONObject();
            so.put("include_usage", true);
            body.put("stream_options", so);
            JSONObject sc = body.optJSONObject("stream_options");
            if (sc != null) sc.put("include_usage", true);
        } catch (Exception ignored) {
        }
        GatewayCore.TranslateRequest tr = new GatewayCore.TranslateRequest();
        tr.chat = true;
        tr.rawChatBody = body.toString();
        tr.source = "auto";
        tr.target = "";
        GatewayCore.JobHandle job;
        try {
            job = core.submit(tr, HY_TIMEOUT_MS, QUEUE_WAIT_MAX_MS);
        } catch (GatewayCore.BusyException be) {
            resp.setHeader("Retry-After", "1");
            sendError(resp, 429, "busy", "服务繁忙，请稍后重试");
            return;
        }
        if (clientStream) chatStream(resp, job);
        else chatCollect(resp, job);
    }

    private void chatCollect(MiniHttpServer.HttpResponse resp, GatewayCore.JobHandle job) throws Exception {
        boolean terminal = false;
        StringBuilder full = new StringBuilder();
        try {
            while (true) {
                GatewayCore.JobEvent ev = pollEvent(job);
                if (ev == null) {
                    if (job.isFinished() && job.events().isEmpty()) break;
                    continue;
                }
                if (ev.type == GatewayCore.JobEvent.DELTA) {
                    full.append(ev.text == null ? "" : ev.text);
                } else if (ev.type == GatewayCore.JobEvent.DONE) {
                    terminal = true;
                    String content = ev.text != null ? ev.text : full.toString();
                    JSONObject o = new JSONObject();
                    o.put("id", "chatcmpl-" + System.currentTimeMillis());
                    o.put("object", "chat.completion");
                    o.put("created", System.currentTimeMillis() / 1000);
                    o.put("model", "hy-mt3");
                    JSONArray choices = new JSONArray();
                    JSONObject ch = new JSONObject();
                    ch.put("index", 0);
                    JSONObject msg = new JSONObject();
                    msg.put("role", "assistant");
                    msg.put("content", content);
                    ch.put("message", msg);
                    ch.put("finish_reason", "stop");
                    choices.put(ch);
                    o.put("choices", choices);
                    JSONObject usage = new JSONObject();
                    usage.put("prompt_tokens", ev.promptTokens);
                    usage.put("completion_tokens", ev.completionTokens);
                    usage.put("total_tokens", ev.promptTokens + ev.completionTokens);
                    o.put("usage", usage);
                    resp.sendJson(200, o.toString());
                    return;
                } else if (ev.type == GatewayCore.JobEvent.ERROR) {
                    terminal = true;
                    sendErrorWithIndex(resp, ev.httpStatus, ev.code, ev.message, -1);
                    return;
                }
            }
            if (!terminal) {
                terminal = true;
                sendError(resp, 503, "cancelled", "请求已取消");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            if (!terminal) sendError(resp, 503, "cancelled", "请求已取消");
        } finally {
            if (!terminal) job.cancel();
        }
    }

    private void chatStream(MiniHttpServer.HttpResponse resp, GatewayCore.JobHandle job) throws Exception {
        boolean terminal = false;
        String id = "chatcmpl-" + System.currentTimeMillis();
        long created = System.currentTimeMillis() / 1000;
        long lastPing = System.currentTimeMillis();
        try {
            resp.startSse();
            // 首个 chunk 带 role，兼容多数 OpenAI 客户端
            JSONObject first = chatChunk(id, created, "", "assistant", null);
            resp.sseEvent(null, first.toString());
            while (true) {
                GatewayCore.JobEvent ev = pollEvent(job);
                if (ev == null) {
                    if (job.isFinished() && job.events().isEmpty()) break;
                    long now = System.currentTimeMillis();
                    if (now - lastPing > 10_000) {
                        resp.sseComment("ping");
                        lastPing = now;
                    }
                    continue;
                }
                if (ev.type == GatewayCore.JobEvent.DELTA) {
                    JSONObject chunk = chatChunk(id, created, ev.text == null ? "" : ev.text, null, null);
                    resp.sseEvent(null, chunk.toString());
                } else if (ev.type == GatewayCore.JobEvent.DONE) {
                    terminal = true;
                    JSONObject last = chatChunk(id, created, null, null, "stop");
                    try {
                        JSONObject usage = new JSONObject();
                        usage.put("prompt_tokens", ev.promptTokens);
                        usage.put("completion_tokens", ev.completionTokens);
                        usage.put("total_tokens", ev.promptTokens + ev.completionTokens);
                        last.put("usage", usage);
                    } catch (Exception ignored) {
                    }
                    resp.sseEvent(null, last.toString());
                    resp.sseEvent(null, "[DONE]");
                    return;
                } else if (ev.type == GatewayCore.JobEvent.ERROR) {
                    terminal = true;
                    JSONObject err = new JSONObject();
                    JSONObject e = new JSONObject();
                    e.put("message", ev.message == null ? "" : ev.message);
                    e.put("type", ev.code == null ? "upstream_error" : ev.code);
                    err.put("error", e);
                    resp.sseEvent(null, err.toString());
                    resp.sseEvent(null, "[DONE]");
                    return;
                }
            }
            if (!terminal) {
                terminal = true;
                resp.sseEvent(null, "[DONE]");
            }
        } catch (IOException ioe) {
            // 客户端断开
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        } finally {
            if (!terminal) job.cancel();
        }
    }

    private JSONObject chatChunk(String id, long created, String content, String role, String finishReason) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("object", "chat.completion.chunk");
        o.put("created", created);
        o.put("model", "hy-mt3");
        JSONArray choices = new JSONArray();
        JSONObject ch = new JSONObject();
        ch.put("index", 0);
        JSONObject delta = new JSONObject();
        if (role != null) delta.put("role", role);
        if (content != null) delta.put("content", content);
        ch.put("delta", delta);
        ch.put("finish_reason", finishReason == null ? JSONObject.NULL : finishReason);
        choices.put(ch);
        o.put("choices", choices);
        return o;
    }

    // ---------------- helpers ----------------

    private GatewayCore.JobEvent pollEvent(GatewayCore.JobHandle job) throws InterruptedException {
        BlockingQueue<GatewayCore.JobEvent> q = job.events();
        return q.poll(1, TimeUnit.SECONDS);
    }

    private void sendError(MiniHttpServer.HttpResponse resp, int status, String code, String message) throws IOException {
        sendErrorWithIndex(resp, status, code, message, -1);
    }

    private void sendErrorWithIndex(MiniHttpServer.HttpResponse resp, int status, String code, String message, int index) throws IOException {
        if (resp.isCommitted()) return;
        if (status <= 0) status = 502;
        JSONObject o = new JSONObject();
        try {
            JSONObject e = new JSONObject();
            e.put("code", code == null ? "error" : code);
            e.put("message", message == null ? "" : message);
            if (index >= 0) e.put("index", index);
            o.put("error", e);
        } catch (Exception ignored) {
        }
        resp.sendJson(status, o.toString());
    }
}
