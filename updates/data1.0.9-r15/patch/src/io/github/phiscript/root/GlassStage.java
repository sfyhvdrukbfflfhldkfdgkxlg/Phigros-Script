package io.github.phiscript.root;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import io.github.phiscript.RuntimeState;

/**
 * Full-height solid-canvas page stage with a genuine Apple Liquid Glass backdrop lens
 * rendered exclusively behind the floating capsule navigation bar.
 *
 * Rendering tiers:
 * - Tier 1 (API 33+ hardware): Hardware RenderNode + RenderEffect blur chained into a custom AGSL
 *   RuntimeShader performing curved-bezel optical refraction, chromatic edge dispersion,
 *   localized active-pill convex magnification, and Fresnel rim specular highlights.
 * - Tier 2 (API 31-32 hardware or AGSL fallback): Hardware RenderNode + GPU blur + optical magnification.
 * - Tier 3 (API 26-30 or software canvas): Real downsampled multi-pass separable Gaussian-like blur
 *   of ONLY the dock region + drawBitmapMesh curved bevel & active-pill refraction, updated strictly
 *   on scroll/invalidation (never per-frame while idle), preventing sharp text bleed-through.
 */
final class GlassStage extends FrameLayout {
    final FrameLayout pages;
    private final BackdropLens hwLens;
    private final CompatBackdropLens compatLens;
    private final LuminanceProbe luminanceProbe;
    private View dock;
    private GlassTabs dockTabs;
    private GlassSurface dockSurface;

    private float scrollEnergy;
    private float lensCx, lensCy, lensHalfW, lensHalfH, lensEnergy;
    private boolean decayScheduled;

    private final Runnable decayScroll = new Runnable() {
        @Override
        public void run() {
            decayScheduled = false;
            if (scrollEnergy <= 0.015f || !isAttachedToWindow()) {
                scrollEnergy = 0f;
                pushOpticalState();
                return;
            }
            scrollEnergy *= 0.80f;
            pushOpticalState();
            if (dock != null) invalidateDock();
            decayScheduled = true;
            postDelayed(this, 24);
        }
    };

    GlassStage(Context context) {
        super(context);
        pages = new FrameLayout(context);
        pages.setBackgroundColor(UiDesign.palette(context).canvas);
        addView(pages, new LayoutParams(-1, -1));
        hwLens = Build.VERSION.SDK_INT >= 31 ? new BackdropLens(context) : null;
        compatLens = new CompatBackdropLens(context);
        luminanceProbe = new LuminanceProbe(UiDesign.isDark(context) ? 0.10f : 0.92f);
    }

    void setDock(View dock) {
        this.dock = dock;
        if (dock instanceof GlassTabs) {
            this.dockTabs = (GlassTabs) dock;
            this.dockTabs.setLensObserver((cx, cy, hw, hh, energy) -> {
                lensCx = cx;
                lensCy = cy;
                lensHalfW = hw;
                lensHalfH = hh;
                lensEnergy = energy;
                if (hwLens != null) {
                    hwLens.updateLensUniforms(cx, cy, hw, hh, energy);
                }
                compatLens.updateLens(cx, cy, hw, hh, energy);
                invalidateDock();
            });
        }
        if (dock != null && dock.getBackground() instanceof GlassSurface) {
            this.dockSurface = (GlassSurface) dock.getBackground();
        }
        pushOpticalState();
    }

