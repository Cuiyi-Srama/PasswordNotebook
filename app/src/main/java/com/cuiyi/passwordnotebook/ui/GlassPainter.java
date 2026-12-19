package com.cuiyi.passwordnotebook.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/**
 * Draws one glass pane.
 *
 * <p>Two grades share this file because they must look like the same material:
 *
 * <ul>
 *   <li><b>Frosted</b> (cards) — the low-resolution backdrop snapshot, graded
 *       with exposure, saturation and a flat tint, then a light rim stroke.
 *       Cost: one texture fetch per pixel through a colour matrix.</li>
 *   <li><b>Clear lens</b> (action buttons) — the sharp snapshot seen through a
 *       bezel. Inside the bezel the sample is pulled outward along the rounded
 *       edge's normal, strongest right at the rim and vanishing at the bezel's
 *       inner boundary, so the centre of the pane is untouched backdrop. The
 *       three channels are pulled by slightly different amounts (fringe), a
 *       sheen crescent is added on the side facing the light, and the far side
 *       is shaded. While pressed a ripple modulates the pull around the touch
 *       point.</li>
 * </ul>
 */
public final class GlassPainter {

    /**
     * AGSL. Coordinates: {@code coord} is in the pane's own pixels,
     * {@code uOffset} is the pane's top-left in backdrop pixels and
     * {@code uScale} converts between the two.
     */
    private static final String AGSL =
            "uniform shader uBackdrop;\n"
            + "uniform float2 uOffset;\n"
            + "uniform float2 uSize;\n"
            + "uniform float uScale;\n"
            + "uniform float uRadius;\n"
            + "uniform float uBezel;\n"
            + "uniform float uStrength;\n"
            + "uniform float uAberration;\n"
            + "uniform float uExposure;\n"
            + "uniform float uSaturation;\n"
            + "uniform float3 uTintColor;\n"
            + "uniform float uTint;\n"
            + "uniform float uLiquid;\n"
            + "uniform float uWobble;\n"
            + "uniform float uPhase;\n"
            + "uniform float2 uPress;\n"
            + "uniform float uSheen;\n"
            + "uniform float uPressBoost;\n"

            + "float sdRoundRect(float2 p, float2 halfSize, float r) {\n"
            + "    float2 q = abs(p) - halfSize + r;\n"
            + "    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;\n"
            + "}\n"

            + "float2 sdGrad(float2 p, float2 halfSize, float r) {\n"
            + "    float2 q = abs(p) - halfSize + r;\n"
            + "    float sx = 1.0;\n"
            + "    float sy = 1.0;\n"
            + "    if (p.x < 0.0) { sx = -1.0; }\n"
            + "    if (p.y < 0.0) { sy = -1.0; }\n"
            + "    if (q.x > 0.0 || q.y > 0.0) {\n"
            + "        float2 m = max(q, float2(0.0, 0.0));\n"
            + "        float len = length(m);\n"
            + "        if (len < 0.0001) { return float2(0.0, -1.0); }\n"
            + "        return float2(sx * m.x / len, sy * m.y / len);\n"
            + "    }\n"
            + "    if (q.x > q.y) { return float2(sx, 0.0); }\n"
            + "    return float2(0.0, sy);\n"
            + "}\n"

            + "half4 gradeLens(half4 c) {\n"
            + "    float3 rgb = float3(c.r, c.g, c.b);\n"
            + "    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));\n"
            + "    rgb = mix(float3(luma, luma, luma), rgb, uSaturation);\n"
            + "    rgb = rgb * uExposure;\n"
            + "    rgb = mix(rgb, uTintColor, uTint);\n"
            + "    return half4(half3(clamp(rgb, float3(0.0), float3(1.0))), 1.0);\n"
            + "}\n"

            + "half4 main(float2 coord) {\n"
            + "    float2 halfSize = uSize * 0.5;\n"
            + "    if (uLiquid <= 0.001) {\n"
            + "        return gradeLens(uBackdrop.eval(uOffset + coord * uScale));\n"
            + "    }\n"

            + "    float2 p = coord - halfSize;\n"
            + "    float r = min(uRadius, min(halfSize.x, halfSize.y));\n"
            + "    float d = sdRoundRect(p, halfSize, r);\n"
            + "    float2 n = sdGrad(p, halfSize, r);\n"

