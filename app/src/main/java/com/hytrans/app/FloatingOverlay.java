package com.hytrans.app;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 悬浮翻译的窗口管理（参考 longmaotrans 的悬浮显示实现，精简为「悬浮球 + 原位译文层 + 提示」）：
 * <ul>
 *   <li>悬浮球：可拖动、松手吸边；单击（延迟判定双击）→ 翻译/重新翻译，双击 → 显示/隐藏译文，
 *       长按 → 打开悬浮翻译设置面板（选择译文底色浅色/深色）；</li>
 *   <li>译文层：全屏 0.8 透明 + FLAG_NOT_TOUCHABLE 窗口（触摸穿透，无需无障碍），
 *       只绘制后台线程预渲染并做亮度预补偿的译文块位图；</li>
 *   <li>抓屏前 {@link #hideForCapture()} 隐藏自家窗口（部分 ROM 不允许用 FLAG_SECURE 排除自家窗口）。</li>
 * </ul>
 */
public final class FloatingOverlay {
    public interface Listener {
        void onBallTap();
        void onBallDoubleTap();
        void onBallLongPress();
    }

    /** 长按设置面板里的底色选择回调（面板点击后先关闭再回调）。 */
    public interface SettingsCallback {
        void onBgThemeSelected(boolean darkBg);
    }

    private static final long DOUBLE_TAP_DELAY_MS = 280L;

    private final Context context;
    private final WindowManager wm;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final float density;
    private final SharedPreferences prefs;
    private Listener listener;

    private int screenW;
    private int screenH;

    private FloatingBallView ball;
    private WindowManager.LayoutParams ballParams;
    private boolean dragging;
    private float downRawX;
    private float downRawY;
    private int startX;
    private int startY;
    private final Runnable singleTapRunnable = new Runnable() {
        @Override
        public void run() {
            singleTapPending = false;
            if (listener != null) listener.onBallTap();
        }
    };
    private boolean singleTapPending;
    private boolean longPressFired;
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            longPressFired = true;
            cancelPendingSingleTap();
            if (ball != null) {
                ball.setPressScale(1f);
                ball.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
            if (listener != null) listener.onBallLongPress();
        }
    };

    private volatile View settingsView;
    private volatile View fullTextView;

    /** 长按设置面板/完整译文弹窗是否正在显示（全屏半透明遮罩会改变底帧，稳定帧监视需暂停）。 */
    public boolean isDialogShowing() {
        return settingsView != null || fullTextView != null;
    }

    private TranslationLayerView translationView;
    /** 其余叠层：Android 12+ 对带 FLAG_NOT_TOUCHABLE 的悬浮窗强制 alpha=0.8，多层同内容叠加逼近真正不透明。 */
    private final List<TranslationLayerView> extraTranslationViews = new ArrayList<>();
    private WindowManager.LayoutParams translationParams;
    private volatile boolean translationPresent;
    private volatile boolean translationHidden;

    private TextView hintView;
    private WindowManager.LayoutParams hintParams;
    private final Runnable hintHideRunnable = new Runnable() {
        @Override
        public void run() {
            hideHint();
        }
    };

    public FloatingOverlay(Context context) {
        this.context = context.getApplicationContext();
        this.wm = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
        this.density = this.context.getResources().getDisplayMetrics().density;
        this.prefs = this.context.getSharedPreferences(FloatingTranslateConfig.PREFS, Context.MODE_PRIVATE);
        refreshScreenSize();
    }

    private int dp(float v) {
        return (int) (v * density + 0.5f);
    }

    public int screenW() { return screenW; }
    public int screenH() { return screenH; }

    @SuppressWarnings("deprecation")
    public void refreshScreenSize() {
        try {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            Display d = dm == null ? null : dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d != null) {
                Point p = new Point();
                d.getRealSize(p);
                if (p.x > 0 && p.y > 0) {
                    screenW = p.x;
                    screenH = p.y;
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
        android.util.DisplayMetrics m = context.getResources().getDisplayMetrics();
        screenW = m.widthPixels;
        screenH = m.heightPixels;
    }

    private int overlayType() {
        return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    }

    private int baseFlags() {
        return WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
    }

    private void applyCutout(WindowManager.LayoutParams p) {
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        if (Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0);
    }

    private void safeUpdate(View view, WindowManager.LayoutParams params) {
        try {
            wm.updateViewLayout(view, params);
        } catch (Throwable ignored) {
        }
    }

    private boolean safeAdd(View view, WindowManager.LayoutParams params) {
        try {
            wm.addView(view, params);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void safeRemove(View view) {
        if (view == null) return;
        try {
            wm.removeView(view);
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 悬浮球 ----------------

    @SuppressLint("ClickableViewAccessibility")
    public boolean showBall(Listener l) {
        this.listener = l;
        if (ball != null) {
            applyVisibility();
            return true;
        }
        int size = dp(58 + 16);
        final FloatingBallView view = new FloatingBallView(context);
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                size, size, overlayType(),
                baseFlags() | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        applyCutout(params);
        int x = prefs.getInt("ballX", -1);
        int y = prefs.getInt("ballY", -1);
        if (x < 0) x = screenW - size - dp(6);
        if (y < 0) y = screenH * 2 / 5;
        int minY = dp(28);
        params.x = Math.max(0, Math.min(Math.max(0, screenW - size), x));
        params.y = Math.max(minY, Math.min(Math.max(minY, screenH - size - dp(36)), y));

        final int slop = ViewConfiguration.get(context).getScaledTouchSlop();
        view.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = false;
                    longPressFired = false;
                    downRawX = ev.getRawX();
                    downRawY = ev.getRawY();
                    startX = params.x;
                    startY = params.y;
                    view.setPressScale(0.93f);
                    mainHandler.removeCallbacks(longPressRunnable);
                    mainHandler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - downRawX;
                    float dy = ev.getRawY() - downRawY;
                    if (!dragging && Math.hypot(dx, dy) > slop * 2f) {
                        dragging = true;
                        longPressFired = false;
                        mainHandler.removeCallbacks(longPressRunnable);
                        cancelPendingSingleTap();
                        view.setPressScale(1f);
                    }
                    if (dragging) {
                        params.x = Math.max(-size / 5, Math.min(screenW - size + size / 5, (int) (startX + dx)));
                        params.y = Math.max(0, Math.min(Math.max(0, screenH - size), (int) (startY + dy)));
                        safeUpdate(view, params);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    mainHandler.removeCallbacks(longPressRunnable);
                    view.setPressScale(1f);
                    if (longPressFired) {
                        longPressFired = false;
                        return true;
                    }
                    if (dragging) {
                        dragging = false;
                        snapBallToEdge();
                    } else {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        handleTapUp();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    mainHandler.removeCallbacks(longPressRunnable);
                    longPressFired = false;
                    view.setPressScale(1f);
                    dragging = false;
                    return true;
                default:
                    return false;
            }
        });
        if (!safeAdd(view, params)) return false;
        ball = view;
        ballParams = params;
        applyVisibility();
        return true;
    }

    /**
     * 单击/双击判定：首次抬起先挂起 280ms 的单击任务；等待期内再次抬起则取消单击并触发双击。
     * 单击 → 翻译/重新翻译；双击 → 显示/隐藏译文。
     */
    private void handleTapUp() {
        if (singleTapPending) {
            cancelPendingSingleTap();
            if (listener != null) listener.onBallDoubleTap();
            return;
        }
        singleTapPending = true;
        mainHandler.postDelayed(singleTapRunnable, DOUBLE_TAP_DELAY_MS);
    }

    private void cancelPendingSingleTap() {
        mainHandler.removeCallbacks(singleTapRunnable);
        singleTapPending = false;
    }

    private void snapBallToEdge() {
        if (ballParams == null || ball == null) return;
        final WindowManager.LayoutParams params = ballParams;
        final View view = ball;
        final int size = params.width;
        final int margin = dp(6);
        final int targetX = params.x + size / 2 < screenW / 2 ? margin : screenW - size - margin;
        final int minY = dp(30);
        final int maxY = Math.max(minY, screenH - size - dp(40));
        final int targetY = Math.max(minY, Math.min(maxY, params.y));
        final int sx = params.x;
        final int sy = params.y;
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(170);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            params.x = (int) (sx + (targetX - sx) * f);
            params.y = (int) (sy + (targetY - sy) * f);
            safeUpdate(view, params);
            if (f >= 0.999f) {
                prefs.edit().putInt("ballX", params.x).putInt("ballY", params.y).apply();
            }
        });
        anim.start();
    }

    public void setBallState(FloatingBallView.State state) {
        if (ball != null) ball.setState(state);
    }

    public boolean isBallShown() {
        return ball != null;
    }

    // ---------------- 译文层 ----------------

    private final class TranslationLayerView extends View {
        private volatile List<TranslationRenderer.Panel> panels = new ArrayList<>();

        TranslationLayerView(Context c) {
            super(c);
        }

        void setPanels(List<TranslationRenderer.Panel> list) {
            panels = list == null ? new ArrayList<>() : new ArrayList<>(list);
            invalidate();
        }

        void clearPanels() {
            panels = new ArrayList<>();
            invalidate();
        }

        List<TranslationRenderer.Panel> currentPanels() {
            return new ArrayList<>(panels);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            List<TranslationRenderer.Panel> list = panels;
            if (list == null || list.isEmpty()) return;
            Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            fillPaint.setStyle(Paint.Style.FILL);
            Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(9.5f * density);
            float haloW = 4.5f * density;
            float lineW = 1.9f * density;

            // 第一遍：邻近气泡与原文之间的连线、原文框标记（画在译文面板下方，不遮挡正文）
            for (TranslationRenderer.Panel p : list) {
                if (p == null || !p.isNearby() || p.sourceRect == null) continue;
                Bitmap bmp = p.bitmap;
                if (bmp == null || bmp.isRecycled()) continue;
                FRect bub = new FRect(p.drawX, p.drawY, p.drawX + bmp.getWidth(), p.drawY + bmp.getHeight());
                BubbleOwnership.Link link = BubbleOwnership.link(p.sourceRect, bub, p.side, density);
                if (link == null) continue;
                drawOwnershipStroke(canvas, linePaint, p, link, haloW, lineW);
            }

            // 第二遍：译文位图
            for (TranslationRenderer.Panel p : list) {
                if (p == null) continue;
                Bitmap bmp = p.bitmap;
                if (bmp == null || bmp.isRecycled()) continue;
                canvas.drawBitmap(bmp, p.drawX, p.drawY, null);
            }

            // 第三遍：序号角标（气泡与原文框同号）、截断省略提示
            for (TranslationRenderer.Panel p : list) {
                if (p == null) continue;
                Bitmap bmp = p.bitmap;
                if (bmp == null || bmp.isRecycled()) continue;
                FRect bub = new FRect(p.drawX, p.drawY, p.drawX + bmp.getWidth(), p.drawY + bmp.getHeight());
                if (p.isNearby() && p.sourceRect != null && p.tag > 0) {
                    BubbleOwnership.Link link = BubbleOwnership.link(p.sourceRect, bub, p.side, density);
                    if (link != null) {
                        drawOwnershipBadge(canvas, fillPaint, linePaint, textPaint, p, link, String.valueOf(p.tag));
                    }
                }
                if (p.truncated) {
                    // 右下角小圆点 + 省略号：提示该处未完整显示，可长按悬浮球查看全文
                    float r = 7.2f * density;
                    float cx = bub.right - 2f * density;
                    float cy = bub.bottom - 2f * density;
                    fillPaint.setColor(p.accentColor == 0 ? 0xFF363940 : p.accentColor);
                    canvas.drawCircle(cx, cy, r, fillPaint);
                    linePaint.setStyle(Paint.Style.STROKE);
                    linePaint.setStrokeWidth(1.4f * density);
                    linePaint.setColor(p.haloColor == 0 ? 0xFFF4F6F2 : p.haloColor);
                    canvas.drawCircle(cx, cy, r, linePaint);
                    textPaint.setColor(p.haloColor == 0 ? 0xFFFFFFFF : p.haloColor);
                    drawCenteredText(canvas, textPaint, "…", cx, cy);
                }
            }
        }

        private void drawOwnershipStroke(Canvas canvas, Paint paint, TranslationRenderer.Panel p,
                                         BubbleOwnership.Link link, float haloW, float lineW) {
            int halo = p.haloColor == 0 ? 0xFFF4F6F2 : p.haloColor;
            int accent = p.accentColor == 0 ? 0xFF363940 : p.accentColor;
            FRect s = p.sourceRect;
            RectF sr = new RectF(s.left - 1.5f * density, s.top - 1.5f * density,
                    s.right + 1.5f * density, s.bottom + 1.5f * density);
            float rr = 3f * density;
            // 光晕描边（保证在任意深/浅背景上都清晰）
            paint.setColor(halo);
            paint.setAlpha(210);
            paint.setStrokeWidth(haloW);
            canvas.drawLine(link.srcX, link.srcY, link.bubbleX, link.bubbleY, paint);
            canvas.drawRoundRect(sr, rr, rr, paint);
            paint.setColor(accent);
            paint.setAlpha(255);
            paint.setStrokeWidth(lineW);
            canvas.drawLine(link.srcX, link.srcY, link.bubbleX, link.bubbleY, paint);
            canvas.drawRoundRect(sr, rr, rr, paint);
            // 原文连接点小圆点
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent);
            canvas.drawCircle(link.srcX, link.srcY, 2.4f * density, paint);
            paint.setStyle(Paint.Style.STROKE);
        }

        private void drawOwnershipBadge(Canvas canvas, Paint fill, Paint stroke, Paint text,
                                        TranslationRenderer.Panel p, BubbleOwnership.Link link, String label) {
            int halo = p.haloColor == 0 ? 0xFFF4F6F2 : p.haloColor;
            int accent = p.accentColor == 0 ? 0xFF363940 : p.accentColor;
            float r = Math.max(link.radius, 8f * density);
            // 气泡角标
            fill.setColor(accent);
            canvas.drawCircle(link.badgeCx, link.badgeCy, r, fill);
            stroke.setColor(halo);
            stroke.setStrokeWidth(1.5f * density);
            canvas.drawCircle(link.badgeCx, link.badgeCy, r, stroke);
            text.setColor(halo);
            drawCenteredText(canvas, text, label, link.badgeCx, link.badgeCy);
            // 原文框同号角标（左上角外侧）
            float sx = p.sourceRect.left + r * 0.35f;
            float sy = p.sourceRect.top - r * 0.35f;
            sx = Math.max(r + 1f, Math.min(canvas.getWidth() - r - 1f, sx));
            sy = Math.max(r + 1f, Math.min(canvas.getHeight() - r - 1f, sy));
            fill.setColor(accent);
            canvas.drawCircle(sx, sy, r * 0.86f, fill);
            stroke.setColor(halo);
            canvas.drawCircle(sx, sy, r * 0.86f, stroke);
            text.setColor(halo);
            drawCenteredText(canvas, text, label, sx, sy);
        }

        private void drawCenteredText(Canvas canvas, Paint paint, String text, float cx, float cy) {
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(text, cx, baseline, paint);
        }
    }

    /**
     * 当前译文层+原文标记+悬浮球占用的屏幕矩形（线程安全快照，主线程调用），
     * 供滚动/内容变化检测时从比较帧中屏蔽自家悬浮窗。
     */
    public List<FRect> getOcclusionRects() {
        List<FRect> out = new ArrayList<>();
        if (translationView != null) {
            for (TranslationRenderer.Panel p : translationView.currentPanels()) {
                if (p == null) continue;
                Bitmap bmp = p.bitmap;
                float w = bmp != null && !bmp.isRecycled() ? bmp.getWidth() : 0f;
                float h = bmp != null && !bmp.isRecycled() ? bmp.getHeight() : 0f;
                if (w > 0 && h > 0) {
                    out.add(new FRect(p.drawX - 2f * density, p.drawY - 2f * density,
                            p.drawX + w + 2f * density, p.drawY + h + 2f * density));
                }
                if (p.isNearby() && p.sourceRect != null) {
                    out.add(new FRect(p.sourceRect.left - 6f * density, p.sourceRect.top - 6f * density,
                            p.sourceRect.right + 6f * density, p.sourceRect.bottom + 6f * density));
                }
            }
        }
        if (ball != null && ballParams != null) {
            out.add(new FRect(ballParams.x, ballParams.y,
                    ballParams.x + ballParams.width, ballParams.y + ballParams.height));
        }
        if (hintView != null && hintParams != null && hintView.getVisibility() == View.VISIBLE) {
            int hw = hintParams.width > 0 ? hintParams.width : dp(240);
            int hh = dp(56);
            boolean atTop = (hintParams.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP;
            android.graphics.Rect hr = atTop ? topHintRect(hw, hh) : bottomHintRect(hw, hh);
            out.add(new FRect(hr.left - 2f * density, hr.top - 2f * density,
                    hr.right + 2f * density, hr.bottom + 2f * density));
        }
        return out;
    }

    /** 穿透层每层被系统压到 0.8 alpha，4 层同内容叠加后等效不透明度 1-(0.2)^4=0.9984（8bit 输出无可见渗色）。 */
    private static final int TRANSLATION_LAYERS = 4;

    private boolean ensureTranslationView() {
        if (translationView != null) return true;
        extraTranslationViews.clear();
        // Android 12+ 对 FLAG_NOT_TOUCHABLE 的悬浮窗强制 LayoutParams.alpha=0.8（防点击劫持），
        // 单层不透明面板会透出 20% 原文形成重影；@hide 的 touchableRegion 反射在 Android 17 被
        // hiddenapi 拦截（会 Crash）。因此保留触摸穿透标志，用 4 个同内容穿透层叠加：
        // 每层 0.8 叠加后底层残留仅 0.16%，肉眼与 8bit 值域上等同完全不透明。
        int flags = baseFlags() | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                screenW, screenH, overlayType(), flags, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 0;
        params.alpha = TranslationRenderer.WINDOW_ALPHA;
        applyCutout(params);
        List<TranslationLayerView> added = new ArrayList<>();
        for (int layer = 0; layer < TRANSLATION_LAYERS; layer++) {
            TranslationLayerView v = new TranslationLayerView(context);
            if (!safeAdd(v, params)) {
                for (TranslationLayerView a : added) safeRemove(a);
                return false;
            }
            added.add(v);
        }
        translationView = added.get(0);
        for (int i = 1; i < added.size(); i++) extraTranslationViews.add(added.get(i));
        translationParams = params;
        return true;
    }

    /** 设置当前译文面板（null / 空 / 全 null 表示清空）；展示时自动取消隐藏态。 */
    public void setTranslationPanels(List<TranslationRenderer.Panel> panels) {
        boolean empty = !hasAnyPanel(panels);
        if (empty) {
            translationPresent = false;
        } else {
            if (!ensureTranslationView()) return;
            for (TranslationLayerView v : allTranslationViews()) {
                v.setPanels(panels);
                v.invalidate();
            }
            translationPresent = true;
            translationHidden = false;
        }
        applyVisibility();
    }

    private List<TranslationLayerView> allTranslationViews() {
        List<TranslationLayerView> out = new ArrayList<>(1 + extraTranslationViews.size());
        if (translationView != null) out.add(translationView);
        out.addAll(extraTranslationViews);
        return out;
    }

    /** 仅更新视图内容，不改变显示/隐藏状态（渐进渲染时使用）。 */
    public void updateTranslationPanels(List<TranslationRenderer.Panel> panels) {
        boolean empty = !hasAnyPanel(panels);
        if (translationView == null) {
            setTranslationPanels(panels);
            return;
        }
        translationPresent = !empty;
        for (TranslationLayerView v : allTranslationViews()) {
            v.setPanels(panels);
            v.invalidate();
        }
        applyVisibility();
    }

    private static boolean hasAnyPanel(List<TranslationRenderer.Panel> panels) {
        if (panels == null) return false;
        for (TranslationRenderer.Panel p : panels) if (p != null) return true;
        return false;
    }

    public void clearTranslation() {
        setTranslationPanels(null);
    }

    public boolean hasTranslation() {
        return translationPresent;
    }

    public boolean isTranslationVisible() {
        return translationPresent && !translationHidden;
    }

    /**
     * 双击切换译文显示/隐藏。
     *
     * @return 切换后的状态：1=已显示，0=已隐藏，-1=当前没有译文可切换
     */
    public int toggleTranslationVisibility() {
        if (!translationPresent) return -1;
        translationHidden = !translationHidden;
        applyVisibility();
        return translationHidden ? 0 : 1;
    }

    public void setTranslationHidden(boolean hidden) {
        translationHidden = hidden;
        applyVisibility();
    }

    private void applyVisibility() {
        if (ball != null) {
            ball.setVisibility(ballHiddenForCapture ? View.INVISIBLE : View.VISIBLE);
        }
        int vis = !translationHidden && translationPresent ? View.VISIBLE : View.INVISIBLE;
        for (TranslationLayerView v : allTranslationViews()) v.setVisibility(vis);
    }

    // ---------------- 提示 ----------------

    public void showHint(String text) {
        if (TextUtils.isEmpty(text)) return;
        try {
            if (hintView == null) {
                TextView tv = new TextView(context);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                tv.setPadding(dp(14), dp(8), dp(14), dp(8));
                tv.setMaxLines(2);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setGravity(Gravity.CENTER);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.RECTANGLE);
                bg.setColor(0xE6111827);
                bg.setCornerRadius(dp(18));
                tv.setBackground(bg);
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                        Math.min(dp(320), Math.max(dp(160), screenW - dp(24))),
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        overlayType(),
                        baseFlags() | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                        PixelFormat.TRANSLUCENT);
                p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                p.y = dp(110);
                p.alpha = 0.8f; // 穿透提示条：直接按系统允许的上限设置，避免每帧被 WindowManager 改写 alpha
                applyCutout(p);
                if (!safeAdd(tv, p)) return;
                hintView = tv;
                hintParams = p;
            }
            // P1-8：提示条避开当前译文面板区域——底部默认位与译文重叠时，改放屏幕顶部；
            // 两处都重叠时选重叠面积更小的位置，避免 Toast 压住译文造成误读。
            if (hintParams != null) {
                boolean top = false;
                int overlapBottom = hintOverlapArea(hintParams.width, dp(56), bottomHintRect(hintParams.width, dp(56)));
                int overlapTop = hintOverlapArea(hintParams.width, dp(56), topHintRect(hintParams.width, dp(56)));
                if (overlapBottom > 0 && overlapTop < overlapBottom) top = true;
                hintParams.gravity = (top ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
                hintParams.y = top ? dp(72) : dp(110);
                safeUpdate(hintView, hintParams);
            }
            hintView.setText(text);
            hintView.setVisibility(View.VISIBLE);
            mainHandler.removeCallbacks(hintHideRunnable);
            mainHandler.postDelayed(hintHideRunnable, 1900L);
        } catch (Throwable ignored) {
        }
    }

    private android.graphics.Rect bottomHintRect(int w, int h) {
        int left = Math.max(0, (screenW - w) / 2);
        int bottom = Math.max(0, screenH - dp(110));
        return new android.graphics.Rect(left, Math.max(0, bottom - h), left + w, bottom);
    }

    private android.graphics.Rect topHintRect(int w, int h) {
        int left = Math.max(0, (screenW - w) / 2);
        int top = dp(72);
        return new android.graphics.Rect(left, top, left + w, top + h);
    }

    private int hintOverlapArea(int w, int h, android.graphics.Rect hint) {
        if (translationView == null) return 0;
        int area = 0;
        for (TranslationRenderer.Panel p : translationView.currentPanels()) {
            if (p == null || p.bitmap == null) continue;
            int pl = Math.round(p.drawX), pt = Math.round(p.drawY);
            int pr = pl + p.bitmap.getWidth(), pb = pt + p.bitmap.getHeight();
            int ow = Math.min(hint.right, pr) - Math.max(hint.left, pl);
            int oh = Math.min(hint.bottom, pb) - Math.max(hint.top, pt);
            if (ow > 0 && oh > 0) area += ow * oh;
        }
        return area;
    }

    public void hideHint() {
        mainHandler.removeCallbacks(hintHideRunnable);
        if (hintView != null) hintView.setVisibility(View.GONE);
    }

    // ---------------- 长按设置面板 ----------------

    private GradientDrawable roundedDrawable(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView settingsOption(String label, boolean selected) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setTypeface(android.graphics.Typeface.create("sans-serif-medium", selected
                ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL));
        tv.setPadding(dp(8), dp(12), dp(8), dp(12));
        tv.setTextColor(selected ? Color.WHITE : 0xFFD5DAE6);
        tv.setBackground(roundedDrawable(selected
                ? context.getColor(R.color.brand_panel_selected)
                : context.getColor(R.color.brand_panel_option), 12f));
        return tv;
    }

    /**
     * 长按悬浮球弹出的原生设置面板（覆盖在其他应用之上，圆角卡片 + 半透明遮罩）：
     * 选择译文底色「浅色底 / 深色底」，点击空白处或返回键关闭；
     * 当有译文因空间不足被省略号截断时（truncatedCount &gt; 0），额外显示「查看完整译文」入口。
     */
    public void showSettingsPanel(boolean darkBg, final int truncatedCount,
                                  final SettingsCallback cb, final Runnable onViewFullText) {
        if (settingsView != null) return;
        final FrameLayout root = new FrameLayout(context) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    dismissSettingsPanel();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        root.setBackgroundColor(0x66000000);
        root.setOnClickListener(v -> dismissSettingsPanel());

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(14));
        card.setBackground(roundedDrawable(context.getColor(R.color.brand_panel), 18f));
        card.setClickable(true);
        card.setOnClickListener(v -> { /* 吞掉卡片空白处点击，不关闭面板 */ });

        TextView title = new TextView(context);
        title.setText("悬浮翻译设置");
        title.setTextColor(0xFFF4F6FB);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        card.addView(title);

        TextView section = new TextView(context);
        section.setText("译文底色（全屏统一）");
        section.setTextColor(0xFF9AA3B5);
        section.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sectionLp.topMargin = dp(12);
        sectionLp.bottomMargin = dp(8);
        card.addView(section, sectionLp);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView lightOpt = settingsOption(darkBg ? "浅色底" : "✓ 浅色底", !darkBg);
        final TextView darkOpt = settingsOption(darkBg ? "✓ 深色底" : "深色底", darkBg);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(10);
        row.addView(lightOpt, lp1);
        row.addView(darkOpt, lp2);
        card.addView(row);

        lightOpt.setOnClickListener(v -> {
            dismissSettingsPanel();
            if (cb != null) cb.onBgThemeSelected(false);
        });
        darkOpt.setOnClickListener(v -> {
            dismissSettingsPanel();
            if (cb != null) cb.onBgThemeSelected(true);
        });

        if (truncatedCount > 0) {
            TextView overflowInfo = new TextView(context);
            overflowInfo.setText("有 " + truncatedCount + " 处译文因空间不足未完整显示");
            overflowInfo.setTextColor(0xFFFFD48A);
            overflowInfo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            LinearLayout.LayoutParams oiLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            oiLp.topMargin = dp(12);
            card.addView(overflowInfo, oiLp);

            TextView fullBtn = new TextView(context);
            fullBtn.setText("查看完整译文（" + truncatedCount + " 处）");
            fullBtn.setTextColor(Color.WHITE);
            fullBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            fullBtn.setGravity(Gravity.CENTER);
            fullBtn.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
            fullBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
            fullBtn.setBackground(roundedDrawable(context.getColor(R.color.brand_panel_selected), 12f));
            LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            fbLp.topMargin = dp(6);
            card.addView(fullBtn, fbLp);
            fullBtn.setOnClickListener(v -> {
                dismissSettingsPanel();
                if (onViewFullText != null) onViewFullText.run();
            });
        }

        TextView tip = new TextView(context);
        tip.setText("选择后立即应用 · 点击空白处关闭");
        tip.setTextColor(0xFF8891A3);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tip.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(12);
        card.addView(tip, tipLp);

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                Math.min(dp(304), Math.max(dp(220), screenW - dp(48))),
                FrameLayout.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.CENTER;
        root.addView(card, cardLp);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType(), baseFlags(), PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = 0;
        p.y = 0;
        applyCutout(p);
        if (!safeAdd(root, p)) return;
        settingsView = root;
    }

    public void dismissSettingsPanel() {
        if (settingsView != null) {
            safeRemove(settingsView);
            settingsView = null;
        }
    }

    /** 长按设置面板「查看完整译文」：列出因空间不足被省略号收尾的完整译文（可滚动、可选中复制）。 */
    public void showFullTextDialog(final List<TranslationRenderer.OverflowItem> items) {
        if (fullTextView != null) return;
        final List<TranslationRenderer.OverflowItem> list =
                items == null ? new ArrayList<>() : new ArrayList<>(items);
        if (list.isEmpty()) {
            showHint("没有未完整显示的译文");
            return;
        }
        final FrameLayout root = new FrameLayout(context) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    dismissFullTextDialog();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        root.setBackgroundColor(0x66000000);
        root.setOnClickListener(v -> dismissFullTextDialog());

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(14));
        card.setBackground(roundedDrawable(context.getColor(R.color.brand_panel), 18f));
        card.setClickable(true);
        card.setOnClickListener(v -> { /* 吞掉卡片空白处点击 */ });

        TextView title = new TextView(context);
        title.setText("完整译文");
        title.setTextColor(0xFFF4F6FB);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        card.addView(title);

        TextView sub = new TextView(context);
        sub.setText("共 " + list.size() + " 处因页面空间不足仅显示摘要，完整译文如下");
        sub.setTextColor(0xFF9AA3B5);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(8);
        card.addView(sub, subLp);

        ScrollView scroll = new ScrollView(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < list.size(); i++) {
            TranslationRenderer.OverflowItem item = list.get(i);
            if (i > 0) {
                View divider = new View(context);
                divider.setBackgroundColor(context.getColor(R.color.brand_panel_divider));
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                dLp.topMargin = dp(10);
                dLp.bottomMargin = dp(10);
                body.addView(divider, dLp);
            }
            TextView label = new TextView(context);
            label.setText("第 " + (item.index + 1) + " 处");
            label.setTextColor(context.getColor(R.color.brand_panel_accent));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            body.addView(label);

            TextView tv = new TextView(context);
            tv.setText(item.fullText == null ? "" : item.fullText);
            tv.setTextColor(0xFFEAEFF8);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            tv.setLineSpacing(dp(2), 1.22f);
            tv.setTextIsSelectable(true);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tvLp.topMargin = dp(3);
            body.addView(tv, tvLp);
        }
        scroll.addView(body);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        card.addView(scroll, scrollLp);

        TextView closeBtn = new TextView(context);
        closeBtn.setText("关闭");
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        closeBtn.setBackground(roundedDrawable(context.getColor(R.color.brand_panel_option), 12f));
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dp(12);
        card.addView(closeBtn, closeLp);
        closeBtn.setOnClickListener(v -> dismissFullTextDialog());

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                Math.min(dp(340), Math.max(dp(240), screenW - dp(40))),
                Math.min(dp(520), Math.max(dp(260), (int) (screenH * 0.72f))));
        cardLp.gravity = Gravity.CENTER;
        root.addView(card, cardLp);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType(), baseFlags(), PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = 0;
        p.y = 0;
        applyCutout(p);
        if (!safeAdd(root, p)) return;
        fullTextView = root;
    }

    public void dismissFullTextDialog() {
        if (fullTextView != null) {
            safeRemove(fullTextView);
            fullTextView = null;
        }
    }

    // ---------------- 抓屏隐藏 / 恢复 ----------------

    private boolean ballHiddenForCapture;

    /**
     * 抓屏前隐藏自家所有窗口（球、译文、提示），避免被 OCR 识别或被隐藏前旧帧污染；
     * 调用后同步等待一帧由 ScreenCapturer 完成。
     */
    public void hideForCapture() {
        ballHiddenForCapture = true;
        hideHint();
        dismissSettingsPanel();
        dismissFullTextDialog();
        if (ball != null) ball.setVisibility(View.INVISIBLE);
        for (TranslationLayerView v : allTranslationViews()) v.setVisibility(View.INVISIBLE);
    }

    public void restoreAfterCapture() {
        ballHiddenForCapture = false;
        applyVisibility();
    }

    // ---------------- 屏幕尺寸变化 / 销毁 ----------------

    /** 旋转或分辨率变化：更新窗口尺寸并把球拉回可见范围。返回是否发生变化。 */
    public boolean onScreenSizeChanged() {
        int oldW = screenW, oldH = screenH;
        refreshScreenSize();
        if (oldW == screenW && oldH == screenH) return false;
        dismissSettingsPanel();
        dismissFullTextDialog();
        if (translationParams != null && translationView != null) {
            translationParams.width = screenW;
            translationParams.height = screenH;
            for (TranslationLayerView v : allTranslationViews()) safeUpdate(v, translationParams);
        }
        if (ballParams != null && ball != null) {
            int minY = dp(28);
            ballParams.x = Math.max(0, Math.min(Math.max(0, screenW - ballParams.width), ballParams.x));
            ballParams.y = Math.max(minY, Math.min(Math.max(minY, screenH - ballParams.height - dp(36)), ballParams.y));
            safeUpdate(ball, ballParams);
        }
        return true;
    }

    public void destroy() {
        mainHandler.removeCallbacks(singleTapRunnable);
        mainHandler.removeCallbacks(hintHideRunnable);
        mainHandler.removeCallbacks(longPressRunnable);
        singleTapPending = false;
        longPressFired = false;
        dismissSettingsPanel();
        dismissFullTextDialog();
        translationPresent = false;
        for (TranslationLayerView v : allTranslationViews()) {
            v.clearPanels();
            safeRemove(v);
        }
        safeRemove(hintView);
        hintView = null;
        translationView = null;
        extraTranslationViews.clear();
        translationParams = null;
        safeRemove(ball);
        ball = null;
        ballParams = null;
        listener = null;
    }
}