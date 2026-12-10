package io.github.phiscript.root;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Interactive Apple Liquid Glass floating navigation capsule with:
 * - Tap AND horizontal drag-to-scrub tab switching with edge rubber-banding
 * - Sub-stepped damped spring physics preserving momentum across mid-flight interruptions
 * - Volume-conserving liquid stretch & squash deformation driven by instantaneous velocity
 * - Continuous proximity-based icon/label contrast and color transitions adapted to sampled
 *   background luminance
 */
final class GlassTabs extends LinearLayout {
    interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    interface LensObserver {
        void onLensChanged(float centerX, float centerY, float halfW, float halfH, float energy);
    }

    private static final float SPRING_STIFFNESS = 340f;
    private static final float SPRING_DAMPING = 25.5f;

    private final GlassSurface lens;
    private final int touchSlop;
    private OnTabSelectedListener selectionListener;
    private LensObserver lensObserver;

    private int selected = -1;
    private float lensX;
    private float lensW;
    private float targetX;
    private float targetW;
    private float velocityX;
    private float dragLift;
    private float backdropLuminance;

    private boolean tracking;
    private boolean dragging;
    private float downX, downY, dragOffsetX;
    private VelocityTracker velocityTracker;

    private ValueAnimator springDriver;
    private long lastStepMs;

