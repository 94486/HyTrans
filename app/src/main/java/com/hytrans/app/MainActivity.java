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
import android.media.projection.MediaProjectionManager;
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
import android.provider.Settings;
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

/**
 * 主 Activity：承载 WebView 前端与全部 {@code window.Android.*} 桥接能力。
 *
 * <p>职责：
 * <ul>
 *   <li>WebView 初始化与导航白名单（仅允许 assets/www，外链交系统浏览器）；</li>
 *   <li>模型/语音/OCR 文件导入导出、FullPack 模型包安装、跨 App HTP 互斥广播；</li>
 *   <li>录音调度（识别逻辑委托 {@link AsrController}）、OCR 识别、系统 TTS 朗读；</li>
 *   <li>局域网翻译服务的前台服务启停与状态桥接（服务主体见 {@link LanServerService}）。</li>
 * </ul>
 *
 * <p>双版本通过 {@code R.string.variant_mode} 区分（{@link #isVoxVariant()}）；
 * 翻译引擎生命周期由 {@link EngineHost} 管理。
 */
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
    private static final int REQ_LAN_NOTIF = 1012;
    private static final int REQ_FLOAT_OVERLAY = 1013;
    private static final int REQ_FLOAT_CAPTURE = 1014;
    private static final int REQ_FLOAT_NOTIF = 1015;
    private static final String PARAKEET_MODEL_NAME = ModelStore.PARAKEET_MODEL_NAME;
    private static final String PARAKEET_MODEL_URL = "https://hf-mirror.com/handy-computer/parakeet-tdt-0.6b-v3-gguf/resolve/main/parakeet-tdt-0.6b-v3-Q4_K_M.gguf";
    private static final long PARAKEET_MODEL_SIZE = 485_425_504L;
    private static final long PARAKEET_MIN_SIZE = ModelStore.PARAKEET_MIN_SIZE;
    private static final int MAX_TEXT_CHARS = 800_000;
    private static final long MAX_TEXT_BYTES = 20L * 1024 * 1024;
    private static final long MAX_DOCX_BYTES = 20L * 1024 * 1024;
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

    private EngineHost engineHost;
    private Runnable lanUiListener;
    private Runnable floatingUiListener;
    private boolean pendingLanStart = false;
    private boolean pendingFloatEnable = false;

    private final EngineHost.Listener engineListener = new EngineHost.Listener() {
        @Override
        public void onServerStatus(JSONObject snapshot) {
            emitStatus();
            if (LanServerService.isRunning()) LanServerService.onEngineStatusChanged(MainActivity.this);
        }

        @Override
        public void onBusyChanged() {
            updateAsrThreadBudget();
        }
    };

    private boolean isVoxVariant() {
        return "voxnexus".equals(getString(R.string.variant_mode));
    }

    private String sharedText = "";
    private String pendingExportContent = "";
    private String pendingExportName = "";
    private String pendingExportKind = "text";
    private String pendingExportSource = "";
    private String pendingExportTranslation = "";
    /** 最近一次导入的原始 DOCX 字节：导出时用于保留样式/表格/列表/页眉页脚。 */
    private byte[] pendingDocxOriginal;
    private String pendingDocxPairsJson = "";
    private boolean pendingDocxBilingual = false;
    private boolean docTaskActive = false;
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
    /** 语音请求代次：每次开始录音自增，取消时也自增；迟到结果/回调据此丢弃。 */
    private volatile int voiceEpoch = 0;
    private volatile boolean parakeetQnnImporting = false;
    private volatile boolean modelPackImporting = false;
    private volatile String asrStateStr = "idle";
    private volatile String intercomSide = null;
    private ModelStore modelStore;
    private AsrController asrController;
    private BroadcastReceiver htpPeerReceiver;

    private final AsrController.Listener asrListener = new AsrController.Listener() {
        @Override
        public void onPartial(String text, String side, int requestGen) {
            if (requestGen != voiceEpoch) return;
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
        public void onStreamResult(String text, String engine, String side, long elapsedMs, long audioMs, int threads, int requestGen) {
            if (requestGen != voiceEpoch) return;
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
        public void onStreamError(Throwable error, String side, int requestGen) {
            if (requestGen != voiceEpoch) return;
            asrBusy = false;
            asrStateStr = "idle";
            String msg = error == null ? "未知错误" : (error.getMessage() == null ? error.toString() : error.getMessage());
            emitAsrError("语音识别失败：" + msg, side);
            emitAsrState("idle", side);
        }
    };

    // ---------------- 生命周期 / WebView / 分享入口 ----------------

    /** 初始化 WebView 安全设置、JS 桥、TTS、HTP 广播接收器与清理任务，最后加载内置前端页面。 */
    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final int brandTopbar = getColor(R.color.brand_topbar);
        getWindow().setStatusBarColor(brandTopbar);
        getWindow().setNavigationBarColor(brandTopbar);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(false);
        }

        handleShareIntent(getIntent());
        installCrashHandler();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(brandTopbar);
        webView = new WebView(this);
        webView.setBackgroundColor(getColor(R.color.brand_bg_light));
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        // 页面只需读取打包的 assets/www；禁用文件系统访问（assets 仍可通过 file:///android_asset 加载）
        s.setAllowFileAccess(false);
        // 仅对本机推理服务（127.0.0.1）放宽同源限制；外部页面跳转由 shouldOverrideUrlLoading 拦截
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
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
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                Uri uri = request == null ? null : request.getUrl();
                return handleNavigationRequest(uri);
            }
        });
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

        modelStore = new ModelStore(this);
        engineHost = EngineHost.get(this);
        engineHost.addListener(engineListener);
        lanUiListener = () -> mainHandler.post(() -> {
            if (!isFinishing() && !isDestroyed()) emitLanServerStatus();
        });
        LanServerService.setUiListener(lanUiListener);
        floatingUiListener = () -> mainHandler.post(() -> {
            if (!isFinishing() && !isDestroyed()) emitFloatingTranslateStatus();
        });
        FloatingTranslateService.setUiListener(floatingUiListener);
        asrController = new AsrController(modelStore, asrListener);
        modelStore.ensureModelDir();
        initTts();
        registerHtpPeerReceiver();
        runIo(this::cleanupStaleOcrPhotos);
        webView.loadUrl("file:///android_asset/www/index.html");
    }

    /**
     * WebView 只允许加载应用内置页面（file:///android_asset/www/），避免远程页面获得 Android JS 桥权限。
     * http/https 跳转交给外部浏览器，其余 scheme（intent/content/file 越界等）直接阻止。
     *
     * @return true 表示拦截当前导航，不交给 WebView 加载。
     */
    private boolean handleNavigationRequest(Uri uri) {
        if (uri == null) return true;
        String scheme = uri.getScheme();
        String path = uri.getPath();
        if ("file".equalsIgnoreCase(scheme) && path != null && path.startsWith("/android_asset/www/")) {
            return false;
        }
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception e) {
                toast("无法打开链接");
            }
            return true;
        }
        Log.w(TAG, "Blocked WebView navigation: " + scheme + " path=" + path);
        return true;
    }

    private String appVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /**
     * 注册跨 App HTP 互斥广播（仅本机已安装对端时才可能收到）：
     * VoxTrans 收到 RELEASE_QNN 释放 Parakeet QNN；HyTrans 收到 STOP_ENGINE 时若正用 Hexagon 则停止引擎。
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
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
                    if (!isVoxVariant() && engineHost != null
                            && EngineCapabilities.BACKEND_HEXAGON.equals(engineHost.getBackend())) {
                        runIo(() -> {
                            if (engineHost != null) engineHost.stopAsync();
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

    /** 销毁时释放录音/ASR/OCR/TTS/WebView 等资源；若局域网服务仍在运行，则保留引擎进程供其继续服务。 */
    @Override
    protected void onDestroy() {
        if (docTaskActive) {
            docTaskActive = false;
            try { DocTaskService.stop(this); } catch (Throwable ignored) {}
        }
        pendingDocxOriginal = null;
        cancelVoiceInternal(false);
        if (htpPeerReceiver != null) {
            try { unregisterReceiver(htpPeerReceiver); } catch (Throwable ignored) {}
            htpPeerReceiver = null;
        }
        if (asrController != null) asrController.release();
        // 悬浮翻译运行期间保留 OCR 引擎，避免服务下次翻译重新加载模型
        if (!FloatingTranslateService.isRunning()) {
            try { OcrEngine.INSTANCE.reset(); } catch (Throwable ignored) {}
        }
        if (pendingOcrCameraUri != null) {
            deleteOcrCameraUri(pendingOcrCameraUri);
            pendingOcrCameraUri = null;
        }
        ioExecutor.shutdownNow();
        LanServerService.clearUiListener(lanUiListener);
        FloatingTranslateService.clearUiListener(floatingUiListener);
        if (engineHost != null) {
            engineHost.removeListener(engineListener);
            if (!LanServerService.isRunning() && !FloatingTranslateService.isRunning()) engineHost.stopAsync();
        }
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

    /** 统一提交一次性 IO/导入/识别任务到 hytrans-io 线程池；池已关闭时静默忽略。 */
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

    /** 释放 OCR 引擎并通知前端 loaded 状态；识别中则延迟到识别结束。悬浮翻译运行期间保留 OCR 引擎。 */
    private void releaseOcrInternal() {
        if (FloatingTranslateService.isRunning()) return;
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
        if (engineHost != null) engineHost.trimVoxWorkers(1);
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
        if (MemoryBudget.needEvictBeforeLoad(availableMemMb(), needMb) && engineHost != null) engineHost.trimVoxWorkers(1);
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
        if (asrController == null || engineHost == null) return;
        boolean vox = isVoxVariant();
        String backend = engineHost.getBackend();
        boolean cpuTranslation = vox || !EngineCapabilities.BACKEND_HEXAGON.equals(backend);
        boolean overlap = engineHost.isAnyBusy() && cpuTranslation;
        int transThreads = vox ? 1 : Math.max(1, engineHost.getThreads());
        asrController.setTranslationOverlap(overlap, transThreads);
    }

    // ---------------- 崩溃日志 / OCR 临时照片清理 ----------------

    /** 安装全局未捕获异常处理器：堆栈写入轮转文件 files/crash.log（≤512KB），随后交回系统默认处理。 */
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

    /** 清理 24 小时前遗留的 OCR 拍照临时照片（Pictures/HyTrans/OCR_*.jpg）。 */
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

    // ---------------- 系统 TTS（朗读译文） ----------------
    // ttsSeq 每次朗读自增，回调按序号丢弃过期结果；引擎不支持目标语言时依次尝试回退语言/其他 TTS 引擎。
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

    // ---------------- 模型/引擎状态与事件广播 ----------------

    /** 向 WebView 派发原生事件：经 window.onNativeEvent(e) 以 JSON 对象传入（主线程执行）。 */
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
        return engineHost == null ? new JSONObject() : engineHost.statusJson();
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

    // ---------------- 语音识别（SenseVoice / Parakeet：录音、识别与模型管理） ----------------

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

    /** 开始一轮采集：校验路由与权限后启动 AudioRecord 与分段流式 worker，保存本轮 voiceEpoch。 */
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
            final int voiceGen = ++voiceEpoch;
            asrController.startStream(intercomSide, voiceGen);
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
        final int voiceGen = voiceEpoch;
        if (streaming) {
            asrController.finishStream(pcm, tailStart, durMs, System.currentTimeMillis());
            return;
        }
        final byte[] audio = pcm;
        runIo(() -> recognizePcm(audio, durMs, icSide, voiceGen));
    }

    /**
     * 在 IO 线程完成一次整段识别：必要时懒加载引擎，调用当前路由引擎识别并发出 asrResult。
     * requestGen 与当前 voiceEpoch 不一致说明本轮已被取消/替换，直接返回不产生任何事件。
     */
    private void recognizePcm(byte[] pcm, long durMs, String icSide, int requestGen) {
        if (requestGen != voiceEpoch) return;
        String engine = asrController.getRequestEngine();
        String lang = asrController.getRequestLang();
        try {
            float[] samples = AsrController.pcmToSamples(pcm);
            if (!asrController.isEngineLoaded(engine) || asrController.needsThreadReload(engine)) {
                asrStateStr = "loading";
                emitAsrState("loading", icSide);
                String err = asrController.ensureEngineLoaded(engine);
                if (requestGen != voiceEpoch) return;
                if (err != null && !err.isEmpty()) throw new IllegalStateException(err);
                asrStateStr = "processing";
                emitAsrState("processing", icSide);
            }
            long t0 = System.currentTimeMillis();
            String text = asrController.recognizeLoaded(engine, samples, lang);
            if (requestGen != voiceEpoch) return;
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
            if (requestGen != voiceEpoch) return;
            asrBusy = false;
            asrStateStr = "idle";
            emitAsrError("语音识别失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()), icSide);
            emitAsrState("idle", icSide);
        }
    }

    private void cancelVoiceInternal(boolean emitEvent) {
        recording = false;
        voiceEpoch++;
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
                    TransferIO.copy(in, out, total, 1024 * 1024, 180, System::currentTimeMillis,
                            progressEmitter("asrProgress", "import", display, total));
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
                TransferIO.copy(in, out, total, 1024 * 1024, 180, System::currentTimeMillis,
                        progressEmitter("parakeetProgress", "import", display, total));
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
        downloadVerified("parakeetProgress", url, dst, displayName, expectedSize, tmp -> {
            if (tmp.length() < PARAKEET_MIN_SIZE || !modelStore.isGgufFile(tmp)) return "下载文件无效";
            if (!ModelStore.sha256Matches(tmp, PARAKEET_SHA)) return "下载文件校验失败（SHA-256 不匹配）";
            return "";
        });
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
                    TransferIO.copy(in, out, total, 1024 * 1024, 180, System::currentTimeMillis,
                            progressEmitter("parakeetProgress", "import", display, total));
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
        final String expectedSha = dst.getName().endsWith("tokens.txt") ? ASR_TOKENS_SHA : ASR_MODEL_SHA;
        downloadVerified("asrProgress", url, dst, displayName, expectedSize, tmp ->
                ModelStore.sha256Matches(tmp, expectedSha) ? "" : "下载文件校验失败（SHA-256 不匹配）");
    }

    /** 统一下载入口：进度事件、.part 临时文件、失败清理与校验都走 HttpDownloader。 */
    private void downloadVerified(String eventType, String url, File dst, String displayName, long expectedSize,
                                  HttpDownloader.Validator validator) throws IOException {
        final int[] lastPct = {-2};
        HttpDownloader.download(url, dst, expectedSize, "HyTrans/" + appVersionName() + " Android", validator,
                System::currentTimeMillis, (copied, total) -> {
                    int pct = total > 0 ? (int) Math.min(100, copied * 100 / total) : -1;
                    if (pct == lastPct[0]) return;
                    lastPct[0] = pct;
                    emitTransferProgress(eventType, "download", displayName, copied, total);
                });
    }

    private void emitTransferProgress(String type, String stage, String name, long copied, long total) {
        try {
            JSONObject o = new JSONObject();
            o.put("type", type);
            if (stage != null) o.put("stage", stage);
            o.put("name", name);
            o.put("progress", total > 0 ? (int) Math.min(100, copied * 100 / total) : -1);
            o.put("copied", copied);
            o.put("total", total);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private TransferIO.ProgressListener progressEmitter(String type, String stage, String name, long total) {
        final int[] lastPct = {-2};
        return (copied, t) -> {
            int pct = t > 0 ? (int) Math.min(100, copied * 100 / t) : -1;
            if (pct == lastPct[0]) return;
            lastPct[0] = pct;
            emitTransferProgress(type, stage, name, copied, t);
        };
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
        } else if (requestCode == REQ_LAN_NOTIF) {
            // 无论通知权限是否授予都启动服务（未授权时通知不显示在抽屉，但前台服务仍运行）
            if (pendingLanStart) {
                pendingLanStart = false;
                LanServerService.start(MainActivity.this);
            }
        } else if (requestCode == REQ_FLOAT_NOTIF) {
            // 通知权限非必需：无论是否授予都继续悬浮窗/录屏授权流程
            if (pendingFloatEnable) {
                pendingFloatEnable = false;
                continueEnableFloating();
            }
        }
    }

    // ---------------- 局域网翻译服务桥接 ----------------

    private void emitLanServerStatus() {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "lanServerStatus");
            o.put("data", LanServerService.statusSnapshot(this));
            emit(o);
        } catch (Exception ignored) {
        }
    }

    // ---------------- 悬浮翻译（文档/OCR 页开关 → 悬浮球抓屏 OCR + 翻译） ----------------

    private void emitFloatingTranslateStatus() {
        try {
            JSONObject o = new JSONObject();
            o.put("type", "floatingTranslateStatus");
            o.put("data", FloatingTranslateService.statusSnapshot(this));
            emit(o);
        } catch (Exception ignored) {
        }
    }

    /**
     * 开启悬浮翻译的第一步（主线程）：校验 OCR 模型与翻译引擎 → 通知权限（Android 13+，可选）→
     * 悬浮窗权限 → MediaProjection 录屏授权 → 启动 {@link FloatingTranslateService}。
     */
    private void beginEnableFloating() {
        if (FloatingTranslateService.isRunning()) {
            emitFloatingTranslateStatus();
            return;
        }
        FloatingTranslateService.clearLastError();
        if (!modelStore.ocrReady()) {
            FloatingTranslateService.setLastError("OCR 模型未就绪，请先下载或导入 PP-OCRv6 模型");
            emitFloatingTranslateStatus();
            return;
        }
        if (engineHost == null || !engineHost.isReady()) {
            FloatingTranslateService.setLastError("翻译引擎未就绪，请先加载翻译模型");
            emitFloatingTranslateStatus();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingFloatEnable = true;
            try {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_FLOAT_NOTIF);
                return;
            } catch (Exception e) {
                pendingFloatEnable = false;
            }
        }
        continueEnableFloating();
    }

    /** 通知权限步骤之后：检查并申请悬浮窗权限，已具备则进入录屏授权。 */
    private void continueEnableFloating() {
        if (!Settings.canDrawOverlays(this)) {
            pendingFloatEnable = true;
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(i, REQ_FLOAT_OVERLAY);
            } catch (Exception e) {
                pendingFloatEnable = false;
                FloatingTranslateService.setLastError("无法打开悬浮窗权限设置页");
                emitFloatingTranslateStatus();
            }
            return;
        }
        requestFloatingCapture();
    }

    /** 申请 MediaProjection 录屏授权；结果在 onActivityResult 中处理。 */
    private void requestFloatingCapture() {
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (mpm == null) {
                FloatingTranslateService.setLastError("系统不支持录屏授权");
                emitFloatingTranslateStatus();
                return;
            }
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_FLOAT_CAPTURE);
        } catch (Exception e) {
            FloatingTranslateService.setLastError("无法发起录屏授权：" + e.getMessage());
            emitFloatingTranslateStatus();
        }
    }

    // ---------------- OCR（PP-OCRv6 small / RapidOCRLite：识别与模型管理） ----------------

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
        final String expectedSha = ocrShaFor(dst.getName());
        downloadVerified("ocrProgress", url, dst, displayName, expectedSize, tmp -> {
            if (tmp.length() < 1024) return "下载文件无效";
            if (!ModelStore.sha256Matches(tmp, expectedSha)) return "下载文件校验失败（SHA-256 不匹配）";
            return "";
        });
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
                    TransferIO.copy(in, out, total, 1024 * 1024, 180, System::currentTimeMillis,
                            progressEmitter("ocrProgress", "import", display, total));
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

    // ---------------- Bridge（window.Android.* 前端接口） ----------------
    // 所有方法在 WebView 的 JavaBridge 线程被调用：耗时操作自行切后台线程，UI 操作切主线程。
    // 字段与协议变更需同步更新 docs/ARCHITECTURE.md 第 7 节。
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

        /** 汇总诊断文本（版本/设备/内存/引擎/ASR/OCR/预热/局域网服务/日志尾部），供「复制诊断信息」使用。 */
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
                        .append(" translationBusy=").append(engineHost != null && engineHost.isLocalBusy()).append(nl);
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
            try {
                JSONObject lan = LanServerService.statusSnapshot(MainActivity.this);
                sb.append("lanServer=").append(lan.optBoolean("running") ? "running" : "stopped")
                        .append(" port=").append(lan.optInt("port"))
                        .append(" addresses=").append(lan.optJSONArray("addresses") == null ? 0 : lan.optJSONArray("addresses").length())
                        .append(" error=").append(lan.optString("error")).append(nl);
            } catch (Exception ignored) {
            }
            try {
                JSONObject ft = FloatingTranslateService.statusSnapshot(MainActivity.this);
                sb.append("floatingTranslate=").append(ft.optBoolean("running") ? "running" : (ft.optBoolean("starting") ? "starting" : "stopped"))
                        .append(" translating=").append(ft.optBoolean("translating"))
                        .append(" theme=").append(ft.optString("bgTheme"))
                        .append(" hasTranslation=").append(ft.optBoolean("hasTranslation"))
                        .append(" visible=").append(ft.optBoolean("visible"))
                        .append(" count=").append(ft.optInt("count"))
                        .append(" overlayPermission=").append(ft.optBoolean("overlayPermission"))
                        .append(" error=").append(ft.optString("error")).append(nl);
            } catch (Exception ignored) {
            }
            sb.append("ttsReady=").append(ttsReady).append(" ttsInitFailed=").append(ttsInitFailed)
                    .append(" ttsEngine=").append(ttsEngineName())
                    .append(" ttsLocale=").append(Locale.getDefault().toLanguageTag()).append(nl);
            sb.append("--- llama-server.log ---").append(nl).append(tailLogText(engineHost == null ? null : engineHost.getServerLogFile(), 1800)).append(nl);
            sb.append("--- voxnexus.log ---").append(nl).append(tailLogText(engineHost == null ? new File(getFilesDir(), "voxnexus.log") : engineHost.getVoxLogFile(), 1200)).append(nl);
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
            if (engineHost != null) engineHost.setLocalBusy(busy);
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
            return engineHost == null ? "{\"ok\":false,\"error\":\"引擎未初始化\"}"
                    : engineHost.voxTranslate(text, src, tgt);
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

        /** 启动翻译引擎；optionsJson 仅 HyTrans 用于指定 backend（cpu/hexagon），VoxTrans 忽略。 */
        @JavascriptInterface
        public void startServer(String modelPath, int threads, int ctx, String optionsJson) {
            if (engineHost != null) engineHost.startServer(modelPath, threads, ctx, optionsJson);
        }

        @JavascriptInterface
        public void stopServer() {
            if (engineHost != null) engineHost.stopAsync();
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

        /** 打开 SAF 选择 FullPack zip；解析与安装转后台线程，结果经 modelPackImported / modelPackError 返回。 */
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

        /** 文档翻译导出 DOCX：pairsJson 为 [{src,tgt}]；有原始 docx 时保留样式回写，否则生成对照 DOCX。 */
        @JavascriptInterface
        public void exportDocx(String filename, String pairsJson, boolean bilingual) {
            pendingExportKind = "docx-pairs";
            pendingExportName = (filename == null || filename.trim().isEmpty()) ? "hytrans-export.docx" : filename.trim();
            pendingExportContent = "";
            pendingDocxPairsJson = pairsJson == null ? "[]" : pairsJson;
            pendingDocxBilingual = bilingual;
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

        /** 大文档翻译前台任务：切后台/息屏时保持进度并在通知栏显示。 */
        @JavascriptInterface
        public void setDocForeground(boolean on, String progress) {
            mainHandler.post(() -> {
                try {
                    if (on) {
                        if (!docTaskActive) {
                            docTaskActive = true;
                            DocTaskService.start(MainActivity.this, progress == null ? "" : progress);
                        } else {
                            DocTaskService.update(MainActivity.this, progress == null ? "" : progress);
                        }
                    } else if (docTaskActive) {
                        docTaskActive = false;
                        DocTaskService.stop(MainActivity.this);
                    }
                } catch (Throwable ignored) {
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
        public String getLanServerStatus() {
            return LanServerService.statusSnapshot(MainActivity.this).toString();
        }

        @JavascriptInterface
        public String getFloatingTranslateStatus() {
            return FloatingTranslateService.statusSnapshot(MainActivity.this).toString();
        }

        /** 写入悬浮翻译使用的语言/风格/术语表（与文档/OCR 页当前选择保持一致）。 */
        @JavascriptInterface
        public void setFloatingTranslateConfig(final String source, final String target,
                                               final String style, final String glossaryJson) {
            try {
                FloatingTranslateConfig.set(MainActivity.this, source, target, style, glossaryJson);
            } catch (Throwable ignored) {
            }
        }

        /** 设置悬浮译文底色（light=浅色底 / dark=深色底，全屏统一）；运行中立即重绘已有译文。 */
        @JavascriptInterface
        public void setFloatingTranslateBgTheme(final String theme) {
            try {
                FloatingTranslateConfig.setBgTheme(MainActivity.this, theme);
                FloatingTranslateService.notifyThemeChanged();
                emitFloatingTranslateStatus();
            } catch (Throwable ignored) {
            }
        }

        /**
         * 开/关悬浮翻译（悬浮球开关位于文档/OCR 页）：
         * 开启先走通知权限（可选）→ 悬浮窗权限 → 录屏授权，授权成功后启动前台服务；
         * 关闭直接停止服务并移除悬浮球与译文。
         */
        @JavascriptInterface
        public void setFloatingTranslateEnabled(final boolean enabled) {
            mainHandler.post(() -> {
                if (!enabled) {
                    pendingFloatEnable = false;
                    FloatingTranslateService.stop(MainActivity.this);
                    emitFloatingTranslateStatus();
                    return;
                }
                beginEnableFloating();
            });
        }

        /** 开/关局域网翻译服务：Android 13+ 首次开启先申请通知权限，拒绝也照常启动（仅通知不显示）。 */
        @JavascriptInterface
        public void setLanServerEnabled(final boolean enabled) {
            mainHandler.post(() -> {
                if (!enabled) {
                    pendingLanStart = false;
                    LanServerService.stop(MainActivity.this);
                    return;
                }
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    pendingLanStart = true;
                    try {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_LAN_NOTIF);
                    } catch (Exception e) {
                        pendingLanStart = false;
                        LanServerService.start(MainActivity.this);
                    }
                    return;
                }
                LanServerService.start(MainActivity.this);
            });
        }

        @JavascriptInterface
        public String setLanServerPort(int port) {
            JSONObject r = new JSONObject();
            try {
                if (LanServerService.isRunning()) {
                    r.put("ok", false);
                    r.put("error", "请先停止服务再修改端口");
                    return r.toString();
                }
                LanConfig cfg = new LanConfig(MainActivity.this);
                if (!cfg.setPort(port)) {
                    r.put("ok", false);
                    r.put("error", "端口范围为 1024–65535");
                    return r.toString();
                }
                r.put("ok", true);
                r.put("port", cfg.getPort());
                LanServerService.clearLastError();
                emitLanServerStatus();
            } catch (Exception e) {
                try {
                    r.put("ok", false);
                    r.put("error", String.valueOf(e));
                } catch (Exception ignored) {
                }
            }
            return r.toString();
        }

        @JavascriptInterface
        public String setLanIdleStopMin(int minutes) {
            JSONObject r = new JSONObject();
            try {
                LanConfig cfg = new LanConfig(MainActivity.this);
                cfg.setIdleStopMin(minutes);
                r.put("ok", true);
                r.put("idleStopMin", cfg.getIdleStopMin());
                emitLanServerStatus();
            } catch (Exception e) {
                try {
                    r.put("ok", false);
                    r.put("error", String.valueOf(e));
                } catch (Exception ignored) {
                }
            }
            return r.toString();
        }

        /** 可选 API Key 访问保护开关：默认关闭；开启后 /v1/* 需要 Bearer 或 X-API-Key。 */
        @JavascriptInterface
        public String setLanApiKeyEnabled(boolean enabled) {
            JSONObject r = new JSONObject();
            try {
                LanConfig cfg = new LanConfig(MainActivity.this);
                if (enabled) cfg.getApiKey();
                cfg.setApiKeyEnabled(enabled);
                r.put("ok", true);
                r.put("enabled", cfg.isApiKeyEnabled());
                r.put("key", cfg.getApiKey());
                emitLanServerStatus();
            } catch (Exception e) {
                try {
                    r.put("ok", false);
                    r.put("error", String.valueOf(e));
                } catch (Exception ignored) {
                }
            }
            return r.toString();
        }

        @JavascriptInterface
        public String regenerateLanApiKey() {
            JSONObject r = new JSONObject();
            try {
                LanConfig cfg = new LanConfig(MainActivity.this);
                String key = cfg.regenerateApiKey();
                r.put("ok", true);
                r.put("enabled", cfg.isApiKeyEnabled());
                r.put("key", key);
                emitLanServerStatus();
            } catch (Exception e) {
                try {
                    r.put("ok", false);
                    r.put("error", String.valueOf(e));
                } catch (Exception ignored) {
                }
            }
            return r.toString();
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
        return engineHost != null && engineHost.isModelActive(path);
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
        if (requestCode == REQ_FLOAT_OVERLAY) {
            if (pendingFloatEnable) {
                pendingFloatEnable = false;
                if (Settings.canDrawOverlays(this)) {
                    requestFloatingCapture();
                } else {
                    FloatingTranslateService.setLastError("未授予悬浮窗权限，无法开启悬浮翻译");
                    emitFloatingTranslateStatus();
                }
            }
            return;
        }
        if (requestCode == REQ_FLOAT_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                try {
                    FloatingTranslateService.start(this, resultCode, data);
                } catch (Throwable t) {
                    FloatingTranslateService.setLastError("启动悬浮翻译失败：" + t.getMessage());
                    emitFloatingTranslateStatus();
                }
            } else {
                FloatingTranslateService.setLastError("已取消录屏授权，悬浮翻译未开启");
                emitFloatingTranslateStatus();
            }
            return;
        }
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

    // ---------------- FullPack 模型包安装 ----------------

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
        emitTransferProgress("modelImportProgress", null, name, copied, total);
    }

    private static String sha256Hex(MessageDigest md) {
        byte[] d = md.digest();
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        return sb.toString();
    }

    private ModelPackPlan.DeviceProfile currentDeviceProfile() {
        String soc = "";
        try {
            if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null) soc = Build.SOC_MODEL;
        } catch (Throwable ignored) {
        }
        return new ModelPackPlan.DeviceProfile(Build.HARDWARE, soc, Build.BOARD);
    }

    private static boolean matchesDeviceConstraints(ModelPackPlan.DeviceProfile profile, JSONObject c) {
        if (c == null) return true;
        List<String> socModels = new ArrayList<>();
        JSONArray sos = c.optJSONArray("socModels");
        if (sos != null) {
            for (int i = 0; i < sos.length(); i++) socModels.add(sos.optString(i, ""));
        }
        return profile.matches(c.optBoolean("qualcomm", false), socModels);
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

    /**
     * 从 SAF 选中的 zip 安装 FullPack：manifest 校验 → 规划（设备约束/空间/路径安全）→ 解压校验 SHA-256
     * → 原子提交（{@link ModelPackCommitter}）→ 清理 QNN context 与引擎状态 → 发 modelPackImported。
     * 任一步失败发 modelPackError，旧模型保持可用。
     */
    private void importModelPackFromUri(Uri uri) {
        if (recording || asrBusy || parakeetDownloading || parakeetQnnImporting || asrImporting || modelPackImporting || ocrRunning) {
            emitModelPackError("正在处理语音或模型，请稍候");
            return;
        }
        modelPackImporting = true;
        ModelPackPlan.Plan plan = null;
        try {
            String variant = getString(R.string.variant_mode);
            String uriName = queryDisplayName(uri);
            InputStream raw = getContentResolver().openInputStream(uri);
            if (raw == null) throw new IOException("无法读取模型包文件");
            String packId = "";
            String packName = uriName;
            String packVersion = "";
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
                ModelPackPlan.DeviceProfile profile = currentDeviceProfile();
                List<ModelPackPlan.FileSpec> specs = new ArrayList<>();
                for (int i = 0; i < filesArr.length(); i++) {
                    JSONObject f = filesArr.optJSONObject(i);
                    if (f == null) continue;
                    String path = f.optString("path", "").replace('\\', '/');
                    String target = f.optString("target", "");
                    String kind = f.optString("kind", "");
                    long size = f.optLong("size", -1);
                    String sha = f.optString("sha256", "");
                    boolean required = f.optBoolean("required", true);
                    boolean supported = matchesDeviceConstraints(profile, f.optJSONObject("deviceConstraints"));
                    long extra = f.optLong("extraRequiredBytes", 0);
                    specs.add(new ModelPackPlan.FileSpec(path, kind, target, size, sha, required, supported, extra));
                }
                plan = ModelPackPlan.build(specs);
                for (ModelPackPlan.Entry e : plan.active) {
                    e.dst = packTargetFile(e.target, e.destName);
                    e.tmp = new File(e.dst.getParentFile(), e.destName + ".packpart");
                }
                long installBytes = plan.installBytes;
                long required = plan.requiredBytes(ModelPackPlan.DEFAULT_HEADROOM_BYTES);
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
                    ModelPackPlan.Entry pf = plan.entry(name);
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
            for (ModelPackPlan.Entry pf : plan.active) {
                if (!pf.verified) throw new IOException("模型包缺少文件：" + pf.path);
            }
            boolean asrChanged = false, ocrChanged = false, parakeetChanged = false, qnnChanged = false, modelsChanged = false;
            for (ModelPackPlan.Entry pf : plan.active) {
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
            // 先备份旧文件再替换，任一步失败回滚（避免逐文件删除/重命名导致半安装状态）
            ModelPackCommitter.commit(plan.active);
            if (qnnChanged) deleteParakeetQnnContext(modelStore.parakeetQnnDir());
            if (asrChanged) {
                if (asrController != null) asrController.release();
            } else if (parakeetChanged || qnnChanged) {
                if (asrController != null) asrController.resetParakeet();
            }
            if (ocrChanged) {
                resetOcrEngineLocked();
            }
            if (modelsChanged && engineHost != null) {
                engineHost.stopBlocking();
            }
            emitModelPackProgress(packName, plan.installBytes, plan.installBytes);
            JSONObject o = new JSONObject();
            o.put("type", "modelPackImported");
            o.put("packId", packId);
            o.put("displayName", packName);
            o.put("packVersion", packVersion);
            o.put("skipped", plan.skipped);
            o.put("translationPath", translationPath == null ? "" : translationPath);
            o.put("models", modelStore.collectModels());
            o.put("asr", asrJson());
            o.put("ocr", ocrJson());
            o.put("parakeet", parakeetJson());
            emit(o);
        } catch (Exception e) {
            if (plan != null) {
                for (ModelPackPlan.Entry pf : plan.active) {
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

    // ---------------- 单文件模型 / 文本 / 文档的导入与导出 ----------------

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
                TransferIO.copy(in, out, total, 1024 * 1024, 120, System::currentTimeMillis,
                        progressEmitter("modelImportProgress", null, display, total));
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
            pendingDocxOriginal = null;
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
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("无法读取文件");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_DOCX_BYTES) throw new IOException("文档过大（超过 20MB），请拆分后导入");
                bos.write(buf, 0, n);
            }
            byte[] raw = bos.toByteArray();
            String text = DocxReader.read(new ByteArrayInputStream(raw));
            // 仅在解析成功后才保留原始字节，供导出时按原样式回写
            pendingDocxOriginal = raw;
            return text;
        }
    }

    private static List<DocxRewriter.Pair> parseDocxPairs(String json) {
        List<DocxRewriter.Pair> pairs = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return pairs;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                pairs.add(new DocxRewriter.Pair(o.optString("src", ""), o.optString("tgt", "")));
            }
        } catch (Exception ignored) {
        }
        return pairs;
    }

    private void exportToUri(Uri uri) {
        boolean docx = "docx".equals(pendingExportKind) || "docx-pairs".equals(pendingExportKind);
        try (OutputStream out = getContentResolver().openOutputStream(uri, docx ? "w" : "wt")) {
            if (out == null) throw new IOException("无法写入目标文件");
            if ("docx".equals(pendingExportKind)) {
                OcrDocxWriter.write(out, pendingExportSource, pendingExportTranslation);
            } else if ("docx-pairs".equals(pendingExportKind)) {
                List<DocxRewriter.Pair> pairs = parseDocxPairs(pendingDocxPairsJson);
                DocxRewriter.rewriteOrGenerate(pendingDocxOriginal, out, pairs, pendingDocxBilingual);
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
