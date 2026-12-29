package com.hytrans.app;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 局域网翻译网关：HTTP 接入（免鉴权，仅依赖开启开关与局域网隔离）、参数校验、/v1/* API、WebUI 静态资源。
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
    /** 可选 API Key 开启时的单 IP 限流：每分钟最多 240 次 /v1 请求。 */
    public static final int RATE_LIMIT_PER_MIN = 240;
    private static final long RATE_WINDOW_MS = 60_000L;

    private static final class RateWindow {
        long start;
        int count;
    }

    private final ConcurrentHashMap<String, RateWindow> rateWindows = new ConcurrentHashMap<>();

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
            if ("/openapi.json".equals(path)) {
                if (!"GET".equals(method)) {
                    sendError(resp, 405, "method_not_allowed", "仅支持 GET");
                    return;
                }
                resp.sendJson(200, openapiJson().toString());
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
        String path = req.path;
        String method = req.method;
        // 可选 API Key：默认关闭；开启后 /v1/* 全部需要鉴权（WebUI 静态页与 /health 保持公开）
        if (config.isApiKeyEnabled()) {
            String supplied = LanConfig.normalizeBearer(req.header("authorization"));
            if (supplied.isEmpty()) {
                String xk = req.header("x-api-key");
                if (xk != null) supplied = xk.trim();
            }
            if (!LanConfig.keyMatches(config.getApiKey(), supplied)) {
                resp.setHeader("WWW-Authenticate", "Bearer realm=\"HyTrans\"");
                sendError(resp, 401, "unauthorized", "需要 API Key：请使用 Authorization: Bearer <key> 或 X-API-Key 请求头");
                return;
            }
        }
        String clientKey = req.remoteAddress == null || req.remoteAddress.isEmpty() ? "unknown" : req.remoteAddress;
        if (!allowRate(clientKey)) {
            resp.setHeader("Retry-After", "10");
            sendError(resp, 429, "rate_limited", "请求过于频繁，请稍后重试");
            return;
        }
        lastActivityAt = System.currentTimeMillis();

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
            handleChat(req, resp);
            return;
        }
        sendError(resp, 404, "not_found", "接口不存在");
    }

    private boolean allowRate(String key) {
        long now = System.currentTimeMillis();
        RateWindow w = rateWindows.get(key);
        if (w == null) {
            if (rateWindows.size() > 128) rateWindows.clear();
            w = new RateWindow();
            w.start = now;
            w.count = 1;
            rateWindows.put(key, w);
            return true;
        }
        synchronized (w) {
            if (now - w.start >= RATE_WINDOW_MS) {
                w.start = now;
                w.count = 1;
                return true;
            }
            w.count++;
            return w.count <= RATE_LIMIT_PER_MIN;
        }
    }

    private JSONObject healthJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", true);
            o.put("variant", variant);
            o.put("version", versionName);
            o.put("model", modelId);
            o.put("ready", host.isReady());
            o.put("localBusy", host.isLocalBusy());
            o.put("queue", core.queuedCount());
            o.put("active", core.activeCount());
            o.put("authRequired", config.isApiKeyEnabled());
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
            caps.put("chatCompletions", true);
            caps.put("chatWrapper", vox);
            caps.put("styles", vox ? new JSONArray() : new JSONArray(new String[]{"general", "legal", "business", "casual", "academic"}));
            caps.put("maxGlossary", vox ? 0 : 40);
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

    /** OpenAPI 3.0 描述（可选 API Key 对应的 Bearer / X-API-Key 两种安全方案）。 */
    private JSONObject openapiJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("openapi", "3.0.3");
            JSONObject info = new JSONObject();
            info.put("title", (vox ? "VoxTrans" : "HyTrans") + " LAN Translation API");
            info.put("version", versionName);
            info.put("description", "离线局域网翻译服务。开启 API Key 访问保护后，/v1/* 需要 Authorization: Bearer <key> 或 X-API-Key: <key>；WebUI 与 /health、/openapi.json 保持公开。");
            root.put("info", info);
            JSONObject paths = new JSONObject();
            paths.put("/health", op("get", "服务与模型状态", null, healthSchema(), null));
            paths.put("/v1/models", op("get", "模型、能力与语言列表", null, null, null));
            paths.put("/v1/translate", op("post", "文本 / 批量翻译（支持 SSE 流式）", translateSchema(), null, null));
            paths.put("/v1/chat/completions", op("post",
                    vox ? "OpenAI 兼容翻译包装（messages 文本 → 翻译，目标语从 system 指令或 target 字段推断）"
                            : "OpenAI 兼容对话 / 翻译（HyTrans 直通本机模型）",
                    chatSchema(), null, null));
            root.put("paths", paths);
            JSONObject comps = new JSONObject();
            JSONObject sec = new JSONObject();
            JSONObject bearer = new JSONObject();
            bearer.put("type", "http");
            bearer.put("scheme", "bearer");
            bearer.put("description", "可选：设置页开启 API Key 保护后必填");
            sec.put("bearerAuth", bearer);
            JSONObject apiKey = new JSONObject();
            apiKey.put("type", "apiKey");
            apiKey.put("in", "header");
            apiKey.put("name", "X-API-Key");
            sec.put("apiKeyAuth", apiKey);
            comps.put("securitySchemes", sec);
            root.put("components", comps);
            JSONArray globalSec = new JSONArray();
            globalSec.put(new JSONObject().put("bearerAuth", new JSONArray()));
            globalSec.put(new JSONObject().put("apiKeyAuth", new JSONArray()));
            root.put("security", new JSONArray()); // 默认免鉴权；开启保护后需带其一
            root.put("x-auth-optional", true);
            root.put("x-auth-header-options", new JSONArray(new String[]{"Authorization: Bearer <key>", "X-API-Key: <key>"}));
            root.put("x-error-envelope", "{\"error\":{\"code\":\"...\",\"type\":\"...\",\"message\":\"...\"}}");
        } catch (Exception ignored) {
        }
        return root;
    }

    private static JSONObject op(String method, String summary, JSONObject requestSchema, JSONObject responseSchema, JSONObject unused) throws Exception {
        JSONObject path = new JSONObject();
        JSONObject m = new JSONObject();
        m.put("summary", summary);
        m.put("responses", new JSONObject().put("200", new JSONObject()
                .put("description", "OK")
                .put("content", new JSONObject().put("application/json",
                        new JSONObject().put("schema", responseSchema == null ? new JSONObject().put("type", "object") : responseSchema)))));
        if (requestSchema != null) {
            m.put("requestBody", new JSONObject().put("required", true).put("content",
                    new JSONObject().put("application/json", new JSONObject().put("schema", requestSchema))));
        }
        path.put(method, m);
        return path;
    }

    private static JSONObject healthSchema() throws Exception {
        JSONObject s = new JSONObject();
        s.put("type", "object");
        JSONObject p = new JSONObject();
        for (String k : new String[]{"ok", "ready", "localBusy", "authRequired"}) p.put(k, new JSONObject().put("type", "boolean"));
        for (String k : new String[]{"queue", "active"}) p.put(k, new JSONObject().put("type", "integer"));
        for (String k : new String[]{"variant", "version", "model"}) p.put(k, new JSONObject().put("type", "string"));
        s.put("properties", p);
        return s;
    }

    private JSONObject translateSchema() throws Exception {
        JSONObject s = new JSONObject();
        s.put("type", "object");
        s.put("required", new JSONArray(new String[]{"text", "target"}));
        JSONObject p = new JSONObject();
        p.put("text", new JSONObject().put("oneOf", new JSONArray()
                .put(new JSONObject().put("type", "string"))
                .put(new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string")))));
        p.put("source", new JSONObject().put("type", "string").put("description", vox ? "必填，不支持 auto" : "默认 auto"));
        p.put("target", new JSONObject().put("type", "string"));
        p.put("style", new JSONObject().put("type", "string").put("description", vox ? "仅 general" : "general/legal/business/casual/academic 或自定义 <=32 字符"));
        p.put("glossary", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "object")));
        p.put("stream", new JSONObject().put("type", "boolean").put("description", "SSE 事件：start/delta/done/error"));
        s.put("properties", p);
        return s;
    }

    private static JSONObject chatSchema() throws Exception {
        JSONObject s = new JSONObject();
        s.put("type", "object");
        s.put("required", new JSONArray(new String[]{"messages"}));
        JSONObject p = new JSONObject();
        p.put("model", new JSONObject().put("type", "string"));
        p.put("messages", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "object")));
        p.put("stream", new JSONObject().put("type", "boolean"));
        p.put("target", new JSONObject().put("type", "string").put("description", "非标准扩展：显式指定目标语言（VoxTrans 包装模式）"));
        p.put("source", new JSONObject().put("type", "string").put("description", "非标准扩展：显式指定源语言（VoxTrans 包装模式）"));
        s.put("properties", p);
        return s;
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
                    String payload = sseErrorJson(ev.httpStatus, ev.code, ev.message);
                    JSONObject e = new JSONObject(payload);
                    e.put("retryAfterMs", retryAfterMs(ev.httpStatus, ev.code));
                    resp.sseEvent("error", e.toString());
                    return;
                }
            }
            if (!terminal) {
                terminal = true;
                JSONObject e = new JSONObject(sseErrorJson(503, "cancelled", "请求已取消"));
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

    // ---------------- /v1/chat/completions ----------------

    private void handleChat(MiniHttpServer.HttpRequest req, MiniHttpServer.HttpResponse resp) throws Exception {
        JSONObject body;
        try {
            body = new JSONObject(req.body == null ? "" : req.body.trim());
        } catch (Exception e) {
            throw new GatewayException(400, "invalid_json", "请求体不是合法 JSON");
        }
        String model = body.optString("model", modelId);
        if (!model.isEmpty() && !modelId.equals(model)) {
            throw new GatewayException(400, "invalid_request", "model 仅支持 " + modelId);
        }
        if (body.has("tools") || body.has("functions") || body.has("web_search_options")) {
            throw new GatewayException(400, "unsupported_parameter", "不支持工具调用参数");
        }
        if (body.has("n") && body.optInt("n", 1) > 1) {
            throw new GatewayException(400, "unsupported_parameter", "不支持 n>1");
        }
        boolean clientStream = body.optBoolean("stream", false);
        GatewayCore.TranslateRequest tr = new GatewayCore.TranslateRequest();
        int timeout = HY_TIMEOUT_MS;
        if (vox) {
            // VoxTrans 的 chat/completions 是翻译包装：提取 messages 文本 → 翻译请求 → OpenAI 兼容响应
            ChatTranslatePlan plan = parseVoxChatTranslate(body);
            resp.setHeader("X-Translation-Source", plan.source);
            resp.setHeader("X-Translation-Target", plan.target);
            tr.text = plan.text;
            tr.source = plan.source;
            tr.target = plan.target;
            tr.style = "general";
            timeout = VOX_TIMEOUT_MS;
        } else {
            int maxTok = 2048;
            if (body.has("max_tokens")) maxTok = body.optInt("max_tokens", 2048);
            else if (body.has("max_completion_tokens")) maxTok = body.optInt("max_completion_tokens", 2048);
            if (maxTok <= 0 || maxTok > 2048) maxTok = 2048;
            try {
                body.remove("max_completion_tokens");
                body.put("model", modelId);
                body.put("max_tokens", maxTok);
                body.put("stream", true);
                JSONObject so = new JSONObject();
                so.put("include_usage", true);
                body.put("stream_options", so);
                JSONObject sc = body.optJSONObject("stream_options");
                if (sc != null) sc.put("include_usage", true);
            } catch (Exception ignored) {
            }
            tr.chat = true;
            tr.rawChatBody = body.toString();
            tr.source = "auto";
            tr.target = "";
        }
        GatewayCore.JobHandle job;
        try {
            job = core.submit(tr, timeout, QUEUE_WAIT_MAX_MS);
        } catch (GatewayCore.BusyException be) {
            resp.setHeader("Retry-After", "1");
            sendError(resp, 429, "busy", "服务繁忙，请稍后重试");
            return;
        }
        if (clientStream) chatStream(resp, job);
        else chatCollect(resp, job);
    }

    // ---- VoxTrans chat → translation 包装辅助 ----

    private static final class ChatTranslatePlan {
        String text;
        String source;
        String target;
    }

    /** 语言别名（小写）→ 应用语言码；用于从 system 指令推断目标语言。 */
    private static final Map<String, String> CHAT_LANG_ALIASES = new LinkedHashMap<>();

    static {
        String[][] table = {
                {"zh-CN", "chinese", "simplified chinese", "chinese simplified", "mandarin", "简体中文", "中文", "汉语", "普通话", "zh-hans"},
                {"zh-TW", "traditional chinese", "chinese traditional", "繁体中文", "繁體中文", "zh-hant"},
                {"en", "english", "英语", "英文"}, {"ja", "japanese", "日语", "日文"},
                {"ko", "korean", "韩语", "韩文"}, {"fr", "french", "法语", "法文"},
                {"de", "german", "德语", "德文"}, {"es", "spanish", "西班牙语"},
                {"pt", "portuguese", "葡萄牙语"}, {"ru", "russian", "俄语", "俄文"},
                {"ar", "arabic", "阿拉伯语"}, {"th", "thai", "泰语", "泰文"},
                {"vi", "vietnamese", "越南语", "越南文"}, {"id", "indonesian", "印度尼西亚语", "印尼语"},
                {"ms", "malay", "马来语"}, {"tl", "filipino", "tagalog", "菲律宾语"},
                {"hi", "hindi", "印地语"}, {"bn", "bengali", "孟加拉语"}, {"ur", "urdu", "乌尔都语"},
                {"ta", "tamil", "泰米尔语"}, {"te", "telugu", "泰卢固语"}, {"mr", "marathi", "马拉地语"},
                {"gu", "gujarati", "古吉拉特语"}, {"km", "khmer", "cambodian", "高棉语"},
                {"my", "burmese", "myanmar", "缅甸语"}, {"tr", "turkish", "土耳其语"},
                {"it", "italian", "意大利语"}, {"nl", "dutch", "荷兰语"}, {"pl", "polish", "波兰语"},
                {"uk", "ukrainian", "乌克兰语"}, {"cs", "czech", "捷克语"}, {"he", "hebrew", "希伯来语"},
                {"fa", "persian", "farsi", "波斯语"}
        };
        for (String[] row : table) {
            String code = row[0];
            CHAT_LANG_ALIASES.put(code.toLowerCase(Locale.ROOT), code);
            for (int i = 1; i < row.length; i++) {
                CHAT_LANG_ALIASES.put(row[i].toLowerCase(Locale.ROOT), code);
            }
        }
    }

    private static final Pattern PAT_LATIN_TARGET = Pattern.compile(
            "(?i)(?:\\btranslate\\s+(?:this|the\\s+text|it)?\\s*(?:from\\s+[a-z\\-]+\\s+)?(?:in)?to|\\binto|\\bto|target(?:\\s+language)?\\s*[:=]?)\\s+([a-z][a-z\\-]*(?:\\s+[a-z][a-z\\-]*)?)");
    private static final Pattern PAT_ZH_TARGET = Pattern.compile("(?:翻译成|翻译为|译为|目标语言\\s*[:：]?\\s*|译成)\\s*([\\u4e00-\\u9fa5]{2,8})");
    private static final Pattern PAT_EXPLICIT_TARGET = Pattern.compile("(?i)\"target\"\\s*[:=]\\s*\"?([a-zA-Z\\-]{2,12})");

    private static String mapLangToken(String token) {
        if (token == null) return null;
        String t = token.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s,.;:，。；：\"'“”]+$", "");
        if (t.isEmpty()) return null;
        String direct = CHAT_LANG_ALIASES.get(t);
        if (direct != null && ServerLanguages.isSupported(true, direct)) return direct;
        // 去掉首尾冠词（the English -> english）或只取前两个词
        String[] words = t.split("\\s+");
        if (words.length > 2) t = words[0] + " " + words[1];
        direct = CHAT_LANG_ALIASES.get(t);
        if (direct != null && ServerLanguages.isSupported(true, direct)) return direct;
        if (words.length > 1) {
            direct = CHAT_LANG_ALIASES.get(words[0]);
            if (direct != null && ServerLanguages.isSupported(true, direct)) return direct;
        }
        return null;
    }

    private static final Pattern PAT_ZH_ENGLISH_TARGET = Pattern.compile(
            "(?:翻译成|翻译为|译为|译成|目标语言\\s*[:：]?)\\s*([A-Za-z][A-Za-z\\-]*(?:\\s+[A-Za-z][A-Za-z\\-]*)?)");

    /** 从 system 指令（优先）或用户文本开头的 "translate ... to X" 中推断目标语言。 */
    static String inferTargetLanguage(String instructions) {
        if (instructions == null || instructions.trim().isEmpty()) return "";
        Matcher m = PAT_EXPLICIT_TARGET.matcher(instructions);
        if (m.find()) {
            String code = mapLangToken(m.group(1));
            if (code != null) return code;
        }
        Matcher ze = PAT_ZH_ENGLISH_TARGET.matcher(instructions);
        if (ze.find()) {
            String code = mapLangToken(ze.group(1));
            if (code != null) return code;
        }
        Matcher z = PAT_ZH_TARGET.matcher(instructions);
        if (z.find()) {
            String code = mapLangToken(z.group(1));
            if (code != null) return code;
        }
        Matcher l = PAT_LATIN_TARGET.matcher(instructions);
        while (l.find()) {
            String code = mapLangToken(l.group(1));
            if (code != null) return code;
        }
        return "";
    }

    /** 根据文本字符集粗略推断源语言（VoxTrans 不支持 auto，仅用于 chat 包装缺省推断）。 */
    static String inferSourceLanguage(String text, String target) {
        String t = text == null ? "" : text;
        int total = 0, cjk = 0, kana = 0, hangul = 0, cyr = 0, arab = 0, hebr = 0, thai = 0, deva = 0, latin = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c) || Character.isDigit(c)) continue;
            total++;
            if (c >= 0x3040 && c <= 0x30FF) kana++;
            else if (c >= 0xAC00 && c <= 0xD7AF) hangul++;
            else if ((c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF)) cjk++;
            else if (c >= 0x0400 && c <= 0x04FF) cyr++;
            else if (c >= 0x0600 && c <= 0x06FF) arab++;
            else if (c >= 0x0590 && c <= 0x05FF) hebr++;
            else if (c >= 0x0E00 && c <= 0x0E7F) thai++;
            else if (c >= 0x0900 && c <= 0x097F) deva++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= 0x00C0 && c <= 0x024F)) latin++;
        }
        String guess = "en";
        if (total > 0) {
            if (kana > total * 0.05) guess = "ja";
            else if (hangul > total * 0.1) guess = "ko";
            else if (cyr > total * 0.2) guess = "ru";
            else if (arab > total * 0.2) guess = "ar";
            else if (hebr > total * 0.2) guess = "he";
            else if (thai > total * 0.2) guess = "th";
            else if (deva > total * 0.2) guess = "hi";
            else if (cjk > total * 0.15) guess = "zh-TW".equals(target) ? "zh-CN" : "zh-CN";
            else if (latin > total * 0.2) guess = "en";
        }
        if (guess.equals(target)) {
            if ("zh-CN".equals(target)) guess = "en";
            else if ("en".equals(target)) guess = "zh-CN";
            else if ("zh-TW".equals(target)) guess = "en";
            else guess = "en";
        }
        return guess;
    }

    private static String messageContentText(Object content) {
        if (content == null || content == JSONObject.NULL) return "";
        if (content instanceof String) return (String) content;
        if (content instanceof JSONArray) {
            StringBuilder sb = new StringBuilder();
            JSONArray arr = (JSONArray) content;
            for (int i = 0; i < arr.length(); i++) {
                Object p = arr.opt(i);
                if (p instanceof JSONObject) {
                    JSONObject po = (JSONObject) p;
                    String type = po.optString("type", "");
                    if ("text".equals(type) || po.has("text")) {
                        String tx = po.optString("text", po.optString("input_text", ""));
                        if (!tx.isEmpty()) {
                            if (sb.length() > 0) sb.append('\n');
                            sb.append(tx);
                        }
                    }
                } else if (p instanceof String) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append((String) p);
                }
            }
            return sb.toString();
        }
        return String.valueOf(content);
    }

    /** 从 user 消息中提取真正待翻译的正文：system 已给指令时整段 user 视为正文；否则剥离常见 "Translate ... to X:" 外壳。 */
    static String extractVoxUserPayload(String rawUser, boolean systemHasInstruction) {
        String user = rawUser == null ? "" : rawUser.trim();
        if (user.isEmpty() || systemHasInstruction) return user;
        // Translate "hello" to French / Translate 'hello' into Chinese
        Matcher q = Pattern.compile("(?is)\\btranslate\\s+[\"“'‘](.+?)[\"”'’]\\s+(?:to|into)\\b").matcher(user);
        if (q.find() && !q.group(1).trim().isEmpty()) return q.group(1).trim();
        // Translate the following to French:\nHello world（取指令后的换行正文）
        int nl = user.indexOf('\n');
        if (nl > 0) {
            String first = user.substring(0, nl).trim();
            String rest = user.substring(nl + 1).trim();
            if (!rest.isEmpty() && (first.toLowerCase(Locale.ROOT).contains("translate") || first.contains("翻译")
                    || !inferTargetLanguage(first).isEmpty())) {
                return rest;
            }
        }
        // Translate the following to French: Hello world（单行冒号后的正文）
        Matcher c = Pattern.compile("(?is)^(?:please\\s+)?(?:translate|翻译)[^:：\\n]{0,100}[:：]\\s*(.+)$").matcher(user);
        if (c.find() && !c.group(1).trim().isEmpty()) return c.group(1).trim();
        return user;
    }

    /** VoxTrans 的 chat 包装：从 messages 提取待翻译文本、目标/源语言（显式字段 > system 指令 > 字符集推断）。 */
    private ChatTranslatePlan parseVoxChatTranslate(JSONObject body) throws GatewayException {
        JSONArray msgs = body.optJSONArray("messages");
        if (msgs == null || msgs.length() == 0) {
            throw new GatewayException(400, "invalid_request", "缺少 messages");
        }
        StringBuilder system = new StringBuilder();
        StringBuilder user = new StringBuilder();
        for (int i = 0; i < msgs.length(); i++) {
            JSONObject m = msgs.optJSONObject(i);
            if (m == null) continue;
            String role = m.optString("role", "user").trim().toLowerCase(Locale.ROOT);
            String content = messageContentText(m.opt("content"));
            if (content == null || content.trim().isEmpty()) continue;
            if ("system".equals(role) || "developer".equals(role)) {
                if (system.length() > 0) system.append('\n');
                system.append(content);
            } else if ("user".equals(role)) {
                if (user.length() > 0) user.append("\n\n");
                user.append(content);
            }
        }
        String rawUser = user.toString().trim();
        if (rawUser.isEmpty()) {
            throw new GatewayException(400, "invalid_request", "messages 中没有可翻译的 user 文本");
        }
        String systemText = system.toString();
        boolean systemHasInstruction = systemText.toLowerCase(Locale.ROOT).contains("translate")
                || systemText.contains("翻译") || !inferTargetLanguage(systemText).isEmpty();
        String target = body.has("target") && !body.isNull("target") ? body.optString("target", "").trim() : "";
        if (!target.isEmpty()) {
            String mapped = mapLangToken(target);
            if (mapped != null) target = mapped;
        }
        if (target.isEmpty()) {
            target = inferTargetLanguage(systemText);
            if (target.isEmpty()) {
                String head = rawUser.length() > 200 ? rawUser.substring(0, 200) : rawUser;
                target = inferTargetLanguage(head);
            }
        }
        if (target.isEmpty()) {
            throw new GatewayException(400, "invalid_request",
                    "无法从 messages 推断目标语言：请在 system 指令中写明翻译目标（如 Translate to English），或传入 target 字段");
        }
        if (!ServerLanguages.isSupported(true, target)) {
            throw new GatewayException(400, "unsupported_language", "不支持的目标语言：" + target);
        }
        String text = extractVoxUserPayload(rawUser, systemHasInstruction);
        if (text.isEmpty()) {
            throw new GatewayException(400, "invalid_request", "messages 中没有可翻译的文本");
        }
        if (text.length() > VOX_MAX_TEXT) {
            throw new GatewayException(413, "text_too_long", "文本超过 " + VOX_MAX_TEXT + " 字符");
        }
        String source = body.has("source") && !body.isNull("source") ? body.optString("source", "").trim() : "";
        if (!source.isEmpty()) {
            String mapped = mapLangToken(source);
            if (mapped != null) source = mapped;
        }
        if (source.isEmpty() || "auto".equalsIgnoreCase(source)) {
            source = inferSourceLanguage(text, target);
        }
        if (!ServerLanguages.isSupported(true, source)) {
            throw new GatewayException(400, "unsupported_source", "VoxTrans 不支持的源语言：" + source);
        }
        if (source.equals(target)) {
            source = "zh-CN".equals(target) || "zh-TW".equals(target) ? "en" : "zh-CN";
        }
        ChatTranslatePlan plan = new ChatTranslatePlan();
        plan.text = text;
        plan.source = source;
        plan.target = target;
        return plan;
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
                    o.put("model", modelId);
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
                    resp.sseEvent(null, sseErrorJson(ev.httpStatus, ev.code, ev.message));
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
        o.put("model", modelId);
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

    private static String errorType(int status) {
        switch (status) {
            case 401: return "authentication_error";
            case 404: return "not_found_error";
            case 429: return "rate_limit_error";
            case 503: return "service_unavailable_error";
            case 504: return "timeout_error";
            default:
                if (status >= 400 && status < 500) return "invalid_request_error";
                return "server_error";
        }
    }

    private static boolean isRetryable(int status, String code) {
        if (status == 429 || status == 503 || status == 504) return true;
        return "busy".equals(code) || "preempted_by_local".equals(code) || "engine_not_ready".equals(code)
                || "rate_limited".equals(code) || "timeout".equals(code);
    }

    private static int retryAfterMs(int status, String code) {
        if (!isRetryable(status, code)) return 0;
        if ("rate_limited".equals(code)) return 5000;
        if (status == 504 || "timeout".equals(code)) return 1500;
        return 1000;
    }

    /** 统一错误对象：JSON 响应与 SSE error 事件使用同一 {error:{code,type,message,retryable}} 结构。 */
    private static JSONObject errorObject(int status, String code, String message) throws JSONException {
        JSONObject e = new JSONObject();
        e.put("code", code == null || code.isEmpty() ? "error" : code);
        e.put("type", errorType(status <= 0 ? 502 : status));
        e.put("message", message == null ? "" : message);
        e.put("retryable", isRetryable(status, code));
        return e;
    }

    private static String sseErrorJson(int status, String code, String message) {
        JSONObject o = new JSONObject();
        try {
            o.put("error", errorObject(status <= 0 ? 502 : status, code, message));
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    private void sendErrorWithIndex(MiniHttpServer.HttpResponse resp, int status, String code, String message, int index) throws IOException {
        if (resp.isCommitted()) return;
        if (status <= 0) status = 502;
        JSONObject o = new JSONObject();
        try {
            JSONObject e = errorObject(status, code, message);
            if (index >= 0) e.put("index", index);
            o.put("error", e);
        } catch (Exception ignored) {
        }
        if (status == 429 || status == 503 || status == 504) {
            int sec = Math.max(1, (retryAfterMs(status, code) + 999) / 1000);
            resp.setHeader("Retry-After", String.valueOf(sec));
        }
        resp.sendJson(status, o.toString());
    }
}
