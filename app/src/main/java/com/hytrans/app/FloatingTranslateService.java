package com.hytrans.app;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 悬浮翻译前台服务（mediaProjection 类型）：用 OCR + 本机翻译引擎翻译屏幕上的文字，并原位覆盖显示译文。
 *
 * <p>交互（悬浮球，开启开关在文档/OCR 页）：
 * <ul>
 *   <li>单击悬浮球：抓屏 → OCR → 逐块翻译 → 原位覆盖译文；已有译文时再次单击会重新抓屏翻译（重新翻译）；</li>
 *   <li>双击悬浮球：显示/隐藏译文（译文层隐藏后触摸完全穿透，相当于看原文）；</li>
 *   <li>长按悬浮球：打开悬浮翻译设置面板，可选译文底色（浅色底/深色底，全屏统一）；</li>
 *   <li>拖动悬浮球：随手移动，松手吸附到左右边缘。</li>
 * </ul>
 *
 * <p>流程要点（参考 longmaotrans 的悬浮显示开发经验）：
 * <ul>
 *   <li>抓屏前隐藏自家悬浮球/译文/提示，抓「干净帧」后立刻恢复悬浮球；</li>
 *   <li>OCR 在屏幕缩放图上识别（最长边 1600），坐标按比例映射回全分辨率帧；</li>
 *   <li>OCR 行按段落合并为块，译文逐块返回、逐块原位替换骨架占位（渐进渲染）；</li>
 *   <li>译文层用完全不透明（alpha=1.0）+ FLAG_NOT_TOUCHABLE 窗口，触摸穿透且不透明底板完全覆盖原文（无重影）。</li>
 * </ul>
 */
public class FloatingTranslateService extends Service {
    private static final String TAG = "HyTransFloat";
    public static final String ACTION_START = "com.hytrans.app.action.FLOAT_TRANSLATE_START";
    public static final String ACTION_STOP = "com.hytrans.app.action.FLOAT_TRANSLATE_STOP";
    public static final String ACTION_TOGGLE_VISIBILITY = "com.hytrans.app.action.FLOAT_TRANSLATE_TOGGLE";
    private static final String EXTRA_RESULT_CODE = "result_code";
    private static final String EXTRA_RESULT_DATA = "result_data";
    private static final String CHANNEL_ID = "floating_translate";
    private static final int NOTIF_ID = 4202;
    private static final int OCR_MAX_SIDE = 1600;

    private static volatile FloatingTranslateService instance;
    private static volatile Runnable uiListener;
    private static volatile String lastError = "";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger(0);
    private volatile AtomicBoolean cancelFlag = new AtomicBoolean(false);
    private volatile boolean running = false;
    private volatile boolean startingFlag = false;
    private volatile boolean translating = false;
    private volatile int translatedCount = 0;
    private volatile long startedAt = 0L;
    private volatile boolean destroyed = false;
    /** 最近一次整屏排版的量化指标 JSON（供日志/状态快照/回归验收）。 */
    private volatile String lastLayoutMetrics = "";
    /** 屏幕内容变化监测的令牌：重新翻译/停止/清空时递增使旧监测失效。 */
    private volatile int staleWatchToken = 0;
    private volatile int staleHits = 0;
    private static final int STALE_GRID_COLS = 36;
    private static final int STALE_GRID_ROWS = 64;

    private EngineHost host;
    private ScreenCapturer capturer;
    private FloatingOverlay overlay;
    private ExecutorService worker;

    /** 面板列表归主线程所有（workers 通过 onMainSync 读写）。 */
    private final List<TranslationRenderer.Panel> panels = new ArrayList<>();
    /** 当前被省略号截断的完整译文条目（主线程维护，供长按设置面板查看全文）。 */
    private final List<TranslationRenderer.OverflowItem> overflowItems = new ArrayList<>();
    private volatile int truncatedCount = 0;

    /**
     * 最近一次成功翻译的缓存（仅在 worker 线程读写）：抓屏帧、OCR 块与逐块译文。
     * 当用户在设置里切换浅色/深色底时，无需重新抓屏 OCR/翻译，直接用同一帧与译文重渲染面板。
     */
    private Bitmap cachedFrame;
    private List<OcrBlockGrouper.TextBlock> cachedBlocks;
    private List<String> cachedTexts;

    // ---------------- 静态入口 / 状态快照 ----------------

    public static boolean isRunning() {
        FloatingTranslateService inst = instance;
        return inst != null && !inst.destroyed && (inst.running || inst.startingFlag);
    }

    public static void setUiListener(Runnable r) {
        uiListener = r;
    }

    public static void clearUiListener(Runnable r) {
        if (uiListener == r) uiListener = null;
    }

