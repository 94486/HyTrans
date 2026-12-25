package com.hytrans.app;

import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * 双语音识别引擎（SenseVoice-Small / Parakeet）的路由、加载、线程选择与长语音分段流式控制。
 * 音频采集与 UI 事件仍由 MainActivity 负责，本类通过 Listener 回传结果。
 */
public class AsrController {
    public interface Listener {
        /** requestGen 为宿主语音请求代次；取消/新一轮请求后迟到的回调应被忽略。 */
        void onPartial(String text, String side, int requestGen);

        void onStreamResult(String text, String engine, String side, long elapsedMs, long audioMs, int threads, int requestGen);

        void onStreamError(Throwable error, String side, int requestGen);

        default void onNotice(String message) {
        }

        /** 加载引擎前回调：宿主据此按可用内存先驱逐可驱逐档（OCR/非目标 ASR/多余 worker）。 */
        default void onBeforeEngineLoad(String engine, long estimatedMb) {
        }
    }

    private static final int SAMPLE_RATE = 16000;

    private final ModelStore modelStore;
    private final Listener listener;
    private final AsrRouting routing;

    private volatile boolean asrLoaded = false;
    private volatile boolean parakeetLoaded = false;
    private volatile boolean parakeetViaQnn = false;
    private volatile boolean parakeetQnnFailed = false;
    private volatile String engineSetting = "auto";
    private volatile String langHint = "";
    private volatile String requestEngine = "sensevoice";
    private volatile String requestLang = "";
    private volatile StreamSession stream = null;
    private int streamGen = 0;
    private volatile boolean cpuTranslationOverlap = false;
    private volatile int translationThreadsBudget = 4;
    private volatile int senseThreadsUsed = 4;
    private volatile int parakeetThreadsUsed = 4;

    private static class StreamSession {
        final int gen;
        final String engine;
        final String side;
        final String lang;
        final int requestGen;
        final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
        final List<String> parts = Collections.synchronizedList(new ArrayList<>());
        volatile boolean cancelled = false;
        volatile Throwable error = null;
        Thread worker;
        int cutBytes = 0;
        boolean pSpeech = false;
        int pSilenceFrames = 0;

        StreamSession(int gen, String engine, String side, String lang, int requestGen) {
            this.gen = gen;
            this.engine = engine;
            this.side = side;
            this.lang = lang;
            this.requestGen = requestGen;
        }

        private static boolean isCjk(char c) {
            return (c >= 0x3040 && c <= 0x30FF) || (c >= 0x4E00 && c <= 0x9FFF)
                    || (c >= 0xAC00 && c <= 0xD7AF) || (c >= 0x1100 && c <= 0x11FF);
        }

        String fullText() {
            synchronized (parts) {
                StringBuilder sb = new StringBuilder();
                for (String part : parts) {
                    if (part == null || part.isEmpty()) continue;
                    if (sb.length() > 0) {
                        char last = sb.charAt(sb.length() - 1);
                        char first = part.charAt(0);
                        if (!(isCjk(last) || isCjk(first))) sb.append(' ');
                    }
                    sb.append(part);
                }
                return sb.toString();
            }
        }
    }

    public AsrController(ModelStore modelStore, Listener listener) {
        this.modelStore = modelStore;
        this.listener = listener;
        this.routing = AsrRouting.fromText(modelStore.readAssetText("asr_routes.txt"));
    }

    public void setEngineSetting(String engine) {
        String e = engine == null ? "auto" : engine.trim().toLowerCase(Locale.ROOT);
        if (!"sensevoice".equals(e) && !"parakeet".equals(e)) e = "auto";
        engineSetting = e;
    }

    public String getEngineSetting() {
        return engineSetting;
    }

    public void setLangHint(String lang) {
        langHint = lang == null ? "" : lang.trim();
    }

    public String getLangHint() {
        return langHint;
    }

    public String getRequestEngine() {
        return requestEngine;
    }

    public String getRequestLang() {
        return requestLang;
    }

