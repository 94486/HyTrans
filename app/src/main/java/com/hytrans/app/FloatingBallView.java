package com.hytrans.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * 悬浮按钮（悬浮翻译悬浮球）：圆角方形渐变「译」按钮，配色跟随当前版本品牌色
 * （HyTrans 墨玉青：#5EEAD4 → #14A38C → #0B6B59；VoxTrans 雾海蓝：#B7D9F0 → #5C9BC8 → #1E5F94）。
 * <p>
 * 造型呼应应用图标（圆角方形 + 左上柔光 + 底部压暗），顶点/中段/底部三色取自 flavor 的
 * {@code brand_ball_*} 颜色资源。状态反馈：
 * <ul>
 *   <li>IDLE：静止按钮；</li>
 *   <li>BUSY：按钮外圈白色旋转弧；</li>
 *   <li>DONE / EMPTY / ERROR：右下角弹出白色角标，分别显示 ✓ / – / !，约 0.9 s 后自动回到 IDLE。</li>
 * </ul>
 */
public final class FloatingBallView extends View {
    public enum State { IDLE, BUSY, DONE, EMPTY, ERROR }

    private static final int COLOR_DONE = 0xFF059669;
    private static final int COLOR_EMPTY = 0xFFD97706;
    private static final int COLOR_ERROR = 0xFFDC2626;

    private final int colorTop;
    private final int colorMid;
    private final int colorBottom;
    private State state = State.IDLE;
    private final float density;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bodyRect = new RectF();
    private final RectF borderRect = new RectF();
    private final RectF ringRect = new RectF();
    private final Path bodyPath = new Path();
    private final Path checkPath = new Path();
    private float ringAngle = 0f;
    private float pressScale = 1f;
    private float badgeScale = 1f;
    private ValueAnimator busyAnimator;
    private ValueAnimator badgeAnimator;

