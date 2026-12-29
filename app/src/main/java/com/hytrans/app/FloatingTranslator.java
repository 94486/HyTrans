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

    /** 是否包含可翻译的文字（纯数字/标点/符号如日期、分隔线无需请求翻译，直接原位保留）。 */
    public static boolean isTranslatable(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isLetter(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    /**
     * 是否真的需要送翻译引擎：目标为英文且原文只含拉丁字母/数字/符号（如 SSID、品牌名、已是英文的 UI 控件）
     * 时原样保留，避免模型把 SSID/型号之类的名称臆改（如多出 "Chuan" 前缀）或吞掉频段徽标，也省请求耗时。
     */
    public static boolean needsTranslation(String text, String target) {
        if (!isTranslatable(text)) return false;
        String tgt = target == null ? "" : target.trim().toLowerCase(java.util.Locale.US);
        if (tgt.startsWith("en")) {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                if (Character.isLetter(cp)) {
                    boolean latin = (cp >= 'A' && cp <= 'z') || (cp >= 0x00C0 && cp <= 0x024F);
                    if (!latin) return true;
                }
                i += Character.charCount(cp);
            }
            return false;
        }
        return true;
    }

    /**
     * HyTrans 批处理翻译（P1-8）：把多条短 UI 文本合并成一次 llama-server 请求以降低 25~26 块的总耗时。
     * 仅 VoxTrans 支持之外（Vox 走 CLI 单行）且 host 就绪时可用；解析必须严格匹配条数，否则返回 null
     * 由调用方逐块回退，绝不接受错位/漏译结果。
     */
    public static List<Result> translateBatch(Context ctx, EngineHost host, List<String> texts,
                                              String source, String target, String style,
                                              String glossaryJson, AtomicBoolean cancelFlag) {
        if (host == null || texts == null || texts.size() < 2 || host.isVoxVariant() || !host.isReady()) {
            return null;
        }
        String tgt = target == null ? "" : target.trim();
        String sty = style == null ? "" : style.trim();
        if (!ServerLanguages.isSupported(false, tgt)) tgt = "zh-CN";
        if (sty.isEmpty()) sty = "general";
        if (!ServerPrompt.isAcceptableStyle(sty)) sty = "general";
        List<String[]> glossary = parseGlossary(glossaryJson);
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> resultText = new AtomicReference<>();
        final AtomicReference<String> errorMsg = new AtomicReference<>();
        final AtomicBoolean finished = new AtomicBoolean(false);
        GatewayCore.Job job;
        try {
            JSONObject body = new JSONObject();
            body.put("model", "hy-mt3");
            JSONObject msg = new JSONObject();
            msg.put("role", "user");
            msg.put("content", ServerPrompt.buildBatch(texts, tgt, sty, glossary));
            JSONArray msgs = new JSONArray();
            msgs.put(msg);
            body.put("messages", msgs);
            body.put("temperature", 0.3);
            body.put("top_p", 0.6);
            body.put("top_k", 20);
            body.put("repeat_penalty", 1.05);
            body.put("max_tokens", 2048);
            body.put("stream", true);
            JSONObject opts = new JSONObject();
            opts.put("include_usage", true);
            body.put("stream_options", opts);

            GatewayCore.TranslateRequest req = new GatewayCore.TranslateRequest();
            req.text = "";
            req.source = source == null ? "auto" : source;
            req.target = tgt;
            req.style = sty;
            req.glossary = glossary;
            req.chat = true;
            req.rawChatBody = body.toString();
            GatewayCore.Backend backend = new HyTransBackend(host);
            if (!backend.isReady()) return null;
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
            return null;
        }
        long deadline = System.currentTimeMillis() + BLOCK_TIMEOUT_MS;
        try {
            while (true) {
                if (cancelFlag != null && cancelFlag.get()) {
                    try { if (job != null) job.cancel(); } catch (Throwable ignored) {}
                    return null;
                }
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) {
                    try { if (job != null) job.cancel(); } catch (Throwable ignored) {}
                    return null;
                }
                if (latch.await(Math.min(100L, remain), TimeUnit.MILLISECONDS)) break;
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            try { if (job != null) job.cancel(); } catch (Throwable ignored) {}
            return null;
        }
        if (errorMsg.get() != null) return null;
        List<String> parsed = ServerPrompt.parseBatchResult(texts.size(), resultText.get());
        if (parsed == null) return null;
        List<Result> out = new ArrayList<>(parsed.size());
        for (String s : parsed) {
            String t = s == null ? "" : s.replaceAll("\\s*\\r?\\n+\\s*", " ").trim();
            out.add(t.isEmpty() ? Result.error("批处理解析为空") : Result.ok(t));
        }
        return out;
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