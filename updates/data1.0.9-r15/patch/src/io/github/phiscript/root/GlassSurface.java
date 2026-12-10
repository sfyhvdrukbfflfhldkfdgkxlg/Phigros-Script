package io.github.phiscript.root;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Apple Liquid Glass optical chrome reserved exclusively for the floating capsule navigation bar
 * (outer dock shell and moving liquid selection lens). Shaders rebuild only when bounds or optical
 * backdrop state change significantly.
 */
final class GlassSurface extends Drawable {
    private final boolean isLens;
    private final boolean dark;
    private final float stroke;
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meniscus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caustic = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF outerBounds = new RectF();
    private final RectF innerBounds = new RectF();
    private final Matrix lensMatrix = new Matrix();

    private float radius;
    private float backdropLuminance;
    private boolean liveBackdrop;
    private float energy;
    private boolean pressed;

    private GlassSurface(Context context, boolean isLens) {
        this.isLens = isLens;
        this.dark = UiDesign.isDark(context);
        this.backdropLuminance = dark ? 0.12f : 0.90f;
        this.liveBackdrop = true;
        this.stroke = Math.max(1f, context.getResources().getDisplayMetrics().density);

        outerRim.setStyle(Paint.Style.STROKE);
        outerRim.setStrokeWidth(stroke * (isLens ? 1.0f : 1.15f));
        innerRim.setStyle(Paint.Style.STROKE);
        innerRim.setStrokeWidth(stroke * 0.9f);

        int glowCore = dark ? 0x3058e6dc : 0x62ffffff;
        int glowMid = dark ? 0x104cd4ca : 0x1cd8fff9;
        caustic.setShader(new RadialGradient(
                0f, 0f, UiDesign.dp(context, isLens ? 48 : 72),
                new int[]{glowCore, glowMid, 0x00ffffff},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
    }

    static GlassSurface dock(Context context) {
        return new GlassSurface(context, false);
    }

    static GlassSurface lens(Context context) {
        return new GlassSurface(context, true);
    }

    void setOpticalState(float luminance, boolean hasLiveBackdrop, float scrollEnergy) {
        float clampedLum = clamp01(luminance);
        float clampedEnergy = clamp01(scrollEnergy);
        if (Math.abs(clampedLum - backdropLuminance) < 0.015f
                && hasLiveBackdrop == liveBackdrop
                && Math.abs(clampedEnergy - energy) < 0.02f) {
            return;
        }
        backdropLuminance = clampedLum;
        liveBackdrop = hasLiveBackdrop;
        energy = clampedEnergy;
        rebuildShaders(getBounds());
        invalidateSelf();
    }

    void setLensState(float luminance, float dragLift) {
        float clampedLum = clamp01(luminance);
        float clampedLift = clamp01(dragLift);
        if (Math.abs(clampedLum - backdropLuminance) < 0.015f
                && Math.abs(clampedLift - energy) < 0.02f) {
            return;
        }
        backdropLuminance = clampedLum;
        energy = clampedLift;
        rebuildShaders(getBounds());
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect b) {
        if (b.isEmpty()) return;
        radius = Math.min(b.width(), b.height()) * 0.5f;
        outerBounds.set(b);
        outerBounds.inset(outerRim.getStrokeWidth() * 0.5f, outerRim.getStrokeWidth() * 0.5f);
        innerBounds.set(b);
        innerBounds.inset(stroke * 1.75f, stroke * 1.75f);
        rebuildShaders(b);
        setHotspot(b.exactCenterX(), b.exactCenterY());
    }

    private void rebuildShaders(Rect b) {
        if (b.isEmpty()) return;
        boolean lightBackdrop = backdropLuminance >= 0.50f;

        if (!isLens) {
            // Outer floating Liquid Glass capsule resting over the live blurred & refracted backdrop.
            int topFill, midFill, botFill;
            if (!liveBackdrop) {
                if (dark) {
                    topFill = 0xeb1b242f;
                    midFill = 0xe6141b24;
                    botFill = 0xec18212c;
                } else {
                    topFill = 0xeeffffff;
                    midFill = 0xe8f3f7fa;
                    botFill = 0xeeedf3f7;
                }
            } else if (lightBackdrop) {
                int baseAlpha = Math.round(lerp(0x7c, 0x98, backdropLuminance));
                topFill = argb(Math.min(255, baseAlpha + 22), 255, 255, 255);
                midFill = argb(baseAlpha, 245, 250, 252);
                botFill = argb(Math.min(255, baseAlpha + 14), 237, 244, 249);
            } else {
                // Sleek smoked dark liquid glass without muddy gray wash.
                int baseAlpha = Math.round(lerp(0x94, 0x7a, backdropLuminance * 2f));
                topFill = argb(Math.min(255, baseAlpha + 16), 28, 37, 48);
                midFill = argb(baseAlpha, 17, 23, 31);
                botFill = argb(Math.min(255, baseAlpha + 14), 21, 29, 39);
            }
            body.setShader(new LinearGradient(
                    b.left, b.top, b.left, b.bottom,
                    new int[]{topFill, midFill, botFill},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));

            // Delicate top curved meniscus sheen (toned down in dark mode to avoid milky glare).
            int topSheen = argb(Math.round((lightBackdrop ? 84 : 32) + energy * 24), 255, 255, 255);
            int botBounce = argb(Math.round((lightBackdrop ? 42 : 20) + energy * 14),
                    lightBackdrop ? 255 : 140, lightBackdrop ? 255 : 228, lightBackdrop ? 255 : 224);
            meniscus.setShader(new LinearGradient(
                    b.left, b.top, b.left, b.bottom,
                    new int[]{topSheen, 0x05ffffff, 0x00ffffff, botBounce},
                    new float[]{0f, 0.30f, 0.80f, 1f},
                    Shader.TileMode.CLAMP));

            int[] rimColors = lightBackdrop
                    ? new int[]{0xffffffff, 0xd8ffffff, 0x42688496, 0x5c8ca6b6, 0xe8ffffff}
                    : new int[]{0x76ffffff, 0x38d4f4f8, 0x16ffffff, 0x2662b4bc, 0x52ffffff};
            outerRim.setShader(new LinearGradient(
                    b.left, b.top, b.right, b.bottom,
                    rimColors, new float[]{0f, 0.22f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP));

            int[] innerColors = lightBackdrop
                    ? new int[]{0xa8ffffff, 0x0cffffff, 0x10668696, 0x5cffffff}
                    : new int[]{0x2effffff, 0x05ffffff, 0x0e4eb8b2, 0x22ffffff};
            innerRim.setShader(new LinearGradient(
                    b.left, b.top, b.left, b.bottom,
                    innerColors, new float[]{0f, 0.22f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        } else {
            // Active Liquid Glass droplet pill inside the dock.
            float lift = energy;
            int topFill, midFill, botFill;
            if (lightBackdrop) {
                topFill = argb(Math.round(lerp(0xdc, 0xf2, lift)), 255, 255, 255);
                midFill = argb(Math.round(lerp(0xb4, 0xcc, lift)), 234, 248, 246);
                botFill = argb(Math.round(lerp(0xc6, 0xdc, lift)), 224, 242, 242);
            } else {
                // Refined dark crystal droplet — luminous rim, deep tinted teal-obsidian body.
                topFill = argb(Math.round(lerp(0x3a, 0x52, lift)), 155, 236, 232);
                midFill = argb(Math.round(lerp(0x28, 0x3e, lift)), 42, 165, 160);
                botFill = argb(Math.round(lerp(0x30, 0x46, lift)), 62, 148, 158);
            }
            body.setShader(new LinearGradient(
                    b.left, b.top, b.left, b.bottom,
                    new int[]{topFill, midFill, botFill},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP));

            int sheenA = argb(Math.round((lightBackdrop ? 112 : 42) + lift * 36), 255, 255, 255);
            meniscus.setShader(new LinearGradient(
                    b.left, b.top, b.left, b.bottom,
                    new int[]{sheenA, 0x06ffffff, 0x00ffffff, argb(Math.round((lightBackdrop ? 32 : 18) + lift * 20), 255, 255, 255)},
                    new float[]{0f, 0.34f, 0.80f, 1f},
                    Shader.TileMode.CLAMP));

            int[] rimColors = lightBackdrop
                    ? new int[]{0xffffffff, 0xd8ffffff, 0x3c68949a, 0x90ffffff, 0xf4ffffff}
                    : new int[]{0x86ffffff, 0x4a7de8e0, 0x18ffffff, 0x3c52c8c0, 0x68ffffff};
            outerRim.setShader(new LinearGradient(
                    b.left, b.top, b.right, b.bottom,
                    rimColors, new float[]{0f, 0.25f, 0.54f, 0.80f, 1f}, Shader.TileMode.CLAMP));

            innerRim.setShader(new LinearGradient(
                    b.left, b.top, b.left, b.bottom,
                    lightBackdrop
                            ? new int[]{0xc0ffffff, 0x0cffffff, 0x165fa4a0, 0x64ffffff}
                            : new int[]{0x38ffffff, 0x06ffffff, 0x1242b8b0, 0x24ffffff},
                    new float[]{0f, 0.24f, 0.78f, 1f},
                    Shader.TileMode.CLAMP));
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] states) {
        boolean down = false;
        for (int state : states) {
            if (state == android.R.attr.state_pressed) {
                down = true;
                break;
            }
        }
        if (down == pressed) return false;
        pressed = down;
        invalidateSelf();
        return true;
    }

    @Override
    public void setHotspot(float x, float y) {
        lensMatrix.setTranslate(x, y);
        if (caustic.getShader() != null) {
            caustic.getShader().setLocalMatrix(lensMatrix);
        }
        if (pressed || energy > 0.05f) invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        float r = radius;
        canvas.drawRoundRect(b.left, b.top, b.right, b.bottom, r, r, body);
        canvas.drawRoundRect(b.left, b.top, b.right, b.bottom, r, r, meniscus);
        if (!innerBounds.isEmpty()) {
            float ir = Math.max(0f, r - stroke * 1.75f);
            canvas.drawRoundRect(innerBounds, ir, ir, innerRim);
        }
        if (pressed || (isLens && energy > 0.05f)) {
            int savedAlpha = caustic.getAlpha();
            caustic.setAlpha(Math.round(255f * (pressed ? 0.85f : Math.min(1f, energy * 0.75f))));
            canvas.drawRoundRect(b.left, b.top, b.right, b.bottom, r, r, caustic);
            caustic.setAlpha(savedAlpha);
        }
        float or = Math.max(0f, r - outerRim.getStrokeWidth() * 0.5f);
        canvas.drawRoundRect(outerBounds, or, or, outerRim);
    }

    @Override
    public void getOutline(Outline outline) {
        Rect b = getBounds();
        if (!b.isEmpty()) {
            outline.setRoundRect(b, Math.min(b.width(), b.height()) * 0.5f);
            outline.setAlpha(liveBackdrop ? 0.58f : 0.90f);
        }
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        body.setColorFilter(filter);
        meniscus.setColorFilter(filter);
        outerRim.setColorFilter(filter);
        innerRim.setColorFilter(filter);
        caustic.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public void setAlpha(int alpha) {
        body.setAlpha(alpha);
        meniscus.setAlpha(alpha);
        outerRim.setAlpha(alpha);
        innerRim.setAlpha(alpha);
        caustic.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp01(t);
    }

    private static int argb(int a, int r, int g, int b) {
        return ((a & 0xff) << 24) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
    }
}