    void followScroll(View page) {
        page.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            if (hwLens != null) hwLens.dirty = true;
            compatLens.dirty = true;
            float delta = Math.abs(y - oldY);
            if (delta > 0f && UiMotion.enabled()) {
                float boost = Math.min(1f, delta / Math.max(1f, UiDesign.dp(getContext(), 48)));
                scrollEnergy = Math.min(1f, Math.max(scrollEnergy, boost));
                if (!decayScheduled) {
                    decayScheduled = true;
                    postDelayed(decayScroll, 24);
                }
            }
            if (hwLens != null && isHardwareAccelerated()) {
                sampleBackdropLuminance(false);
            }
            pushOpticalState();
            invalidateDock();
        });
    }

    void onPageChanged() {
        if (hwLens != null) hwLens.dirty = true;
        compatLens.dirty = true;
        if (hwLens != null && isHardwareAccelerated()) {
            sampleBackdropLuminance(true);
        }
        pushOpticalState();
        invalidateDock();
    }

    private void invalidateDock() {
        if (dock != null && dock.getWidth() > 0 && dock.getHeight() > 0) {
            int pad = UiDesign.dp(getContext(), 6);
            invalidate(dock.getLeft() - pad, dock.getTop() - pad,
                    dock.getRight() + pad, dock.getBottom() + pad);
        } else {
            invalidate();
        }
    }

    private void pushOpticalState() {
        boolean live = true;
        if (hwLens != null) {
            hwLens.updateScrollEnergy(scrollEnergy);
        }
        if (dockSurface != null) {
            dockSurface.setOpticalState(luminanceProbe.smoothed, live, scrollEnergy);
        }
        if (dockTabs != null) {
            dockTabs.setBackdropLuminance(luminanceProbe.smoothed);
        }
    }

    private void sampleBackdropLuminance(boolean force) {
        if (dock == null || dock.getWidth() <= 0 || dock.getHeight() <= 0) return;
        if (RuntimeState.INSTANCE.getRunning().get()) return;
        if (luminanceProbe.sample(pages, dock.getLeft(), dock.getTop(), dock.getWidth(), dock.getHeight(), force)) {
            if (dockSurface != null) {
                dockSurface.setOpticalState(luminanceProbe.smoothed, true, scrollEnergy);
            }
            if (dockTabs != null) {
                dockTabs.setBackdropLuminance(luminanceProbe.smoothed);
            }
        }
    }

    @Override
    public void onDescendantInvalidated(View child, View target) {
        if (child == pages) {
            if (hwLens != null) hwLens.dirty = true;
            compatLens.dirty = true;
        }
        super.onDescendantInvalidated(child, target);
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long time) {
        boolean drawing = super.drawChild(canvas, child, time);
        if (child == pages && dock != null && dock.getWidth() > 0 && dock.getHeight() > 0) {
            if (hwLens != null && canvas.isHardwareAccelerated()) {
                if (dockSurface != null) {
                    dockSurface.setOpticalState(luminanceProbe.smoothed, true, scrollEnergy);
                }
                hwLens.draw(canvas, pages, dock, lensCx, lensCy, lensHalfW, lensHalfH, lensEnergy, scrollEnergy);
            } else {
                float lum = compatLens.draw(canvas, pages, dock, scrollEnergy);
                if (lum >= 0f && luminanceProbe.ingest(lum)) {
                    if (dockSurface != null) {
                        dockSurface.setOpticalState(luminanceProbe.smoothed, true, scrollEnergy);
                    }
                    if (dockTabs != null) {
                        dockTabs.setBackdropLuminance(luminanceProbe.smoothed);
                    }
                }
            }
        }
        return drawing;
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(decayScroll);
        decayScheduled = false;
        if (hwLens != null) hwLens.release();
        compatLens.release();
        luminanceProbe.release();
        super.onDetachedFromWindow();
    }

    /**
     * Tier 3 (API 26-30 or software rendering): Genuine downsampled 2-pass separable box-blur
     * + curved-bezel / active-pill drawBitmapMesh optical refraction behind the floating capsule.
     * Reuses a tiny ~96x22 bitmap (~8 KiB) and only re-captures when pages actually change/scroll.
     */
    private static final class CompatBackdropLens {
        private static final int MESH_W = 10, MESH_H = 4;
        private static final int BLUR_RADIUS = 3;
        private static final int DOWNSCALE = 6;

        private final int haloPx;
        private final Rect bounds = new Rect();
        private final Path clip = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final float[] verts = new float[(MESH_W + 1) * (MESH_H + 1) * 2];

        private Bitmap blurred;
        private Canvas captureCanvas;
        private int[] bufA, bufB;
        private int bw, bh;
        private boolean capturing;
        private boolean meshDirty = true;
        boolean dirty = true;

        private float lensCx, lensCy, lensHw, lensHh, lensEnergy;
        private float lastLuminance = -1f;

        CompatBackdropLens(Context context) {
            haloPx = UiDesign.dp(context, 14);
        }

        void updateLens(float cx, float cy, float hw, float hh, float energy) {
            if (Math.abs(cx - lensCx) > 0.5f || Math.abs(cy - lensCy) > 0.5f
                    || Math.abs(hw - lensHw) > 0.5f || Math.abs(hh - lensHh) > 0.5f
                    || Math.abs(energy - lensEnergy) > 0.02f) {
                lensCx = cx;
                lensCy = cy;
                lensHw = hw;
                lensHh = hh;
                lensEnergy = energy;
                meshDirty = true;
            }
        }

        float draw(Canvas canvas, FrameLayout source, View dock, float scrollEnergy) {
            if (capturing) return -1f;
            int x = dock.getLeft(), y = dock.getTop(), w = dock.getWidth(), h = dock.getHeight();
            if (w <= 0 || h <= 0) return -1f;

            if (bounds.left != x || bounds.top != y || bounds.width() != w || bounds.height() != h) {
                bounds.set(x, y, x + w, y + h);
                float r = Math.min(w, h) * 0.5f;
                clip.reset();
                clip.addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW);
                dirty = true;
                meshDirty = true;
            }

            boolean captured = false;
            if ((dirty || blurred == null || blurred.isRecycled()) && !RuntimeState.INSTANCE.getRunning().get()) {
                dirty = false;
                captureAndBlur(source, x, y, w, h);
                captured = true;
            }
            if (blurred == null || blurred.isRecycled()) return -1f;

            if (meshDirty || scrollEnergy > 0.02f) {
                meshDirty = false;
                rebuildRefractionMesh(x, y, w, h, scrollEnergy);
            }

            int save = canvas.save();
            canvas.clipPath(clip);
            canvas.drawBitmapMesh(blurred, MESH_W, MESH_H, verts, 0, null, 0, paint);
            canvas.restoreToCount(save);
            return captured ? lastLuminance : -1f;
        }

        private void captureAndBlur(View source, int x, int y, int w, int h) {
            int totalW = w + haloPx * 2;
            int totalH = h + haloPx * 2;
            int targetW = Math.max(24, Math.min(128, Math.round(totalW / (float) DOWNSCALE)));
            int targetH = Math.max(12, Math.min(36, Math.round(totalH / (float) DOWNSCALE)));

            if (blurred == null || blurred.isRecycled() || bw != targetW || bh != targetH) {
                release();
                bw = targetW;
                bh = targetH;
                blurred = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                captureCanvas = new Canvas(blurred);
                bufA = new int[bw * bh];
                bufB = new int[bw * bh];
            }

            capturing = true;
            int save = captureCanvas.save();
            try {
                captureCanvas.scale(bw / (float) totalW, bh / (float) totalH);
                captureCanvas.translate(-(x - haloPx), -(y - haloPx));
                source.draw(captureCanvas);
            } catch (Throwable ignored) {
                captureCanvas.restoreToCount(save);
                capturing = false;
                return;
            }
            captureCanvas.restoreToCount(save);
            capturing = false;

            blurred.getPixels(bufA, 0, bw, 0, 0, bw, bh);

            // Compute perceived luminance across the captured pixels for adaptive glass contrast.
            double sum = 0.0;
            for (int px : bufA) {
                int r = (px >> 16) & 0xff;
                int g = (px >> 8) & 0xff;
                int b = px & 0xff;
                sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
            }
            lastLuminance = (float) (sum / bufA.length);

            // Two passes of separable horizontal + vertical box blur approximate a smooth Gaussian.
            boxBlurH(bufA, bufB, bw, bh, BLUR_RADIUS);
            boxBlurV(bufB, bufA, bw, bh, BLUR_RADIUS);
            boxBlurH(bufA, bufB, bw, bh, BLUR_RADIUS);
            boxBlurV(bufB, bufA, bw, bh, Math.max(1, BLUR_RADIUS - 1));
            blurred.setPixels(bufA, 0, bw, 0, 0, bw, bh);
        }

        private void rebuildRefractionMesh(int x, int y, int w, int h, float scrollEnergy) {
            float left = x - haloPx;
            float top = y - haloPx;
            float totalW = w + haloPx * 2;
            float totalH = h + haloPx * 2;
            float dockCx = x + w * 0.5f;
            float dockCy = y + h * 0.5f;
            float halfW = Math.max(1f, w * 0.5f);
            float halfH = Math.max(1f, h * 0.5f);
            float bevelMag = haloPx * (0.28f + 0.12f * scrollEnergy);

            int idx = 0;
            for (int row = 0; row <= MESH_H; row++) {
                float v = row / (float) MESH_H;
                float py = top + v * totalH;
                float ny = (py - dockCy) / halfH;
                for (int col = 0; col <= MESH_W; col++) {
                    float u = col / (float) MESH_W;
                    float px = left + u * totalW;
                    float nx = (px - dockCx) / halfW;

                    // Optical bevel warp pulls edge pixels subtly outward so underlying color waves bend around rim.
                    float edgeX = Math.max(0f, Math.min(1f, (Math.abs(nx) - 0.65f) / 0.35f));
                    float edgeY = Math.max(0f, Math.min(1f, (Math.abs(ny) - 0.45f) / 0.55f));
                    float dx = Math.signum(nx) * edgeX * edgeX * bevelMag;
                    float dy = Math.signum(ny) * edgeY * edgeY * bevelMag;

                    // Localized convex magnification under the active Liquid Glass pill.
                    if (lensHw > 4f && lensHh > 4f) {
                        float ldx = (px - (x + lensCx)) / lensHw;
                        float ldy = (py - (y + lensCy)) / lensHh;
                        float dist2 = ldx * ldx + ldy * ldy;
                        if (dist2 < 1.25f) {
                            float falloff = 1f - (dist2 / 1.25f);
                            float mag = (0.06f + 0.045f * lensEnergy) * falloff;
                            dx += ldx * lensHw * mag;
                            dy += ldy * lensHh * mag;
                        }
                    }
                    verts[idx++] = px + dx;
                    verts[idx++] = py + dy;
                }
            }
        }

        private static void boxBlurH(int[] src, int[] dst, int w, int h, int r) {
            int span = r * 2 + 1;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                int rs = 0, gs = 0, bs = 0;
                for (int i = -r; i <= r; i++) {
                    int px = src[row + Math.max(0, Math.min(w - 1, i))];
                    rs += (px >> 16) & 0xff;
                    gs += (px >> 8) & 0xff;
                    bs += px & 0xff;
                }
                for (int x = 0; x < w; x++) {
                    dst[row + x] = 0xff000000 | ((rs / span) << 16) | ((gs / span) << 8) | (bs / span);
                    int add = src[row + Math.min(w - 1, x + r + 1)];
                    int rem = src[row + Math.max(0, x - r)];
                    rs += ((add >> 16) & 0xff) - ((rem >> 16) & 0xff);
                    gs += ((add >> 8) & 0xff) - ((rem >> 8) & 0xff);
                    bs += (add & 0xff) - (rem & 0xff);
                }
            }
        }

        private static void boxBlurV(int[] src, int[] dst, int w, int h, int r) {
            int span = r * 2 + 1;
            for (int x = 0; x < w; x++) {
                int rs = 0, gs = 0, bs = 0;
                for (int i = -r; i <= r; i++) {
                    int px = src[Math.max(0, Math.min(h - 1, i)) * w + x];
                    rs += (px >> 16) & 0xff;
                    gs += (px >> 8) & 0xff;
                    bs += px & 0xff;
                }
                for (int y = 0; y < h; y++) {
                    dst[y * w + x] = 0xff000000 | ((rs / span) << 16) | ((gs / span) << 8) | (bs / span);
                    int add = src[Math.min(h - 1, y + r + 1) * w + x];
                    int rem = src[Math.max(0, y - r) * w + x];
                    rs += ((add >> 16) & 0xff) - ((rem >> 16) & 0xff);
                    gs += ((add >> 8) & 0xff) - ((rem >> 8) & 0xff);
                    bs += (add & 0xff) - (rem & 0xff);
                }
            }
        }

        void release() {
            if (blurred != null && !blurred.isRecycled()) {
                blurred.recycle();
            }
            blurred = null;
            captureCanvas = null;
            bufA = null;
            bufB = null;
            dirty = true;
            meshDirty = true;
        }
    }

    /**
     * Ultra-lightweight 16x4 (256-byte) offscreen luminance probe for hardware tiers (API 31+)
     * sampled at most once per 120ms while scrolling.
     */
    private static final class LuminanceProbe {
        private static final int W = 16, H = 4;
        private static final long MIN_INTERVAL_MS = 120L;
        private Bitmap bitmap;
        private Canvas canvas;
        private final int[] pixels = new int[W * H];
        private long lastSampleMs;
        float smoothed;

        LuminanceProbe(float initial) {
            this.smoothed = initial;
        }

        boolean ingest(float measured) {
            float next = smoothed * 0.55f + measured * 0.45f;
            boolean changed = Math.abs(next - smoothed) >= 0.015f;
            smoothed = next;
            return changed;
        }

        boolean sample(View source, int left, int top, int width, int height, boolean force) {
            if (width <= 0 || height <= 0) return false;
            long now = SystemClock.uptimeMillis();
            if (!force && lastSampleMs != 0L && now - lastSampleMs < MIN_INTERVAL_MS) return false;
            lastSampleMs = now;
            if (bitmap == null || bitmap.isRecycled()) {
                bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
                canvas = new Canvas(bitmap);
            }
            int save = canvas.save();
            try {
                canvas.scale(W / (float) width, H / (float) height);
                canvas.translate(-left, -top);
                source.draw(canvas);
            } catch (Throwable ignored) {
                canvas.restoreToCount(save);
                return false;
            }
            canvas.restoreToCount(save);
            bitmap.getPixels(pixels, 0, W, 0, 0, W, H);
            double sum = 0.0;
            for (int px : pixels) {
                int r = (px >> 16) & 0xff;
                int g = (px >> 8) & 0xff;
                int b = px & 0xff;
                sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
            }
            float measured = (float) (sum / pixels.length);
            float next = force ? (smoothed * 0.35f + measured * 0.65f) : (smoothed * 0.62f + measured * 0.38f);
            boolean changed = Math.abs(next - smoothed) >= 0.015f;
            smoothed = next;
            return changed;
        }

        void release() {
            if (bitmap != null && !bitmap.isRecycled()) {
                bitmap.recycle();
            }
            bitmap = null;
            canvas = null;
        }
    }

    /** Hardware RenderNode capturing only the dock bounds + halo, never a full-screen bitmap. */
    private static final class BackdropLens {
        final RenderNode node = new RenderNode("LiquidGlassNavigationBackdrop");
        final Rect bounds = new Rect();
        final Path clip = new Path();
        final int blurPx;
        final int halo;
        final boolean dark;
        final RefractionApi33 refraction;
        final RenderEffect blurOnly;

        boolean dirty = true;
        boolean effectDirty = true;
        float radius;
        float uLensCx, uLensCy, uLensHw, uLensHh, uLensEnergy, uScrollEnergy;

        BackdropLens(Context context) {
            blurPx = UiDesign.dp(context, 13);
            halo = Math.max(blurPx * 2, UiDesign.dp(context, 24));
            dark = UiDesign.isDark(context);
            blurOnly = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP);
            RefractionApi33 agsl = null;
            if (Build.VERSION.SDK_INT >= 33) {
                agsl = RefractionApi33.tryCreate(blurOnly, dark);
            }
            refraction = agsl;
            if (refraction == null) {
                node.setRenderEffect(blurOnly);
            }
        }

        void updateLensUniforms(float cx, float cy, float hw, float hh, float energy) {
            if (Math.abs(cx - uLensCx) > 0.3f || Math.abs(cy - uLensCy) > 0.3f
                    || Math.abs(hw - uLensHw) > 0.3f || Math.abs(hh - uLensHh) > 0.3f
                    || Math.abs(energy - uLensEnergy) > 0.015f) {
                uLensCx = cx;
                uLensCy = cy;
                uLensHw = hw;
                uLensHh = hh;
                uLensEnergy = energy;
                effectDirty = true;
            }
        }

        void updateScrollEnergy(float energy) {
            if (Math.abs(energy - uScrollEnergy) > 0.02f) {
                uScrollEnergy = energy;
                effectDirty = true;
            }
        }

        void release() {
            node.discardDisplayList();
            dirty = true;
            effectDirty = true;
        }

        void draw(Canvas canvas, FrameLayout source, View dock,
                  float cx, float cy, float hw, float hh, float lEnergy, float sEnergy) {
            int x = dock.getLeft(), y = dock.getTop(), w = dock.getWidth(), h = dock.getHeight();
            if (bounds.left != x || bounds.top != y || bounds.width() != w || bounds.height() != h) {
                dirty = true;
                effectDirty = true;
                bounds.set(x, y, x + w, y + h);
                radius = Math.min(w, h) * 0.5f;
                clip.reset();
                clip.addRoundRect(x, y, x + w, y + h, radius, radius, Path.Direction.CW);
                node.setPosition(x - halo, y - halo, x + w + halo, y + h + halo);
            }
            updateLensUniforms(cx, cy, hw, hh, lEnergy);
            updateScrollEnergy(sEnergy);

            if (refraction != null && effectDirty) {
                effectDirty = false;
                RenderEffect effect = refraction.buildEffect(
                        halo, halo, w, h, radius,
                        uLensCx, uLensCy, uLensHw, uLensHh, uLensEnergy, uScrollEnergy);
                node.setRenderEffect(effect != null ? effect : blurOnly);
            }

            if (dirty || !node.hasDisplayList()) {
                dirty = false;
                RecordingCanvas capture = node.beginRecording();
                try {
                    capture.translate(halo - x, halo - y);
                    capture.clipRect(x - halo, y - halo, x + w + halo, y + h + halo);
                    if (refraction == null) {
                        capture.scale(1.035f, 1.065f, bounds.exactCenterX(), bounds.exactCenterY());
                    }
                    source.draw(capture);
                } finally {
                    node.endRecording();
                }
            }
            int save = canvas.save();
            canvas.clipPath(clip);
            canvas.drawRenderNode(node);
            canvas.restoreToCount(save);
        }
    }

    /**
     * Isolated API 33+ AGSL Liquid Glass optical refraction shader so older Android runtimes
     * (API 26-32) never resolve RuntimeShader classes.
     */
    private static final class RefractionApi33 {
        private static final String AGSL =
                "uniform shader backdrop;\n" +
                "uniform float2 uOrigin;\n" +
                "uniform float2 uSize;\n" +
                "uniform float uRadius;\n" +
                "uniform float4 uLens;\n" +
                "uniform float uLensEnergy;\n" +
                "uniform float uScrollEnergy;\n" +
                "uniform float uDark;\n" +
                "\n" +
                "float sdCapsule(float2 p, float2 halfExt, float r) {\n" +
                "    float2 q = abs(p) - (halfExt - float2(r));\n" +
                "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
                "}\n" +
                "\n" +
                "half4 main(float2 fragCoord) {\n" +
                "    float2 local = fragCoord - uOrigin;\n" +
                "    float2 halfExt = max(uSize * 0.5, float2(1.0));\n" +
                "    float r = min(uRadius, min(halfExt.x, halfExt.y));\n" +
                "    float2 p = local - halfExt;\n" +
                "    float d = sdCapsule(p, halfExt, r);\n" +
                "\n" +
                "    float eps = 1.5;\n" +
                "    float dx = sdCapsule(p + float2(eps, 0.0), halfExt, r) - sdCapsule(p - float2(eps, 0.0), halfExt, r);\n" +
                "    float dy = sdCapsule(p + float2(0.0, eps), halfExt, r) - sdCapsule(p - float2(0.0, eps), halfExt, r);\n" +
                "    float2 n = normalize(float2(dx, dy) + float2(0.0001, 0.0));\n" +
                "\n" +
                "    float bevelWidth = max(14.0, halfExt.y * 0.44);\n" +
                "    float edgeT = clamp(1.0 + d / bevelWidth, 0.0, 1.0);\n" +
                "    float bevelCurve = edgeT * edgeT * (3.0 - 2.0 * edgeT);\n" +
                "\n" +
                "    float refractMag = (10.5 + 3.2 * uScrollEnergy) * bevelCurve;\n" +
                "    float2 offset = -n * refractMag;\n" +
                "\n" +
                "    if (uLens.z > 2.0 && uLens.w > 2.0) {\n" +
                "        float2 lp = local - uLens.xy;\n" +
                "        float lr = min(uLens.z, uLens.w);\n" +
                "        float ld = sdCapsule(lp, uLens.zw, lr);\n" +
                "        float inside = smoothstep(2.5, -4.5, ld);\n" +
                "        float2 lensNorm = lp / max(uLens.zw, float2(1.0));\n" +
                "        float lensMag = (0.075 + 0.055 * uLensEnergy) * inside;\n" +
                "        offset -= lensNorm * uLens.zw * lensMag;\n" +
                "    }\n" +
                "\n" +
                "    float disp = (1.35 + 0.65 * uLensEnergy) * bevelCurve;\n" +
                "    half4 cR = backdrop.eval(fragCoord + offset - n * disp);\n" +
                "    half4 cG = backdrop.eval(fragCoord + offset);\n" +
                "    half4 cB = backdrop.eval(fragCoord + offset + n * disp);\n" +
                "    half3 rgb = half3(cR.r, cG.g, cB.b);\n" +
                "\n" +
                "    half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));\n" +
                "    rgb = mix(half3(luma), rgb, half(1.14));\n" +
                "\n" +
                "    float topSpec = smoothstep(0.32, 1.0, edgeT) * clamp(-n.y * 0.78 - n.x * 0.30 + 0.34, 0.0, 1.0);\n" +
                "    float botSpec = smoothstep(0.55, 1.0, edgeT) * clamp(n.y * 0.72 + 0.16, 0.0, 1.0);\n" +
                "    float spec = mix(0.28, 0.16, uDark);\n" +
                "    rgb += half3(half(topSpec * spec + botSpec * spec * 0.40));\n" +
                "    return half4(clamp(rgb, half3(0.0), half3(1.0)), half(1.0));\n" +
                "}\n";

        private final RuntimeShader shader;
        private final RenderEffect blurEffect;
        private final float darkFlag;
        private boolean broken;

        private RefractionApi33(RuntimeShader shader, RenderEffect blurEffect, boolean dark) {
            this.shader = shader;
            this.blurEffect = blurEffect;
            this.darkFlag = dark ? 1f : 0f;
        }

        static RefractionApi33 tryCreate(RenderEffect blurEffect, boolean dark) {
            try {
                RuntimeShader runtimeShader = new RuntimeShader(AGSL);
                return new RefractionApi33(runtimeShader, blurEffect, dark);
            } catch (Throwable ignored) {
                return null;
            }
        }

        RenderEffect buildEffect(float originX, float originY, float w, float h, float radius,
                                 float lensCx, float lensCy, float lensHw, float lensHh,
                                 float lensEnergy, float scrollEnergy) {
            if (broken || w <= 0f || h <= 0f) return null;
            try {
                shader.setFloatUniform("uOrigin", originX, originY);
                shader.setFloatUniform("uSize", w, h);
                shader.setFloatUniform("uRadius", radius);
                shader.setFloatUniform("uLens", lensCx, lensCy, lensHw, lensHh);
                shader.setFloatUniform("uLensEnergy", lensEnergy);
                shader.setFloatUniform("uScrollEnergy", scrollEnergy);
                shader.setFloatUniform("uDark", darkFlag);
                RenderEffect refract = RenderEffect.createRuntimeShaderEffect(shader, "backdrop");
                return RenderEffect.createChainEffect(refract, blurEffect);
            } catch (Throwable ignored) {
                broken = true;
                return null;
            }
        }
    }
}