    GlassTabs(Context context) {
        super(context);
        lens = GlassSurface.lens(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        backdropLuminance = UiDesign.isDark(context) ? 0.12f : 0.90f;
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(true);
        setFocusable(false);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setOnTabSelectedListener(OnTabSelectedListener listener) {
        this.selectionListener = listener;
    }

    void setLensObserver(LensObserver observer) {
        this.lensObserver = observer;
    }

    void setBackdropLuminance(float luminance) {
        float clamped = Math.max(0f, Math.min(1f, luminance));
        if (Math.abs(clamped - backdropLuminance) < 0.015f) return;
        backdropLuminance = clamped;
        lens.setLensState(backdropLuminance, currentEnergy());
        updateTabVisuals();
        invalidate();
    }

    void select(int index, boolean animate) {
        if (index < 0 || index >= getChildCount()) return;
        boolean changed = index != selected;
        selected = index;
        View tab = getChildAt(index);
        if (!isLaidOut() || tab == null || tab.getWidth() <= 0) return;

        targetX = tab.getLeft();
        targetW = tab.getWidth();
        if (!animate || !UiMotion.enabled() || (!changed && !dragging && springDriver == null)) {
            stopSpring();
            lensX = targetX;
            lensW = targetW;
            velocityX = 0f;
            dragLift = 0f;
            syncLensGeometry();
            updateTabVisuals();
            invalidate();
            return;
        }
        startSpring();
    }

    void settle() {
        stopSpring();
        releaseVelocityTracker();
        dragging = false;
        tracking = false;
        velocityX = 0f;
        dragLift = 0f;
        if (selected >= 0 && selected < getChildCount() && isLaidOut()) {
            View tab = getChildAt(selected);
            lensX = tab.getLeft();
            lensW = tab.getWidth();
            targetX = lensX;
            targetW = lensW;
            syncLensGeometry();
            updateTabVisuals();
            invalidate();
        }
    }

    private void startSpring() {
        if (!UiMotion.enabled()) {
            settle();
            return;
        }
        if (springDriver != null && springDriver.isRunning()) {
            return;
        }
        lastStepMs = SystemClock.uptimeMillis();
        springDriver = ValueAnimator.ofInt(0, 1000);
        springDriver.setDuration(1600);
        springDriver.setRepeatCount(ValueAnimator.INFINITE);
        springDriver.setInterpolator(UiMotion.EASE_STANDARD);
        springDriver.addUpdateListener(a -> stepSpring());
        springDriver.start();
    }

    private void stopSpring() {
        if (springDriver != null) {
            springDriver.removeAllListeners();
            springDriver.cancel();
            springDriver = null;
        }
    }

    private void stepSpring() {
        if (!UiMotion.enabled() || dragging) {
            stopSpring();
            return;
        }
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.032f, Math.max(0.004f, (now - lastStepMs) / 1000f));
        lastStepMs = now;

        // Two sub-steps keep spring stability identical across 60Hz, 90Hz, 120Hz and 144Hz displays.
        float sub = dt * 0.5f;
        for (int i = 0; i < 2; i++) {
            float force = -SPRING_STIFFNESS * (lensX - targetX) - SPRING_DAMPING * velocityX;
            velocityX += force * sub;
            lensX += velocityX * sub;
        }
        lensW += (targetW - lensW) * Math.min(1f, dt * 18f);
        dragLift *= (float) Math.exp(-dt * 12.0);
        if (dragLift < 0.005f) dragLift = 0f;

        boolean settled = Math.abs(lensX - targetX) < 0.4f
                && Math.abs(velocityX) < 10f
                && Math.abs(lensW - targetW) < 0.5f
                && dragLift < 0.01f;
        if (settled) {
            lensX = targetX;
            lensW = targetW;
            velocityX = 0f;
            dragLift = 0f;
            stopSpring();
        }
        syncLensGeometry();
        updateTabVisuals();
        invalidate();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (getChildCount() < 2) return super.onInterceptTouchEvent(ev);
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            downY = ev.getY();
            tracking = true;
            dragging = false;
            lens.setHotspot(downX - lensX, downY);
            acquireVelocityTracker(ev);
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE && tracking) {
            float dx = Math.abs(ev.getX() - downX);
            float dy = Math.abs(ev.getY() - downY);
            if (dx > touchSlop && dx > dy * 1.1f) {
                beginDrag(ev);
                return true;
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            tracking = false;
            releaseVelocityTracker();
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (getChildCount() < 2) return super.onTouchEvent(ev);
        int action = ev.getActionMasked();
        if (velocityTracker != null) velocityTracker.addMovement(ev);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                tracking = true;
                dragging = false;
                acquireVelocityTracker(ev);
                return true;

            case MotionEvent.ACTION_MOVE:
                if (!dragging && tracking && Math.abs(ev.getX() - downX) > touchSlop) {
                    beginDrag(ev);
                }
                if (dragging) {
                    updateDragPosition(ev.getX(), ev.getY());
                    return true;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    finishDrag(action == MotionEvent.ACTION_CANCEL);
                    return true;
                }
                tracking = false;
                releaseVelocityTracker();
                // Tap on dock padding selects nearest tab cleanly.
                if (action == MotionEvent.ACTION_UP) {
                    int nearest = nearestTabForCenter(ev.getX());
                    if (nearest >= 0 && nearest != selected && selectionListener != null) {
                        selectionListener.onTabSelected(nearest);
                    }
                }
                return true;
        }
        return super.onTouchEvent(ev);
    }

    private void beginDrag(MotionEvent ev) {
        dragging = true;
        stopSpring();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        // If finger starts inside the current pill, keep its grab offset; otherwise center pill smoothly.
        if (ev.getX() >= lensX && ev.getX() <= lensX + lensW) {
            dragOffsetX = ev.getX() - lensX;
        } else {
            dragOffsetX = lensW * 0.5f;
        }
        dragLift = 1f;
        updateDragPosition(ev.getX(), ev.getY());
    }

    private void updateDragPosition(float x, float y) {
        View first = getChildAt(0);
        View last = getChildAt(getChildCount() - 1);
        float minX = first.getLeft();
        float maxX = last.getRight() - lensW;
        float rawX = x - dragOffsetX;
        float clampedX;
        if (rawX < minX) {
            clampedX = minX - rubberBand(minX - rawX, lensW * 0.35f);
        } else if (rawX > maxX) {
            clampedX = maxX + rubberBand(rawX - maxX, lensW * 0.35f);
        } else {
            clampedX = rawX;
        }
        velocityX = (clampedX - lensX) * 45f;
        lensX = clampedX;
        dragLift = 1f;
        lens.setHotspot(Math.max(0f, Math.min(lensW, x - lensX)), y);
        syncLensGeometry();
        updateTabVisuals();
        invalidate();
    }

    private void finishDrag(boolean cancelled) {
        dragging = false;
        tracking = false;
        float releaseVx = 0f;
        if (velocityTracker != null) {
            velocityTracker.computeCurrentVelocity(1000, getWidth() * 6f);
            releaseVx = velocityTracker.getXVelocity();
        }
        releaseVelocityTracker();

        int target = selected;
        if (!cancelled) {
            float projectedCenter = lensX + lensW * 0.5f + releaseVx * 0.055f;
            int candidate = nearestTabForCenter(projectedCenter);
            if (candidate >= 0) target = candidate;
        }
        velocityX = Math.max(-getWidth() * 4.5f, Math.min(getWidth() * 4.5f, releaseVx * 0.65f));
        if (target != selected && selectionListener != null) {
            selectionListener.onTabSelected(target);
        } else {
            select(Math.max(0, target), true);
        }
    }

    private int nearestTabForCenter(float centerX) {
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            float cx = (child.getLeft() + child.getRight()) * 0.5f;
            float dist = Math.abs(cx - centerX);
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }

    private static float rubberBand(float overshoot, float limit) {
        if (limit <= 0f) return 0f;
        return (overshoot * 0.28f * limit) / (overshoot * 0.28f + limit);
    }

    private float currentEnergy() {
        float width = Math.max(1f, getWidth());
        float speedNorm = Math.min(1f, Math.abs(velocityX) / (width * 2.8f));
        return Math.max(dragLift, speedNorm);
    }

    private void syncLensGeometry() {
        if (selected < 0 || selected >= getChildCount()) return;
        View ref = getChildAt(selected);
        int h = ref.getHeight();
        int w = Math.max(1, Math.round(lensW));
        if (lens.getBounds().width() != w || lens.getBounds().height() != h) {
            lens.setBounds(0, 0, w, h);
        }
        float energy = currentEnergy();
        lens.setLensState(backdropLuminance, energy);
        if (lensObserver != null && h > 0) {
            float stretch = stretchX();
            float squash = squashY(stretch);
            float cx = lensX + lensW * 0.5f;
            float cy = ref.getTop() + h * 0.5f;
            lensObserver.onLensChanged(cx, cy, lensW * 0.5f * stretch, h * 0.5f * squash, energy);
        }
    }

    private float stretchX() {
        float width = Math.max(1f, getWidth());
        float speedStretch = Math.min(0.12f, Math.abs(velocityX) / (width * 4.2f));
        return 1f + speedStretch + dragLift * 0.045f;
    }

    private float squashY(float stretch) {
        return (1f / (float) Math.sqrt(stretch)) + dragLift * 0.045f;
    }

    /** Continuously blends tab text/icon contrast and micro-scale as the liquid pill glides across them. */
    private void updateTabVisuals() {
        boolean lightBackdrop = backdropLuminance >= 0.52f;
        int activeColor = lightBackdrop ? UiDesign.LIGHT.accent : UiDesign.DARK.accent;
        int inactiveColor = lightBackdrop ? 0xff3b4f5e : 0xffb8c8d6;

        float pillLeft = lensX;
        float pillRight = lensX + Math.max(1f, lensW);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (!(child instanceof TextView)) continue;
            TextView tab = (TextView) child;
            float overlap = 0f;
            if (isLaidOut() && tab.getWidth() > 0 && lensW > 0f) {
                float inter = Math.max(0f, Math.min(tab.getRight(), pillRight) - Math.max(tab.getLeft(), pillLeft));
                overlap = Math.max(0f, Math.min(1f, inter / tab.getWidth()));
            } else {
                overlap = (i == selected) ? 1f : 0f;
            }
            int color = blendColor(inactiveColor, activeColor, overlap);
            tab.setTextColor(color);
            tab.setCompoundDrawableTintList(ColorStateList.valueOf(color));
            float scale = 1f + 0.04f * overlap;
            if (UiMotion.enabled()) {
                tab.setScaleX(scale);
                tab.setScaleY(scale);
            } else {
                tab.setScaleX(1f);
                tab.setScaleY(1f);
            }
        }
    }

    private static int blendColor(int from, int to, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * k);
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * k);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * k);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * k);
        return Color.argb(a, r, g, b);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (selected < 0 || selected >= getChildCount()) return;
        View tab = getChildAt(selected);
        if (changed || lensW <= 0f || (!dragging && springDriver == null)) {
            stopSpring();
            lensX = tab.getLeft();
            lensW = tab.getWidth();
            targetX = lensX;
            targetW = lensW;
            syncLensGeometry();
            updateTabVisuals();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (selected < 0 || selected >= getChildCount() || lensW <= 0f) return;
        View ref = getChildAt(selected);
        int h = ref.getHeight();
        if (h <= 0) return;

        float sx = stretchX();
        float sy = squashY(sx);
        float cx = lensX + lensW * 0.5f;
        float cy = ref.getTop() + h * 0.5f;

        int save = canvas.save();
        canvas.scale(sx, sy, cx, cy);
        canvas.translate(lensX, ref.getTop());
        lens.draw(canvas);
        canvas.restoreToCount(save);
    }

    private void acquireVelocityTracker(MotionEvent ev) {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
        else velocityTracker.clear();
        velocityTracker.addMovement(ev);
    }

    private void releaseVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        settle();
        super.onDetachedFromWindow();
    }
}
