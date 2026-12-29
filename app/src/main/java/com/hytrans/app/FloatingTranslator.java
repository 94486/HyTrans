package com.hytrans.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 悬浮翻译的文本翻译入口：直接复用局域网服务的上游实现（HyTrans→llama-server SSE，VoxTrans→VoxNexus CLI），
 * 与服务端使用同一套提示词/术语表/风格参数；不经过局域网网关调度，同步阻塞等待单块译文。
 */
public final class FloatingTranslator {
    private FloatingTranslator() {}

    public static final class Result {
        public final boolean ok;
        public final boolean cancelled;
        public final String text;
        public final String error;

        private Result(boolean ok, boolean cancelled, String text, String error) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.text = text;
            this.error = error;
        }

        static Result ok(String text) { return new Result(true, false, text == null ? "" : text, ""); }
        static Result cancelled() { return new Result(false, true, "", ""); }
        static Result error(String msg) { return new Result(false, false, "", msg == null ? "翻译失败" : msg); }
    }

    private static final long BLOCK_TIMEOUT_MS = 120_000L;

    public static Result translateBlock(Context ctx, EngineHost host, String text, String source, String target,
                                        String style, String glossaryJson, AtomicBoolean cancelFlag) {
        if (host == null) return Result.error("翻译引擎未初始化");
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return Result.ok("");
        boolean vox = host.isVoxVariant();
        GatewayCore.TranslateRequest req = new GatewayCore.TranslateRequest();
        req.text = t;
        String tgt = target == null ? "" : target.trim();
        String src = source == null ? "" : source.trim();
        String sty = style == null ? "" : style.trim();
        if (vox) {
            if (!ServerLanguages.isSupported(true, tgt)) tgt = "zh-CN";
            if (src.isEmpty() || "auto".equals(src) || !ServerLanguages.isSupported(true, src) || src.equals(tgt)) {
                src = tgt.startsWith("zh") ? "en" : "zh-CN";
            }
            req.source = src;
            req.target = tgt;
            req.style = "general";
            req.glossary = null;
        } else {
            if (!ServerLanguages.isSupported(false, tgt)) tgt = "zh-CN";
            if (src.isEmpty()) src = "auto";
            if (!"auto".equals(src) && !ServerLanguages.isSupported(false, src)) src = "auto";
            if (sty.isEmpty()) sty = "general";
            if (!ServerPrompt.isAcceptableStyle(sty)) sty = "general";
            req.source = src;
            req.target = tgt;
            req.style = sty;
            req.glossary = parseGlossary(glossaryJson);
        }
        GatewayCore.Backend backend = vox ? new VoxBackend(host) : new HyTransBackend(host);
        if (!backend.isReady()) return Result.error("翻译引擎未就绪，请先返回应用加载模型");

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> resultText = new AtomicReference<>();
        final AtomicReference<String> errorMsg = new AtomicReference<>();
        final AtomicBoolean finished = new AtomicBoolean(false);
        GatewayCore.Job job;
        try {
            job = backend.start(req, new GatewayCore.Events() {
                @Override
                public void delta(String s) {
                }

                @Override
                public void done(String fullText, int promptTokens, int completionTokens) {
                    if (finished.compareAndSet(false, true)) {
                        resultText.set(fullText == null ? "" : fullText);
                        latch.countDown();
                    }
                }

                @Override
                public void error(String code, String message) {
                    if (finished.compareAndSet(false, true)) {
                        errorMsg.set(message == null || message.isEmpty() ? (code == null ? "翻译失败" : code) : message);
                        latch.countDown();
                    }
                }
            });
        } catch (Throwable e) {
            return Result.error(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        long deadline = System.currentTimeMillis() + BLOCK_TIMEOUT_MS;
        try {
            while (true) {
                if (cancelFlag != null && cancelFlag.get()) {
                    try { if (job != null) job.cancel(); } catch (Throwable ignored) {}
                    return Result.cancelled();
                }
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) {
                    try { if (job != null) job.cancel(); } catch (Throwable ignored) {}
                    return Result.error("翻译超时");
                }
                if (latch.await(Math.min(100L, remain), TimeUnit.MILLISECONDS)) break;
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            try { if (job != null) job.cancel(); } catch (Throwable ignored) {}
            return Result.cancelled();
        }
        String err = errorMsg.get();
        if (err != null) return Result.error(err);
        String out = resultText.get();
        out = out == null ? "" : out.replaceAll("\\s*\\r?\\n+\\s*", " ").trim();
        return Result.ok(out);
    }

    static List<String[]> parseGlossary(String json) {
        if (json == null || json.trim().isEmpty()) return null;
        try {
            JSONArray arr = new JSONArray(json);
            List<String[]> out = new ArrayList<>();
            for (int i = 0; i < arr.length() && out.size() < 40; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String s = o.optString("src", "").trim();
                String d = o.optString("dst", "").trim();
                if (s.isEmpty() || d.isEmpty()) continue;
                if (s.length() > 64 || d.length() > 64) continue;
                out.add(new String[]{s, d});
            }
            return out.isEmpty() ? null : out;
        } catch (Throwable t) {
            return null;
        }
    }
}