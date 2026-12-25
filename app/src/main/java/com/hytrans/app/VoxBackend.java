package com.hytrans.app;

import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * VoxTrans 上游：经 EngineHost 调用 VoxNexus CLI worker，服务端复刻 app.js 分片/拼接规则。
 */
public class VoxBackend implements GatewayCore.Backend {
    private final EngineHost host;

    public VoxBackend(EngineHost host) {
        this.host = host;
    }

    @Override
    public String modelId() {
        return "voxnexus-mt";
    }

    @Override
    public boolean isReady() {
        return host != null && host.isVoxVariant() && host.isReady();
    }

    private static class VoxFailure extends Exception {
        final String code;

        VoxFailure(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    @Override
    public GatewayCore.Job start(final GatewayCore.TranslateRequest req, final GatewayCore.Events events) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        Thread t = new Thread(() -> {
            try {
                String srcVox = ServerLanguages.voxCode(req.source);
                String tgtVox = ServerLanguages.voxCode(req.target);
                String join = VoxTextChunker.needsJoinSpace(req.target) ? " " : "";
                List<String> lines = VoxTextChunker.lines(req.text);
                StringBuilder full = new StringBuilder();
                if (lines.isEmpty()) {
                    events.done("", 0, 0);
                    return;
                }
                boolean firstLine = true;
                for (String line : lines) {
                    if (cancelled.get()) return;
                    if (!firstLine) {
                        full.append('\n');
                        events.delta("\n");
                    }
                    firstLine = false;
                    List<String> pieces = VoxTextChunker.splitLine(line);
                    for (int i = 0; i < pieces.size(); i++) {
                        if (cancelled.get()) return;
                        String out = callPiece(pieces.get(i), srcVox, tgtVox, join, 0, cancelled);
                        if (cancelled.get()) return;
                        if (i > 0) {
                            full.append(join);
                            events.delta(join);
                        }
                        full.append(out);
                        events.delta(out);
                    }
                }
                if (cancelled.get()) return;
                events.done(full.toString(), 0, 0);
            } catch (VoxFailure f) {
                if (!cancelled.get()) events.error(f.code, f.getMessage());
            } catch (Exception e) {
                if (!cancelled.get()) events.error("upstream_error",
                        e.getMessage() == null ? e.toString() : e.getMessage());
            }
        }, "lan-vox-upstream");
        t.setDaemon(true);
        t.start();
        return () -> cancelled.set(true);
    }

    /** 单片段翻译（含过长二分重试），返回去除换行后的译文。 */
    private String callPiece(String piece, String srcVox, String tgtVox, String join, int depth,
                             AtomicBoolean cancelled) throws VoxFailure, InterruptedException {
        if (cancelled.get()) return "";
        String res = host.voxTranslate(piece, srcVox, tgtVox);
        String err = null;
        String out = null;
        try {
            JSONObject o = new JSONObject(res == null ? "{}" : res);
            if (o.optBoolean("ok", false)) {
                out = o.optString("text", "");
            } else {
                err = o.optString("error", "翻译失败");
            }
        } catch (Exception e) {
            err = "VoxNexus 返回解析失败";
        }
        if (out != null) {
            return out.replaceAll("\\r?\\n+", " ").trim();
        }
        if (err == null) err = "VoxNexus 翻译失败";
        if (depth < 6 && piece.length() > 24 && err.matches("(?is).*(too long|token|length|exceed|长度|过长|超过).*")) {
            int mid = piece.length() / 2;
            String a = callPiece(piece.substring(0, mid), srcVox, tgtVox, join, depth + 1, cancelled);
            String b = callPiece(piece.substring(mid), srcVox, tgtVox, join, depth + 1, cancelled);
            return a + join + b;
        }
        String code = err.contains("超时") ? "timeout" : "upstream_error";
        throw new VoxFailure(code, err);
    }
}