    public boolean isSenseLoaded() {
        return asrLoaded;
    }

    public boolean isParakeetLoaded() {
        return parakeetLoaded;
    }

    public boolean isParakeetQnnActive() {
        return parakeetLoaded && parakeetViaQnn;
    }

    public String getParakeetBackend() {
        if (!parakeetLoaded) return "";
        return parakeetViaQnn ? "qnn" : "cpu";
    }

    public boolean isEngineLoaded(String engine) {
        return "parakeet".equals(engine) ? parakeetLoaded : asrLoaded;
    }

    private boolean isParakeetLang(String lang) {
        return routing.supportsParakeet(lang);
    }

    public String resolveEngine(String lang) {
        return resolveEngineForLang(lang);
    }

    /** 按给定语种解析路由，不依赖/不修改 langHint（供进入页面时的预热使用）。 */
    public String resolveEngineForLang(String lang) {
        String l = lang == null ? "" : lang.trim();
        return routing.resolve(engineSetting, l, modelStore.asrReady(), modelStore.parakeetAvailable());
    }

    /**
     * 更新并发阶段线程预算。仅当翻译占用 CPU 时由宿主置 overlap=true；
     * Hexagon NPU 翻译或串行阶段传 false。
     */
    public void setTranslationOverlap(boolean overlap, int translationThreads) {
        translationThreadsBudget = Math.max(1, Math.min(16, translationThreads));
        cpuTranslationOverlap = overlap;
    }

    public boolean isCpuTranslationOverlap() {
        return cpuTranslationOverlap;
    }

    /** 按当前配置/模型状态判断 Parakeet 加载是否会走 QNN（HTP）路径。 */
    public boolean willUseQnn() {
        return !parakeetQnnFailed && modelStore.parakeetQnnSupported() && modelStore.parakeetQnnReady();
    }

    private String normalizeParakeetLang(String lang) {
        return routing.normalizeParakeetLang(lang);
    }

    public boolean prepareRoute() {
        String eng = resolveEngine(langHint);
        if ("none".equals(eng)) return false;
        requestEngine = eng;
        requestLang = "parakeet".equals(eng) ? normalizeParakeetLang(langHint) : "";
        return true;
    }

    private boolean isQualcommPlatform() {
        String hw = Build.HARDWARE == null ? "" : Build.HARDWARE.toLowerCase(Locale.ROOT);
        if (hw.contains("qcom") || hw.contains("qualcomm")) return true;
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                String soc = Build.SOC_MANUFACTURER;
                if (soc != null) {
                    String sl = soc.toLowerCase(Locale.ROOT);
                    if (sl.contains("qualcomm") || "qti".equals(sl)) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        String mfr = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.ROOT);
        return mfr.contains("qualcomm");
    }

    /** 单阶段期望线程数（不含并发扣减）；品牌差异只决定期望值，最终受可见核心预算约束。 */
    private int parakeetDesiredThreads() {
        int cores = Runtime.getRuntime().availableProcessors();
        if (cores >= 8) {
            // 骁龙大小核调度下 4 线程最稳；天玑等全性能核平台用 6 线程更快。
            return isQualcommPlatform() ? 4 : 6;
        }
        if (cores >= 6) return 4;
        return Math.max(2, Math.min(4, cores));
    }

    private int asrThreads(int desired) {
        int cores = Runtime.getRuntime().availableProcessors();
        return ThreadBudget.asrThreads(cores, translationThreadsBudget, desired, cpuTranslationOverlap);
    }

    private int parakeetThreads() {
        return asrThreads(parakeetDesiredThreads());
    }

    /** 当前实际生效的 ASR 线程数：SenseVoice 返回加载时线程数；Parakeet QNN 返回 0（HTP）。 */
    public int threadsFor(String engine) {
        if (!"parakeet".equals(engine)) return senseThreadsUsed;
        return (parakeetLoaded && parakeetViaQnn) ? 0 : parakeetThreadsUsed;
    }