            + "    float bezel = max(uBezel, 1.0);\n"
            + "    float t = clamp(-d / bezel, 0.0, 1.0);\n"
            + "    float rim = 1.0 - t;\n"
            + "    float bend = rim * rim;\n"

            + "    float2 rel = coord - uPress;\n"
            + "    float dist = length(rel) / max(max(uSize.x, uSize.y), 1.0);\n"
            + "    float wave = sin(uPhase - dist * 14.0) * uWobble;\n"

            + "    float pull = bezel * uStrength * bend * (1.0 + 0.55 * uPressBoost + 0.60 * wave);\n"
            + "    float2 src = coord + n * pull;\n"
            + "    float2 off = uOffset + src * uScale;\n"

            + "    float2 caOff = n * (pull * uAberration * uScale);\n"
            + "    half4 cr = uBackdrop.eval(off + caOff);\n"
            + "    half4 cg = uBackdrop.eval(off);\n"
            + "    half4 cb = uBackdrop.eval(off - caOff);\n"

            + "    float3 rgb = float3(cr.r, cg.g, cb.b);\n"
            + "    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));\n"
            + "    rgb = mix(float3(luma, luma, luma), rgb, uSaturation);\n"
            + "    rgb = rgb * uExposure;\n"
            + "    rgb = mix(rgb, uTintColor, uTint);\n"

            + "    float2 L = float2(-0.545, -0.838);\n"
            + "    float facing = dot(n, L);\n"
            + "    float lit = clamp(facing, 0.0, 1.0);\n"
            + "    float sheen = lit * lit * bend;\n"
            + "    float edgeLine = smoothstep(0.80, 1.0, rim) * (0.30 + 0.70 * lit);\n"
            + "    rgb = rgb + float3(1.0, 1.0, 1.0) * ((sheen * 0.55 + edgeLine * 0.35) * uSheen);\n"

            + "    float shade = clamp(-facing, 0.0, 1.0) * bend;\n"
            + "    rgb = rgb * (1.0 - 0.28 * shade);\n"

            + "    return half4(half3(clamp(rgb, float3(0.0), float3(1.0))), 1.0);\n"
            + "}\n";

    private static Paint sharedPaint;
    private static Paint rimPaint;

    /** Panglasses that drew glass, and panes that had to fall back. For the probe. */
    private static int painted;
    private static int missed;

    public static int paintedCount() {
        return painted;
    }

    public static int missedCount() {
        return missed;
    }

    private static boolean shaderUnusable;
    private static RuntimeShader lensShader;
    private static Bitmap lensSource;

    private static final RectF SCRATCH_RECT = new RectF();
    private static final RectF RIM_RECT = new RectF();
    private static final int[] SCRATCH_LOCATION = new int[2];

    private static ColorMatrixColorFilter frostFilter;
    private static int frostTintColor;
    private static float frostExposure = -1f;
    private static float frostSaturation = -1f;
    private static float frostTint = -1f;

    private static BitmapShader sampleShader;
    private static Bitmap sampleBound;
    private static final Matrix SAMPLE_MATRIX = new Matrix();

    private GlassPainter() {
    }

    /** Resets the cached shader. Called when the style changes. */
    public static void resetShader() {
        shaderUnusable = false;
        lensShader = null;
        lensSource = null;
        frostFilter = null;
        sampleShader = null;
        sampleBound = null;
    }

