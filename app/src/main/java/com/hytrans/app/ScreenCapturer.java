package com.hytrans.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;

/**
 * MediaProjection + VirtualDisplay + ImageReader 持续镜像（悬浮翻译抓屏）。
 *
 * <p>从 longmaotrans 的悬浮显示经验移植：
 * <ul>
 *   <li>不依赖 {@code FLAG_SECURE} 排除自家窗口（部分 ROM 会因此直接拦录屏），
 *       由上层先隐藏自家悬浮窗再抓「干净帧」；</li>
 *   <li>自动处理旋转/分辨率变化：复用同一个 VirtualDisplay，先换 Surface 再 resize
 *       （Android 14+ 每个 projection token 仅允许一个 VirtualDisplay）；</li>
 *   <li>{@link #grabCleanFrame} 在隐藏悬浮窗后等待合成器生效，并优先挑选隐藏之后
 *       产生的新帧（按 image timestamp 与 {@link #markOverlaysHidden()} 时间比对）。</li>
 * </ul>
 */
public final class ScreenCapturer {
    private static final String TAG = "HyTransFloat";

    public interface Listener {
        void onProjectionStopped();
        void onCapturedSizeChanged(int width, int height);
    }

    private final Context context;
    private final HandlerThread thread;
    private final Handler handler;
    private final int density;
    private final Object cacheLock = new Object();
    private final java.util.concurrent.atomic.AtomicLong frameSeq = new java.util.concurrent.atomic.AtomicLong(0);

    private volatile MediaProjection projection;
    private volatile ImageReader reader;
    private volatile VirtualDisplay virtualDisplay;
    private volatile boolean released;
    private volatile Listener listener;
    private volatile int frameWidth;
    private volatile int frameHeight;
    private volatile long hideRequestedNs;