    private static float[] pcm16ToFloat(byte[] pcm) {
        int n = pcm.length / 2;
        float[] samples = new float[n];
        for (int i = 0; i < n; i++) {
            short s = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
            samples[i] = s / 32768.0f;
        }
        return samples;
    }

    private synchronized String loadParakeetEngine() {
        boolean cpuBudgetReload = false;
        if (parakeetLoaded) {
            if (parakeetViaQnn) return "";
            int target = parakeetThreads();
            // 并发阶段预算收紧：CPU 路径已加载但线程数超预算时，按新预算重载（QNN 不受影响）
            if (parakeetThreadsUsed <= target) return "";
            parakeetLoaded = false;
            cpuBudgetReload = true;
            try { ParakeetEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
        }
        String qnnErr = null;
        // 预算重载只发生在 CPU 路径内，不再改走 QNN（避免意外触发 30 秒 NPU 缓存编译）
        boolean qnnAttempt = !cpuBudgetReload && willUseQnn();
        listener.onBeforeEngineLoad("parakeet", MemoryBudget.estimateAsrMb(true, qnnAttempt));
        if (qnnAttempt) {
            boolean firstRun = !modelStore.parakeetQnnContextReady();
            boolean peer = false;
            try { peer = modelStore.requestStopHyTransEngine(); } catch (Throwable ignored) {}
            listener.onNotice(firstRun
                    ? (peer
                        ? "首次加载 Parakeet QNN：正在生成 NPU 缓存，约需 30 秒；已请求停止 HyTrans Hexagon 翻译…"
                        : "首次加载 Parakeet QNN：正在生成 NPU 缓存，约需 30 秒…")
                    : "正在加载 Parakeet QNN…");
            if (peer) {
                try { Thread.sleep(350); } catch (InterruptedException ignoredThread) {
                    Thread.currentThread().interrupt();
                }
            }
            String err = ParakeetQnnEngine.INSTANCE.init(
                    modelStore.parakeetQnnDir().getAbsolutePath(), modelStore.nativeLibDir(), false);
            if (err == null || err.isEmpty()) {
                parakeetLoaded = true;
                parakeetViaQnn = true;
                return "";
            }
            qnnErr = err;
            parakeetQnnFailed = true;
            try { ParakeetQnnEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
            listener.onNotice("Parakeet QNN 加载失败，已切换 CPU 兜底");
        }
        if (modelStore.parakeetReady()) {
            int threads = parakeetThreads();
            String err = ParakeetEngine.INSTANCE.init(modelStore.parakeetModelFile().getAbsolutePath(), threads);
            if (err != null && !err.isEmpty()) return err;
            parakeetThreadsUsed = threads;
            parakeetLoaded = true;
            parakeetViaQnn = false;
            return "";
        }
        if (qnnErr != null) return "Parakeet QNN 加载失败：" + qnnErr;
        return "Parakeet 模型未就绪，请先到设置页导入模型";
    }

    /** 加载指定引擎；返回空字符串表示成功，否则为错误信息。 */
    public synchronized String ensureEngineLoaded(String engine) {
        try {
            if ("parakeet".equals(engine)) {
                return loadParakeetEngine();
            }
            if (asrLoaded) {
                int target = asrThreads(4);
                if (senseThreadsUsed <= target) return "";
                // 并发阶段预算收紧：已加载但线程数超预算时重载
                asrLoaded = false;
                try { SenseVoiceEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
            }
            if (!asrLoaded) {
                listener.onBeforeEngineLoad("sensevoice", MemoryBudget.SENSEVOICE_MB);
                int threads = asrThreads(4);
                SenseVoiceEngine.INSTANCE.init(modelStore.asrModelFile().getAbsolutePath(),
                        modelStore.asrTokensFile().getAbsolutePath(), threads);
                senseThreadsUsed = threads;
                asrLoaded = true;
            }
            return "";
        } catch (Throwable t) {
            return t.getMessage() == null ? t.toString() : t.getMessage();
        }
    }

    /**
     * 预热指定引擎：与正常加载同一同步路径，已加载直接成功返回。
     * 调用方应在后台线程调用，并先完成内存门槛与 QNN 首次缓存判断。
     */
    public synchronized String prewarmEngine(String engine) {
        return ensureEngineLoaded(engine);
    }

    /** 当前已加载引擎是否需要因并发线程预算收紧而重载（仅 CPU 引擎，且只会降线程）。 */
    public synchronized boolean needsThreadReload(String engine) {
        if ("parakeet".equals(engine)) {
            if (!parakeetLoaded || parakeetViaQnn) return false;
            return parakeetThreadsUsed > parakeetThreads();
        }
        return asrLoaded && senseThreadsUsed > asrThreads(4);
    }

    /** 仅保留 keepEngine（"sensevoice"/"parakeet"/""）对应引擎，释放其他可驱逐 ASR 引擎。 */
    public synchronized void releaseExcept(String keepEngine) {
        if (!"sensevoice".equals(keepEngine)) resetSenseVoice();
        if (!"parakeet".equals(keepEngine)) resetParakeet();
    }

    private synchronized String recognizeParakeet(float[] samples, String lang) {
        if (!parakeetLoaded) {
            String err = loadParakeetEngine();
            if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
        }
        if (parakeetViaQnn) {
            try {
                return ParakeetQnnEngine.INSTANCE.recognize(samples, 16000);
            } catch (Throwable qnnError) {
                try { ParakeetQnnEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
                parakeetLoaded = false;
                parakeetViaQnn = false;
                parakeetQnnFailed = true;
                if (modelStore.parakeetReady()) {
                    listener.onNotice("Parakeet QNN 识别失败，已切换 CPU 兜底");
                    String err = loadParakeetEngine();
                    if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
                    return ParakeetEngine.INSTANCE.recognize(samples, lang);
                }
                String msg = qnnError.getMessage() == null ? qnnError.toString() : qnnError.getMessage();
                throw new IllegalStateException("Parakeet QNN 识别失败：" + msg);
            }
        }
        return ParakeetEngine.INSTANCE.recognize(samples, lang);
    }

    public synchronized String recognizeLoaded(String engine, float[] samples, String lang) {
        if ("parakeet".equals(engine)) {
            return recognizeParakeet(samples, lang);
        }
        return SenseVoiceEngine.INSTANCE.recognize(samples, SAMPLE_RATE);
    }

    public static float[] pcmToSamples(byte[] pcm) {
        return pcm16ToFloat(pcm);
    }

    public synchronized void resetSenseVoice() {
        asrLoaded = false;
        try { SenseVoiceEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
    }

    public synchronized void resetParakeet() {
        parakeetLoaded = false;
        parakeetViaQnn = false;
        parakeetQnnFailed = false;
        try { ParakeetEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
        try { ParakeetQnnEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
    }

    /** 仅释放 QNN 实例（保留 CPU 状态），用于 HyTrans 启动 Hexagon 翻译前的 HTP 互斥。 */
    public synchronized void releaseParakeetQnn() {
        if (!parakeetViaQnn) return;
        parakeetLoaded = false;
        parakeetViaQnn = false;
        parakeetQnnFailed = false;
        try { ParakeetQnnEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
    }

    public synchronized void release() {
        cancelStream();
        resetSenseVoice();
        resetParakeet();
    }

    // ---------------- 长语音分段流式 ----------------

    private void emitPartial(String text, String side, int requestGen) {
        if (text == null || text.isEmpty()) return;
        listener.onPartial(text, side, requestGen);
    }

    private void runStreamWorker(StreamSession s) {
        try {
            boolean useParakeet = "parakeet".equals(s.engine);
            if (useParakeet) {
                String err = ensureEngineLoaded("parakeet");
                if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
            } else {
                String err = ensureEngineLoaded("sensevoice");
                if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
            }
            while (!s.cancelled) {
                byte[] chunk = s.queue.take();
                if (chunk.length == 0) break;
                if (s.cancelled) break;
                String text = useParakeet
                        ? recognizeParakeet(pcm16ToFloat(chunk), s.lang)
                        : SenseVoiceEngine.INSTANCE.recognize(pcm16ToFloat(chunk), SAMPLE_RATE);
                if (s.cancelled) break;
                if (text != null && !text.trim().isEmpty()) s.parts.add(text.trim());
                if (!s.cancelled) emitPartial(s.fullText(), s.side, s.requestGen);
            }
        } catch (Throwable e) {
            if (!s.cancelled) s.error = e;
        }
    }

    public void startStream(String side, int requestGen) {
        cancelStream();
        StreamSession s = new StreamSession(++streamGen, requestEngine, side, requestLang, requestGen);
        stream = s;
        s.worker = new Thread(() -> runStreamWorker(s), "hytrans-asr-stream");
        s.worker.start();
    }

    public boolean hasActiveStream() {
        StreamSession s = stream;
        return s != null && !s.cancelled;
    }

    /** 调用方需持有 pcmBuffer 锁；按当前帧更新分段状态并在达到切分条件时入队。 */
    public void processFrame(ByteArrayOutputStream pcmBuffer, int total, double rms) {
        StreamSession s = stream;
        if (s == null || s.cancelled) return;
        if (rms > 450.0) {
            s.pSpeech = true;
            s.pSilenceFrames = 0;
        } else if (s.pSpeech) {
            s.pSilenceFrames++;
        }
        int pending = total - s.cutBytes;
        int minCut = SAMPLE_RATE * 2 * 5;
        int maxCut = SAMPLE_RATE * 2 * 10;
        boolean silentCut = pending >= minCut && s.pSpeech && s.pSilenceFrames >= 6;
        boolean hardCut = pending >= maxCut;
        if ((silentCut || hardCut) && pending >= SAMPLE_RATE * 2) {
            byte[] all = pcmBuffer.toByteArray();
            byte[] chunk = new byte[pending];
            System.arraycopy(all, s.cutBytes, chunk, 0, pending);
            s.cutBytes = total;
            s.pSpeech = false;
            s.pSilenceFrames = 0;
            if (!s.cancelled) s.queue.offer(chunk);
        }
    }

    /** 调用方需持有 pcmBuffer 锁；返回当前流已切走的字节偏移（无流时返回 fallback）。 */
    public int streamCutBytes(int fallback) {
        StreamSession s = stream;
        return s != null ? s.cutBytes : fallback;
    }

    public void finishStream(byte[] pcm, int tailStart, long durMs, long waitStart) {
        StreamSession s = stream;
        if (s == null || s.cancelled) return;
        int tailLen = pcm.length - tailStart;
        if (tailLen >= 3200) {
            byte[] tail = new byte[tailLen];
            System.arraycopy(pcm, tailStart, tail, 0, tailLen);
            s.queue.offer(tail);
        }
        s.queue.offer(new byte[0]);
        final long finalDur = durMs;
        final long finalWait = waitStart;
        new Thread(() -> finishStreamWait(s, finalDur, finalWait), "hytrans-asr-final").start();
    }

    private void finishStreamWait(StreamSession s, long durMs, long waitStart) {
        try {
            if (s.worker != null) s.worker.join(120000);
            if (s.cancelled) return;
            if (s.error != null) throw s.error;
            long elapsed = System.currentTimeMillis() - waitStart;
            listener.onStreamResult(s.fullText().trim(), s.engine, s.side, elapsed, durMs, threadsFor(s.engine), s.requestGen);
        } catch (Throwable e) {
            if (!s.cancelled) listener.onStreamError(e, s.side, s.requestGen);
        } finally {
            if (stream == s) stream = null;
        }
    }

    public void cancelStream() {
        StreamSession s = stream;
        stream = null;
        if (s != null) {
            s.cancelled = true;
            s.queue.clear();
            s.queue.offer(new byte[0]);
            if (s.worker != null) {
                try { s.worker.interrupt(); } catch (Throwable ignored) {}
            }
        }
    }
}