    /**
     * Paints a frosted pane (blurred snapshot + grade + rim highlight).
     *
     * @param radiusPx corner radius in pixels.
     * @param strokePx width of the rim highlight stroke in pixels.
     * @return false when there is no backdrop yet.
     */
    public static boolean paint(Canvas canvas, Rect bounds, View host,
                                float radiusPx, float strokePx) {
        Bitmap backdrop = Backdrop.blurred();
        if (backdrop == null || bounds.width() <= 0 || bounds.height() <= 0) {
            missed++;
            return false;
        }
        painted++;
        float scale = Backdrop.blurredScale();
        float offsetX = 0f;
        float offsetY = 0f;
        if (host != null) {
            host.getLocationInWindow(SCRATCH_LOCATION);
            offsetX = (SCRATCH_LOCATION[0] - Backdrop.originX()) * scale;
            offsetY = (SCRATCH_LOCATION[1] - Backdrop.originY()) * scale;
        }

        Paint paint = basePaint();

        if (sampleShader == null || sampleBound != backdrop) {
            sampleShader = new BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sampleBound = backdrop;
        }
        SAMPLE_MATRIX.setScale(1f / scale, 1f / scale);
        SAMPLE_MATRIX.postTranslate(-offsetX / scale, -offsetY / scale);
        sampleShader.setLocalMatrix(SAMPLE_MATRIX);
        paint.setShader(sampleShader);
        paint.setColorFilter(frostFilter());
        paint.setFilterBitmap(true);

        RectF oval = SCRATCH_RECT;
        oval.set(bounds);
        drawPane(canvas, oval, radiusPx, paint);
        drawRim(canvas, oval, radiusPx, strokePx, false);
        return true;
    }

    /**
     * Paints a clear liquid lens.
     *
     * @param shader  this pane's own shader bound to the sharp snapshot.
     * @param bezelPx width of the refracting bezel in pixels.
     * @param wobble  ripple amplitude, 0..1, decaying.
     * @param phase   ripple phase in radians.
     * @param pressX  touch point inside the pane, pixels.
     * @param pressY  touch point inside the pane, pixels.
     * @param pressBoost 0..1 extra refraction while the finger is down.
     */
    public static boolean paintLiquid(Canvas canvas, Rect bounds, View host,
                                      float radiusPx, float strokePx, float bezelPx,
                                      RuntimeShader shader, Bitmap source,
                                      float wobble, float phase,
                                      float pressX, float pressY, float pressBoost) {
        if (shader == null || source == null
                || bounds.width() <= 0 || bounds.height() <= 0) {
            missed++;
            return false;
        }
        painted++;
        float scale = Backdrop.sharpScale();
        float offsetX = 0f;
        float offsetY = 0f;
        if (host != null) {
            host.getLocationInWindow(SCRATCH_LOCATION);
            offsetX = (SCRATCH_LOCATION[0] - Backdrop.originX()) * scale;
            offsetY = (SCRATCH_LOCATION[1] - Backdrop.originY()) * scale;
        }

        RectF oval = SCRATCH_RECT;
        oval.set(bounds);
        float w = oval.width();
        float h = oval.height();
        float minSide = Math.min(w, h);

        shader.setFloatUniform("uOffset", offsetX, offsetY);
        shader.setFloatUniform("uSize", w, h);
        shader.setFloatUniform("uScale", scale);
        shader.setFloatUniform("uRadius", radiusPx);
        shader.setFloatUniform("uBezel", Math.min(bezelPx, minSide * 0.32f));
        shader.setFloatUniform("uStrength", Theme.GLASS_REFRACT);
        shader.setFloatUniform("uAberration", Theme.LIQUID_ABERRATION);
        shader.setFloatUniform("uExposure", Theme.GLASS_CLEAR_EXPOSURE);
        shader.setFloatUniform("uSaturation", Theme.GLASS_CLEAR_SATURATION);
        int tintColor = Theme.GLASS_CLEAR_TINT_COLOR;
        shader.setFloatUniform("uTintColor",
                ((tintColor >> 16) & 0xFF) / 255f,
                ((tintColor >> 8) & 0xFF) / 255f,
                (tintColor & 0xFF) / 255f);
        shader.setFloatUniform("uTint", Theme.GLASS_CLEAR_TINT);
        shader.setFloatUniform("uLiquid", 1f);
        shader.setFloatUniform("uWobble", wobble);
        shader.setFloatUniform("uPhase", phase);
        shader.setFloatUniform("uPress", pressX, pressY);
        shader.setFloatUniform("uSheen", Theme.GLASS_CLEAR_SHEEN);
        shader.setFloatUniform("uPressBoost", pressBoost);

        Paint paint = basePaint();
        paint.setShader(shader);
        paint.setColorFilter(null);

        drawPane(canvas, oval, radiusPx, paint);
        drawRim(canvas, oval, radiusPx, strokePx, true);
        return true;
    }