    /** 由 MainActivity 在拿到 MediaProjection 授权结果后调用。 */
    public static void start(Context ctx, int resultCode, Intent data) {
        Intent i = new Intent(ctx, FloatingTranslateService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_RESULT_CODE, resultCode);
        i.putExtra(EXTRA_RESULT_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void stop(Context ctx) {
        FloatingTranslateService inst = instance;
        if (inst == null) return;
        Intent i = new Intent(ctx, FloatingTranslateService.class);
        i.setAction(ACTION_STOP);
        try {
            ctx.startService(i);
        } catch (Throwable t) {
            inst.stopSelf();
        }
    }

    /** 屏幕旋转等配置变化通知（Activity 转发）。 */
    public static void notifyScreenChanged() {
        final FloatingTranslateService inst = instance;
        if (inst == null) return;
        inst.mainHandler.post(inst::handleScreenSizeChanged);
    }

    /** 译文底色设置变更通知（前端卡片或长按设置面板写入配置后调用）：运行中立即重绘已有译文。 */
    public static void notifyThemeChanged() {
        final FloatingTranslateService inst = instance;
        if (inst == null) return;
        inst.mainHandler.post(inst::applyThemeChange);
    }

    public static JSONObject statusSnapshot(Context ctx) {
        JSONObject o = new JSONObject();
        try {
            FloatingTranslateService inst = instance;
            boolean hasInstance = inst != null && !inst.destroyed;
            boolean run = hasInstance && inst.running;
            boolean startingNow = hasInstance && inst.startingFlag;
            o.put("supported", true);
            o.put("enabled", run || startingNow);
            o.put("running", run);
            o.put("starting", startingNow);
            o.put("translating", hasInstance && inst.translating);
            boolean hasTranslation = hasInstance && inst.overlay != null && inst.overlay.hasTranslation();
            boolean visible = hasInstance && inst.overlay != null && inst.overlay.isTranslationVisible();
            o.put("hasTranslation", hasTranslation);
            o.put("visible", visible);
            o.put("count", hasInstance ? inst.translatedCount : 0);
            boolean overlayPerm = false;
            try { overlayPerm = Settings.canDrawOverlays(ctx); } catch (Throwable ignored) {}
            o.put("overlayPermission", overlayPerm);
            boolean engineReady = false;
            try { engineReady = EngineHost.get(ctx).isReady(); } catch (Throwable ignored) {}
            o.put("engineReady", engineReady);
            boolean ocrReady = false;
            try { ocrReady = ModelStore.ocrReady(ctx); } catch (Throwable ignored) {}
            o.put("ocrReady", ocrReady);
            o.put("source", FloatingTranslateConfig.source(ctx));
            o.put("target", FloatingTranslateConfig.target(ctx));
            o.put("bgTheme", FloatingTranslateConfig.bgTheme(ctx));
            o.put("truncated", hasInstance ? inst.truncatedCount : 0);
            o.put("layoutMetrics", hasInstance && inst.lastLayoutMetrics != null ? inst.lastLayoutMetrics : "");
            o.put("variant", "voxnexus".equals(ctx.getString(R.string.variant_mode)) ? "voxnexus" : "hymt");
            o.put("error", lastError == null ? "" : lastError);
            o.put("startedAt", hasInstance ? inst.startedAt : 0L);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static void clearLastError() {
        lastError = "";
    }

    /** 供 MainActivity 在授权/前置校验失败时写入错误状态，随状态事件回传前端展示。 */
    public static void setLastError(String msg) {
        lastError = msg == null ? "" : msg;
    }

    private void notifyUi() {
        Runnable r = uiListener;
        if (r != null) {
            try { r.run(); } catch (Throwable ignored) {}
        }
    }

    // ---------------- 生命周期 ----------------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        host = EngineHost.get(this);
        worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "hytrans-float");
            t.setDaemon(true);
            return t;
        });
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (action == null || ACTION_STOP.equals(action)) {
            if (ACTION_STOP.equals(action)) {
                requestStop();
            } else {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE_VISIBILITY.equals(action)) {
            mainHandler.post(this::toggleVisibility);
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            if (running || startingFlag) return START_NOT_STICKY;
            startingFlag = true;
            lastError = "";
            startForegroundCompat(buildNotification("正在启动…"));
            final int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
            final Intent resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            mainHandler.post(() -> startInternal(resultCode, resultData));
            notifyUi();
            return START_NOT_STICKY;
        }
        return START_NOT_STICKY;
    }

    private void startInternal(int resultCode, Intent data) {
        if (destroyed) return;
        if (resultCode != Activity.RESULT_OK || data == null) {
            failStart("已取消录屏授权");
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            failStart("需要悬浮窗权限才能显示悬浮球");
            return;
        }
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            MediaProjection mp = mpm == null ? null : mpm.getMediaProjection(resultCode, data);
            if (mp == null) {
                failStart("获取录屏授权失败");
                return;
            }
            overlay = new FloatingOverlay(this);
            boolean ballOk = overlay.showBall(new FloatingOverlay.Listener() {
                @Override
                public void onBallTap() {
                    triggerTranslate();
                }

                @Override
                public void onBallDoubleTap() {
                    toggleVisibility();
                }

                @Override
                public void onBallLongPress() {
                    openBallSettings();
                }
            });
            if (!ballOk) {
                overlay.destroy();
                overlay = null;
                failStart("无法显示悬浮球，请检查悬浮窗权限");
                return;
            }
            capturer = new ScreenCapturer(this);
            int[] size = capturer.start(mp, new ScreenCapturer.Listener() {
                @Override
                public void onProjectionStopped() {
                    mainHandler.post(() -> {
                        if (destroyed) return;
                        lastError = "录屏授权已结束，悬浮翻译已停止";
                        notifyUi();
                        stopSelf();
                    });
                }

                @Override
                public void onCapturedSizeChanged(int width, int height) {
                    mainHandler.post(FloatingTranslateService.this::handleScreenSizeChanged);
                }
            });
            if (size == null) {
                failStart("创建屏幕镜像失败");
                return;
            }
            running = true;
            startingFlag = false;
            startedAt = System.currentTimeMillis();
            lastError = "";
            overlay.setBallState(FloatingBallView.State.IDLE);
            overlay.showHint("单击悬浮球翻译 · 双击显示/隐藏译文 · 长按设置");
            updateNotification();
            notifyUi();
            Log.i(TAG, "Floating translate started, screen=" + size[0] + "x" + size[1]);
        } catch (Throwable t) {
            failStart("启动悬浮翻译失败：" + (t.getMessage() == null ? t.toString() : t.getMessage()));
        }
    }

    private void failStart(String msg) {
        lastError = msg == null ? "启动悬浮翻译失败" : msg;
        startingFlag = false;
        running = false;
        cleanupResources();
        stopForegroundSafe();
        notifyUi();
        stopSelf();
    }

    private void requestStop() {
        mainHandler.post(() -> {
            startingFlag = false;
            running = false;
            cancelJob();
            stopForegroundSafe();
            notifyUi();
            stopSelf();
        });
    }

    private void cancelJob() {
        stopStaleWatch();
        generation.incrementAndGet();
        AtomicBoolean cf = cancelFlag;
        if (cf != null) cf.set(true);
        translating = false;
    }

    private void stopStaleWatch() {
        staleWatchToken++;
    }

