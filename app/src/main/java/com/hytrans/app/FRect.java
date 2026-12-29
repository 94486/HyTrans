package com.hytrans.app;

/** 纯 Java 浮点矩形（不依赖 Android，便于 JVM 单测；来自 longmaotrans）。 */
public final class FRect {
    public final float left;
    public final float top;
    public final float right;
    public final float bottom;

    public FRect(float left, float top, float right, float bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public float width() { return right - left; }
    public float height() { return bottom - top; }
    public float cx() { return (left + right) * 0.5f; }
    public float cy() { return (top + bottom) * 0.5f; }

    public boolean overlapsY(FRect o, float gap) {
        return o.bottom > top - gap && o.top < bottom + gap;
    }

    public boolean overlapsX(FRect o, float gap) {
        return o.right > left - gap && o.left < right + gap;
    }

    public FRect union(FRect o) {
        return new FRect(Math.min(left, o.left), Math.min(top, o.top),
                Math.max(right, o.right), Math.max(bottom, o.bottom));
    }

    @Override
    public String toString() {
        return "FRect(" + left + "," + top + "," + right + "," + bottom + ")";
    }
}