    private static Paint basePaint() {
        if (sharedPaint == null) {
            sharedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
        Paint paint = sharedPaint;
        paint.setShader(null);
        paint.setColorFilter(null);
        paint.setAlpha(255);
        return paint;
    }

    private static void drawPane(Canvas canvas, RectF oval, float radiusPx, Paint paint) {
        canvas.drawRoundRect(oval, radiusPx, radiusPx, paint);
    }

    /**
     * A hairline highlight around the pane: bright on the top edge where the
     * light hits, almost gone at mid height, a fainter bounce at the bottom.
     */
    private static void drawRim(Canvas canvas, RectF oval, float radiusPx,
                                float strokePx, boolean lens) {
        if (rimPaint == null) {
            rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            rimPaint.setStyle(Paint.Style.STROKE);
        }
        float inset = strokePx * 0.5f;
        RIM_RECT.set(oval.left + inset, oval.top + inset,
                oval.right - inset, oval.bottom - inset);
        float rad = Math.max(0f, radiusPx - inset);
        rimPaint.setStrokeWidth(strokePx);
        rimPaint.setShader(new LinearGradient(oval.left, oval.top, oval.left, oval.bottom,
                new int[]{Theme.GLASS_RIM_TOP, Theme.GLASS_RIM_MID, Theme.GLASS_RIM_BOTTOM},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(RIM_RECT, rad, rad, rimPaint);
    }

    /**
     * Colour matrix for the frosted path: saturation, exposure, then mixing
     * towards the flat tint colour (the same order the shader grade uses).
     */
    private static ColorMatrixColorFilter frostFilter() {
        int tintColor = Theme.GLASS_FROST_TINT_COLOR;
        float exposure = Theme.GLASS_FROST_EXPOSURE;
        float saturation = Theme.GLASS_FROST_SATURATION;
        float tint = Theme.GLASS_FROST_TINT;
        if (frostFilter != null && frostTintColor == tintColor
                && frostExposure == exposure && frostSaturation == saturation
                && frostTint == tint) {
            return frostFilter;
        }
        float tr = ((tintColor >> 16) & 0xFF) / 255f;
        float tg = ((tintColor >> 8) & 0xFF) / 255f;
        float tb = (tintColor & 0xFF) / 255f;
        float inv = 1f - tint;
        float base = inv * exposure;
        float desat = 1f - saturation;
        float wr = 0.2126f;
        float wg = 0.7152f;
        float wb = 0.0722f;
        float[] m = new float[20];
        // R
        m[0] = base * (desat * wr + saturation);
        m[1] = base * desat * wg;
        m[2] = base * desat * wb;
        m[3] = 0f;
        m[4] = tint * tr * 255f;
        // G
        m[5] = base * desat * wr;
        m[6] = base * (desat * wg + saturation);
        m[7] = base * desat * wb;
        m[8] = 0f;
        m[9] = tint * tg * 255f;
        // B
        m[10] = base * desat * wr;
        m[11] = base * desat * wg;
        m[12] = base * (desat * wb + saturation);
        m[13] = 0f;
        m[14] = tint * tb * 255f;
        // A
        m[15] = 0f;
        m[16] = 0f;
        m[17] = 0f;
        m[18] = 1f;
        m[19] = 0f;
        frostFilter = new ColorMatrixColorFilter(new ColorMatrix(m));
        frostTintColor = tintColor;
        frostExposure = exposure;
        frostSaturation = saturation;
        frostTint = tint;
        return frostFilter;
    }

    /**
     * The single lens shader. The style gives every screen at most one liquid
     * focal control, so one instance is enough: it is bound lazily to the sharp
     * snapshot and only rebuilt if that bitmap is ever replaced (size change or
     * the style being re-entered). Returns null when AGSL is unavailable.
     */
    public static RuntimeShader lensShader() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || shaderUnusable) {
            return null;
        }
        Bitmap source = Backdrop.sharp();
        if (source == null || source.isRecycled()) {
            return null;
        }
        if (lensShader == null || lensSource != source) {
            try {
                RuntimeShader created = new RuntimeShader(AGSL);
                created.setInputBuffer("uBackdrop",
                        new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                lensShader = created;
                lensSource = source;
            } catch (Throwable t) {
                shaderUnusable = true;
                lensShader = null;
                lensSource = null;
                return null;
            }
        }
        return lensShader;
    }
}