    /**
     * 译文完成后启动低频内容变化监测：每 900ms 取最新镜像帧，与抓屏时的干净基准帧对比
     * （屏蔽自家译文面板/原文标记/悬浮球区域），连续两次判定底层页面滚动或切换后清除旧译文并提示重译。
     * 须在主线程调用。
     */
    private void scheduleStaleWatch(final int gen) {
        stopStaleWatch();
        if (destroyed || overlay == null || !overlay.hasTranslation()) return;
        final int token = staleWatchToken;
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (token != staleWatchToken || destroyed || gen != generation.get()
                        || translating || overlay == null || !overlay.hasTranslation()) {
                    return;
                }
                final List<FRect> masks = overlay.getOcclusionRects();
                ExecutorService w = worker;
                if (w != null && !w.isShutdown()) {
                    try {
                        w.execute(() -> checkFrameChanged(gen, token, masks));
                    } catch (Throwable ignored) {}
                }
                mainHandler.postDelayed(this, 900L);
            }
        }, 1600L);
    }

    /** worker 线程：对最新镜像帧与干净基准帧做屏蔽自家窗口后的亮度网格比较。 */
    private void checkFrameChanged(final int gen, final int token, final List<FRect> screenMasks) {
        if (token != staleWatchToken || gen != generation.get() || destroyed || translating) return;
        // 长按设置面板/完整译文弹窗的半透明全屏遮罩会改变底帧，此时稳定帧监视必须暂停，
        // 否则切换浅/深底色时会被误判为「页面已变化」而清空现有译文（P0-4）。
        if (overlay != null && overlay.isDialogShowing()) {
            staleHits = 0;
            return;
        }
        Bitmap base = cachedFrame;
        ScreenCapturer cap = capturer;
        if (base == null || base.isRecycled() || cap == null) return;
        Bitmap cur = null;
        Bitmap smallBase = null;
        Bitmap smallCur = null;
        try {
            cur = cap.peekLatestFrame();
            if (cur == null || cur.isRecycled()) return;
            int fw = base.getWidth();
            int fh = base.getHeight();
            if (fw <= 0 || fh <= 0) return;
            int cols = STALE_GRID_COLS;
            int rows = STALE_GRID_ROWS;
            smallBase = Bitmap.createScaledBitmap(base, cols, rows, true);
            smallCur = Bitmap.createScaledBitmap(cur, cols, rows, true);
            int[] bp = new int[cols * rows];
            int[] cp = new int[cols * rows];
            smallBase.getPixels(bp, 0, cols, 0, 0, cols, rows);
            smallCur.getPixels(cp, 0, cols, 0, 0, cols, rows);
            List<FRect> gridMasks = new ArrayList<>();
            if (screenMasks != null) {
                float sx = cols / (float) fw;
                float sy = rows / (float) fh;
                for (FRect m : screenMasks) {
                    if (m == null) continue;
                    gridMasks.add(new FRect(m.left * sx, m.top * sy, m.right * sx, m.bottom * sy));
                }
            }
            FrameChangeDetector.Grid gb = FrameChangeDetector.sample(bp, cols, rows, cols, rows, gridMasks);
            FrameChangeDetector.Grid gc = FrameChangeDetector.sample(cp, cols, rows, cols, rows, gridMasks);
            float diff = FrameChangeDetector.diff(gb, gc);
            if (FrameChangeDetector.isContentChanged(diff)) {
                staleHits++;
                if (staleHits >= 2) {
                    staleHits = 0;
                    onMainSync(() -> invalidateStaleOverlay(gen, token, diff));
                }
            } else {
                staleHits = Math.max(0, staleHits - 1);
            }
        } catch (Throwable ignored) {
        } finally {
            if (smallBase != null && !smallBase.isRecycled()) smallBase.recycle();
            if (smallCur != null && !smallCur.isRecycled()) smallCur.recycle();
            if (cur != null && !cur.isRecycled()) cur.recycle();
        }
    }

    /** 主线程：底层页面已滚动/切换，旧译文不再对应当前画面，自动清除并提示重译。 */
    private void invalidateStaleOverlay(int gen, int token, float diff) {
        if (token != staleWatchToken || gen != generation.get() || destroyed || translating || overlay == null) return;
        if (!overlay.hasTranslation()) return;
        stopStaleWatch();
        clearPanelsMain();
        clearWorkerCacheAsync();
        lastError = "";
        overlay.setBallState(FloatingBallView.State.IDLE);
        overlay.showHint("屏幕内容已变化，旧译文已清除 · 单击悬浮球重新翻译");
        Log.i(TAG, "stale overlay cleared diff=" + diff);
        updateNotification();
        notifyUi();
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        cancelJob();
        cleanupResources();
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        stopForegroundSafe();
        running = false;
        startingFlag = false;
        translating = false;
        instance = null;
        notifyUi();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        mainHandler.post(this::handleScreenSizeChanged);
    }

    /** 只清理窗口/抓屏资源；面板 bitmap 在 clearPanelsMain 中回收（须在主线程调用）。 */
    private void cleanupResources() {
        clearPanelsMain();
        clearWorkerCacheAsync();
        if (overlay != null) {
            try { overlay.destroy(); } catch (Throwable ignored) {}
            overlay = null;
        }
        if (capturer != null) {
            try { capturer.stop(); } catch (Throwable ignored) {}
            capturer = null;
        }
        translatedCount = 0;
    }

    /** 屏幕旋转/分辨率变化：清空旧译文（旧坐标已失效），等待用户重新点击翻译。 */
    private void handleScreenSizeChanged() {
        if (destroyed || overlay == null) return;
        boolean changed = false;
        try { changed = overlay.onScreenSizeChanged(); } catch (Throwable ignored) {}
        if (!changed) return;
        cancelJob();
        clearPanelsMain();
        clearWorkerCacheAsync();
        overlay.restoreAfterCapture();
        overlay.setBallState(FloatingBallView.State.IDLE);
        overlay.showHint("屏幕方向已变化，请重新点击悬浮球翻译");
        lastError = "";
        updateNotification();
        notifyUi();
    }

    // ---------------- 悬浮球交互 ----------------

    /** 单击悬浮球：开始翻译；已有译文/正在翻译时取消旧任务并重新抓屏重新翻译。 */
    private void triggerTranslate() {
        if (!running || destroyed || overlay == null || capturer == null) return;
        stopStaleWatch();
        staleHits = 0;
        AtomicBoolean prev = cancelFlag;
        if (prev != null) prev.set(true);
        final int gen = generation.incrementAndGet();
        final AtomicBoolean cancel = new AtomicBoolean(false);
        cancelFlag = cancel;
        translating = true;
        lastError = "";
        overlay.setBallState(FloatingBallView.State.BUSY);
        updateNotification();
        notifyUi();
        try {
            worker.execute(() -> runPipeline(gen, cancel));
        } catch (Throwable t) {
            translating = false;
            overlay.setBallState(FloatingBallView.State.ERROR);
            overlay.showHint("悬浮翻译已停止");
        }
    }

    /** 双击悬浮球（或通知栏按钮）：显示/隐藏译文。 */
    private void toggleVisibility() {
        if (destroyed || overlay == null) return;
        int r = overlay.toggleTranslationVisibility();
        if (r == 1) {
            overlay.showHint("译文已显示");
        } else if (r == 0) {
            overlay.showHint("译文已隐藏");
        } else {
            overlay.showHint("还没有译文，单击悬浮球翻译");
        }
        updateNotification();
        notifyUi();
    }

    /** 长按悬浮球：弹出原生设置面板选择译文底色（浅色/深色，全屏统一）。 */
    private void openBallSettings() {
        if (destroyed || overlay == null) return;
        final boolean currentDark = FloatingTranslateConfig.isDarkBg(this);
        final int truncated = truncatedCount;
        overlay.showSettingsPanel(currentDark, truncated, dark -> {
            if (destroyed || overlay == null) return;
            boolean changed = FloatingTranslateConfig.isDarkBg(this) != dark;
            FloatingTranslateConfig.setBgTheme(this, dark
                    ? FloatingTranslateConfig.THEME_DARK : FloatingTranslateConfig.THEME_LIGHT);
            overlay.showHint(dark ? "译文底色已切换为深色" : "译文底色已切换为浅色");
            if (changed) applyThemeChange();
            else notifyUi();
        }, () -> {
            if (destroyed || overlay == null) return;
            List<TranslationRenderer.OverflowItem> snapshot = new ArrayList<>();
            for (TranslationRenderer.OverflowItem it : overflowItems) {
                if (it != null && it.fullText != null && !it.fullText.isEmpty()) snapshot.add(it);
            }
            overlay.showFullTextDialog(snapshot);
        });
    }

    /** 译文底色配置变化：有译文时用缓存的同一帧与译文即时重渲染；正在翻译则重新开始。 */
    private void applyThemeChange() {
        if (destroyed || overlay == null) return;
        if (!running) {
            notifyUi();
            return;
        }
        if (translating) {
            triggerTranslate();
            return;
        }
        if (!overlay.hasTranslation()) {
            notifyUi();
            return;
        }
        // 重绘期间暂停稳定帧监视，避免旧面板/新旧底色交替的瞬间被误判为页面变化而清空译文
        stopStaleWatch();
        staleHits = 0;
        final int gen = generation.get();
        final boolean dark = FloatingTranslateConfig.isDarkBg(this);
        try {
            worker.execute(() -> rerenderForTheme(gen, dark));
        } catch (Throwable ignored) {
            scheduleStaleWatch(gen);
            notifyUi();
        }
        notifyUi();
    }

    /** worker 线程：用缓存帧/块/译文按新底色重渲染全部译文面板，不重新 OCR/翻译。 */
    private void rerenderForTheme(final int gen, final boolean darkBg) {
        final Bitmap frame = cachedFrame;
        final List<OcrBlockGrouper.TextBlock> blocks = cachedBlocks;
        final List<String> texts = cachedTexts;
        if (frame == null || frame.isRecycled() || blocks == null || texts == null
                || blocks.isEmpty() || blocks.size() != texts.size()) {
            onMainSync(() -> {
                if (gen == generation.get() && !destroyed && overlay != null && running
                        && FloatingTranslateConfig.isDarkBg(this) == darkBg) {
                    triggerTranslate();
                }
            });
            return;
        }
        TranslationRenderer.Session session;
        try {
            session = TranslationRenderer.createSession(this, frame, blocks, darkBg,
                    FloatingTranslateConfig.target(this));
        } catch (Throwable t) {
            return;
        }
        if (session.size() != texts.size()) {
            onMainSync(() -> {
                if (gen == generation.get() && !destroyed && overlay != null && running
                        && FloatingTranslateConfig.isDarkBg(this) == darkBg) {
                    triggerTranslate();
                }
            });
            return;
        }
        String[] arr = new String[texts.size()];
        for (int i = 0; i < texts.size(); i++) arr[i] = texts.get(i) == null ? "" : texts.get(i);
        List<TranslationRenderer.Panel> fresh = session.renderAll(arr);
        int count = 0;
        for (TranslationRenderer.Panel p : fresh) if (p != null) count++;
        final int countFinal = count;
        lastLayoutMetrics = session.metricsJson();
        onMainSync(() -> {
            if (gen != generation.get() || destroyed || overlay == null
                    || FloatingTranslateConfig.isDarkBg(this) != darkBg
                    || panels.size() != fresh.size()) {
                recyclePanels(fresh);
                return;
            }
            for (TranslationRenderer.Panel old : panels) {
                if (old != null) old.recycle();
            }
            panels.clear();
            panels.addAll(fresh);
            translatedCount = countFinal;
            refreshOverflowMain();
            // 仅更新内容，保留当前显示/隐藏状态（隐藏时仍保持隐藏）
            overlay.updateTranslationPanels(new ArrayList<>(panels));
            scheduleStaleWatch(gen);
            notifyUi();
        });
    }

    /** worker 线程：清空并回收缓存帧（只在 worker 内访问缓存字段）。 */
    private void clearWorkerCache() {
        if (cachedFrame != null) {
            try {
                if (!cachedFrame.isRecycled()) cachedFrame.recycle();
            } catch (Throwable ignored) {}
            cachedFrame = null;
        }
        cachedBlocks = null;
        cachedTexts = null;
    }

    private void clearWorkerCacheAsync() {
        final ExecutorService w = worker;
        if (w == null || w.isShutdown()) return;
        try {
            w.execute(this::clearWorkerCache);
        } catch (Throwable ignored) {}
    }

    // ---------------- 翻译流水线（单线程 worker） ----------------

    private boolean isStale(int gen, AtomicBoolean cancel) {
        return destroyed || (cancel != null && cancel.get()) || gen != generation.get() || !running;
    }

    private void runPipeline(final int gen, final AtomicBoolean cancel) {
        Bitmap frame = null;
        boolean keepFrame = false;
        // 新一轮翻译开始：旧缓存帧不再用于色调重绘（旧面板若仍显示，切换底色会走重新翻译）
        clearWorkerCache();
        try {
            if (isStale(gen, cancel)) return;
            if (host == null || !host.isReady()) {
                finishError(gen, "翻译引擎未就绪，请先返回应用加载模型");
                return;
            }
            if (!ModelStore.ocrReady(this)) {
                finishError(gen, "OCR 模型未就绪，请先在设置页下载或导入 PP-OCRv6 模型");
                return;
            }
            // 1) 隐藏自家悬浮窗后抓干净帧，抓完立刻恢复悬浮球
            final boolean[] hidden = {false};
            onMainSync(() -> {
                if (gen == generation.get() && overlay != null && capturer != null) {
                    overlay.hideForCapture();
                    capturer.markOverlaysHidden();
                    hidden[0] = true;
                }
            });
            if (!hidden[0]) return;
            frame = capturer == null ? null : capturer.grabCleanFrame(90, 380);
            final Bitmap grabbed = frame;
            onMainSync(() -> {
                if (gen == generation.get() && overlay != null) {
                    overlay.restoreAfterCapture();
                    overlay.showHint("正在识别屏幕文字…");
                    if (grabbed != null) overlay.setBallState(FloatingBallView.State.BUSY);
                }
            });
            if (isStale(gen, cancel)) return;
            if (frame == null || frame.isRecycled()) {
                finishError(gen, "未能获取屏幕画面，请重试");
                return;
            }

            // 2) OCR：屏幕帧缩放到最长边 1600 再识别，坐标按比例映射回全分辨率帧
            int fw = frame.getWidth();
            int fh = frame.getHeight();
            float scale = Math.min(1f, (float) OCR_MAX_SIDE / Math.max(fw, fh));
            Bitmap ocrBmp = null;
            final long ocrStart = System.currentTimeMillis();
            long ocrMs = 0L;
            try {
                if (scale < 1f) {
                    ocrBmp = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(fw * scale)), Math.max(1, Math.round(fh * scale)), true);
                } else {
                    ocrBmp = frame;
                }
                String ocrErr = ensureOcrEngine();
                if (ocrErr != null && !ocrErr.isEmpty()) {
                    finishError(gen, "OCR 加载失败：" + ocrErr);
                    return;
                }
                int ow = ocrBmp.getWidth();
                int oh = ocrBmp.getHeight();
                int[] pixels = new int[ow * oh];
                ocrBmp.getPixels(pixels, 0, ow, 0, 0, ow, oh);
                byte[] rgb = new byte[ow * oh * 3];
                for (int i = 0; i < pixels.length; i++) {
                    int p = pixels[i];
                    rgb[i * 3] = (byte) ((p >> 16) & 0xFF);
                    rgb[i * 3 + 1] = (byte) ((p >> 8) & 0xFF);
                    rgb[i * 3 + 2] = (byte) (p & 0xFF);
                }
                if (isStale(gen, cancel)) return;
                long t0 = System.currentTimeMillis();
                String raw = OcrEngine.INSTANCE.recognize(rgb, ow, oh);
                Log.i(TAG, "OCR recognize in " + (System.currentTimeMillis() - t0) + "ms size=" + ow + "x" + oh);
                if (isStale(gen, cancel)) return;
                JSONObject parsed = new JSONObject(raw);
                if (!parsed.optBoolean("ok", false)) {
                    finishError(gen, "OCR 识别失败：" + parsed.optString("error", "未知错误"));
                    return;
                }
                JSONArray lines = parsed.optJSONArray("lines");
                List<OcrBlockGrouper.OcrLine> rawLines = new ArrayList<>();
                float inv = 1f / scale;
                int statusBarH = 0;
                int statusRes = getResources().getIdentifier("status_bar_height", "dimen", "android");
                if (statusRes > 0) statusBarH = getResources().getDimensionPixelSize(statusRes);
                if (lines != null) {
                    for (int i = 0; i < lines.length(); i++) {
                        JSONObject line = lines.optJSONObject(i);
                        if (line == null) continue;
                        String text = line.optString("text", "").trim();
                        if (text.isEmpty()) continue;
                        float conf = (float) line.optDouble("confidence", 1.0);
                        float x = (float) line.optDouble("x", 0) * inv;
                        float y = (float) line.optDouble("y", 0) * inv;
                        float w = (float) line.optDouble("w", 0) * inv;
                        float h = (float) line.optDouble("h", 0) * inv;
                        // 状态栏图标/时间不是应用内容，OCR 常识别成乱码并覆盖状态栏，直接忽略
                        if (statusBarH > 0 && y + h <= statusBarH + 2) continue;
                        if (OcrBlockGrouper.isLikelyIconNoise(text, conf, w, h, fh)) continue;
                        rawLines.add(new OcrBlockGrouper.OcrLine(text, conf, x, y, w, h));
                    }
                }
                List<OcrBlockGrouper.TextBlock> blocks = OcrBlockGrouper.group(rawLines);
                ocrMs = Math.max(0L, System.currentTimeMillis() - ocrStart);
                if (blocks.isEmpty()) {
                    finishEmpty(gen);
                    return;
                }
                if (isStale(gen, cancel)) return;

                // 3) 建排版会话（统一浅/深底色 + 目标语言方向），先铺骨架占位（一次主线程更新），
                //    再按优先级逐块翻译、原位替换（高优先级先占位，低优先级避让）
                final boolean darkBg = FloatingTranslateConfig.isDarkBg(this);
                final String tgt = FloatingTranslateConfig.target(this);
                TranslationRenderer.Session session = TranslationRenderer.createSession(this, frame, blocks, darkBg, tgt);
                final int n = session.size();
                if (n <= 0) {
                    finishEmpty(gen);
                    return;
                }
                final boolean cacheable = n == blocks.size();
                List<TranslationRenderer.Panel> skeletons = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    TranslationRenderer.Panel p = session.renderSkeleton(i);
                    skeletons.add(p);
                }
                final boolean[] shown = {false};
                onMainSync(() -> { shown[0] = showSkeletonPanels(gen, skeletons); });
                if (!shown[0]) {
                    recyclePanels(skeletons);
                    return;
                }
                Log.i(TAG, "OCR blocks=" + n + " ocrMs=" + ocrMs);

                String src = FloatingTranslateConfig.source(this);
                String style = FloatingTranslateConfig.style(this);
                String glossary = FloatingTranslateConfig.glossaryJson(this);
                boolean vox = host != null && host.isVoxVariant();
                final int BATCH_MAX = 6;
                int okCount = 0;
                int errCount = 0;
                String firstErr = "";
                List<String> translatedTexts = new ArrayList<>(Collections.nCopies(n, ""));
                int[] order = session.priorityOrder();
                boolean[] handled = new boolean[n];
                Map<String, String> doneByText = new HashMap<>();
                int completed = 0;
                final long translateStart = System.currentTimeMillis();
                transLoop:
                for (int pos = 0; pos < order.length; pos++) {
                    if (isStale(gen, cancel)) return;
                    int i = order[pos];
                    if (handled[i]) continue;
                    handled[i] = true;
                    String orig = session.originalText(i);
                    if (orig == null) orig = "";
                    String key = orig.trim();
                    if (key.isEmpty()) {
                        translatedTexts.set(i, "");
                        completed++;
                        continue;
                    }
                    String cached = doneByText.get(key);
                    if (cached != null) {
                        translatedTexts.set(i, cached);
                        okCount++;
                        completed++;
                        continue;
                    }
                    if (!FloatingTranslator.needsTranslation(key, tgt)) {
                        // 纯数字/符号或已是目标语言（如英文界面下的 SSID/产品名）直接保留原始像素，
                        // 不生成译文面板：既省请求，也避免把英文名称再次排版缩字或臆改
                        translatedTexts.set(i, "");
                        completed++;
                        continue;
                    }
                    // P1-8：HyTrans 下把后续短文本合并为一个批处理请求（最多 6 条），
                    // 减少 25~26 块的总请求次数；Vox（CLI）或长文本仍走逐块翻译。
                    List<Integer> batchIdx = new ArrayList<>();
                    List<String> batchOrig = new ArrayList<>();
                    // 先暂存该块（含重复原文的键集合）
                    List<String> batchKeys = new ArrayList<>();
                    batchIdx.add(i);
                    batchOrig.add(orig);
                    batchKeys.add(key);
                    if (!vox && key.length() <= 80 && orig.indexOf('\n') < 0) {
                        for (int q = pos + 1; q < order.length && batchIdx.size() < BATCH_MAX; q++) {
                            int j = order[q];
                            if (handled[j]) continue;
                            String oj = session.originalText(j);
                            if (oj == null) continue;
                            String jk = oj.trim();
                            if (jk.isEmpty() || jk.length() > 80 || oj.indexOf('\n') >= 0) continue;
                            if (doneByText.containsKey(jk) || batchKeys.contains(jk)) continue;
                            if (!FloatingTranslator.needsTranslation(jk, tgt)) continue;
                            handled[j] = true;
                            batchIdx.add(j);
                            batchOrig.add(oj);
                            batchKeys.add(jk);
                        }
                    }
                    final int progress = Math.min(n, completed + batchIdx.size());
                    onMainSync(() -> {
                        if (gen == generation.get() && overlay != null) {
                            overlay.showHint("正在翻译 " + progress + "/" + n + "…");
                        }
                    });
                    int doneBefore = completed;
                    completed += batchIdx.size();
                    boolean batchDone = false;
                    if (batchIdx.size() > 1) {
                        List<FloatingTranslator.Result> br = FloatingTranslator.translateBatch(
                                this, host, new ArrayList<>(batchOrig), src, tgt, style, glossary, cancel);
                        if (isStale(gen, cancel)) return;
                        if (br != null && br.size() == batchIdx.size()) {
                            batchDone = true;
                            for (int k = 0; k < batchIdx.size(); k++) {
                                int bi = batchIdx.get(k);
                                FloatingTranslator.Result r = br.get(k);
                                if (r != null && r.ok && !r.text.isEmpty()) {
                                    translatedTexts.set(bi, r.text);
                                    doneByText.put(batchKeys.get(k), r.text);
                                    okCount++;
                                } else {
                                    // 单条批处理失败：回退逐块请求该条
                                    FloatingTranslator.Result fr = FloatingTranslator.translateBlock(
                                            this, host, batchOrig.get(k), src, tgt, style, glossary, cancel);
                                    if (fr.cancelled || isStale(gen, cancel)) return;
                                    if (fr.ok && !fr.text.isEmpty()) {
                                        translatedTexts.set(bi, fr.text);
                                        doneByText.put(batchKeys.get(k), fr.text);
                                        okCount++;
                                    } else {
                                        errCount++;
                                        if (firstErr.isEmpty()) firstErr = fr.error == null ? "翻译失败" : fr.error;
                                        if (host == null || !host.isReady()) break transLoop;
                                    }
                                }
                            }
                        }
                    }
                    if (batchDone) continue;
                    // 批处理不可用/解析失败/单块：逐块翻译（批处理失败绝不错位硬套结果）
                    for (int k = 0; k < batchIdx.size(); k++) {
                        if (isStale(gen, cancel)) return;
                        if (k > 0) {
                            final int p2 = Math.min(n, doneBefore + k + 1);
                            onMainSync(() -> {
                                if (gen == generation.get() && overlay != null) {
                                    overlay.showHint("正在翻译 " + p2 + "/" + n + "…");
                                }
                            });
                        }
                        int bi = batchIdx.get(k);
                        FloatingTranslator.Result r = FloatingTranslator.translateBlock(
                                this, host, batchOrig.get(k), src, tgt, style, glossary, cancel);
                        if (r.cancelled || isStale(gen, cancel)) return;
                        if (r.ok && !r.text.isEmpty()) {
                            translatedTexts.set(bi, r.text);
                            doneByText.put(batchKeys.get(k), r.text);
                            okCount++;
                        } else {
                            errCount++;
                            if (firstErr.isEmpty()) firstErr = r.error == null ? "翻译失败" : r.error;
                            if (host == null || !host.isReady()) break transLoop;
                        }
                    }
                }
                if (isStale(gen, cancel)) return;
                long translateMs = Math.max(0L, System.currentTimeMillis() - translateStart);
                Log.i(TAG, "translation done ok=" + okCount + " err=" + errCount + " translateMs=" + translateMs);
                // P0-4：翻译期间底层页面若已刷新（如 WLAN 列表扫描重排），不再把旧坐标译文硬贴到新画面，
                // 直接放弃本轮结果并提示重译，避免错行/残留。
                if (okCount > 0 && !isBaseFrameStillCurrent(frame)) {
                    if (isStale(gen, cancel)) return;
                    onMainSync(() -> finishFrameChangedDuringTranslate(gen));
                    return;
                }

                // Pass 2：两次规划整屏排版（含局部重排、语义约束、气泡归属与可读字号下限），一次替换骨架
                List<TranslationRenderer.Panel> finalPanels;
                if (okCount > 0) {
                    String[] arr = translatedTexts.toArray(new String[0]);
                    onMainSync(() -> {
                        if (gen == generation.get() && overlay != null) overlay.showHint("正在排版译文…");
                    });
                    session.setPreTimings(ocrMs, translateMs);
                    finalPanels = session.renderAll(arr);
                    lastLayoutMetrics = session.metricsJson();
                    Log.i(TAG, "layout metrics " + lastLayoutMetrics);
                    int rendered = 0;
                    for (TranslationRenderer.Panel p : finalPanels) if (p != null) rendered++;
                    if (rendered < okCount) {
                        errCount += (okCount - rendered);
                        okCount = rendered;
                        if (firstErr.isEmpty()) firstErr = "排版失败";
                    }
                } else {
                    finalPanels = new ArrayList<>(Collections.nCopies(n, null));
                }
                final int okFinal = okCount;
                final int errFinal = errCount;
                final String errFinalMsg = firstErr;
                if (okFinal > 0 && cacheable && !isStale(gen, cancel)) {
                    // 缓存成功帧与译文，供切换深浅底色时即时重渲染
                    clearWorkerCache();
                    cachedFrame = frame;
                    cachedBlocks = new ArrayList<>(blocks);
                    cachedTexts = translatedTexts;
                    keepFrame = true;
                }
                final List<TranslationRenderer.Panel> fresh = finalPanels;
                final boolean[] applied = {false};
                onMainSync(() -> {
                    if (gen == generation.get()) {
                        applied[0] = replaceAllPanelsMain(gen, fresh);
                    } else {
                        recyclePanels(fresh);
                    }
                });
                if (!applied[0] && !isStale(gen, cancel)) return;
                onMainSync(() -> finishRun(gen, okFinal, errFinal, errFinalMsg));
            } finally {
                if (ocrBmp != null && ocrBmp != frame && !ocrBmp.isRecycled()) ocrBmp.recycle();
            }
        } catch (Throwable t) {
            Log.w(TAG, "pipeline error", t);
            String msg = t.getMessage() == null ? t.toString() : t.getMessage();
            finishError(gen, "悬浮翻译失败：" + msg);
        } finally {
            if (frame != null && !keepFrame && !frame.isRecycled()) frame.recycle();
            final int g = gen;
            onMainSync(() -> {
                if (g == generation.get()) translating = false;
            });
            notifyUi();
        }
    }

    /** worker 线程：翻译完成前后对比最新镜像帧与干净基准帧（屏蔽自家骨架/提示/悬浮球），判断页面是否已变化。 */
    private boolean isBaseFrameStillCurrent(Bitmap base) {
        if (base == null || base.isRecycled()) return true;
        ScreenCapturer cap = capturer;
        if (cap == null) return true;
        final List<FRect>[] masksRef = new List[1];
        onMainSync(() -> {
            if (overlay != null) masksRef[0] = overlay.getOcclusionRects();
        });
        Bitmap cur = null, smallBase = null, smallCur = null;
        try {
            cur = cap.peekLatestFrame();
            if (cur == null || cur.isRecycled()) return true;
            int fw = base.getWidth(), fh = base.getHeight();
            if (fw <= 0 || fh <= 0) return true;
            int cols = STALE_GRID_COLS, rows = STALE_GRID_ROWS;
            smallBase = Bitmap.createScaledBitmap(base, cols, rows, true);
            smallCur = Bitmap.createScaledBitmap(cur, cols, rows, true);
            int[] bp = new int[cols * rows];
            int[] cp = new int[cols * rows];
            smallBase.getPixels(bp, 0, cols, 0, 0, cols, rows);
            smallCur.getPixels(cp, 0, cols, 0, 0, cols, rows);
            List<FRect> gridMasks = new ArrayList<>();
            List<FRect> masks = masksRef[0];
            if (masks != null) {
                float sx = cols / (float) fw, sy = rows / (float) fh;
                for (FRect m : masks) {
                    if (m == null) continue;
                    gridMasks.add(new FRect(m.left * sx, m.top * sy, m.right * sx, m.bottom * sy));
                }
            }
            FrameChangeDetector.Grid gb = FrameChangeDetector.sample(bp, cols, rows, cols, rows, gridMasks);
            FrameChangeDetector.Grid gc = FrameChangeDetector.sample(cp, cols, rows, cols, rows, gridMasks);
            float diff = FrameChangeDetector.diff(gb, gc);
            if (FrameChangeDetector.isContentChanged(diff)) {
                Log.i(TAG, "base frame changed during translation diff=" + diff);
                return false;
            }
            return true;
        } catch (Throwable ignored) {
            return true;
        } finally {
            if (smallBase != null && !smallBase.isRecycled()) smallBase.recycle();
            if (smallCur != null && !smallCur.isRecycled()) smallCur.recycle();
            if (cur != null && !cur.isRecycled()) cur.recycle();
        }
    }

    /** 主线程：翻译期间页面已刷新，放弃旧译文并清理骨架，提示重新点击翻译。 */
    private void finishFrameChangedDuringTranslate(int gen) {
        if (gen != generation.get() || destroyed || overlay == null) return;
        translating = false;
        clearPanelsMain();
        overlay.restoreAfterCapture();
        overlay.setBallState(FloatingBallView.State.IDLE);
        overlay.showHint("屏幕内容已变化，请重新点击悬浮球翻译");
        lastError = "";
        updateNotification();
        notifyUi();
    }

    private String ensureOcrEngine() {
        if (OcrEngine.INSTANCE.isReady()) return "";
        File cls = ModelStore.ocrClsFile(this);
        int cores = Runtime.getRuntime().availableProcessors();
        int threads = Math.max(2, Math.min(4, cores / 2));
        String err = OcrEngine.INSTANCE.init(
                ModelStore.ocrDetFile(this).getAbsolutePath(),
                ModelStore.ocrRecFile(this).getAbsolutePath(),
                ModelStore.ocrDictFile(this).getAbsolutePath(),
                cls.isFile() ? cls.getAbsolutePath() : "",
                threads);
        return err == null ? "" : err;
    }

    // ---------------- 主线程面板管理 / 收尾 ----------------

    private boolean showSkeletonPanels(int gen, List<TranslationRenderer.Panel> skeletons) {
        if (gen != generation.get() || overlay == null) return false;
        clearPanelsMain();
        panels.addAll(skeletons);
        translatedCount = 0;
        overlay.setBallState(FloatingBallView.State.BUSY);
        overlay.setTranslationPanels(new ArrayList<>(panels));
        overlay.showHint("识别到 " + skeletons.size() + " 处文字，正在翻译…");
        notifyUi();
        return true;
    }

    /** 主线程：用译文面板（或 null=移除该块占位）替换索引 idx 的骨架面板。 */
    private void replacePanelMain(int idx, TranslationRenderer.Panel p) {
        if (idx < 0 || idx >= panels.size()) {
            if (p != null) p.recycle();
            return;
        }
        TranslationRenderer.Panel old = panels.get(idx);
        panels.set(idx, p);
        if (old != null && old != p) old.recycle();
        int count = 0;
        for (TranslationRenderer.Panel x : panels) if (x != null) count++;
        translatedCount = count;
        refreshOverflowMain();
        if (overlay != null) overlay.updateTranslationPanels(new ArrayList<>(panels));
        notifyUi();
    }

    /** 主线程：整屏替换为两次规划后的最终面板（null 表示该块失败/无译文，直接显示原文）。 */
    private boolean replaceAllPanelsMain(int gen, List<TranslationRenderer.Panel> fresh) {
        if (gen != generation.get() || overlay == null || fresh == null || fresh.size() != panels.size()) {
            recyclePanels(fresh);
            return false;
        }
        for (TranslationRenderer.Panel old : panels) {
            if (old != null) old.recycle();
        }
        panels.clear();
        panels.addAll(fresh);
        int count = 0;
        for (TranslationRenderer.Panel p : panels) if (p != null) count++;
        translatedCount = count;
        refreshOverflowMain();
        overlay.updateTranslationPanels(new ArrayList<>(panels));
        notifyUi();
        return true;
    }

    /** 主线程：从当前面板重建「未完整显示」列表（标记可展开，不静默截断）。 */
    private void refreshOverflowMain() {
        overflowItems.clear();
        for (int i = 0; i < panels.size(); i++) {
            TranslationRenderer.Panel p = panels.get(i);
            if (p != null && !p.skeleton && p.truncated && p.fullText != null && !p.fullText.isEmpty()) {
                overflowItems.add(new TranslationRenderer.OverflowItem(i, p.fullText));
            }
        }
        truncatedCount = overflowItems.size();
    }

    private void clearPanelsMain() {
        stopStaleWatch();
        for (TranslationRenderer.Panel p : panels) {
            if (p != null) p.recycle();
        }
        panels.clear();
        translatedCount = 0;
        refreshOverflowMain();
        if (overlay != null) overlay.clearTranslation();
    }

    private static void recyclePanels(List<TranslationRenderer.Panel> list) {
        if (list == null) return;
        for (TranslationRenderer.Panel p : list) if (p != null) p.recycle();
    }

    private void finishEmpty(int gen) {
        onMainSync(() -> {
            if (gen != generation.get()) return;
            translating = false;
            lastError = "";
            // 重新翻译后屏幕无可译文字：清掉上一屏残留的译文，避免旧译文停留在新画面上
            clearPanelsMain();
            if (overlay != null) {
                overlay.restoreAfterCapture();
                overlay.setBallState(FloatingBallView.State.EMPTY);
                overlay.showHint("未识别到可翻译的文字");
            }
            updateNotification();
            notifyUi();
        });
    }

    private void finishError(int gen, String msg) {
        lastError = msg == null ? "悬浮翻译失败" : msg;
        onMainSync(() -> {
            if (gen != generation.get()) return;
            translating = false;
            // 本次翻译失败时同样不保留上一屏的旧译文
            clearPanelsMain();
            if (overlay != null) {
                overlay.restoreAfterCapture();
                overlay.setBallState(FloatingBallView.State.ERROR);
                overlay.showHint(lastError);
            }
            updateNotification();
            notifyUi();
        });
    }

    private void finishRun(int gen, int okCount, int errCount, String firstErr) {
        if (gen != generation.get()) return;
        translating = false;
        if (overlay == null) return;
        if (okCount > 0) {
            lastError = "";
            overlay.setBallState(FloatingBallView.State.DONE);
            if (errCount > 0) {
                overlay.showHint("已翻译 " + okCount + " 处，另有 " + errCount + " 处失败");
            } else if (truncatedCount > 0) {
                overlay.showHint("已翻译 " + okCount + " 处 · " + truncatedCount + " 处未完整显示，长按悬浮球查看全文");
            } else {
                overlay.showHint("已翻译 " + okCount + " 处 · 双击显示/隐藏 · 长按设置");
            }
            scheduleStaleWatch(gen);
        } else {
            // 全部失败：不留占位面板（显示原文）
            clearPanelsMain();
            lastError = firstErr == null || firstErr.isEmpty() ? "翻译失败" : firstErr;
            overlay.setBallState(FloatingBallView.State.ERROR);
            overlay.showHint("翻译失败：" + lastError);
        }
        updateNotification();
        notifyUi();
    }

    /** 在主线程同步执行（worker 等待结果；主线程调用则直接执行）。 */
    private void onMainSync(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        mainHandler.post(() -> {
            try { r.run(); } catch (Throwable ignored) {} finally { latch.countDown(); }
        });
        try {
            latch.await(4, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------- 通知 ----------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "悬浮翻译", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("悬浮翻译运行状态、显示/隐藏译文与停止按钮");
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 11, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent toggle = new Intent(this, FloatingTranslateService.class);
        toggle.setAction(ACTION_TOGGLE_VISIBILITY);
        PendingIntent toggleIntent = PendingIntent.getService(this, 12, toggle,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, FloatingTranslateService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 13, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle("悬浮翻译")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent)
                .addAction(0, "显示/隐藏译文", toggleIntent)
                .addAction(0, "停止", stopIntent);
        return b.build();
    }

    private void updateNotification() {
        try {
            String text;
            if (!running) {
                text = "正在启动…";
            } else if (translating) {
                text = "正在翻译…";
            } else if (overlay != null && overlay.hasTranslation()) {
                text = (overlay.isTranslationVisible() ? "译文已显示" : "译文已隐藏")
                        + " · 共 " + translatedCount + " 处 · 双击切换 · 长按设置";
            } else {
                text = "单击悬浮球翻译 · 双击显示/隐藏译文 · 长按设置";
            }
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    // 未授予通知权限时仍允许前台服务运行，仅无法展示通知
                }
            }
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification(text));
        } catch (Throwable ignored) {
        }
    }

    private void startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Throwable t) {
            Log.w(TAG, "startForeground failed", t);
        }
    }

    private void stopForegroundSafe() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}