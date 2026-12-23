package com.hytrans.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class MainActivity extends Activity {
    private static final String TAG = "HyTrans";
    private static final int REQ_IMPORT_MODEL = 1001;
    private static final int REQ_PICK_TEXT = 1002;
    private static final int REQ_EXPORT_TEXT = 1003;
    private static final int REQ_AUDIO_PERM = 1004;
    private static final int REQ_IMPORT_ASR = 1005;
    private static final int REQ_IMPORT_PARAKEET = 1006;
    private static final int REQ_PICK_OCR_IMAGE = 1007;
    private static final int REQ_IMPORT_OCR = 1008;
    private static final int REQ_CAPTURE_OCR_IMAGE = 1009;
    private static final int REQ_IMPORT_PARAKEET_QNN = 1010;
    private static final int REQ_IMPORT_MODEL_PACK = 1011;
    private static final String PARAKEET_MODEL_NAME = ModelStore.PARAKEET_MODEL_NAME;
    private static final String PARAKEET_MODEL_URL = "https://hf-mirror.com/handy-computer/parakeet-tdt-0.6b-v3-gguf/resolve/main/parakeet-tdt-0.6b-v3-Q4_K_M.gguf";
    private static final long PARAKEET_MODEL_SIZE = 485_425_504L;
    private static final long PARAKEET_MIN_SIZE = ModelStore.PARAKEET_MIN_SIZE;
    private static final int MAX_TEXT_CHARS = 300_000;
    private static final long MAX_TEXT_BYTES = 6L * 1024 * 1024;
    private static final int ASR_SAMPLE_RATE = 16000;
    private static final String ASR_MODEL_NAME = ModelStore.ASR_MODEL_NAME;
    private static final String ASR_MODEL_URL = "https://modelscope.cn/models/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue/resolve/master/model.int8.onnx";
    private static final String ASR_TOKENS_URL = "https://modelscope.cn/models/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue/resolve/master/tokens.txt";
    private static final String ASR_MODEL_SHA_HINT = "SenseVoice-Small int8";
    private static final String OCR_DET_NAME = ModelStore.OCR_DET_NAME;
    private static final String OCR_REC_NAME = ModelStore.OCR_REC_NAME;
    private static final String OCR_DICT_NAME = ModelStore.OCR_DICT_NAME;
    private static final String OCR_CLS_NAME = ModelStore.OCR_CLS_NAME;
    private static final String OCR_DET_URL = "https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/onnx/PP-OCRv6/det/PP-OCRv6_det_small.onnx";
    private static final String OCR_REC_URL = "https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/onnx/PP-OCRv6/rec/PP-OCRv6_rec_small.onnx";
    private static final String OCR_DICT_URL = "https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/paddle/PP-OCRv6/rec/PP-OCRv6_rec_small/ppocrv6_dict.txt";
    private static final String OCR_CLS_URL = "https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.9.2/onnx/PP-OCRv4/cls/ch_ppocr_mobile_v2.0_cls_mobile.onnx";
    private static final long OCR_DET_SIZE = 9_929_594L;
    private static final long OCR_REC_SIZE = 21_234_383L;
    private static final long OCR_DICT_SIZE = 74_947L;
    private static final long OCR_CLS_SIZE = 585_532L;
    private static final String OCR_DET_SHA = "090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f";
    private static final String OCR_REC_SHA = "6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884";
    private static final String OCR_DICT_SHA = "b5f2bfe2bdd9448429e3e82b51c789775d9b42f2403d082b00662eb77e401c5d";
    private static final String OCR_CLS_SHA = "e47acedf663230f8863ff1ab0e64dd2d82b838fceb5957146dab185a89d6215c";
    private static final String ASR_MODEL_SHA = "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51";
    private static final String ASR_TOKENS_SHA = "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc";
    private static final String PARAKEET_SHA = "b68557be1e3c40207fd7c4bd9d63f1d3316b963f15325bfb0cc16a8bb0ffd181";

    private WebView webView;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "hytrans-io");
        t.setDaemon(true);
        return t;
    });
    private static volatile boolean crashHandlerInstalled = false;

    private volatile Process serverProcess;
    private volatile String serverState = "stopped";
    private volatile String activeBackend = EngineCapabilities.BACKEND_CPU;
    private volatile int serverPort = 0;
    private volatile String serverError = "";
    private volatile String activeModelPath = "";
    private volatile int activeThreads = 4;
    private volatile int activeCtx = 2048;
    private final AtomicInteger serverGen = new AtomicInteger(0);
    private Thread serverStarter;
    private File serverLog;

    private final Object vxLock = new Object();
    // accessOrder=true：按最近使用排序，容量超限时头部即 LRU（最久未用）
    private final LinkedHashMap<String, VxWorker> vxWorkers = new LinkedHashMap<>(8, 0.75f, true);

    private static class VxWorker {
        Process process;
        BufferedWriter stdin;
        BufferedReader stdout;
        volatile String lastError = "";
        final Object lock = new Object();
        volatile boolean closed = false;
    }

    private static class ModelPackFile {
        String path;
        String kind;
        String target;
        String destName;
        String sha256;
        long size;
        boolean skipped;
        boolean verified;
        File tmp;
        File dst;
    }

    private boolean isVoxVariant() {
        return "voxnexus".equals(getString(R.string.variant_mode));
    }

    private String sharedText = "";
    private String pendingExportContent = "";
    private String pendingExportName = "";
    private String pendingExportKind = "text";
    private String pendingExportSource = "";
    private String pendingExportTranslation = "";
    private volatile boolean ocrLoaded = false;
    private volatile boolean ocrRunning = false;
    private volatile boolean ocrDownloading = false;
    private final Object ocrLock = new Object();
    private volatile boolean ocrViewActive = false;
    private volatile boolean pendingOcrRelease = false;
    private volatile boolean translationBusy = false;
    private volatile int lastTrimLevel = 0;
    private Uri pendingOcrCameraUri;

    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private volatile boolean ttsInitFailed = false;
    private volatile String pendingSpeakText;
    private volatile String pendingSpeakLang;
    private PowerManager.WakeLock wakeLock;

    private AudioRecord audioRecord;
    private Thread recordThread;
    private volatile boolean recording = false;
    private volatile long recordStartedAt = 0;
    private ByteArrayOutputStream pcmBuffer;
    private volatile boolean asrBusy = false;
    private volatile boolean parakeetDownloading = false;
    private volatile boolean asrImporting = false;
    private volatile int recordGen = 0;
    private volatile boolean parakeetQnnImporting = false;
    private volatile boolean modelPackImporting = false;
    private volatile String asrStateStr = "idle";
    private volatile String intercomSide = null;
    private ModelStore modelStore;
    private AsrController asrController;
    private BroadcastReceiver htpPeerReceiver;

    private final AsrController.Listener asrListener = new AsrController.Listener() {
        @Override
        public void onPartial(String text, String side) {
            emitAsrPartial(text, side);
        }

        @Override
        public void onNotice(String message) {
            if (message != null && !message.isEmpty()) {
                mainHandler.post(() -> toast(message));
            }
        }

        @Override
        public void onBeforeEngineLoad(String engine, long estimatedMb) {
            ensureAdmission(estimatedMb, engine);
        }

        @Override
        public void onStreamResult(String text, String engine, String side, long elapsedMs, long audioMs, int threads) {
            asrBusy = false;
            asrStateStr = "idle";
            try {
                JSONObject o = new JSONObject();
                o.put("type", "asrResult");
                o.put("text", text == null ? "" : text);
                o.put("elapsedMs", elapsedMs);
                o.put("audioMs", audioMs);
                o.put("engine", engine);
                o.put("streamed", true);
                o.put("threads", threads);
                o.put("backend", "parakeet".equals(engine) && asrController != null ? asrController.getParakeetBackend() : "");
                attachVoiceMode(o, side);
                emit(o);
            } catch (Exception ignored) {
            }
        }

        @Override
        public void onStreamError(Throwable error, String side) {
            asrBusy = false;
            asrStateStr = "idle";
            String msg = error == null ? "未知错误" : (error.getMessage() == null ? error.toString() : error.getMessage());
            emitAsrError("语音识别失败：" + msg, side);
            emitAsrState("idle", side);
        }
    };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#0F172A"));
        getWindow().setNavigationBarColor(Color.parseColor("#0F172A"));
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(false);
        }

        handleShareIntent(getIntent());
        installCrashHandler();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0F172A"));
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#F3F6F9"));
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        // 页面仅加载本地 assets；universal access 保留给 127.0.0.1 本地推理请求
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        if (Build.VERSION.SDK_INT >= 33) {
            s.setAlgorithmicDarkeningAllowed(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // 仅调试包开启 WebView 远程调试；release 包关闭，避免本地页面被外部调试
            if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                WebView.setWebContentsDebuggingEnabled(true);
            }
        }
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage msg) {
                Log.d(TAG, "JS " + msg.message() + " @" + msg.lineNumber());
                return true;
            }
        });
        webView.addJavascriptInterface(new Bridge(), "Android");
        root.addView(webView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        serverLog = new File(getFilesDir(), "llama-server.log");
        modelStore = new ModelStore(this);
        asrController = new AsrController(modelStore, asrListener);
        modelStore.ensureModelDir();
        initTts();
        registerHtpPeerReceiver();
        runIo(this::cleanupStaleOcrPhotos);
        webView.loadUrl("file:///android_asset/www/index.html");
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private String appVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void registerHtpPeerReceiver() {
        if (htpPeerReceiver != null) return;
        htpPeerReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) return;
                String action = intent.getAction();
                if ("com.hytrans.vox.action.RELEASE_QNN".equals(action)) {
                    if (asrController != null) asrController.releaseParakeetQnn();
                } else if ("com.hytrans.app.action.STOP_ENGINE".equals(action)) {
                    if (!isVoxVariant() && EngineCapabilities.BACKEND_HEXAGON.equals(activeBackend)) {
                        // stopServerInternal 内部会 waitFor 等待服务退出，放后台线程避免阻塞广播主线程（ANR）
                        runIo(() -> {
                            serverGen.incrementAndGet();
                            stopServerInternal();
                            emitStatus();
                        });
                    }
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction("com.hytrans.vox.action.RELEASE_QNN");
        filter.addAction("com.hytrans.app.action.STOP_ENGINE");
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(htpPeerReceiver, filter, Context.RECEIVER_EXPORTED);
            else registerReceiver(htpPeerReceiver, filter);
        } catch (Throwable ignored) {
            htpPeerReceiver = null;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String text = extractSharedText(intent);
        if (text != null && !text.isEmpty()) {
            sharedText = text;
            try {
                JSONObject o = new JSONObject();
                o.put("type", "sharedText");
                o.put("text", text);
                emit(o);
            } catch (Exception ignored) {
            }
        }
    }

    private void handleShareIntent(Intent intent) {
        String text = extractSharedText(intent);
        if (text != null) sharedText = text;
    }

    private String extractSharedText(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            if ("text/plain".equals(intent.getType())) {
                CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                return cs == null ? null : cs.toString();
            }
            return null;
        }
        if (Intent.ACTION_PROCESS_TEXT.equals(action)) {
            CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            return cs == null ? null : cs.toString();
        }
        return null;
    }

    @Override
    protected void onDestroy() {
        cancelVoiceInternal(false);
        if (htpPeerReceiver != null) {
            try { unregisterReceiver(htpPeerReceiver); } catch (Throwable ignored) {}
            htpPeerReceiver = null;
        }
        if (asrController != null) asrController.release();
        try { OcrEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
        if (pendingOcrCameraUri != null) {
            deleteOcrCameraUri(pendingOcrCameraUri);
            pendingOcrCameraUri = null;
        }
        ioExecutor.shutdownNow();
        serverGen.incrementAndGet();
        stopServerInternal();
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
        }
        releaseWakeLock();
        if (webView != null) {
            try {
                webView.removeJavascriptInterface("Android");
                webView.destroy();
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    private void runIo(Runnable task) {
        try {
            ioExecutor.execute(task);
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 多模型内存准入 / 驱逐 / 预热 ----------------

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        lastTrimLevel = level;
        if (level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            // 极高压力 / 后台清理：释放全部可驱逐 ASR（非录音态）+ OCR + 多余 worker
            runIo(() -> evictEvictable(true));
        } else if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
                || level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                || level == ComponentCallbacks2.TRIM_MEMORY_MODERATE
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            runIo(() -> evictEvictable(false));
        }
    }

    /** 当前可用内存（MB）；读取失败返回 -1。 */
    private long availableMemMb() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.availMem / (1024L * 1024L);
        } catch (Throwable e) {
            return -1;
        }
    }

    
    private volatile String lastPrewarmLang = "";
    /** 最近一次预热结果（诊断用）：如 "asr lang=zh-CN engine=sensevoice result=ok" / "result=skip-mem avail=..."。 */
    private volatile String lastPrewarm = "";

    private String currentRouteEngine() {
        if (asrController == null) return "none";
        String hint = lastPrewarmLang;
        if (hint == null || hint.isEmpty()) hint = asrController.getLangHint();
        return asrController.resolveEngineForLang(hint);
    }

    /** 释放 OCR 引擎并通知前端 loaded 状态；识别中则延迟到识别结束。 */
    private void releaseOcrInternal() {
        synchronized (ocrLock) {
            if (ocrRunning) {
                pendingOcrRelease = true;
                return;
            }
            try { OcrEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
            ocrLoaded = false;
            pendingOcrRelease = false;
        }
        emitOcrReady(true);
    }

    /** 只保留最近使用的 keep 个 VoxNexus worker（vxWorkers 为 accessOrder LRU）。 */
    private void trimVoxWorkers(int keep) {
        int k = Math.max(0, keep);
        List<VxWorker> victims = new ArrayList<>();
        synchronized (vxLock) {
            while (vxWorkers.size() > k) {
                java.util.Iterator<java.util.Map.Entry<String, VxWorker>> it = vxWorkers.entrySet().iterator();
                if (!it.hasNext()) break;
                java.util.Map.Entry<String, VxWorker> e = it.next();
                victims.add(e.getValue());
                it.remove();
            }
        }
        // 锁外销毁：等待该 worker 上在途翻译结束后再关闭，不阻塞其他 worker
        for (VxWorker w : victims) destroyVoxWorker(w);
    }

    private void destroyVoxWorker(VxWorker w) {
        if (w == null) return;
        synchronized (w.lock) {
            w.closed = true;
            try { w.stdin.close(); } catch (Exception ignored) {}
            try { w.process.destroy(); } catch (Exception ignored) {}
        }
        try {
            if (!w.process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)) w.process.destroyForcibly();
        } catch (Exception ignored) {
            try { w.process.destroyForcibly(); } catch (Exception ignored2) {}
        }
    }

    /**
     * 驱逐可驱逐档：OCR → 非当前语种 ASR → 多余 Vox worker；翻译引擎（llama-server / 1 个 vox worker）不动。
     * aggressive=true 时释放全部 ASR（仅空闲态生效，录音/识别中不打断）。
     */
    private void evictEvictable(boolean aggressive) {
        if (ocrLoaded || pendingOcrRelease) releaseOcrInternal();
        boolean asrEvicted = false;
        if (asrController != null && !recording && !asrBusy) {
            if (aggressive) {
                asrController.release();
                asrEvicted = true;
            } else {
                String keep = currentRouteEngine();
                if ("none".equals(keep)) keep = "";
                asrController.releaseExcept(keep);
                asrEvicted = true;
            }
        }
        trimVoxWorkers(1);
        if (asrEvicted) {
            emitAsrReady(true);
            emitParakeetReady(true);
        }
    }

    /**
     * 加载模型前的内存准入：可用内存 < 需求 + 余量时按可驱逐顺序释放，直到满足。
     * 不阻断用户主动加载（驱逐后仍继续），仅避免不必要的双模型同时驻留。
     */
    private void ensureAdmission(long needMb, String keepEngine) {
        if (needMb <= 0 || !MemoryBudget.needEvictBeforeLoad(availableMemMb(), needMb)) return;
        if (ocrLoaded && !"ocr".equals(keepEngine)) {
            releaseOcrInternal();
            if (!MemoryBudget.needEvictBeforeLoad(availableMemMb(), needMb)) return;
        }
        if (asrController != null && !recording && !asrBusy) {
            if (!"sensevoice".equals(keepEngine) && asrController.isSenseLoaded()) {
                asrController.resetSenseVoice();
                if (!MemoryBudget.needEvictBeforeLoad(availableMemMb(), needMb)) return;
            }
            if (!"parakeet".equals(keepEngine) && asrController.isParakeetLoaded()) {
                asrController.resetParakeet();
                if (!MemoryBudget.needEvictBeforeLoad(availableMemMb(), needMb)) return;
            }
        }
        if (MemoryBudget.needEvictBeforeLoad(availableMemMb(), needMb)) trimVoxWorkers(1);
    }

    /** 进入语音/对讲页时的 ASR 预热：按语种独立解析路由，不修改请求路由与 langHint。 */
    private void prewarmAsrInternal(String lang) {
        String langTag = lang == null ? "" : lang.trim().replace('\n', ' ').replace('\r', ' ');
        if (asrController == null) {
            lastPrewarm = "asr lang=" + langTag + " result=skip-no-controller";
            return;
        }
        if (lang != null && !lang.isEmpty()) lastPrewarmLang = lang;
        String engine = asrController.resolveEngineForLang(lang);
        if ("none".equals(engine)) {
            lastPrewarm = "asr lang=" + langTag + " engine=none result=skip-none";
            return;
        }
        if (recording || asrBusy || asrImporting || modelPackImporting || parakeetDownloading) {
            lastPrewarm = "asr lang=" + langTag + " engine=" + engine + " result=skip-busy";
            return;
        }
        if (asrController.isEngineLoaded(engine)) {
            lastPrewarm = "asr lang=" + langTag + " engine=" + engine + " result=skip-loaded";
            return;
        }
        boolean parakeet = "parakeet".equals(engine);
        boolean qnn = parakeet && asrController.willUseQnn();
        String backend = parakeet ? (qnn ? "/qnn" : "/cpu") : "";
        // QNN 首次需要 12–28s 编译 NPU context，且加载前会请求停止 HyTrans Hexagon：不在后台预热
        if (qnn && !modelStore.parakeetQnnContextReady()) {
            lastPrewarm = "asr lang=" + langTag + " engine=" + engine + backend + " result=skip-qnn-first";
            return;
        }
        long need = MemoryBudget.estimateAsrMb(parakeet, qnn);
        long avail = availableMemMb();
        if (!MemoryBudget.canPrewarm(avail, need)) {
            lastPrewarm = "asr lang=" + langTag + " engine=" + engine + backend
                    + " result=skip-mem avail=" + avail + " required=" + (need + MemoryBudget.PREWARM_RESERVE_MB);
            return;
        }
        String err = asrController.prewarmEngine(engine);
        if (err != null && !err.isEmpty()) {
            lastPrewarm = "asr lang=" + langTag + " engine=" + engine + backend + " result=error " + err.replace('\n', ' ');
            return;
        }
        if (recording || asrBusy) {
            lastPrewarm = "asr lang=" + langTag + " engine=" + engine + backend + " result=skip-busy-after";
            return;
        }
        lastPrewarm = "asr lang=" + langTag + " engine=" + engine + backend + " result=ok";
        emitAsrReady(true);
        emitParakeetReady(true);
    }

    /** 进入 OCR 子页时的预热（后台线程调用）。 */
    private void prewarmOcrInternal() {
        if (!ocrViewActive) {
            lastPrewarm = "ocr result=skip-inactive";
            return;
        }
        if (ocrLoaded) {
            lastPrewarm = "ocr result=skip-loaded";
            return;
        }
        if (ocrRunning || ocrDownloading || modelPackImporting || recording || asrBusy) {
            lastPrewarm = "ocr result=skip-busy";
            return;
        }
        if (modelStore == null || !modelStore.ocrReady()) {
            lastPrewarm = "ocr result=skip-not-ready";
            return;
        }
        long avail = availableMemMb();
        if (!MemoryBudget.canPrewarm(avail, MemoryBudget.OCR_MB)) {
            lastPrewarm = "ocr result=skip-mem avail=" + avail + " required=" + (MemoryBudget.OCR_MB + MemoryBudget.PREWARM_RESERVE_MB);
            return;
        }
        String err = ensureOcrLoaded();
        if (err != null && !err.isEmpty()) {
            lastPrewarm = "ocr result=error " + err.replace('\n', ' ');
            return;
        }
        if (!ocrViewActive) {
            // 预热期间用户已离开 OCR 页：立刻释放，避免驻留
            releaseOcrInternal();
            lastPrewarm = "ocr result=released-left";
            return;
        }
        lastPrewarm = "ocr result=ok";
        emitOcrReady(true);
    }

    /** 翻译请求忙碌状态 → 更新 ASR 并发线程预算（仅 CPU 翻译并发时扣核）。 */
    private void updateAsrThreadBudget() {
        if (asrController == null) return;
        boolean vox = isVoxVariant();
        boolean cpuTranslation = vox || !EngineCapabilities.BACKEND_HEXAGON.equals(activeBackend);
        boolean overlap = translationBusy && cpuTranslation;
        int transThreads = vox ? 1 : Math.max(1, activeThreads);
        asrController.setTranslationOverlap(overlap, transThreads);
    }

    private void installCrashHandler() {
        if (crashHandlerInstalled) return;
        crashHandlerInstalled = true;
        final Context appContext = getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                AppLogger.append(new File(appContext.getFilesDir(), "crash.log"),
                        AppLogger.formatCrash(thread, error), 512 * 1024);
            } catch (Throwable ignored) {
            }
            if (previous != null) previous.uncaughtException(thread, error);
            else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }

    private void cleanupStaleOcrPhotos() {
        final long cutoffSec = System.currentTimeMillis() / 1000L - 24L * 3600L;
        List<Uri> stale = new ArrayList<>();
        try (Cursor c = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID},
                MediaStore.Images.Media.RELATIVE_PATH + " LIKE ? AND " + MediaStore.Images.Media.DISPLAY_NAME
                        + " LIKE ? AND " + MediaStore.Images.Media.DATE_ADDED + " < ?",
                new String[]{"Pictures/HyTrans%", "OCR_%", String.valueOf(cutoffSec)}, null)) {
            if (c != null) {
                int idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                while (c.moveToNext()) {
                    stale.add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol)));
                }
            }
        } catch (Throwable ignored) {
        }
        for (Uri uri : stale) deleteOcrCameraUri(uri);
    }

    private final AtomicInteger ttsSeq = new AtomicInteger(0);
    private volatile String ttsEnginePkg = "";

    private void configureTts(TextToSpeech t) {
        if (t == null) return;
        try {
            t.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            t.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String utteranceId) {
                    Log.i(TAG, "TTS onStart " + utteranceId);
                }

                @Override
                public void onDone(String utteranceId) {
                    Log.i(TAG, "TTS onDone " + utteranceId);
                }

                @Override
                public void onError(String utteranceId) {
                    Log.w(TAG, "TTS onError " + utteranceId);
                    if (utteranceId != null && utteranceId.startsWith("hytrans-")) {
                        mainHandler.post(() -> toast("朗读失败：系统语音引擎无法合成语音"));
                    }
                }
            });
        } catch (Exception e) {
            Log.w(TAG, "TTS listener setup failed", e);
        }
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(this, status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                ttsInitFailed = !ttsReady;
                Log.i(TAG, "TTS init status=" + status + " ready=" + ttsReady);
                if (!ttsReady) {
                    toast("系统语音引擎初始化失败，请检查系统“文字转语音”设置");
                    return;
                }
                try {
                    String def = tts.getDefaultEngine();
                    if (def != null) ttsEnginePkg = def;
                } catch (Throwable ignored) {
                }
                configureTts(tts);
                if (pendingSpeakText != null) {
                    String t = pendingSpeakText;
                    String l = pendingSpeakLang;
                    pendingSpeakText = null;
                    pendingSpeakLang = null;
                    speakNow(t, l);
                }
            });
        } catch (Exception e) {
            ttsReady = false;
            ttsInitFailed = true;
            Log.w(TAG, "TTS init failed", e);
            toast("系统语音引擎不可用：" + e.getMessage());
        }
    }

    private static List<String> splitForTts(String text, int max) {
        List<String> parts = new ArrayList<>();
        String s = text == null ? "" : text.trim();
        while (s.length() > max) {
            int cut = -1;
            for (int i = max - 1; i >= max / 2; i--) {
                char c = s.charAt(i);
                if (c == '\n' || c == '。' || c == '！' || c == '？' || c == '.' || c == '!' || c == '?' || c == '；' || c == ';') {
                    cut = i + 1;
                    break;
                }
            }
            if (cut <= 0) cut = max;
            parts.add(s.substring(0, cut).trim());
            s = s.substring(cut).trim();
        }
        if (!s.isEmpty()) parts.add(s);
        return parts;
    }

    private static void addTtsLocale(List<Locale> list, Locale loc) {
        if (loc != null && !list.contains(loc)) list.add(loc);
    }

    private static List<Locale> ttsStrongLocales(String lang) {
        List<Locale> out = new ArrayList<>();
        Locale requested = (lang == null || lang.isEmpty()) ? Locale.getDefault() : Locale.forLanguageTag(lang);
        addTtsLocale(out, requested);
        String language = requested.getLanguage();
        if ("zh".equalsIgnoreCase(language) || "yue".equalsIgnoreCase(language)) {
            addTtsLocale(out, Locale.SIMPLIFIED_CHINESE);
            addTtsLocale(out, Locale.CHINESE);
        } else if ("en".equalsIgnoreCase(language)) {
            addTtsLocale(out, Locale.US);
            addTtsLocale(out, Locale.ENGLISH);
        } else if (language != null && !language.isEmpty()) {
            addTtsLocale(out, new Locale(language));
        }
        return out;
    }

    private static Locale trySetTtsLanguage(TextToSpeech t, List<Locale> candidates, int[] firstResult) {
        if (firstResult != null && firstResult.length > 0) firstResult[0] = TextToSpeech.LANG_NOT_SUPPORTED;
        if (t == null || candidates == null) return null;
        for (int i = 0; i < candidates.size(); i++) {
            Locale c = candidates.get(i);
            int r = t.setLanguage(c);
            if (i == 0 && firstResult != null && firstResult.length > 0) firstResult[0] = r;
            if (r >= TextToSpeech.LANG_AVAILABLE) return c;
        }
        return null;
    }

    private String ttsEngineName() {
        if (ttsEnginePkg != null && !ttsEnginePkg.isEmpty()) return ttsEnginePkg;
        try {
            String e = tts == null ? null : tts.getDefaultEngine();
            return e == null ? "" : e;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private List<String> otherTtsEngines() {
        List<String> out = new ArrayList<>();
        try {
            List<TextToSpeech.EngineInfo> infos = tts == null ? null : tts.getEngines();
            if (infos != null) {
                String cur = ttsEngineName();
                for (TextToSpeech.EngineInfo info : infos) {
                    if (info == null || info.name == null || info.name.isEmpty()) continue;
                    if (info.name.equals(cur)) continue;
                    if (!out.contains(info.name)) out.add(info.name);
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "TTS getEngines failed", e);
        }
        return out;
    }

    private void switchTtsEngine(TextToSpeech candidate, String pkg) {
        TextToSpeech old = tts;
        configureTts(candidate);
        tts = candidate;
        ttsReady = true;
        ttsInitFailed = false;
        ttsEnginePkg = pkg;
        if (old != null && old != candidate) {
            try {
                old.stop();
            } catch (Throwable ignored) {
            }
            try {
                old.shutdown();
            } catch (Throwable ignored) {
            }
        }
        Log.i(TAG, "TTS switched engine=" + pkg);
    }

    private void speakWithLocale(int seq, String text, Locale requested, Locale chosen, int requestedResult) {
        if (seq != ttsSeq.get() || tts == null || !ttsReady) return;
        if (chosen != null && !chosen.equals(requested)) {
            boolean sameFamily = requested.getLanguage() != null
                    && requested.getLanguage().equalsIgnoreCase(chosen.getLanguage());
            if (sameFamily) {
                Log.i(TAG, "TTS language " + requested + " -> family fallback " + chosen);
            } else if (requestedResult == TextToSpeech.LANG_MISSING_DATA) {
                Log.w(TAG, "TTS missing data for " + requested + ", fallback to " + chosen);
            } else {
                Log.w(TAG, "TTS language " + requested + " unavailable, fallback to " + chosen);
            }
        }
        int max = Math.max(500, TextToSpeech.getMaxSpeechInputLength() - 300);
        List<String> parts = splitForTts(text, max);
        if (parts.isEmpty()) return;
        for (int i = 0; i < parts.size(); i++) {
            tts.speak(parts.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, "hytrans-" + i);
        }
        Log.i(TAG, "TTS speak requested lang=" + requested.toLanguageTag() + " chosen=" + chosen.toLanguageTag()
                + " engine=" + ttsEngineName() + " parts=" + parts.size() + " chars=" + text.length());
    }

    private void tryOtherEngines(int seq, String text, String lang, Locale requested, List<Locale> candidates,
                                 List<String> engines, int index, int firstResult, boolean allowWeakFallback) {
        if (seq != ttsSeq.get()) return;
        if (engines == null || index >= engines.size()) {
            if (!allowWeakFallback) {
                speakWithWeakFallback(seq, text, lang, requested, candidates, firstResult);
            } else {
                Log.w(TAG, "TTS language unavailable on all engines: requested=" + requested);
                toast("无法朗读：当前没有可用的系统语音引擎");
            }
            return;
        }
        final String pkg = engines.get(index);
        final TextToSpeech[] holder = new TextToSpeech[1];
        try {
            holder[0] = new TextToSpeech(this, status -> mainHandler.post(() -> {
                TextToSpeech candidate = holder[0];
                if (seq != ttsSeq.get()) {
                    safeShutdownTts(candidate);
                    return;
                }
                if (status != TextToSpeech.SUCCESS || candidate == null) {
                    safeShutdownTts(candidate);
                    tryOtherEngines(seq, text, lang, requested, candidates, engines, index + 1, firstResult, allowWeakFallback);
                    return;
                }
                int[] first = new int[]{TextToSpeech.LANG_NOT_SUPPORTED};
                Locale chosen = trySetTtsLanguage(candidate, candidates, first);
                if (chosen == null) {
                    safeShutdownTts(candidate);
                    tryOtherEngines(seq, text, lang, requested, candidates, engines, index + 1, firstResult, allowWeakFallback);
                    return;
                }
                switchTtsEngine(candidate, pkg);
                speakWithLocale(seq, text, requested, chosen, requFlags(firstResult, first[0]));
            }), pkg);
        } catch (Throwable e) {
            Log.w(TAG, "TTS bind other engine failed: " + pkg, e);
            safeShutdownTts(holder[0]);
            tryOtherEngines(seq, text, lang, requested, candidates, engines, index + 1, firstResult, allowWeakFallback);
        }
    }

    private static int requFlags(int original, int fallback) {
        if (original == TextToSpeech.LANG_NOT_SUPPORTED && fallback == TextToSpeech.LANG_MISSING_DATA) {
            return TextToSpeech.LANG_MISSING_DATA;
        }
        return original;
    }

    private void speakWithWeakFallback(int seq, String text, String lang, Locale requested,
                                       List<Locale> strong, int requestedResult) {
        if (seq != ttsSeq.get()) return;
        List<Locale> weak = new ArrayList<>(strong);
        addTtsLocale(weak, Locale.getDefault());
        Locale chosen = trySetTtsLanguage(tts, weak, null);
        if (chosen != null) {
            speakWithLocale(seq, text, requested, chosen, requestedResult);
            return;
        }
        List<String> engines = otherTtsEngines();
        if (!engines.isEmpty()) {
            tryOtherEngines(seq, text, lang, requested, weak, engines, 0, requestedResult, true);
            return;
        }
        Log.w(TAG, "TTS language unavailable on all engines: requested=" + requested + " engine=" + ttsEngineName());
        toast("无法朗读：当前没有可用的系统语音引擎");
    }

    private static void safeShutdownTts(TextToSpeech t) {
        if (t == null) return;
        try {
            t.shutdown();
        } catch (Throwable ignored) {
        }
    }

    private void speakNow(String text, String lang) {
        if (tts == null || !ttsReady) {
            if (ttsInitFailed) toast("系统语音引擎不可用，无法朗读");
            return;
        }
        final int seq = ttsSeq.incrementAndGet();
        try {
            Locale requested = (lang == null || lang.isEmpty()) ? Locale.getDefault() : Locale.forLanguageTag(lang);
            List<Locale> strong = ttsStrongLocales(lang);
            int[] first = new int[]{TextToSpeech.LANG_NOT_SUPPORTED};
            Locale chosen = trySetTtsLanguage(tts, strong, first);
            if (chosen != null) {
                speakWithLocale(seq, text, requested, chosen, first[0]);
                return;
            }
            Log.w(TAG, "TTS current engine " + ttsEngineName() + " cannot set requested language "
                    + requested + "/" + strong + "; trying other engines");
            List<String> engines = otherTtsEngines();
            if (!engines.isEmpty()) {
                tryOtherEngines(seq, text, lang, requested, strong, engines, 0, first[0], false);
                return;
            }
            speakWithWeakFallback(seq, text, lang, requested, strong, first[0]);
        } catch (Exception e) {
            Log.w(TAG, "speak failed", e);
            toast("朗读失败：" + e.getMessage());
        }
    }

    private void emit(JSONObject o) {
        if (webView == null) return;
        final String js = "window.onNativeEvent && window.onNativeEvent(" + o.toString() + ");";
        runOnUiThread(() -> {
            try {
                webView.evaluateJavascript(js, null);
            } catch (Exception ignored) {
            }
        });
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = c.getString(idx);
                    if (n != null && !n.isEmpty()) return n;
                }
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "model.gguf" : last;
    }

    private long querySize(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx);
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private JSONObject statusJson() {
        JSONObject o = new JSONObject();
        try {
            Process p = serverProcess;
            o.put("status", serverState);
            o.put("backend", activeBackend);
            o.put("port", serverPort);
            o.put("error", serverError);
            o.put("model", activeModelPath);
            o.put("threads", activeThreads);
            o.put("ctx", activeCtx);
            o.put("alive", p != null && p.isAlive());
            o.put("pid", p == null ? -1 : 0);
            o.put("log", serverLog == null ? "" : serverLog.getAbsolutePath());
        } catch (Exception ignored) {
        }
        return o;
    }

    private void emitStatus() {
        try {
            JSONObject e = new JSONObject();
            e.put("type", "serverStatus");
            e.put("data", statusJson());
            emit(e);
        } catch (Exception ignored) {
        }
    }

    private int pickPort() {
        try (ServerSocket ss = new ServerSocket(0)) {
            ss.setReuseAddress(true);
            return ss.getLocalPort();
        } catch (Exception e) {
            return 18081;
        }
    }

    private boolean health(int port) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL("http://127.0.0.1:" + port + "/health");
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(500);
            conn.setReadTimeout(800);
            int code = conn.getResponseCode();
            return code == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String tailLogText(File f, int max) {
        if (f == null || !f.isFile()) return "";
        try (FileInputStream in = new FileInputStream(f)) {
            long len = in.getChannel().size();
            long skip = Math.max(0, len - max);
            in.skip(skip);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8").trim();
        } catch (Exception e) {
            return "";
        }
    }

    private String tailLog(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            long len = in.getChannel().size();
            long skip = Math.max(0, len - 600);
            in.skip(skip);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            String s = bos.toString("UTF-8").trim();
            return s.length() > 500 ? s.substring(s.length() - 500) : s;
        } catch (Exception e) {
            return "";
        }
    }

    private void stopServerInternal() {
        translationBusy = false;
        updateAsrThreadBudget();
        stopVoxWorkers();
        Process p = serverProcess;
        serverProcess = null;
        serverState = "stopped";
        serverPort = 0;
        serverError = "";
        activeModelPath = "";
        if (p != null) {
            try {
                p.destroy();
                if (!p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly();
            } catch (Exception e) {
                try {
                    p.destroyForcibly();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private VxWorker startVoxWorker(String src, String tgt) throws Exception {
        String libDir = getApplicationInfo().nativeLibraryDir;
        File bin = new File(libDir, "libvoxnexus_cli.so");
        if (!bin.isFile()) throw new IOException("内置 VoxNexus 引擎缺失");
        String model = activeModelPath;
        if (model == null || model.isEmpty() || !new File(model).isFile()) {
            throw new IOException("未选择 VoxNexus 模型文件");
        }
        ProcessBuilder pb = new ProcessBuilder(bin.getAbsolutePath(), "-m", model, "-s", src, "-t", tgt,
                "--max-input-tokens", "512", "--max-output-tokens", "512");
        pb.environment().put("LD_LIBRARY_PATH", libDir);
        pb.environment().put("GGML_BACKEND_PATH", libDir);
        Process p = pb.start();
        final VxWorker w = new VxWorker();
        w.process = p;
        w.stdin = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
        w.stdout = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        final InputStream errStream = p.getErrorStream();
        Thread et = new Thread(() -> {
            File voxLogFile = new File(getFilesDir(), "voxnexus.log");
            try {
                if (voxLogFile.length() > 2L * 1024 * 1024) voxLogFile.delete();
            } catch (Exception ignored) {
            }
            try (BufferedReader er = new BufferedReader(new InputStreamReader(errStream, StandardCharsets.UTF_8));
                 FileOutputStream fos = new FileOutputStream(voxLogFile, true)) {
                String line;
                while ((line = er.readLine()) != null) {
                    if (line.contains("error")) w.lastError = line;
                    fos.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
            } catch (Exception ignored) {
            }
        }, "vox-err");
        et.setDaemon(true);
        et.start();
        return w;
    }

    private void stopVoxWorkers() {
        List<VxWorker> victims;
        synchronized (vxLock) {
            victims = new ArrayList<>(vxWorkers.values());
            vxWorkers.clear();
        }
        for (VxWorker w : victims) destroyVoxWorker(w);
    }

    /** 取/建对应语言对的 worker；超限时按 LRU 移出映射并在锁外销毁被驱逐者。 */
    private VxWorker acquireVoxWorker(String key, String src, String tgt) throws Exception {
        List<VxWorker> victims = new ArrayList<>();
        VxWorker w;
        synchronized (vxLock) {
            w = vxWorkers.get(key);
            if (w != null && !w.process.isAlive()) {
                vxWorkers.remove(key);
                victims.add(w);
                w = null;
            }
            if (w == null) {
                while (vxWorkers.size() >= 4) {
                    Iterator<Map.Entry<String, VxWorker>> it = vxWorkers.entrySet().iterator();
                    if (!it.hasNext()) break;
                    Map.Entry<String, VxWorker> e = it.next();
                    victims.add(e.getValue());
                    it.remove();
                }
                w = startVoxWorker(src, tgt);
                vxWorkers.put(key, w);
            }
        }
        for (VxWorker v : victims) destroyVoxWorker(v);
        return w;
    }

    private String voxTranslateInternal(String text, String src, String tgt) {
        JSONObject o = new JSONObject();
        try {
            String line = text == null ? "" : text.replace('\r', ' ').replace('\n', ' ').trim();
            if (line.isEmpty()) {
                o.put("ok", true);
                o.put("text", "");
                return o.toString();
            }
            String key = src + "->" + tgt;
            // 不在全局 vxLock 内做进程 I/O：仅按 worker 加锁串行化，避免单个慢请求阻塞其他语言对与内存裁剪
            for (int attempt = 0; attempt < 2; attempt++) {
                VxWorker w = acquireVoxWorker(key, src, tgt);
                synchronized (w.lock) {
                    if (w.closed) continue;
                    try {
                        w.lastError = "";
                        w.stdin.write(line);
                        w.stdin.write('\n');
                        w.stdin.flush();
                        String out = w.stdout.readLine();
                        if (out == null || (out.isEmpty() && !line.isEmpty())) {
                            Thread.sleep(80);
                            String err = w.lastError == null ? "" : w.lastError;
                            w.closed = true;
                            synchronized (vxLock) { vxWorkers.remove(key, w); }
                            try { w.stdin.close(); } catch (Exception ignored) {}
                            try { w.process.destroyForcibly(); } catch (Exception ignored) {}
                            o.put("ok", false);
                            o.put("error", err.isEmpty() ? (out == null ? "VoxNexus 引擎已退出" : "VoxNexus 翻译失败") : err);
                            return o.toString();
                        }
                        o.put("ok", true);
                        o.put("text", out);
                        return o.toString();
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        o.put("ok", false);
                        o.put("error", "VoxNexus 翻译被中断");
                        return o.toString();
                    }
                }
            }
            o.put("ok", false);
            o.put("error", "VoxNexus 引擎正在重启，请重试");
            return o.toString();
        } catch (Exception e) {
            try {
                o.put("ok", false);
                o.put("error", String.valueOf(e));
            } catch (Exception ignored) {
            }
            return o.toString();
        }
    }

    // ---------------- Speech recognition (SenseVoice / sherpa-onnx) ----------------

    private JSONObject asrJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("ready", modelStore.asrReady());
            o.put("loaded", asrController != null && asrController.isSenseLoaded());
            o.put("state", asrStateStr);
            o.put("recording", recording);
            o.put("busy", asrBusy);
            o.put("modelSize", modelStore.asrModelFile().length());
            o.put("modelName", ASR_MODEL_NAME);
        } catch (Exception ignored) {
        }
        return o;
    }

    private JSONObject parakeetJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("ready", modelStore.parakeetAvailable());
            o.put("cpuReady", modelStore.parakeetReady());
            o.put("loaded", asrController != null && asrController.isParakeetLoaded());
            o.put("size", modelStore.parakeetModelFile().length());
            o.put("name", PARAKEET_MODEL_NAME);
            o.put("qnnSupported", modelStore.parakeetQnnSupported());
            o.put("qnnReady", modelStore.parakeetQnnReady());
            o.put("qnnSize", modelStore.parakeetQnnSize());
            o.put("qnnContextReady", modelStore.parakeetQnnContextReady());
            o.put("qnnReason", modelStore.parakeetQnnSupportReason());
            o.put("qnnLoaded", asrController != null && asrController.isParakeetQnnActive());
            o.put("backend", asrController != null ? asrController.getParakeetBackend() : "");
        } catch (Exception ignored) {
        }
        return o;
    }

    private void emitParakeetReady() {
        emitParakeetReady(false);
    }

    private void emitParakeetReady(boolean silent) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "parakeetReady");
            if (silent) o.put("silent", true);
            o.put("status", parakeetJson());
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitParakeetError(String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "parakeetError");
            o.put("error", msg == null ? "外语语音模型处理失败" : msg);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitAsrPartial(String text, String side) {
        if (text == null || text.isEmpty()) return;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "asrPartial");
            o.put("text", text);
            attachVoiceMode(o, side);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void attachVoiceMode(JSONObject o, String side) {
        if (side == null) return;
        try {
            o.put("mode", "intercom");
            o.put("side", side);
        } catch (Exception ignored) {
        }
    }

    private void emitAsrState(String state) {
        emitAsrState(state, intercomSide);
    }

    private void emitAsrState(String state, String side) {
        asrStateStr = state;
        try {
            JSONObject o = new JSONObject();
            o.put("type", "asrState");
            o.put("state", state);
            attachVoiceMode(o, side);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitAsrError(String msg) {
        emitAsrError(msg, intercomSide);
    }

    private void emitAsrError(String msg, String side) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "asrError");
            o.put("error", msg == null ? "语音识别失败" : msg);
            attachVoiceMode(o, side);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitAsrReady() {
        emitAsrReady(false);
    }

    private void emitAsrReady(boolean silent) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "asrReady");
            if (silent) o.put("silent", true);
            o.put("status", asrJson());
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void startVoiceInputOnMain() {
        if (recording) return;
        if (asrBusy) {
            emitAsrError("正在识别上一句语音，请稍候");
            return;
        }
        if (asrController == null || !asrController.prepareRoute()) {
            String ic = intercomSide;
            intercomSide = null;
            emitAsrError("语音模型尚未就绪，请先到设置页下载或导入语音模型", ic);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            emitAsrState("requesting");
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
            return;
        }
        beginRecording();
    }

    private void beginRecording() {
        if (recording) return;
        if (asrController == null || !asrController.prepareRoute()) {
            String ic = intercomSide;
            intercomSide = null;
            emitAsrError("语音模型尚未就绪，请先到设置页下载或导入语音模型", ic);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            String ic = intercomSide;
            intercomSide = null;
            emitAsrError("未获得麦克风权限", ic);
            return;
        }
        if (asrImporting || modelPackImporting) {
            String ic = intercomSide;
            intercomSide = null;
            emitAsrError("正在处理语音模型，请稍候再试", ic);
            return;
        }
        try {
            int minBuf = AudioRecord.getMinBufferSize(ASR_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf * 2, 3200);
            audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, ASR_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                try {
                    audioRecord.release();
                } catch (Exception ignored) {
                }
                audioRecord = null;
                String ic = intercomSide;
                intercomSide = null;
                emitAsrError("麦克风初始化失败", ic);
                return;
            }
            pcmBuffer = new ByteArrayOutputStream(ASR_SAMPLE_RATE * 2 * 30);
            asrController.startStream(intercomSide);
            recording = true;
            recordStartedAt = System.currentTimeMillis();
            asrStateStr = "recording";
            audioRecord.startRecording();
            // 捕获本轮录音的局部引用与代次：即使旧线程在 stop() 后滞留，也不会读新录音或写到新缓冲
            final AudioRecord rec = audioRecord;
            final ByteArrayOutputStream recBuf = pcmBuffer;
            final String recSide = intercomSide;
            final int gen = ++recordGen;
            recordThread = new Thread(() -> {
                byte[] buf = new byte[3200];
                int total = 0;
                boolean speech = false;
                int silenceFrames = 0;
                while (recording && gen == recordGen && total < ASR_SAMPLE_RATE * 2 * 60) {
                    int n;
                    try {
                        n = rec.read(buf, 0, buf.length);
                    } catch (Exception ex) {
                        break;
                    }
                    if (n <= 0) continue;
                    if (gen != recordGen) break;
                    double rms = 0;
                    if (gen == recordGen && asrController.hasActiveStream()) {
                        double sum = 0;
                        int cnt = n / 2;
                        for (int i = 0; i + 1 < n; i += 2) {
                            short sv = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
                            sum += (double) sv * sv;
                        }
                        rms = cnt > 0 ? Math.sqrt(sum / cnt) : 0;
                    }
                    synchronized (recBuf) {
                        recBuf.write(buf, 0, n);
                        total += n;
                        if (gen == recordGen && asrController.hasActiveStream()) {
                            asrController.processFrame(recBuf, total, rms);
                        }
                    }
                    if (recSide != null) {
                        if (rms > 450.0) {
                            speech = true;
                            silenceFrames = 0;
                        } else if (speech) {
                            silenceFrames++;
                        }
                        // 对讲模式：说完停顿约 1.1 秒自动结束；单句最长 20 秒
                        if ((speech && silenceFrames >= 11) || total >= ASR_SAMPLE_RATE * 2 * 20) {
                            mainHandler.post(() -> {
                                if (recording && gen == recordGen) stopVoiceInputInternal();
                            });
                            break;
                        }
                    }
                    if (total >= ASR_SAMPLE_RATE * 2 * 60) {
                        mainHandler.post(() -> {
                            if (recording && gen == recordGen) stopVoiceInputInternal();
                        });
                        break;
                    }
                }
            }, "hytrans-rec");
            recordThread.start();
            emitAsrState("recording");
        } catch (Exception e) {
            if (asrController != null) asrController.cancelStream();
            recording = false;
            releaseAudioRecord();
            String ic = intercomSide;
            intercomSide = null;
            emitAsrError("录音启动失败：" + e.getMessage(), ic);
        }
    }

    private void releaseAudioRecord() {
        try {
            if (audioRecord != null) {
                try {
                    audioRecord.stop();
                } catch (Exception ignored) {
                }
                try {
                    audioRecord.release();
                } catch (Exception ignored) {
                }
                audioRecord = null;
            }
            if (recordThread != null) {
                try {
                    recordThread.join(600);
                } catch (Exception ignored) {
                }
                recordThread = null;
            }
        } catch (Exception ignored) {
        }
    }

    private void stopVoiceInputInternal() {
        if (!recording) {
            emitAsrState(asrBusy ? "processing" : "idle");
            return;
        }
        recording = false;
        releaseAudioRecord();
        byte[] pcm;
        boolean streaming;
        int tailStart;
        synchronized (pcmBuffer) {
            pcm = pcmBuffer.toByteArray();
            streaming = asrController.hasActiveStream();
            tailStart = streaming ? asrController.streamCutBytes(pcm.length) : pcm.length;
        }
        long durMs = System.currentTimeMillis() - recordStartedAt;
        final String icSide = intercomSide;
        intercomSide = null;
        if (pcm.length < ASR_SAMPLE_RATE / 2) {
            if (asrController != null) asrController.cancelStream();
            asrStateStr = "idle";
            emitAsrError("录音时间太短，请说话后再停止", icSide);
            emitAsrState("idle", icSide);
            return;
        }
        asrBusy = true;
        asrStateStr = "processing";
        emitAsrState("processing", icSide);
        if (streaming) {
            asrController.finishStream(pcm, tailStart, durMs, System.currentTimeMillis());
            return;
        }
        final byte[] audio = pcm;
        runIo(() -> recognizePcm(audio, durMs, icSide));
    }

    private void recognizePcm(byte[] pcm, long durMs, String icSide) {
        String engine = asrController.getRequestEngine();
        String lang = asrController.getRequestLang();
        try {
            float[] samples = AsrController.pcmToSamples(pcm);
            if (!asrController.isEngineLoaded(engine) || asrController.needsThreadReload(engine)) {
                asrStateStr = "loading";
                emitAsrState("loading", icSide);
                String err = asrController.ensureEngineLoaded(engine);
                if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
                asrStateStr = "processing";
                emitAsrState("processing", icSide);
            }
            long t0 = System.currentTimeMillis();
            String text = asrController.recognizeLoaded(engine, samples, lang);
            long elapsed = System.currentTimeMillis() - t0;
            asrBusy = false;
            asrStateStr = "idle";
            JSONObject o = new JSONObject();
            o.put("type", "asrResult");
            o.put("text", text == null ? "" : text.trim());
            o.put("elapsedMs", elapsed);
            o.put("audioMs", durMs);
            o.put("engine", engine);
            o.put("streamed", false);
            o.put("threads", asrController.threadsFor(engine));
            o.put("backend", "parakeet".equals(engine) ? asrController.getParakeetBackend() : "");
            attachVoiceMode(o, icSide);
            emit(o);
        } catch (Throwable e) {
            asrBusy = false;
            asrStateStr = "idle";
            emitAsrError("语音识别失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()), icSide);
            emitAsrState("idle", icSide);
        }
    }

    private void cancelVoiceInternal(boolean emitEvent) {
        recording = false;
        if (asrController != null) asrController.cancelStream();
        releaseAudioRecord();
        asrBusy = false;
        asrStateStr = "idle";
        intercomSide = null;
        if (emitEvent) emitAsrState("idle");
    }

    private void importAsrFiles(List<Uri> uris) {
        if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting) {
            emitAsrError("正在处理语音或模型，请稍候");
            return;
        }
        asrImporting = true;
        try {
            boolean any = false;
            for (Uri uri : uris) {
                String display = queryDisplayName(uri);
                String lower = display.toLowerCase(Locale.ROOT);
                String targetName;
                if (lower.contains("token")) targetName = "tokens.txt";
                else if (lower.endsWith(".onnx")) targetName = ASR_MODEL_NAME;
                else continue;
                long total = querySize(uri);
                File tmp = new File(modelStore.asrDir(), targetName + ".part");
                File dst = new File(modelStore.asrDir(), targetName);
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("无法读取 " + display);
                    byte[] buf = new byte[1024 * 1024];
                    long copied = 0;
                    int len;
                    long lastEmit = 0;
                    int lastPct = -1;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        copied += len;
                        long now = System.currentTimeMillis();
                        if (now - lastEmit > 150) {
                            lastEmit = now;
                            int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                            if (pct != lastPct) {
                                lastPct = pct;
                                JSONObject o = new JSONObject();
                                o.put("type", "asrProgress");
                                o.put("stage", "import");
                                o.put("name", display);
                                o.put("progress", pct);
                                o.put("copied", copied);
                                o.put("total", total);
                                emit(o);
                            }
                        }
                    }
                }
                String expectedSha = ASR_MODEL_NAME.equals(targetName) ? ASR_MODEL_SHA : ASR_TOKENS_SHA;
                if (!ModelStore.sha256Matches(tmp, expectedSha)) {
                    try { tmp.delete(); } catch (Exception ignored) {}
                    throw new IOException("文件校验失败（SHA-256 不匹配）：" + display);
                }
                if (dst.exists()) dst.delete();
                if (!tmp.renameTo(dst)) {
                    try { tmp.delete(); } catch (Exception ignored) {}
                    throw new IOException("保存失败：" + targetName);
                }
                any = true;
                if (ASR_MODEL_NAME.equals(targetName)) {
                    if (asrController != null) asrController.resetSenseVoice();
                }
            }
            if (!any) {
                emitAsrError("请选择 model.int8.onnx 与 tokens.txt 两个文件");
                return;
            }
            if (!modelStore.asrReady()) {
                emitAsrError("语音模型不完整：需要同时导入 model.int8.onnx 和 tokens.txt（可多选）");
                return;
            }
            emitAsrReady();
        } catch (Exception e) {
            emitAsrError("导入语音模型失败：" + e.getMessage());
        } finally {
            asrImporting = false;
        }
    }

    private void importParakeetUri(Uri uri) {
        if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting) {
            emitParakeetError("正在处理语音或模型，请稍候");
            return;
        }
        asrImporting = true;
        File tmp = null;
        try {
            String display = queryDisplayName(uri);
            String lower = display.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".gguf")) {
                emitParakeetError("请选择 Parakeet GGUF 模型文件（.gguf）");
                return;
            }
            long total = querySize(uri);
            File dir = modelStore.parakeetDir();
            tmp = new File(dir, PARAKEET_MODEL_NAME + ".part");
            File dst = modelStore.parakeetModelFile();
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new IOException("无法读取 " + display);
                byte[] buf = new byte[1024 * 1024];
                long copied = 0;
                int len;
                long lastEmit = 0;
                int lastPct = -1;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                    copied += len;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit > 180) {
                        lastEmit = now;
                        int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                        if (pct != lastPct) {
                            lastPct = pct;
                            JSONObject o = new JSONObject();
                            o.put("type", "parakeetProgress");
                            o.put("stage", "import");
                            o.put("name", display);
                            o.put("progress", pct);
                            o.put("copied", copied);
                            o.put("total", total);
                            emit(o);
                        }
                    }
                }
            }
            if (tmp.length() < PARAKEET_MIN_SIZE || !modelStore.isGgufFile(tmp)) {
                emitParakeetError("模型文件无效：需要 Parakeet TDT 0.6B v3 Q4_K_M GGUF（约 463 MB）");
                return;
            }
            if (!ModelStore.sha256Matches(tmp, PARAKEET_SHA)) {
                emitParakeetError("模型文件校验失败（SHA-256 不匹配）");
                return;
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("保存失败：" + PARAKEET_MODEL_NAME);
            if (asrController != null) asrController.resetParakeet();
            emitParakeetReady();
        } catch (Exception e) {
            emitParakeetError("导入外语语音模型失败：" + e.getMessage());
        } finally {
            asrImporting = false;
            if (tmp != null && tmp.exists()) tmp.delete();
        }
    }

    private void downloadParakeetFile(String url, File dst, String displayName, long expectedSize) throws Exception {
        HttpURLConnection conn = null;
        File tmp = new File(dst.getAbsolutePath() + ".part");
        boolean ok = false;
        try {
            URL u = new URL(url);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(20_000);
            conn.setReadTimeout(60_000);
            conn.setRequestProperty("User-Agent", "HyTrans/" + appVersionName() + " Android");
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLengthLong();
            if (total <= 0) total = expectedSize;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[128 * 1024];
                long copied = 0;
                int len;
                long lastEmit = 0;
                int lastPct = -1;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                    copied += len;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit > 180) {
                        lastEmit = now;
                        int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                        if (pct != lastPct) {
                            lastPct = pct;
                            JSONObject o = new JSONObject();
                            o.put("type", "parakeetProgress");
                            o.put("stage", "download");
                            o.put("name", displayName);
                            o.put("progress", pct);
                            o.put("copied", copied);
                            o.put("total", total);
                            emit(o);
                        }
                    }
                }
            }
            if (tmp.length() < PARAKEET_MIN_SIZE || !modelStore.isGgufFile(tmp)) {
                throw new IOException("下载文件无效");
            }
            if (!ModelStore.sha256Matches(tmp, PARAKEET_SHA)) {
                throw new IOException("下载文件校验失败（SHA-256 不匹配）");
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("保存失败：" + displayName);
            ok = true;
        } finally {
            if (conn != null) conn.disconnect();
            if (!ok && tmp.exists()) tmp.delete();
        }
    }

    private String parakeetQnnTargetName(String display) {
        String l = display == null ? "" : display.toLowerCase(Locale.ROOT);
        if (l.endsWith(".so")) {
            if (l.contains("encoder")) return ModelStore.PARAKEET_QNN_ENCODER_NAME;
            if (l.contains("decoder")) return ModelStore.PARAKEET_QNN_DECODER_NAME;
            if (l.contains("joiner")) return ModelStore.PARAKEET_QNN_JOINER_NAME;
        }
        if (l.endsWith(".txt") || l.contains("tokens")) return ModelStore.PARAKEET_QNN_TOKENS_NAME;
        return null;
    }

    private void deleteParakeetQnnContext(File dir) {
        for (String name : new String[]{"encoder.bin", "decoder.bin", "joiner.bin"}) {
            File f = new File(dir, name);
            if (f.exists()) f.delete();
        }
    }

    private void importParakeetQnnFiles(List<Uri> uris) {
        if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting) {
            emitParakeetError("正在处理语音或模型，请稍候");
            return;
        }
        asrImporting = true;
        parakeetQnnImporting = true;
        try {
            File dir = modelStore.parakeetQnnDir();
            long incoming = 0;
            int matched = 0;
            for (Uri uri : uris) {
                String display = queryDisplayName(uri);
                if (parakeetQnnTargetName(display) == null) continue;
                matched++;
                long sz = querySize(uri);
                if (sz > 0) incoming += sz;
            }
            if (matched == 0) {
                emitParakeetError("请选择 QNN 模型文件：libencoder.so、libdecoder.so、libjoiner.so、tokens.txt（可多选）");
                return;
            }
            long reserve = modelStore.parakeetQnnContextReady() ? 16_000_000L : 650_000_000L;
            long required = incoming + reserve;
            long usable = dir.getUsableSpace();
            if (usable > 0 && usable < required) {
                emitParakeetError("内部存储空间不足：QNN 模型与首次缓存约需 " + (required / 1_000_000L) + " MB，当前可用 " + (usable / 1_000_000L) + " MB，请先清理空间");
                return;
            }
            boolean any = false;
            for (Uri uri : uris) {
                String display = queryDisplayName(uri);
                String targetName = parakeetQnnTargetName(display);
                if (targetName == null) continue;
                long total = querySize(uri);
                File tmp = new File(dir, targetName + ".part");
                File dst = new File(dir, targetName);
                boolean copiedOk = false;
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("无法读取 " + display);
                    byte[] buf = new byte[1024 * 1024];
                    long copied = 0;
                    int len;
                    long lastEmit = 0;
                    int lastPct = -1;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        copied += len;
                        long now = System.currentTimeMillis();
                        if (now - lastEmit > 180) {
                            lastEmit = now;
                            int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                            if (pct != lastPct) {
                                lastPct = pct;
                                JSONObject o = new JSONObject();
                                o.put("type", "parakeetProgress");
                                o.put("stage", "import");
                                o.put("name", display);
                                o.put("progress", pct);
                                o.put("copied", copied);
                                o.put("total", total);
                                emit(o);
                            }
                        }
                    }
                    copiedOk = true;
                } catch (Exception e) {
                    if (tmp.exists()) tmp.delete();
                    throw e;
                }
                if (!copiedOk || tmp.length() < 1024) {
                    if (tmp.exists()) tmp.delete();
                    throw new IOException("文件无效：" + display);
                }
                if (targetName.endsWith(".so") && !modelStore.isElfFile(tmp)) {
                    tmp.delete();
                    throw new IOException("不是有效的 QNN 模型库：" + display);
                }
                if (dst.exists()) dst.delete();
                if (!tmp.renameTo(dst)) {
                    if (tmp.exists()) tmp.delete();
                    throw new IOException("保存失败：" + targetName);
                }
                any = true;
            }
            if (!any) {
                emitParakeetError("请选择 QNN 模型文件：libencoder.so、libdecoder.so、libjoiner.so、tokens.txt（可多选）");
                return;
            }
            if (!modelStore.parakeetQnnReady()) {
                emitParakeetError("QNN 模型不完整：需要 libencoder.so、libdecoder.so、libjoiner.so、tokens.txt（可多选）");
                return;
            }
            deleteParakeetQnnContext(dir);
            if (asrController != null) asrController.resetParakeet();
            parakeetQnnImporting = false;
            emitParakeetReady();
        } catch (Exception e) {
            emitParakeetError("导入 Parakeet QNN 模型失败：" + e.getMessage());
        } finally {
            asrImporting = false;
            parakeetQnnImporting = false;
        }
    }

    private void downloadParakeetInternal() {
        if (parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting) {
            emitParakeetError("正在处理语音模型，请稍候");
            return;
        }
        if (recording || asrBusy) {
            emitParakeetError("正在处理语音，请稍候");
            return;
        }
        parakeetDownloading = true;
        boolean ok = false;
        try {
            downloadParakeetFile(PARAKEET_MODEL_URL, modelStore.parakeetModelFile(), PARAKEET_MODEL_NAME, PARAKEET_MODEL_SIZE);
            if (asrController != null) asrController.resetParakeet();
            ok = true;
        } catch (Exception e) {
            emitParakeetError("外语语音模型下载失败：" + e.getMessage());
        } finally {
            parakeetDownloading = false;
        }
        if (ok) emitParakeetReady();
    }

    private void downloadAsrFile(String url, File dst, String displayName, long expectedSize) throws Exception {
        HttpURLConnection conn = null;
        File tmp = new File(dst.getAbsolutePath() + ".part");
        boolean ok = false;
        try {
            URL u = new URL(url);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(20_000);
            conn.setReadTimeout(60_000);
            conn.setRequestProperty("User-Agent", "HyTrans/" + appVersionName() + " Android");
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLengthLong();
            if (total <= 0) total = expectedSize;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[128 * 1024];
                long copied = 0;
                int len;
                long lastEmit = 0;
                int lastPct = -1;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                    copied += len;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit > 180) {
                        lastEmit = now;
                        int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                        if (pct != lastPct) {
                            lastPct = pct;
                            JSONObject o = new JSONObject();
                            o.put("type", "asrProgress");
                            o.put("stage", "download");
                            o.put("name", displayName);
                            o.put("progress", pct);
                            o.put("copied", copied);
                            o.put("total", total);
                            emit(o);
                        }
                    }
                }
            }
            String expectedSha = dst.getName().endsWith("tokens.txt") ? ASR_TOKENS_SHA : ASR_MODEL_SHA;
            if (!ModelStore.sha256Matches(tmp, expectedSha)) throw new IOException("下载文件校验失败（SHA-256 不匹配）");
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("保存失败：" + displayName);
            ok = true;
        } finally {
            if (conn != null) conn.disconnect();
            if (!ok && tmp.exists()) tmp.delete();
        }
    }

    private void downloadAsrInternal() {
        if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting) {
            emitAsrError("正在处理语音或模型，请稍候");
            return;
        }
        asrBusy = true;
        boolean ok = false;
        try {
            downloadAsrFile(ASR_MODEL_URL, modelStore.asrModelFile(), ASR_MODEL_NAME, 239_233_841L);
            downloadAsrFile(ASR_TOKENS_URL, modelStore.asrTokensFile(), "tokens.txt", 315_894L);
            if (asrController != null) asrController.resetSenseVoice();
            ok = true;
        } catch (Exception e) {
            emitAsrError("语音模型下载失败：" + e.getMessage());
        } finally {
            asrBusy = false;
        }
        if (ok) emitAsrReady();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                beginRecording();
            } else {
                String ic = intercomSide;
                intercomSide = null;
                asrStateStr = "idle";
                emitAsrError("未授予麦克风权限，无法使用语音输入", ic);
                emitAsrState("idle", ic);
            }
        }
    }

    // ---------------- OCR (PP-OCRv6 small / RapidOCRLite) ----------------

    private JSONObject ocrJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("ready", modelStore.ocrReady());
            o.put("loaded", ocrLoaded);
            long size = 0;
            for (File f : new File[]{modelStore.ocrDetFile(), modelStore.ocrRecFile(), modelStore.ocrDictFile(), modelStore.ocrClsFile()}) {
                if (f.isFile()) size += f.length();
            }
            o.put("size", size);
        } catch (Exception ignored) {
        }
        return o;
    }

    private void emitOcrReady() {
        emitOcrReady(false);
    }

    private void emitOcrReady(boolean silent) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "ocrReady");
            if (silent) o.put("silent", true);
            o.put("status", ocrJson());
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitOcrError(String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "ocrError");
            o.put("error", msg == null ? "OCR 处理失败" : msg);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitOcrState(String state) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "ocrState");
            o.put("state", state);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private int ocrThreads() {
        int cores = Runtime.getRuntime().availableProcessors();
        return Math.max(2, Math.min(4, cores / 2));
    }

    private String ensureOcrLoaded() {
        synchronized (ocrLock) {
            if (ocrLoaded) return "";
            if (!modelStore.ocrReady()) return "OCR 模型未就绪，请先到设置页下载或导入 PP-OCRv6 模型";
            File cls = modelStore.ocrClsFile();
            String clsPath = cls.isFile() ? cls.getAbsolutePath() : "";
            String err = OcrEngine.INSTANCE.init(
                    modelStore.ocrDetFile().getAbsolutePath(),
                    modelStore.ocrRecFile().getAbsolutePath(),
                    modelStore.ocrDictFile().getAbsolutePath(),
                    clsPath,
                    ocrThreads());
            if (err == null || err.isEmpty()) {
                ocrLoaded = true;
                return "";
            }
            return err;
        }
    }

    private Bitmap decodeOcrBitmap(Uri uri, int maxSide) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("无法读取图片");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("无法解码图片");
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("无法读取图片");
            bitmap = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bitmap == null) throw new IOException("无法解码图片");
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream ein = getContentResolver().openInputStream(uri)) {
            if (ein != null) {
                ExifInterface exif = new ExifInterface(ein);
                orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Exception ignored) {
        }
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: m.postRotate(90); break;
            case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180); break;
            case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: m.postScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: m.postRotate(90); m.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: m.postRotate(270); m.postScale(-1, 1); break;
            default: break;
        }
        if (!m.isIdentity()) {
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), m, true);
            if (rotated != bitmap) bitmap.recycle();
            bitmap = rotated;
        }
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        float scale = Math.min(1f, (float) maxSide / Math.max(w, h));
        if (scale < 1f) {
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }
        return bitmap;
    }

    private String makeOcrPreview(Bitmap bitmap) {
        try {
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            float scale = Math.min(1f, 480f / Math.max(w, h));
            Bitmap preview = scale < 1f
                    ? Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true)
                    : bitmap;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            preview.compress(Bitmap.CompressFormat.JPEG, 72, bos);
            if (preview != bitmap) preview.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable e) {
            return "";
        }
    }

    private void runOcrImage(Uri uri) {
        synchronized (ocrLock) {
            if (ocrRunning) {
                emitOcrError("正在识别上一张图片，请稍候");
                return;
            }
            if (recording || asrBusy) {
                emitOcrError("正在处理语音，请稍候");
                return;
            }
            if (!modelStore.ocrReady()) {
                emitOcrError("OCR 模型未就绪，请先到设置页下载或导入 PP-OCRv6 模型");
                return;
            }
            ocrRunning = true;
        }
        Bitmap bitmap = null;
        try {
            emitOcrState("loading");
            String name = queryDisplayName(uri);
            long tLoad0 = System.currentTimeMillis();
            bitmap = decodeOcrBitmap(uri, 1600);
            String preview = makeOcrPreview(bitmap);
            String err = ensureOcrLoaded();
            if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
            emitOcrState("recognizing");
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            int[] pixels = new int[w * h];
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
            byte[] rgb = new byte[w * h * 3];
            for (int i = 0; i < pixels.length; i++) {
                int p = pixels[i];
                rgb[i * 3] = (byte) ((p >> 16) & 0xFF);
                rgb[i * 3 + 1] = (byte) ((p >> 8) & 0xFF);
                rgb[i * 3 + 2] = (byte) (p & 0xFF);
            }
            long t0 = System.currentTimeMillis();
            String raw = OcrEngine.INSTANCE.recognize(rgb, w, h);
            long elapsed = System.currentTimeMillis() - t0;
            JSONObject parsed = new JSONObject(raw);
            if (!parsed.optBoolean("ok", false)) {
                throw new IOException(parsed.optString("error", "OCR 识别失败"));
            }
            JSONArray lines = parsed.optJSONArray("lines");
            StringBuilder text = new StringBuilder();
            double confSum = 0;
            int confCount = 0;
            if (lines != null) {
                for (int i = 0; i < lines.length(); i++) {
                    JSONObject line = lines.optJSONObject(i);
                    if (line == null) continue;
                    String t = line.optString("text", "").trim();
                    if (t.isEmpty()) continue;
                    if (text.length() > 0) text.append('\n');
                    text.append(t);
                    confSum += line.optDouble("confidence", 0);
                    confCount++;
                }
            }
            JSONObject o = new JSONObject();
            o.put("type", "ocrResult");
            o.put("name", name);
            o.put("text", text.toString());
            o.put("lineCount", confCount);
            o.put("avgConfidence", confCount > 0 ? confSum / confCount : 0);
            o.put("elapsedMs", elapsed);
            o.put("totalMs", System.currentTimeMillis() - tLoad0);
            o.put("width", w);
            o.put("height", h);
            o.put("preview", preview);
            synchronized (ocrLock) { ocrRunning = false; }
            emit(o);
            emitOcrState("idle");
            if (pendingOcrRelease) releaseOcrInternal();
        } catch (Throwable e) {
            synchronized (ocrLock) { ocrRunning = false; }
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            emitOcrError("OCR 识别失败：" + msg);
            emitOcrState("idle");
            if (pendingOcrRelease) releaseOcrInternal();
        } finally {
            if (bitmap != null) bitmap.recycle();
            // 识别期间离页/内存裁剪被延迟的释放，在此兜底执行
            if (pendingOcrRelease && !ocrRunning) releaseOcrInternal();
        }
    }

    private static String ocrShaFor(String name) {
        if (OCR_DET_NAME.equals(name)) return OCR_DET_SHA;
        if (OCR_REC_NAME.equals(name)) return OCR_REC_SHA;
        if (OCR_DICT_NAME.equals(name)) return OCR_DICT_SHA;
        if (OCR_CLS_NAME.equals(name)) return OCR_CLS_SHA;
        return "";
    }

    private void deleteOcrCameraUri(Uri uri) {
        if (uri == null) return;
        try { getContentResolver().delete(uri, null, null); } catch (Throwable ignored) {
        }
    }

    private void runOcrImageFromCamera(Uri uri) {
        try {
            runOcrImage(uri);
        } finally {
            deleteOcrCameraUri(uri);
        }
    }

    private void downloadOcrFile(String url, File dst, String displayName, long expectedSize) throws Exception {
        HttpURLConnection conn = null;
        File tmp = new File(dst.getAbsolutePath() + ".part");
        boolean ok = false;
        try {
            URL u = new URL(url);
            conn = (HttpURLConnection) u.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(20_000);
            conn.setReadTimeout(60_000);
            conn.setRequestProperty("User-Agent", "HyTrans/" + appVersionName() + " Android");
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLengthLong();
            if (total <= 0) total = expectedSize;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[128 * 1024];
                long copied = 0;
                int len;
                long lastEmit = 0;
                int lastPct = -1;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                    copied += len;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit > 180) {
                        lastEmit = now;
                        int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                        if (pct != lastPct) {
                            lastPct = pct;
                            JSONObject o = new JSONObject();
                            o.put("type", "ocrProgress");
                            o.put("stage", "download");
                            o.put("name", displayName);
                            o.put("progress", pct);
                            o.put("copied", copied);
                            o.put("total", total);
                            emit(o);
                        }
                    }
                }
            }
            if (tmp.length() < 1024) throw new IOException("下载文件无效");
            if (!ModelStore.sha256Matches(tmp, ocrShaFor(dst.getName()))) throw new IOException("下载文件校验失败（SHA-256 不匹配）");
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("保存失败：" + displayName);
            ok = true;
        } finally {
            if (conn != null) conn.disconnect();
            if (!ok && tmp.exists()) tmp.delete();
        }
    }

    private void downloadOcrInternal() {
        if (recording || asrBusy || ocrRunning || ocrDownloading || asrImporting || modelPackImporting || parakeetDownloading) {
            emitOcrError("正在处理其他任务，请稍候");
            return;
        }
        ocrDownloading = true;
        boolean ok = false;
        try {
            downloadOcrFile(OCR_DET_URL, modelStore.ocrDetFile(), OCR_DET_NAME, OCR_DET_SIZE);
            downloadOcrFile(OCR_REC_URL, modelStore.ocrRecFile(), OCR_REC_NAME, OCR_REC_SIZE);
            downloadOcrFile(OCR_DICT_URL, modelStore.ocrDictFile(), OCR_DICT_NAME, OCR_DICT_SIZE);
            downloadOcrFile(OCR_CLS_URL, modelStore.ocrClsFile(), OCR_CLS_NAME, OCR_CLS_SIZE);
            resetOcrEngineLocked();
            ok = true;
        } catch (Exception e) {
            emitOcrError("OCR 模型下载失败：" + e.getMessage());
        } finally {
            ocrDownloading = false;
        }
        if (ok) emitOcrReady();
    }

    /** 重置 OCR 引擎（持 ocrLock，避免与 ensureOcrLoaded / prewarmOcrInternal 并发）。 */
    private void resetOcrEngineLocked() {
        synchronized (ocrLock) {
            ocrLoaded = false;
            try { OcrEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
        }
    }

    private void importOcrFiles(List<Uri> uris) {
        if (recording || asrBusy || ocrRunning || ocrDownloading || asrImporting || modelPackImporting) {
            emitOcrError("正在处理其他任务，请稍候");
            return;
        }
        try {
            boolean any = false;
            for (Uri uri : uris) {
                String display = queryDisplayName(uri);
                String lower = display.toLowerCase(Locale.ROOT);
                String targetName = null;
                if (lower.endsWith(".onnx")) {
                    if (lower.contains("cls") || lower.contains("textline_ori")) targetName = OCR_CLS_NAME;
                    else if (lower.contains("rec")) targetName = OCR_REC_NAME;
                    else if (lower.contains("det")) targetName = OCR_DET_NAME;
                } else if (lower.endsWith(".txt") || lower.contains("dict")) {
                    targetName = OCR_DICT_NAME;
                }
                if (targetName == null) continue;
                long total = querySize(uri);
                File tmp = new File(modelStore.ocrDir(), targetName + ".part");
                File dst = new File(modelStore.ocrDir(), targetName);
                boolean ok = false;
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) throw new IOException("无法读取 " + display);
                    byte[] buf = new byte[1024 * 1024];
                    long copied = 0;
                    int len;
                    long lastEmit = 0;
                    int lastPct = -1;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        copied += len;
                        long now = System.currentTimeMillis();
                        if (now - lastEmit > 180) {
                            lastEmit = now;
                            int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                            if (pct != lastPct) {
                                lastPct = pct;
                                JSONObject o = new JSONObject();
                                o.put("type", "ocrProgress");
                                o.put("stage", "import");
                                o.put("name", display);
                                o.put("progress", pct);
                                o.put("copied", copied);
                                o.put("total", total);
                                emit(o);
                            }
                        }
                    }
                    ok = true;
                }
                try {
                    if (!ok) throw new IOException("导入失败");
                    if (!ModelStore.sha256Matches(tmp, ocrShaFor(targetName))) throw new IOException("文件校验失败（SHA-256 不匹配）：" + display);
                    if (dst.exists()) dst.delete();
                    if (!tmp.renameTo(dst)) throw new IOException("保存失败：" + targetName);
                } finally {
                    if (tmp.exists()) tmp.delete();
                }
                any = true;
            }
            if (!any) {
                emitOcrError("请选择 PP-OCRv6_det_small.onnx、PP-OCRv6_rec_small.onnx、ppocrv6_dict.txt（可选 cls 模型）");
                return;
            }
            if (!modelStore.ocrReady()) {
                emitOcrError("OCR 模型不完整：需要检测模型、识别模型与字典文件");
                return;
            }
            resetOcrEngineLocked();
            emitOcrReady();
        } catch (Exception e) {
            emitOcrError("导入 OCR 模型失败：" + e.getMessage());
        }
    }

    // ---------------- Bridge ----------------

    public class Bridge {
        @JavascriptInterface
        public String getDeviceInfo() {
            JSONObject o = new JSONObject();
            try {
                o.put("sdk", Build.VERSION.SDK_INT);
                o.put("device", Build.MODEL);
                o.put("manufacturer", Build.MANUFACTURER);
                o.put("abi", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "");
                o.put("nativeDir", getApplicationInfo().nativeLibraryDir);
                o.put("modelsDir", modelStore.externalModelsDir().getAbsolutePath());
                String binName = isVoxVariant() ? "libvoxnexus_cli.so" : "libllama_server.so";
                File bin = new File(getApplicationInfo().nativeLibraryDir, binName);
                o.put("engineBinary", bin.exists());
                o.put("variant", getString(R.string.variant_mode));
                o.put("appName", getString(R.string.brand_name));
                o.put("author", getString(R.string.author_name));
                o.put("models", modelStore.collectModels());
                o.put("status", statusJson());
                Runtime rt = Runtime.getRuntime();
                o.put("maxMemoryMb", rt.maxMemory() / (1024 * 1024));
                o.put("availMemMb", availableMemMb());
                o.put("cores", Runtime.getRuntime().availableProcessors());
                try {
                    android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                    o.put("versionName", pi.versionName == null ? "" : pi.versionName);
                    o.put("versionCode", Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode);
                } catch (Exception ignored) {
                }
            } catch (Exception e) {
                try {
                    o.put("error", e.toString());
                } catch (Exception ignored) {
                }
            }
            return o.toString();
        }

        @JavascriptInterface
        public String getDiagnostics() {
            StringBuilder sb = new StringBuilder();
            String nl = "\n";
            try {
                android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                sb.append("app=").append(getString(R.string.brand_name)).append(" v").append(pi.versionName)
                        .append(" (").append(Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode).append(")").append(nl);
            } catch (Exception ignored) {
            }
            sb.append("variant=").append(getString(R.string.variant_mode)).append(" author=略懂的大龙猫").append(nl);
            sb.append("device=").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                    .append(" sdk=").append(Build.VERSION.SDK_INT).append(" hardware=").append(Build.HARDWARE).append(nl);
            try {
                Debug.MemoryInfo mi = new Debug.MemoryInfo();
                Debug.getMemoryInfo(mi);
                sb.append("memoryPssMb=").append(mi.getTotalPss() / 1024)
                        .append(" availMemMb=").append(availableMemMb())
                        .append(" cores=").append(Runtime.getRuntime().availableProcessors())
                        .append(" lastTrimLevel=").append(lastTrimLevel)
                        .append(" translationBusy=").append(translationBusy).append(nl);
            } catch (Throwable ignored) {
            }
            try {
                JSONObject st = statusJson();
                sb.append("engine=").append(st.optString("status")).append(" backend=").append(st.optString("backend"))
                        .append(" model=").append(st.optString("model")).append(" threads=").append(st.optInt("threads"))
                        .append(" ctx=").append(st.optInt("ctx")).append(" error=").append(st.optString("error")).append(nl);
            } catch (Exception ignored) {
            }
            try {
                JSONArray ms = modelStore.collectModels();
                sb.append("models=");
                for (int i = 0; i < ms.length(); i++) {
                    JSONObject m = ms.getJSONObject(i);
                    if (i > 0) sb.append(", ");
                    sb.append(m.optString("name")).append("(").append(m.optLong("size")).append(")");
                }
                sb.append(nl);
            } catch (Exception ignored) {
            }
            if (asrController != null) {
                sb.append("asrSetting=").append(asrController.getEngineSetting())
                        .append(" senseReady=").append(modelStore.asrReady())
                        .append(" senseLoaded=").append(asrController.isSenseLoaded())
                        .append(" parakeetReady=").append(modelStore.parakeetReady())
                        .append(" parakeetLoaded=").append(asrController.isParakeetLoaded()).append(nl);
                sb.append("parakeetQnnSupported=").append(modelStore.parakeetQnnSupported())
                        .append(" qnnReady=").append(modelStore.parakeetQnnReady())
                        .append(" qnnContextReady=").append(modelStore.parakeetQnnContextReady())
                        .append(" qnnSize=").append(modelStore.parakeetQnnSize())
                        .append(" parakeetBackend=").append(asrController.getParakeetBackend()).append(nl);
                sb.append("asrThreadsSense=").append(asrController.threadsFor("sensevoice"))
                        .append(" asrThreadsParakeet=").append(asrController.threadsFor("parakeet"))
                        .append(" cpuTranslationOverlap=").append(asrController.isCpuTranslationOverlap())
                        .append(" ocrViewActive=").append(ocrViewActive).append(nl);
                sb.append("lastPrewarm=").append(lastPrewarm).append(nl);
            }
            try {
                JSONObject oc = ocrJson();
                sb.append("ocrReady=").append(oc.optBoolean("ready"))
                        .append(" ocrLoaded=").append(oc.optBoolean("loaded"))
                        .append(" ocrSize=").append(oc.optLong("size")).append(nl);
            } catch (Exception ignored) {
            }
            sb.append("ttsReady=").append(ttsReady).append(" ttsInitFailed=").append(ttsInitFailed)
                    .append(" ttsEngine=").append(ttsEngineName())
                    .append(" ttsLocale=").append(Locale.getDefault().toLanguageTag()).append(nl);
            sb.append("--- llama-server.log ---").append(nl).append(tailLogText(serverLog, 1800)).append(nl);
            sb.append("--- voxnexus.log ---").append(nl).append(tailLogText(new File(getFilesDir(), "voxnexus.log"), 1200)).append(nl);
            sb.append("--- crash.log ---").append(nl).append(AppLogger.tail(new File(getFilesDir(), "crash.log"), 1200)).append(nl);
            return sb.toString();
        }

        @JavascriptInterface
        public String getAsrRoutingConfig() {
            String txt = modelStore.readAssetText("asr_routes.txt");
            if (txt == null || txt.trim().isEmpty()) {
                txt = "sense=" + AsrRouting.DEFAULT_SENSE + "\nparakeet=" + AsrRouting.DEFAULT_PARAKEET + "\n";
            }
            return txt;
        }

        @JavascriptInterface
        public String getOcrStatus() {
            return ocrJson().toString();
        }

        @JavascriptInterface
        public void pickOcrImage() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("image/*");
                    startActivityForResult(i, REQ_PICK_OCR_IMAGE);
                } catch (Exception e) {
                    emitOcrError("无法打开图片选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void captureOcrImage() {
            mainHandler.post(() -> {
                if (ocrRunning || ocrDownloading) {
                    emitOcrError("正在处理 OCR 任务，请稍候");
                    return;
                }
                if (recording || asrBusy) {
                    emitOcrError("正在处理语音，请稍候");
                    return;
                }
                if (!modelStore.ocrReady()) {
                    emitOcrError("OCR 模型未就绪，请先到设置页下载或导入 PP-OCRv6 模型");
                    return;
                }
                Uri uri = null;
                try {
                    ContentValues v = new ContentValues();
                    String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                    v.put(MediaStore.Images.Media.DISPLAY_NAME, "OCR_" + stamp + ".jpg");
                    v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                    v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HyTrans");
                    uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    if (uri == null) throw new IOException("无法创建照片文件");
                    pendingOcrCameraUri = uri;
                    Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    i.putExtra(MediaStore.EXTRA_OUTPUT, uri);
                    i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivityForResult(i, REQ_CAPTURE_OCR_IMAGE);
                } catch (ActivityNotFoundException e) {
                    pendingOcrCameraUri = null;
                    deleteOcrCameraUri(uri);
                    emitOcrError("未找到可用的相机应用");
                } catch (Exception e) {
                    pendingOcrCameraUri = null;
                    deleteOcrCameraUri(uri);
                    emitOcrError("无法启动相机：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void downloadOcrModel() {
            runIo(MainActivity.this::downloadOcrInternal);
        }

        @JavascriptInterface
        public void importOcrModel() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(i, REQ_IMPORT_OCR);
                } catch (Exception e) {
                    emitOcrError("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void releaseAsrEngines() {
            mainHandler.post(() -> {
                if (recording || asrBusy) cancelVoiceInternal(false);
                if (asrController != null) asrController.release();
                emitAsrReady(true);
                emitParakeetReady(true);
            });
        }

        @JavascriptInterface
        public void releaseOcrEngine() {
            ocrViewActive = false;
            if (ocrRunning) {
                pendingOcrRelease = true;
                return;
            }
            releaseOcrInternal();
        }

        /** 进入语音/对讲页时按语种预热 ASR（后台线程，不阻塞 UI）。 */
        @JavascriptInterface
        public void prewarmAsr(String lang) {
            final String l = lang == null ? "" : lang.trim();
            runIo(() -> prewarmAsrInternal(l));
        }

        /** 进入 OCR 子页时预热 OCR 引擎。 */
        @JavascriptInterface
        public void prewarmOcr() {
            ocrViewActive = true;
            runIo(MainActivity.this::prewarmOcrInternal);
        }

        /** 前端翻译请求忙碌状态，用于 CPU 并发阶段的 ASR 线程预算。 */
        @JavascriptInterface
        public void setTranslationBusy(boolean busy) {
            translationBusy = busy;
            updateAsrThreadBudget();
        }

        @JavascriptInterface
        public String getRuntimeInfo() {
            JSONObject o = new JSONObject();
            try {
                Debug.MemoryInfo mi = new Debug.MemoryInfo();
                Debug.getMemoryInfo(mi);
                o.put("pssMb", mi.getTotalPss() / 1024);
                o.put("availMemMb", availableMemMb());
                Runtime rt = Runtime.getRuntime();
                o.put("maxHeapMb", rt.maxMemory() / 1048576);
            } catch (Throwable e) {
                try { o.put("error", String.valueOf(e)); } catch (Exception ignored) {}
            }
            return o.toString();
        }

        @JavascriptInterface
        public String getVariant() {
            return getString(R.string.variant_mode);
        }

        @JavascriptInterface
        public String voxTranslate(String text, String src, String tgt) {
            if (!isVoxVariant()) {
                return "{\"ok\":false,\"error\":\"VoxNexus 引擎不可用\"}";
            }
            return voxTranslateInternal(text, src, tgt);
        }

        @JavascriptInterface
        public String getEngineCapabilities() {
            return EngineCapabilities.toJson(MainActivity.this).toString();
        }

        @JavascriptInterface
        public String listModels() {
            return modelStore.collectModels().toString();
        }

        @JavascriptInterface
        public String getServerStatus() {
            return statusJson().toString();
        }

        @JavascriptInterface
        public void setAsrEngine(String engine) {
            if (asrController != null) asrController.setEngineSetting(engine);
        }

        @JavascriptInterface
        public void setAsrLang(String lang) {
            if (asrController != null) asrController.setLangHint(lang);
        }

        @JavascriptInterface
        public String getParakeetStatus() {
            return parakeetJson().toString();
        }

        @JavascriptInterface
        public void importParakeetModel() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, REQ_IMPORT_PARAKEET);
                } catch (Exception e) {
                    emitParakeetError("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void downloadParakeetModel() {
            runIo(MainActivity.this::downloadParakeetInternal);
        }

        @JavascriptInterface
        public void importParakeetQnnModel() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(i, REQ_IMPORT_PARAKEET_QNN);
                } catch (Exception e) {
                    emitParakeetError("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void deleteParakeetQnnModel() {
            runIo(() -> {
                if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting) {
                    emitParakeetError("正在处理语音或模型，请稍候");
                    return;
                }
                asrImporting = true;
                try {
                    if (asrController != null) asrController.resetParakeet();
                    File dir = modelStore.parakeetQnnDir();
                    File[] files = dir.listFiles();
                    if (files != null) {
                        for (File f : files) {
                            try { f.delete(); } catch (Throwable ignored) {}
                        }
                    }
                } finally {
                    asrImporting = false;
                }
                emitParakeetReady();
            });
        }

        @JavascriptInterface
        public String getAsrStatus() {
            return asrJson().toString();
        }

        @JavascriptInterface
        public void startVoiceInput() {
            mainHandler.post(MainActivity.this::startVoiceInputOnMain);
        }

        @JavascriptInterface
        public void stopVoiceInput() {
            mainHandler.post(MainActivity.this::stopVoiceInputInternal);
        }

        @JavascriptInterface
        public void cancelVoiceInput() {
            mainHandler.post(() -> cancelVoiceInternal(true));
        }

        @JavascriptInterface
        public void startIntercomInput(String side) {
            mainHandler.post(() -> {
                if (recording || asrBusy) {
                    toast("正在处理上一句语音，请稍候");
                    return;
                }
                if (asrController == null || "none".equals(asrController.resolveEngine(asrController.getLangHint()))) {
                    toast("语音模型尚未就绪，请先到设置页下载或导入语音模型");
                    return;
                }
                intercomSide = "B".equals(side) ? "B" : "A";
                startVoiceInputOnMain();
            });
        }

        @JavascriptInterface
        public void stopIntercomInput() {
            mainHandler.post(() -> {
                if (recording) stopVoiceInputInternal();
            });
        }

        @JavascriptInterface
        public void cancelIntercomInput() {
            mainHandler.post(() -> {
                intercomSide = null;
                cancelVoiceInternal(true);
            });
        }

        @JavascriptInterface
        public void importAsrModel() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(i, REQ_IMPORT_ASR);
                } catch (Exception e) {
                    emitAsrError("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void downloadAsrModel() {
            runIo(MainActivity.this::downloadAsrInternal);
        }

        @JavascriptInterface
        public String getSharedText() {
            String t = sharedText;
            sharedText = "";
            return t == null ? "" : t;
        }

        @JavascriptInterface
        public void startServer(String modelPath, int threads, int ctx, String optionsJson) {
            String reqBackend = EngineCapabilities.BACKEND_CPU;
            String reqRaw = EngineCapabilities.BACKEND_CPU;
            boolean backendUnknown = false;
            if (optionsJson != null && !optionsJson.isEmpty()) {
                try {
                    reqRaw = new JSONObject(optionsJson).optString("backend", "cpu").toLowerCase(Locale.ROOT);
                    if (EngineCapabilities.BACKEND_HEXAGON.equals(reqRaw) || EngineCapabilities.BACKEND_CPU.equals(reqRaw)) {
                        reqBackend = reqRaw;
                    } else {
                        backendUnknown = true;
                    }
                } catch (Exception ignored) {
                }
            }
            if (modelPath == null || modelPath.isEmpty()) {
                serverState = "error";
                serverError = "未选择模型文件";
                emitStatus();
                return;
            }
            File mf = new File(modelPath);
            if (!mf.isFile()) {
                serverState = "error";
                serverError = "模型文件不存在：" + modelPath;
                emitStatus();
                return;
            }
            if (isVoxVariant()) {
                serverGen.incrementAndGet();
                stopServerInternal();
                activeModelPath = modelPath;
                activeThreads = 1;
                activeCtx = 512;
                activeBackend = "voxnexus";
                translationBusy = false;
                updateAsrThreadBudget();
                File voxBin = new File(getApplicationInfo().nativeLibraryDir, "libvoxnexus_cli.so");
                if (!voxBin.isFile()) {
                    serverState = "error";
                    serverError = "内置 VoxNexus 引擎缺失：" + voxBin.getAbsolutePath();
                    serverPort = 0;
                } else {
                    serverState = "ready";
                    serverError = "";
                    serverPort = 1;
                }
                emitStatus();
                return;
            }
            if (backendUnknown) {
                activeBackend = reqRaw;
                serverState = "error";
                serverError = "不支持的加速后端：" + reqRaw + "，请使用 CPU 通用或 Hexagon NPU";
                emitStatus();
                return;
            }
            final boolean useHexagon = EngineCapabilities.BACKEND_HEXAGON.equals(reqBackend);
            if (useHexagon && !HexagonBackend.isAvailable(MainActivity.this)) {
                activeBackend = reqBackend;
                serverState = "error";
                serverError = "Hexagon NPU 不可用：" + HexagonBackend.unavailableReason(MainActivity.this);
                emitStatus();
                return;
            }
            final File bin = new File(getApplicationInfo().nativeLibraryDir, "libllama_server.so");
            if (!bin.isFile()) {
                serverState = "error";
                serverError = "内置推理引擎缺失：" + bin.getAbsolutePath();
                emitStatus();
                return;
            }
            serverGen.incrementAndGet();
            stopServerInternal();
            final int gen = serverGen.incrementAndGet();
            final int th = Math.max(1, Math.min(8, threads));
            final int cx = Math.max(512, Math.min(8192, ctx));
            activeModelPath = modelPath;
            activeThreads = th;
            activeCtx = cx;
            activeBackend = reqBackend;
            translationBusy = false;
            updateAsrThreadBudget();
            serverState = "loading";
            serverError = "";
            final int port = pickPort();
            serverPort = port;
            emitStatus();

            serverStarter = new Thread(() -> {
                Process p = null;
                try {
                    if (useHexagon) {
                        boolean peer = false;
                        try { peer = modelStore.requestReleaseVoxQnn(); } catch (Throwable ignored) {}
                        if (peer) {
                            try { Thread.sleep(350); } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                            }
                        }
                    }
                    if (gen != serverGen.get()) return;
                    List<String> cmd = new ArrayList<>();
                    cmd.add(bin.getAbsolutePath());
                    cmd.add("-m");
                    cmd.add(modelPath);
                    cmd.add("--host");
                    cmd.add("127.0.0.1");
                    cmd.add("--port");
                    cmd.add(String.valueOf(port));
                    cmd.add("-c");
                    cmd.add(String.valueOf(cx));
                    cmd.add("-t");
                    cmd.add(String.valueOf(th));
                    cmd.add("-ngl");
                    cmd.add(useHexagon ? "99" : "0");
                    // CPU 模式必须显式排除 GPU 设备：-ngl 0 仍可能把部分算子调度到已加载的其他后端
                    cmd.add("--device");
                    cmd.add(useHexagon ? "HTP0" : "none");
                    cmd.add("--jinja");
                    cmd.add("--alias");
                    cmd.add("hy-mt3");
                    cmd.add("-b");
                    cmd.add("512");
                    cmd.add("-ub");
                    cmd.add("512");
                    ProcessBuilder pb = new ProcessBuilder(cmd);
                    String libDir = getApplicationInfo().nativeLibraryDir;
                    // Hexagon 后端经 FastRPC 载入系统 libcdsprpc.so；仅在骁龙 NPU 模式追加 /vendor/lib64，
                    // 避免其他机型（如天玑）因厂商目录中的旧 libc++.so 干扰平台库解析。
                    String ldPath = useHexagon ? (libDir + ":/vendor/lib64") : libDir;
                    pb.environment().put("LD_LIBRARY_PATH", ldPath);
                    pb.environment().put("GGML_BACKEND_PATH", libDir);
                    if (useHexagon) {
                        pb.environment().put("GGML_HEXAGON_DEVICES", "HTP0");
                        pb.environment().put("GGML_HEXAGON_LIBHTP_DIR", libDir);
                    }
                    pb.redirectErrorStream(true);
                    p = pb.start();
                    if (gen != serverGen.get()) {
                        p.destroyForcibly();
                        return;
                    }
                    serverProcess = p;
                    final Process proc = p;
                    runIo(() -> {
                        try (InputStream is = proc.getInputStream(); FileOutputStream fos = new FileOutputStream(serverLog)) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = is.read(buf)) > 0) {
                                fos.write(buf, 0, n);
                                fos.flush();
                            }
                        } catch (Exception ignored) {
                        }
                    });

                    boolean ready = false;
                    for (int i = 0; i < 240; i++) {
                        if (gen != serverGen.get()) return;
                        if (!proc.isAlive()) {
                            serverState = "error";
                            serverError = "引擎进程已退出（" + proc.exitValue() + "）：" + tailLog(serverLog);
                            emitStatus();
                            return;
                        }
                        if (health(port)) {
                            ready = true;
                            break;
                        }
                        Thread.sleep(500);
                    }
                    if (gen != serverGen.get()) return;
                    if (ready) {
                        serverState = "ready";
                        serverError = "";
                        emitStatus();
                        // 运行期监控：进程若崩溃/被杀则上报 error，前端（GPU 等后端）会自动回退 CPU 并重启。
                        int exitCode = proc.waitFor();
                        if (gen == serverGen.get() && "ready".equals(serverState)) {
                            serverState = "error";
                            serverError = "引擎进程运行中退出（" + exitCode + "）：" + tailLog(serverLog);
                            emitStatus();
                        }
                    } else {
                        serverState = "error";
                        serverError = "模型加载超时：" + tailLog(serverLog);
                        emitStatus();
                        proc.destroy();
                    }
                } catch (Exception e) {
                    if (gen == serverGen.get()) {
                        serverState = "error";
                        serverError = "启动引擎失败：" + e;
                        emitStatus();
                    }
                    if (p != null) try {
                        p.destroyForcibly();
                    } catch (Exception ignored) {
                    }
                }
            }, "llama-start");
            serverStarter.start();
        }

        @JavascriptInterface
        public void stopServer() {
            serverGen.incrementAndGet();
            stopServerInternal();
            emitStatus();
        }

        @JavascriptInterface
        public void importModel() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"*/*"});
                    startActivityForResult(i, REQ_IMPORT_MODEL);
                } catch (Exception e) {
                    toast("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void importModelPack() {
            mainHandler.post(() -> {
                if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || modelPackImporting || ocrRunning) {
                    emitModelPackError("正在处理语音或模型，请稍候");
                    return;
                }
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"*/*"});
                    startActivityForResult(i, REQ_IMPORT_MODEL_PACK);
                } catch (Exception e) {
                    emitModelPackError("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void deleteModel(String path) {
            try {
                File f = new File(path).getCanonicalFile();
                boolean allowed = false;
                for (File dir : new File[]{modelStore.externalModelsDir(), modelStore.internalModelsDir()}) {
                    if (f.getAbsolutePath().startsWith(dir.getCanonicalPath() + File.separator)) allowed = true;
                }
                if (!allowed) {
                    toast("只能删除应用模型目录内的文件");
                    return;
                }
                if (isServerUsing(path)) {
                    stopServer();
                }
                if (f.delete()) {
                    JSONObject o = new JSONObject();
                    o.put("type", "modelDeleted");
                    o.put("name", f.getName());
                    o.put("path", path);
                    o.put("models", modelStore.collectModels());
                    emit(o);
                } else {
                    toast("删除失败");
                }
            } catch (Exception e) {
                toast("删除失败：" + e.getMessage());
            }
        }

        @JavascriptInterface
        public void pickTextFile() {
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                            "text/*",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/msword",
                            "application/json",
                            "application/x-subrip"
                    });
                    startActivityForResult(i, REQ_PICK_TEXT);
                } catch (Exception e) {
                    toast("无法打开文件选择器：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void exportText(String filename, String content) {
            pendingExportKind = "text";
            pendingExportName = (filename == null || filename.trim().isEmpty()) ? "hytrans-export.txt" : filename.trim();
            pendingExportContent = content == null ? "" : content;
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    String mime = pendingExportName.toLowerCase(Locale.ROOT).endsWith(".md") ? "text/markdown" : "text/plain";
                    i.setType(mime);
                    i.putExtra(Intent.EXTRA_TITLE, pendingExportName);
                    startActivityForResult(i, REQ_EXPORT_TEXT);
                } catch (Exception e) {
                    toast("无法导出：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void exportOcrDocx(String filename, String source, String translation) {
            pendingExportKind = "docx";
            pendingExportName = (filename == null || filename.trim().isEmpty()) ? "ocr-export.docx" : filename.trim();
            pendingExportContent = "";
            pendingExportSource = source == null ? "" : source;
            pendingExportTranslation = translation == null ? "" : translation;
            mainHandler.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
                    i.putExtra(Intent.EXTRA_TITLE, pendingExportName);
                    startActivityForResult(i, REQ_EXPORT_TEXT);
                } catch (Exception e) {
                    toast("无法导出：" + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void copyText(String text) {
            mainHandler.post(() -> {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("hytrans", text == null ? "" : text));
                    toast("已复制到剪贴板");
                } catch (Exception e) {
                    toast("复制失败");
                }
            });
        }

        @JavascriptInterface
        public void shareText(String text) {
            mainHandler.post(() -> {
                try {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                    startActivity(Intent.createChooser(send, "分享译文"));
                } catch (Exception e) {
                    toast("分享失败");
                }
            });
        }

        @JavascriptInterface
        public void speak(String text, String lang) {
            mainHandler.post(() -> {
                if (text == null || text.trim().isEmpty()) return;
                if (!ttsReady) {
                    if (ttsInitFailed) {
                        toast("系统语音引擎不可用，请检查系统“文字转语音”设置");
                        return;
                    }
                    pendingSpeakText = text;
                    pendingSpeakLang = lang;
                    toast("语音引擎初始化中…");
                    return;
                }
                speakNow(text, lang);
            });
        }

        @JavascriptInterface
        public void stopSpeak() {
            mainHandler.post(() -> {
                ttsSeq.incrementAndGet();
                try {
                    if (tts != null) tts.stop();
                } catch (Exception ignored) {
                }
            });
        }

        @JavascriptInterface
        public void toast(String msg) {
            mainHandler.post(() -> Toast.makeText(MainActivity.this, msg == null ? "" : msg, Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void setKeepAwake(boolean on) {
            mainHandler.post(() -> {
                if (on) acquireWakeLock();
                else releaseWakeLock();
            });
        }

        @JavascriptInterface
        public void openUrl(String url) {
            mainHandler.post(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                    toast("无法打开链接");
                }
            });
        }
    }

    private boolean isServerUsing(String path) {
        return path != null && path.equals(activeModelPath)
                && ("ready".equals(serverState) || "loading".equals(serverState));
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HyTrans:translate");
                wakeLock.setReferenceCounted(false);
            }
            wakeLock.acquire(30 * 60 * 1000L);
        } catch (Exception ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
    }

    public void toast(final String msg) {
        mainHandler.post(() -> {
            try {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAPTURE_OCR_IMAGE) {
            final Uri camUri = pendingOcrCameraUri;
            pendingOcrCameraUri = null;
            if (resultCode != RESULT_OK || camUri == null) {
                deleteOcrCameraUri(camUri);
                emitOcrState("idle");
                return;
            }
            runIo(() -> runOcrImageFromCamera(camUri));
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == REQ_IMPORT_PARAKEET_QNN) emitParakeetError("已取消选择");
            if (requestCode == REQ_IMPORT_MODEL_PACK) emitModelPackError("已取消选择");
            if (requestCode == REQ_PICK_OCR_IMAGE || requestCode == REQ_IMPORT_OCR) emitOcrState("idle");
            return;
        }
        final Uri uri = data.getData();
        if (requestCode == REQ_IMPORT_MODEL_PACK) {
            if (uri == null) emitModelPackError("未选择模型包文件");
            else runIo(() -> importModelPackFromUri(uri));
            return;
        }
        if (requestCode == REQ_IMPORT_ASR) {
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            }
            if (data.getData() != null) uris.add(data.getData());
            runIo(() -> importAsrFiles(uris));
            return;
        }
        if (requestCode == REQ_IMPORT_PARAKEET) {
            if (uri != null) runIo(() -> importParakeetUri(uri));
            return;
        }
        if (requestCode == REQ_IMPORT_PARAKEET_QNN) {
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            }
            if (data.getData() != null) uris.add(data.getData());
            runIo(() -> importParakeetQnnFiles(uris));
            return;
        }
        if (requestCode == REQ_IMPORT_OCR) {
            List<Uri> uris = new ArrayList<>();
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null) uris.add(u);
                }
            }
            if (data.getData() != null) uris.add(data.getData());
            runIo(() -> importOcrFiles(uris));
            return;
        }
        if (requestCode == REQ_PICK_OCR_IMAGE) {
            if (uri != null) runIo(() -> runOcrImage(uri));
            return;
        }
        if (uri == null) return;
        if (requestCode == REQ_IMPORT_MODEL) {
            runIo(() -> importModelFromUri(uri));
        } else if (requestCode == REQ_PICK_TEXT) {
            runIo(() -> loadTextFromUri(uri));
        } else if (requestCode == REQ_EXPORT_TEXT) {
            runIo(() -> exportToUri(uri));
        }
    }

    private void emitModelPackError(String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "modelPackError");
            o.put("error", msg == null || msg.isEmpty() ? "模型包导入失败" : msg);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitModelPackProgress(String name, long copied, long total) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "modelImportProgress");
            o.put("name", name);
            o.put("copied", copied);
            o.put("total", total);
            int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : 0;
            o.put("progress", pct);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private static boolean isSafePackPath(String p) {
        if (p == null || p.isEmpty() || p.startsWith("/") || p.contains("\\") || p.contains("..")) return false;
        for (String seg : p.split("/")) {
            if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) return false;
        }
        return true;
    }

    private static String sha256Hex(MessageDigest md) {
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        return sb.toString();
    }

    private boolean deviceMatchesPackConstraints(JSONObject c) {
        if (c == null) return true;
        String hw = Build.HARDWARE == null ? "" : Build.HARDWARE.toLowerCase(Locale.ROOT);
        String soc = "";
        try {
            if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null) soc = Build.SOC_MODEL;
        } catch (Throwable ignored) {
        }
        if (soc == null || soc.isEmpty()) soc = Build.BOARD == null ? "" : Build.BOARD;
        String socU = soc.toUpperCase(Locale.ROOT);
        if (c.optBoolean("qualcomm", false)) {
            boolean q = hw.contains("qcom") || hw.contains("qualcomm") || socU.contains("SM8") || socU.contains("SM7");
            if (!q) return false;
        }
        JSONArray sos = c.optJSONArray("socModels");
        if (sos != null && sos.length() > 0) {
            boolean matched = false;
            for (int i = 0; i < sos.length(); i++) {
                String m = sos.optString(i, "").toUpperCase(Locale.ROOT);
                if (!m.isEmpty() && socU.contains(m)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return false;
        }
        return true;
    }

    private File packTargetFile(String target, String destName) throws IOException {
        if (destName == null || destName.isEmpty() || destName.contains("/") || destName.contains("\\") || destName.contains("..")) {
            throw new IOException("非法的模型文件名：" + destName);
        }
        switch (target) {
            case "models":
                return new File(modelStore.externalModelsDir(), destName);
            case "asr":
                return new File(modelStore.asrDir(), destName);
            case "ocr":
                return new File(modelStore.ocrDir(), destName);
            case "parakeet":
                return new File(modelStore.parakeetDir(), destName);
            case "parakeet_qnn_internal":
                return new File(modelStore.parakeetQnnDir(), destName);
            default:
                throw new IOException("模型包包含未知目标目录：" + target);
        }
    }

    private String readZipText(ZipInputStream zis, int maxBytes) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = zis.read(buf)) > 0) {
            if (bos.size() + n > maxBytes) throw new IOException("manifest.json 过大");
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private void importModelPackFromUri(Uri uri) {
        if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting || ocrRunning) {
            emitModelPackError("正在处理语音或模型，请稍候");
            return;
        }
        modelPackImporting = true;
        Map<String, ModelPackFile> all = new LinkedHashMap<>();
        List<ModelPackFile> active = new ArrayList<>();
        boolean commitStarted = false;
        try {
            String variant = getString(R.string.variant_mode);
            String uriName = queryDisplayName(uri);
            InputStream raw = getContentResolver().openInputStream(uri);
            if (raw == null) throw new IOException("无法读取模型包文件");
            long installBytes = 0;
            long extraBytes = 0;
            String packId = "";
            String packName = uriName;
            String packVersion = "";
            int skipped = 0;
            String translationPath = "";
            try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(raw))) {
                ZipEntry first = zis.getNextEntry();
                if (first == null || !"manifest.json".equals(first.getName().replace('\\', '/'))) {
                    throw new IOException("模型包格式不正确：根目录缺少 manifest.json（请使用对应 App 的 FullPack）");
                }
                String manifestJson = readZipText(zis, 2 * 1024 * 1024);
                zis.closeEntry();
                JSONObject manifest = new JSONObject(manifestJson);
                if (manifest.optInt("schema", 0) != 1) {
                    throw new IOException("不支持的模型包版本 schema=" + manifest.optInt("schema"));
                }
                packId = manifest.optString("packId", "");
                packName = manifest.optString("displayName", packId.isEmpty() ? uriName : packId);
                packVersion = manifest.optString("packVersion", "");
                JSONArray variants = manifest.optJSONArray("appVariants");
                boolean variantOk = false;
                if (variants != null) {
                    for (int i = 0; i < variants.length(); i++) {
                        if (variant.equals(variants.optString(i))) {
                            variantOk = true;
                            break;
                        }
                    }
                }
                if (!variantOk) {
                    throw new IOException("模型包不适用于当前 App（需要 " + (variants == null ? "?" : variants.toString()) + "，当前 " + variant + "）");
                }
                JSONArray filesArr = manifest.optJSONArray("files");
                if (filesArr == null || filesArr.length() == 0) throw new IOException("manifest 缺少 files");
                for (int i = 0; i < filesArr.length(); i++) {
                    JSONObject f = filesArr.optJSONObject(i);
                    if (f == null) continue;
                    String path = f.optString("path", "").replace('\\', '/');
                    if (!isSafePackPath(path)) throw new IOException("manifest 文件路径非法：" + path);
                    if (all.containsKey(path)) throw new IOException("manifest 文件路径重复：" + path);
                    String target = f.optString("target", "");
                    String kind = f.optString("kind", "");
                    String destName = path.substring(path.lastIndexOf('/') + 1);
                    long size = f.optLong("size", -1);
                    String sha = f.optString("sha256", "").toLowerCase(Locale.ROOT);
                    if (size <= 0 || sha.length() != 64) throw new IOException("manifest 文件校验信息无效：" + path);
                    ModelPackFile pf = new ModelPackFile();
                    pf.path = path;
                    pf.kind = kind;
                    pf.target = target;
                    pf.destName = destName;
                    pf.sha256 = sha;
                    pf.size = size;
                    pf.skipped = !deviceMatchesPackConstraints(f.optJSONObject("deviceConstraints"));
                    if (pf.skipped) {
                        skipped++;
                    } else {
                        pf.dst = packTargetFile(target, destName);
                        pf.tmp = new File(pf.dst.getParentFile(), destName + ".packpart");
                        active.add(pf);
                        installBytes += size;
                        extraBytes += Math.max(0, f.optLong("extraRequiredBytes", 0));
                    }
                    all.put(path, pf);
                }
                if (active.isEmpty()) throw new IOException("模型包没有适用于当前设备的模型文件");
                long required = installBytes + extraBytes + 32_000_000L;
                long usable = getFilesDir().getUsableSpace();
                if (usable > 0 && usable < required) {
                    throw new IOException("内部存储空间不足：导入模型包约需 " + (required / 1_000_000L)
                            + " MB，当前可用 " + (usable / 1_000_000L) + " MB，请先清理空间");
                }
                emitModelPackProgress(packName, 0, installBytes);
                long copied = 0;
                long lastEmit = 0;
                int lastPct = -1;
                byte[] buf = new byte[1024 * 1024];
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if ("manifest.json".equals(name)) {
                        zis.closeEntry();
                        continue;
                    }
                    ModelPackFile pf = all.get(name);
                    if (pf == null) throw new IOException("模型包包含未声明文件：" + name);
                    if (pf.skipped) {
                        long count = 0;
                        int n;
                        while ((n = zis.read(buf)) > 0) {
                            count += n;
                            if (count > pf.size + 1) throw new IOException("模型包条目大小异常：" + name);
                        }
                        if (count != pf.size) throw new IOException("模型包条目大小不符：" + name);
                        zis.closeEntry();
                        continue;
                    }
                    if (pf.verified) throw new IOException("模型包条目重复：" + name);
                    File parent = pf.dst.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    MessageDigest md = MessageDigest.getInstance("SHA-256");
                    long count = 0;
                    try (OutputStream out = new FileOutputStream(pf.tmp)) {
                        int n;
                        while ((n = zis.read(buf)) > 0) {
                            count += n;
                            if (count > pf.size) throw new IOException("文件超出声明大小：" + name);
                            out.write(buf, 0, n);
                            md.update(buf, 0, n);
                            copied += n;
                            long now = System.currentTimeMillis();
                            if (now - lastEmit > 180) {
                                lastEmit = now;
                                int pct = installBytes > 0 ? (int) Math.min(100, copied * 100 / installBytes) : 0;
                                if (pct != lastPct) {
                                    lastPct = pct;
                                    emitModelPackProgress(packName, copied, installBytes);
                                }
                            }
                        }
                    }
                    if (count != pf.size) throw new IOException("文件大小校验失败：" + name);
                    if (!sha256Hex(md).equalsIgnoreCase(pf.sha256)) throw new IOException("SHA-256 校验失败：" + name);
                    pf.verified = true;
                    zis.closeEntry();
                }
            }
            for (ModelPackFile pf : active) {
                if (!pf.verified) throw new IOException("模型包缺少文件：" + pf.path);
            }
            boolean asrChanged = false, ocrChanged = false, parakeetChanged = false, qnnChanged = false, modelsChanged = false;
            for (ModelPackFile pf : active) {
                if (pf.dst.exists() && !pf.dst.delete()) throw new IOException("无法替换已有文件：" + pf.dst.getName());
                if (!pf.tmp.renameTo(pf.dst)) throw new IOException("保存文件失败：" + pf.dst.getAbsolutePath());
                commitStarted = true;
                if ("models".equals(pf.target)) {
                    modelsChanged = true;
                    if ("translation".equals(pf.kind)) translationPath = pf.dst.getAbsolutePath();
                } else if ("asr".equals(pf.target)) {
                    asrChanged = true;
                } else if ("ocr".equals(pf.target)) {
                    ocrChanged = true;
                } else if ("parakeet".equals(pf.target)) {
                    parakeetChanged = true;
                } else if ("parakeet_qnn_internal".equals(pf.target)) {
                    qnnChanged = true;
                }
            }
            if (qnnChanged) deleteParakeetQnnContext(modelStore.parakeetQnnDir());
            if (asrChanged) {
                if (asrController != null) asrController.release();
            } else if (parakeetChanged || qnnChanged) {
                if (asrController != null) asrController.resetParakeet();
            }
            if (ocrChanged) {
                resetOcrEngineLocked();
            }
            if (modelsChanged) {
                serverGen.incrementAndGet();
                stopServerInternal();
            }
            emitModelPackProgress(packName, installBytes, installBytes);
            JSONObject o = new JSONObject();
            o.put("type", "modelPackImported");
            o.put("packId", packId);
            o.put("displayName", packName);
            o.put("packVersion", packVersion);
            o.put("skipped", skipped);
            o.put("translationPath", translationPath == null ? "" : translationPath);
            o.put("models", modelStore.collectModels());
            o.put("asr", asrJson());
            o.put("ocr", ocrJson());
            o.put("parakeet", parakeetJson());
            emit(o);
        } catch (Exception e) {
            if (!commitStarted) {
                for (ModelPackFile pf : active) {
                    if (pf.tmp != null && pf.tmp.exists()) {
                        try { pf.tmp.delete(); } catch (Throwable ignored) {}
                    }
                }
            }
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            emitModelPackError(msg);
        } finally {
            modelPackImporting = false;
        }
    }

    private void importModelFromUri(Uri uri) {
        File tmp = null;
        try {
            String display = queryDisplayName(uri);
            String safe = display.replaceAll("[\\\\/:*?\"<>|]", "_");
            if (!safe.toLowerCase(Locale.ROOT).endsWith(".gguf")) safe = safe + ".gguf";
            long total = querySize(uri);
            File dir = modelStore.externalModelsDir();
            tmp = new File(dir, safe + ".part");
            File dst = new File(dir, safe);
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
                if (in == null) throw new IOException("无法读取选择的文件");
                byte[] buf = new byte[1024 * 1024];
                long copied = 0;
                int n;
                int lastPct = -1;
                long lastEmit = 0;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    copied += n;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit > 120) {
                        lastEmit = now;
                        int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                        if (pct != lastPct) {
                            lastPct = pct;
                            JSONObject o = new JSONObject();
                            o.put("type", "modelImportProgress");
                            o.put("name", display);
                            o.put("progress", pct);
                            o.put("copied", copied);
                            o.put("total", total);
                            emit(o);
                        }
                    }
                }
            }
            if (!modelStore.isGgufFile(tmp) || tmp.length() < 1_000_000L) {
                throw new IOException("选择的文件不是有效的 GGUF 模型");
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("保存模型失败");
            tmp = null;
            JSONObject o = new JSONObject();
            o.put("type", "modelImported");
            o.put("name", dst.getName());
            o.put("path", dst.getAbsolutePath());
            o.put("size", dst.length());
            o.put("models", modelStore.collectModels());
            emit(o);
        } catch (Exception e) {
            if (tmp != null) try {
                tmp.delete();
            } catch (Exception ignored) {
            }
            JSONObject o = new JSONObject();
            try {
                o.put("type", "modelImportError");
                o.put("error", e.toString());
            } catch (Exception ignored) {
            }
            emit(o);
        }
    }

    private void loadTextFromUri(Uri uri) {
        try {
            String name = queryDisplayName(uri);
            String lower = name.toLowerCase(Locale.ROOT);
            String text;
            String kind = "text";
            if (lower.endsWith(".docx")) {
                text = readDocx(uri);
                kind = "docx";
            } else if (lower.endsWith(".doc") || lower.endsWith(".pdf") || lower.endsWith(".pptx")) {
                throw new IOException("暂不支持该格式，请先转为 .docx 或 .txt 后导入");
            } else {
                text = readPlainText(uri);
            }
            text = text.replace("\r\n", "\n").replace('\r', '\n').replaceAll("\n{3,}", "\n\n").trim();
            if (text.length() > MAX_TEXT_CHARS) text = text.substring(0, MAX_TEXT_CHARS) + "\n…（内容过长，已截断）";
            JSONObject o = new JSONObject();
            o.put("type", "fileText");
            o.put("name", name);
            o.put("kind", kind);
            o.put("text", text);
            emit(o);
        } catch (Exception e) {
            JSONObject o = new JSONObject();
            try {
                o.put("type", "fileTextError");
                o.put("error", e.getMessage() == null ? e.toString() : e.getMessage());
            } catch (Exception ignored) {
            }
            emit(o);
        }
    }

    private String readPlainText(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("无法读取文件");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_TEXT_BYTES) throw new IOException("文本文件过大（超过 6MB），请拆分后导入");
                bos.write(buf, 0, n);
            }
            byte[] bytes = bos.toByteArray();
            CharsetDecoder dec = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            try {
                String s = dec.decode(ByteBuffer.wrap(bytes)).toString();
                if (s.startsWith("\uFEFF")) s = s.substring(1);
                return s;
            } catch (CharacterCodingException e) {
                return new String(bytes, Charset.forName("GB18030"));
            }
        }
    }

    private String readDocx(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri); ZipInputStream zis = new ZipInputStream(in)) {
            if (in == null) throw new IOException("无法读取文件");
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if ("word/document.xml".equals(ze.getName())) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    long totalXml = 0;
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        totalXml += n;
                        // 限制正文 XML 大小，防止压缩炸弹把内存撑爆
                        if (totalXml > 32L * 1024 * 1024) throw new IOException("docx 正文过大（超过 32 MB）");
                        bos.write(buf, 0, n);
                    }
                    String xml = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                    String x = xml.replaceAll("(?i)<w:tab[^>]*/>", "\t")
                            .replaceAll("(?i)<w:br[^>]*/>", "\n")
                            .replaceAll("(?i)</w:p>", "\n")
                            .replaceAll("(?i)</w:tc>", "\t");
                    x = x.replaceAll("<[^>]+>", "");
                    return decodeXml(x);
                }
            }
            throw new IOException("docx 内未找到正文 document.xml");
        }
    }

    private String decodeXml(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '&') {
                int semi = s.indexOf(';', i + 1);
                if (semi > i && semi - i <= 10) {
                    String ent = s.substring(i + 1, semi);
                    String rep = null;
                    if ("amp".equals(ent)) rep = "&";
                    else if ("lt".equals(ent)) rep = "<";
                    else if ("gt".equals(ent)) rep = ">";
                    else if ("quot".equals(ent)) rep = "\"";
                    else if ("apos".equals(ent)) rep = "'";
                    else if ("nbsp".equals(ent)) rep = " ";
                    else if (ent.startsWith("#x") || ent.startsWith("#X")) {
                        try {
                            rep = new String(Character.toChars(Integer.parseInt(ent.substring(2), 16)));
                        } catch (Exception ignored) {
                        }
                    } else if (ent.startsWith("#")) {
                        try {
                            rep = new String(Character.toChars(Integer.parseInt(ent.substring(1))));
                        } catch (Exception ignored) {
                        }
                    }
                    if (rep != null) {
                        sb.append(rep);
                        i = semi + 1;
                        continue;
                    }
                }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    private void exportToUri(Uri uri) {
        boolean docx = "docx".equals(pendingExportKind);
        try (OutputStream out = getContentResolver().openOutputStream(uri, docx ? "w" : "wt")) {
            if (out == null) throw new IOException("无法写入目标文件");
            if (docx) {
                OcrDocxWriter.write(out, pendingExportSource, pendingExportTranslation);
            } else {
                out.write(pendingExportContent.getBytes(StandardCharsets.UTF_8));
            }
            out.flush();
            JSONObject o = new JSONObject();
            o.put("type", "exported");
            o.put("name", pendingExportName);
            emit(o);
        } catch (Exception e) {
            JSONObject o = new JSONObject();
            try {
                o.put("type", "exportError");
                o.put("error", e.toString());
            } catch (Exception ignored) {
            }
            emit(o);
        }
    }
}