    private Bitmap lastClean;

    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            released = true;
            handler.post(() -> {
                Listener l = listener;
                if (l != null) l.onProjectionStopped();
            });
        }

        @Override
        public void onCapturedContentResize(int width, int height) {
            handler.post(() -> resizeInternal(width, height));
        }
    };

    public ScreenCapturer(Context context) {
        this.context = context.getApplicationContext();
        this.density = this.context.getResources().getConfiguration().densityDpi;
        this.thread = new HandlerThread("HyTransFloatCapture");
        this.thread.start();
        this.handler = new Handler(thread.getLooper());
    }

    public boolean isActive() {
        return !released && virtualDisplay != null;
    }

    public int getFrameWidth() {
        return frameWidth;
    }

    public int getFrameHeight() {
        return frameHeight;
    }

    /** 启动镜像；返回 {width, height}，失败返回 null。 */
    public int[] start(MediaProjection mediaProjection, Listener l) {
        if (released || mediaProjection == null) return null;
        this.listener = l;
        Point p = realDisplaySize();
        projection = mediaProjection;
        mediaProjection.registerCallback(projectionCallback, handler);
        ImageReader r = newReader(p.x, p.y);
        reader = r;
        VirtualDisplay vd = mediaProjection.createVirtualDisplay(
                "HyTransFloatCapture", p.x, p.y, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                r.getSurface(), null, handler);
        if (vd == null) {
            try { r.close(); } catch (Throwable ignored) {}
            try { mediaProjection.unregisterCallback(projectionCallback); } catch (Throwable ignored) {}
            projection = null;
            reader = null;
            return null;
        }
        virtualDisplay = vd;
        frameWidth = p.x;
        frameHeight = p.y;
        return new int[]{p.x, p.y};
    }

    private ImageReader newReader(int w, int h) {
        // 与 longmaotrans 一致：监听器只记录帧计数（不 acquire/close，由 grabCleanFrame 主动取最新帧），
        // ImageReader 容量 2，VirtualDisplay 在缓冲满时自动丢旧帧。
        ImageReader r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        r.setOnImageAvailableListener(reader -> frameSeq.incrementAndGet(), handler);
        return r;
    }

    private void resizeInternal(int w, int h) {
        if (released || w <= 0 || h <= 0) return;
        if (w == frameWidth && h == frameHeight) return;
        VirtualDisplay vd = virtualDisplay;
        if (vd == null) return;
        ImageReader old = reader;
        ImageReader newReader;
        try {
            newReader = newReader(w, h);
        } catch (Throwable t) {
            return;
        }
        try {
            // API 34+ 每个 token 仅允许一个 VirtualDisplay：先换 Surface 再 resize
            vd.setSurface(newReader.getSurface());
            vd.resize(w, h, density);
        } catch (Throwable t) {
            try {
                if (old != null) {
                    vd.setSurface(old.getSurface());
                    vd.resize(frameWidth, frameHeight, density);
                }
            } catch (Throwable ignored) {
            }
            try { newReader.close(); } catch (Throwable ignored) {}
            return;
        }
        reader = newReader;
        frameWidth = w;
        frameHeight = h;
        try { if (old != null) old.close(); } catch (Throwable ignored) {}
        Listener l = listener;
        if (l != null) l.onCapturedSizeChanged(w, h);
    }

    public void stop() {
        released = true;
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Throwable ignored) {}
        try { if (reader != null) reader.close(); } catch (Throwable ignored) {}
        try { if (projection != null) projection.unregisterCallback(projectionCallback); } catch (Throwable ignored) {}
        try { if (projection != null) projection.stop(); } catch (Throwable ignored) {}
        virtualDisplay = null;
        reader = null;
        projection = null;
        synchronized (cacheLock) {
            if (lastClean != null && !lastClean.isRecycled()) lastClean.recycle();
            lastClean = null;
        }
        try { thread.quitSafely(); } catch (Throwable ignored) {}
    }

    private Image acquireLatestImageOrNull() {
        try {
            ImageReader r = reader;
            return r == null ? null : r.acquireLatestImage();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 在隐藏自家悬浮窗之前调用：记录隐藏请求时间，用于挑选隐藏之后合成的新帧。 */
    public void markOverlaysHidden() {
        hideRequestedNs = System.nanoTime();
    }

    /**
     * 抓一帧干净画面（上层已隐藏自家悬浮窗后调用）。
     * 给合成器约 {@code settleMs} 让隐藏生效，然后在超时内持续取隐藏之后的镜像新帧：
     * 要求连续两帧内容一致（缩小到 32×20 网格后比较，避免逐帧全尺寸拷贝）才认定「稳定帧」返回，
     * 若页面仍在动画/列表刷新，则在超时前尽量等到画面稳定；超时仍不稳定时返回最新一帧。
     * 完全没有可用帧时退回上一张干净帧副本。
     */
    public Bitmap grabCleanFrame(long settleMs, long timeoutMs) {
        if (released) return null;
        long reqNs = hideRequestedNs;
        long t0 = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - t0 < settleMs) {
            SystemClock.sleep(10);
        }
        Image fallback = null;
        Bitmap candidate = null;
        int[] prevGrid = null;
        int stableHits = 0;
        long deadline = SystemClock.uptimeMillis() + Math.max(timeoutMs, 120L);
        while (true) {
            Image img = acquireLatestImageOrNull();
            if (img != null) {
                long ts = 0L;
                try { ts = img.getTimestamp(); } catch (Throwable ignored) {}
                boolean fresh = reqNs <= 0L || ts <= 0L || ts >= reqNs;
                if (fresh) {
                    if (fallback != null) {
                        try { fallback.close(); } catch (Throwable ignored) {}
                        fallback = null;
                    }
                    Bitmap bmp = null;
                    try {
                        bmp = imageToBitmap(img);
                    } finally {
                        try { img.close(); } catch (Throwable ignored) {}
                    }
                    if (bmp != null) {
                        if (candidate != null && candidate != bmp) candidate.recycle();
                        candidate = bmp;
                        int[] grid = smallGrid(bmp);
                        if (grid != null && prevGrid != null) {
                            float diff = FrameChangeDetector.diff(
                                    FrameChangeDetector.sample(prevGrid, GRID_COLS, GRID_ROWS, GRID_COLS, GRID_ROWS, null),
                                    FrameChangeDetector.sample(grid, GRID_COLS, GRID_ROWS, GRID_COLS, GRID_ROWS, null));
                            if (!FrameChangeDetector.isContentChanged(diff)) stableHits++;
                            else stableHits = 0;
                        } else {
                            stableHits = 0;
                        }
                        prevGrid = grid;
                        if (stableHits >= 1) break;
                    }
                } else {
                    if (fallback != null) {
                        try { fallback.close(); } catch (Throwable ignored) {}
                    }
                    fallback = img;
                }
            }
            if (SystemClock.uptimeMillis() >= deadline) break;
            SystemClock.sleep(40);
        }
        if (candidate != null) {
            if (prevGrid != null || stableHits >= 1) {
                Log.i(TAG, "grabFrame stable hits=" + stableHits);
            }
            synchronized (cacheLock) {
                if (lastClean != null && !lastClean.isRecycled()) lastClean.recycle();
                lastClean = candidate;
            }
            return candidate.copy(Bitmap.Config.ARGB_8888, false);
        }
        Image img = fallback;
        if (img != null) {
            Log.i(TAG, "grabFrame fallback=true (no fresh stable frame after hide)");
            Bitmap bmp;
            try {
                bmp = imageToBitmap(img);
            } finally {
                try { img.close(); } catch (Throwable ignored) {}
            }
            if (bmp != null) return bmp;
        }
        synchronized (cacheLock) {
            if (lastClean != null && !lastClean.isRecycled()) {
                return lastClean.copy(Bitmap.Config.ARGB_8888, false);
            }
        }
        return null;
    }

    private static final int GRID_COLS = 32;
    private static final int GRID_ROWS = 20;

    private static int[] smallGrid(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return null;
        Bitmap small = null;
        try {
            small = Bitmap.createScaledBitmap(bmp, GRID_COLS, GRID_ROWS, true);
            int[] px = new int[GRID_COLS * GRID_ROWS];
            small.getPixels(px, 0, GRID_COLS, 0, 0, GRID_COLS, GRID_ROWS);
            return px;
        } catch (Throwable t) {
            return null;
        } finally {
            if (small != null && small != bmp && !small.isRecycled()) small.recycle();
        }
    }

    /**
     * 仅供内容变化检测：取当前最新镜像帧（含自家悬浮窗，调用方负责屏蔽面板/悬浮球区域），
     * 不隐藏任何窗口、不读写干净帧缓存；调用方负责 recycle 返回的位图。
     */
    public Bitmap peekLatestFrame() {
        if (released) return null;
        Image img = acquireLatestImageOrNull();
        if (img == null) return null;
        try {
            return imageToBitmap(img);
        } finally {
            try { img.close(); } catch (Throwable ignored) {}
        }
    }

    private static Bitmap imageToBitmap(Image image) {
        try {
            Image.Plane plane = image.getPlanes()[0];
            java.nio.ByteBuffer buffer = plane.getBuffer();
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int width = image.getWidth();
            int height = image.getHeight();
            int rowPadding = rowStride - pixelStride * width;
            int bmpWidth = width + (pixelStride > 0 ? rowPadding / pixelStride : 0);
            Bitmap bmp = Bitmap.createBitmap(bmpWidth, height, Bitmap.Config.ARGB_8888);
            buffer.rewind();
            bmp.copyPixelsFromBuffer(buffer);
            if (bmpWidth != width) {
                Bitmap cropped = Bitmap.createBitmap(bmp, 0, 0, width, height);
                bmp.recycle();
                return cropped;
            }
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private Point realDisplaySize() {
        try {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            Display display = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (display != null) {
                Point p = new Point();
                display.getRealSize(p);
                if (p.x > 0 && p.y > 0) return p;
            }
        } catch (Throwable ignored) {
        }
        android.util.DisplayMetrics m = context.getResources().getDisplayMetrics();
        return new Point(m.widthPixels, m.heightPixels);
    }
}