    public FloatingBallView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        colorTop = context.getColor(R.color.brand_ball_top);
        colorMid = context.getColor(R.color.brand_ball_mid);
        colorBottom = context.getColor(R.color.brand_ball_bottom);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1.1f * density);
        borderPaint.setColor(0x45FFFFFF);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badgeIconPaint.setStyle(Paint.Style.STROKE);
        badgeIconPaint.setStrokeCap(Paint.Cap.ROUND);
        badgeIconPaint.setStrokeJoin(Paint.Join.ROUND);
        badgeIconPaint.setStrokeWidth(2.2f * density);
    }

    public State getState() {
        return state;
    }

    public void setState(State value) {
        if (state == value) return;
        state = value == null ? State.IDLE : value;
        if (state == State.BUSY) startBusy(); else stopBusy();
        if (state == State.DONE || state == State.EMPTY || state == State.ERROR) {
            startBadgePop();
            final State flash = state;
            postDelayed(() -> {
                if (state == flash) setState(State.IDLE);
            }, 900);
        } else {
            stopBadgePop();
        }
        invalidate();
    }

    public void setPressScale(float scale) {
        pressScale = scale;
        invalidate();
    }

    private void startBusy() {
        if (busyAnimator != null) return;
        busyAnimator = ValueAnimator.ofFloat(0f, 360f);
        busyAnimator.setDuration(900L);
        busyAnimator.setRepeatCount(ValueAnimator.INFINITE);
        busyAnimator.setInterpolator(new LinearInterpolator());
        busyAnimator.addUpdateListener(a -> {
            ringAngle = (Float) a.getAnimatedValue();
            invalidate();
        });
        busyAnimator.start();
    }

    private void stopBusy() {
        if (busyAnimator != null) {
            busyAnimator.cancel();
            busyAnimator = null;
        }
    }

    /** 结果角标弹出动画（0.55 → 1.0，轻微回弹感由减速插值提供）。 */
    private void startBadgePop() {
        if (badgeAnimator != null) badgeAnimator.cancel();
        badgeAnimator = ValueAnimator.ofFloat(0.55f, 1f);
        badgeAnimator.setDuration(170L);
        badgeAnimator.setInterpolator(new DecelerateInterpolator());
        badgeAnimator.addUpdateListener(a -> {
            badgeScale = (Float) a.getAnimatedValue();
            invalidate();
        });
        badgeAnimator.start();
    }

    private void stopBadgePop() {
        if (badgeAnimator != null) {
            badgeAnimator.cancel();
            badgeAnimator = null;
        }
        badgeScale = 1f;
    }

    @Override
    protected void onDetachedFromWindow() {
        stopBusy();
        stopBadgePop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float cx = w * 0.5f;
        float cy = h * 0.5f;

        canvas.save();
        canvas.scale(pressScale, pressScale, cx, cy);

        // 圆角方形主体：边长占窗口 74dp 的 0.74（约 54.8dp），圆角 32%。
        float side = Math.min(w, h) * 0.74f;
        float half = side * 0.5f;
        float left = cx - half;
        float top = cy - half;
        float right = cx + half;
        float bottom = cy + half;
        float corner = side * 0.32f;
        bodyRect.set(left, top, right, bottom);

        // 三层柔化投影（不用 BlurMaskFilter，保证硬件加速下表现一致）
        int[] shadowAlphas = {0x0F000000, 0x1C000000, 0x30000000};
        float[] shadowSpreads = {3.4f, 1.8f, 0.5f};
        float[] shadowOffsets = {3.0f, 2.2f, 1.4f};
        for (int i = 0; i < 3; i++) {
            shadowPaint.setColor(shadowAlphas[i]);
            float s = shadowSpreads[i] * density;
            float o = shadowOffsets[i] * density;
            float r = corner + s;
            canvas.drawRoundRect(left - s, top - s + o, right + s, bottom + s + o, r, r, shadowPaint);
        }

        // 主体渐变（跟随 flavor 品牌色：HyTrans 墨玉青 / VoxTrans 钴蓝）
        fillPaint.setShader(new LinearGradient(left, top, right, bottom,
                new int[]{colorTop, colorMid, colorBottom}, new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bodyRect, corner, corner, fillPaint);
        fillPaint.setShader(null);

        // 主体内高光（顶部玻璃反光 + 左上柔光斑）与底部压暗，沿圆角路径绘制保证边缘抗锯齿
        bodyPath.reset();
        bodyPath.addRoundRect(bodyRect, corner, corner, Path.Direction.CW);
        sheenPaint.setShader(new LinearGradient(0f, top, 0f, top + side * 0.66f,
                0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawPath(bodyPath, sheenPaint);
        sheenPaint.setShader(new RadialGradient(left + side * 0.30f, top + side * 0.22f, side * 0.42f,
                0x26FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawPath(bodyPath, sheenPaint);
        sheenPaint.setShader(new LinearGradient(0f, bottom - side * 0.45f, 0f, bottom,
                0x00000000, 0x24000000, Shader.TileMode.CLAMP));
        canvas.drawPath(bodyPath, sheenPaint);
        sheenPaint.setShader(null);

        // 内描边
        float inset = 0.65f * density;
        borderRect.set(left + inset, top + inset, right - inset, bottom - inset);
        canvas.drawRoundRect(borderRect, Math.max(0f, corner - inset), Math.max(0f, corner - inset),
                borderPaint);

        // 「译」字（先画一层微偏移的暗字做投影，再画白字）；
        // 右下角状态角标出现时把字缩至 92% 并微向左上让位，避免角标压住字脚。
        float badgeT = 0f;
        if (state == State.DONE || state == State.EMPTY || state == State.ERROR) {
            badgeT = Math.max(0f, Math.min(1f, (badgeScale - 0.55f) / 0.45f));
        }
        float glyphScale = 1f - 0.08f * badgeT;
        float glyphDx = -0.4f * density * badgeT;
        float glyphDy = -0.4f * density * badgeT;
        canvas.save();
        canvas.scale(glyphScale, glyphScale, cx + glyphDx, cy + glyphDy);
        textPaint.setTextSize(side * 0.50f);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) * 0.5f - 0.3f * density + glyphDy;
        textPaint.setColor(0x40000000);
        canvas.drawText("译", cx + glyphDx, baseline + 1.1f * density, textPaint);
        textPaint.setColor(Color.WHITE);
        canvas.drawText("译", cx + glyphDx, baseline, textPaint);
        canvas.restore();

        // 状态反馈
        if (state == State.BUSY) {
            float ringRadius = half + 5.2f * density;
            ringRect.set(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius);
            ringPaint.setColor(0x33000000);
            ringPaint.setStrokeWidth(4.4f * density);
            canvas.drawArc(ringRect, ringAngle, 250f, false, ringPaint);
            ringPaint.setColor(0xF2FFFFFF);
            ringPaint.setStrokeWidth(3.0f * density);
            canvas.drawArc(ringRect, ringAngle, 250f, false, ringPaint);
        } else if (state == State.DONE || state == State.EMPTY || state == State.ERROR) {
            drawBadge(canvas, right, bottom);
        }

        canvas.restore();
    }

    /** 右下角状态角标：白底圆 + 状态色图标（✓ / – / !），带轻微弹出缩放。 */
    private void drawBadge(Canvas canvas, float right, float bottom) {
        float br = 9.4f * density;
        float bx = right - 2.6f * density;
        float by = bottom - 2.6f * density;

        canvas.save();
        canvas.scale(badgeScale, badgeScale, bx, by);

        badgePaint.setColor(0x30000000);
        canvas.drawCircle(bx, by + 1.0f * density, br + 0.5f * density, badgePaint);
        badgePaint.setColor(Color.WHITE);
        canvas.drawCircle(bx, by, br, badgePaint);

        if (state == State.DONE) {
            badgeIconPaint.setStyle(Paint.Style.STROKE);
            badgeIconPaint.setColor(COLOR_DONE);
            checkPath.reset();
            checkPath.moveTo(bx - 4.1f * density, by + 0.2f * density);
            checkPath.lineTo(bx - 1.1f * density, by + 3.2f * density);
            checkPath.lineTo(bx + 4.4f * density, by - 3.1f * density);
            canvas.drawPath(checkPath, badgeIconPaint);
        } else if (state == State.EMPTY) {
            badgeIconPaint.setStyle(Paint.Style.STROKE);
            badgeIconPaint.setColor(COLOR_EMPTY);
            canvas.drawLine(bx - 3.6f * density, by, bx + 3.6f * density, by, badgeIconPaint);
        } else {
            badgeIconPaint.setColor(COLOR_ERROR);
            badgeIconPaint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(bx, by - 4.2f * density, bx, by + 0.6f * density, badgeIconPaint);
            badgeIconPaint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(bx, by + 3.4f * density, 1.45f * density, badgeIconPaint);
            badgeIconPaint.setStyle(Paint.Style.STROKE);
        }
        canvas.restore();
    }
}