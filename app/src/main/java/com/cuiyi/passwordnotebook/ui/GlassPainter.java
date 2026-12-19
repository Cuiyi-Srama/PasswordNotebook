package com.cuiyi.passwordnotebook.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/**
 * Draws one glass pane, frosted or liquid.
 *
 * <p>Frosted is the resting state: a blurred sample of the backdrop, tinted, with
 * no bending at all. Liquid is what a button turns into while it is held: the
 * sample is pulled inwards near the edge (the lens), split into RGB channels for
 * colour fringing, and a damped ripple rides on top of the bend while the
 * liquid spreads out from the touch point.
 *
 * <p>Separated from its hosts because the same look has to appear on two things
 * that have nothing in common: containers, which are view groups and paint in
 * onDraw, and buttons, which are text views and can only supply a background
 * drawable. Keeping the shader and the fallback logic in one place means a fix
 * or a tweak lands on both.
 */
public final class GlassPainter {

    /**
     * Liquid lens shader.
     *
     * <p>The magnification is ported from the reference implementation of this
     * effect: the sample coordinate is scaled towards the centre by an amount
     * that grows near the edge, so the middle of the pane shows the backdrop
     * unchanged while the border shows it enlarged. That inward pull is what
     * reads as refraction; a plain sideways shift only looks like the image has
     * been torn.
     *
     * <p>{@code uLiquid} gates all of it. At zero the shader takes a one-sample
     * fast path: same tint, no bend, no colour split. That is the frosted state
     * every pane sits in most of the time, and it costs a third of the texture
     * fetch of the liquid path.
     *
     * <p>{@code uWobble} and {@code uPhase} add the elastic part: a ripple whose
     * amplitude decays to zero while its phase keeps sweeping, radially around
     * the touch point {@code uPress}. Because the ripple modulates the liquid
     * amount rather than adding a separate overlay, the refraction itself
     * wobbles, which is what makes it read as liquid instead of just darker
     * glass.
     */
    private static final String AGSL =
            "uniform shader uBackdrop;\n"

            + "uniform float2 uOffset;\n"

            + "uniform float2 uSize;\n"

            + "uniform float uScale;\n"

            + "uniform float uDepth;\n"

            + "uniform float uStrength;\n"

            + "uniform float uAberration;\n"

            + "uniform float uExposure;\n"

            + "uniform float3 uTintColor;\n"

            + "uniform float uTint;\n"

            + "uniform float uLiquid;\n"

            + "uniform float uWobble;\n"

            + "uniform float uPhase;\n"

            + "uniform float2 uPress;\n"

            + "float sdRoundRect(float2 p, float2 halfSize, float r) {\n"

            + "    float2 q = abs(p) - halfSize + r;\n"

            + "    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0, 0.0))) - r;\n"

            + "}\n"

            + "float smoothStep(float a, float b, float t) {\n"

            + "    t = clamp((t - a) / (b - a), 0.0, 1.0);\n"

            + "    return t * t * (3.0 - 2.0 * t);\n"

            + "}\n"

            + "half4 main(float2 coord) {\n"

            + "    // coord arrives in the pane own pixels. Everything below works in\n"

            + "    // backdrop pixels, because that is what uBackdrop indexes: the whole\n"

            + "    // shader used to mix the two scales, which pushed every sample past the\n"

            + "    // edge of the bitmap and made the panes read as flat black.\n"

            + "    float2 halfSize = uSize * 0.5;\n"

            + "    float2 p = coord - halfSize;\n"

            + "    float d = sdRoundRect(p, halfSize, min(halfSize.x, halfSize.y));\n"

            + "    float edge = smoothStep(uDepth, 0.0, d);\n"

            + "    if (uLiquid <= 0.001) {\n"

            + "        // Frosted fast path: one sample, no bend, no colour split.\n"

            + "        float2 off = uOffset + coord * uScale;\n"

            + "        half4 one = uBackdrop.eval(off);\n"

            + "        float4 fc;\n"

            + "        fc.r = one.r;\n"

            + "        fc.g = one.g;\n"

            + "        fc.b = one.b;\n"

            + "        fc.a = 1.0;\n"

            + "        fc.rgb = fc.rgb * uExposure;\n"

            + "        fc.rgb = fc.rgb * (1.0 - uTint) + (fc.rgb * uTintColor) * uTint;\n"

            + "        return half4(fc);\n"

            + "    }\n"

            + "    // Liquid: the bend starts at the touch point and spreads outwards\n"

            + "    // as uLiquid rises, so a half-pressed button is liquid near the\n"

            + "    // finger and still frosted at the far corner.\n"

            + "    float2 rel = coord - uPress;\n"

            + "    float relLen = length(rel) / max(max(uSize.x, uSize.y), 1.0);\n"

            + "    float spread = clamp(uLiquid * 2.6 - relLen * 1.6, 0.0, 1.0);\n"

            + "    float ripple = 1.0 + uWobble * sin(uPhase - relLen * 14.0) * 0.6;\n"

            + "    float liq = clamp(uLiquid * mix(0.35, 1.0, spread) * ripple, 0.0, 1.35);\n"

            + "    float bend = clamp(edge * liq, 0.0, 1.3);\n"

            + "    float scale = mix(1.0, uStrength, bend);\n"

            + "    float2 scaled = halfSize + p * scale;\n"

            + "    float2 offset = uOffset + scaled * uScale;\n"

            + "    float ca = uAberration * bend;\n"

            + "    float4 col;\n"

            + "    col.r = uBackdrop.eval(offset * (1.0 + ca)).r;\n"

            + "    col.g = uBackdrop.eval(offset).g;\n"

            + "    col.b = uBackdrop.eval(offset * (1.0 - ca)).b;\n"

            + "    col.a = 1.0;\n"

            + "    col.rgb = col.rgb * uExposure;\n"

            + "    // Tinting shifts the colour of what is already there rather than\n"

            + "    // replacing it, so the refraction stays visible through it.\n"

            + "    col.rgb = col.rgb * (1.0 - uTint) + (col.rgb * uTintColor) * uTint;\n"

            + "    return half4(col);\n"

            + "}\n";

    private static Paint sharedPaint;
    /** Which backdrop the cached shader samples, so a stale binding is caught. */
    private static Bitmap boundBackdrop;
    /** Panes that drew glass, and panes that had to fall back. For the probe. */
    private static int painted;
    private static int missed;

    public static int paintedCount() {
        return painted;
    }

    public static int missedCount() {
        return missed;
    }

    private static RuntimeShader sharedShader;
    private static boolean shaderUnusable;

    /** Reused between panes so a redraw allocates no geometry. */
    private static final RectF SCRATCH_RECT = new RectF();
    private static final Path SCRATCH_PATH = new Path();
    private static final int[] SCRATCH_LOCATION = new int[2];

    /** Cached colour matrix for the frosted path; rebuilt when the theme changes. */
    private static ColorMatrixColorFilter frostFilter;
    private static int frostTintColor;
    private static float frostExposure = -1f;
    private static float frostStrength = -1f;

    /**
     * Cached bitmap sample and matrix for the frosted path.
     *
     * <p>The backdrop identity decides the shader; the pane position only
     * changes the matrix. Both used to be allocated per pane per frame, which
     * on a records page of a dozen cards at several refreshes a second is a
     * few hundred throwaway objects a second — enough to show up as jank.
     */
    private static BitmapShader sampleShader;
    private static Bitmap sampleBound;
    private static final Matrix SAMPLE_MATRIX = new Matrix();

    private GlassPainter() {
    }

    /** Resets the cached shader. Called when the style changes. */
    public static void resetShader() {
        sharedShader = null;
        boundBackdrop = null;
        shaderUnusable = false;
        frostFilter = null;
        sampleShader = null;
        sampleBound = null;
    }

    /**
     * Paints a frosted pane into {@code bounds}, in the view coordinate space.
     *
     * <p>This is the resting state of every pane: blurred backdrop plus tint,
     * no refraction. Nothing is animated here; a pane only turns liquid through
     * {@link #paintLiquid}, which a pressed button calls for itself.
     *
     * @param host the view the bounds belong to, used to work out where on
     *             screen the pane sits. May be null, in which case the pane is
     *             drawn from the top left of the backdrop.
     * @return false when there is no backdrop yet.
     */
    public static boolean paint(Canvas canvas, Rect bounds, View host, float radiusPx,
                                float thicknessPx, int tintColor, float tintAmount) {
        return paintInternal(canvas, bounds, host, radiusPx, tintColor, tintAmount,
                null, null, 0f, 0f, 0f, -1f, -1f);
    }

    /**
     * Paints a liquid pane: the state a button enters while it is held.
     *
     * <p>The caller supplies its own shader instance and the bitmap it samples.
     * They cannot use the shared shader the frosted panes share: liquid
     * uniforms differ from pane to pane, and one shared shader can only carry a
     * single set of values per frame, which would make two panes being pressed
     * fight over the press point.
     *
     * @param shader a shader created by {@link #createShader(Bitmap)}, may be
     *               null on devices without AGSL (then the pane falls back to
     *               frosted).
     * @param source the sharp backdrop this shader was bound to.
     * @param liquid 0 frosted to 1 fully liquid.
     * @param wobble ripple amplitude, 0..1, decaying.
     * @param phase  ripple phase in radians.
     * @param pressX touch point inside the pane, in pixels.
     * @param pressY touch point inside the pane, in pixels.
     */
    public static boolean paintLiquid(Canvas canvas, Rect bounds, View host, float radiusPx,
                                      int tintColor, float tintAmount,
                                      RuntimeShader shader, Bitmap source,
                                      float liquid, float wobble, float phase,
                                      float pressX, float pressY) {
        return paintInternal(canvas, bounds, host, radiusPx, tintColor, tintAmount,
                shader, source, liquid, wobble, phase, pressX, pressY);
    }

    /**
     * Creates an independent shader instance bound to one backdrop bitmap.
     *
     * <p>Used by the liquid panes. Returns null when AGSL is unavailable or the
     * driver rejects the program; the caller then draws frosted instead of
     * crashing.
     */
    public static RuntimeShader createShader(Bitmap backdrop) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || shaderUnusable || backdrop == null || backdrop.isRecycled()) {
            return null;
        }
        try {
            RuntimeShader shader = new RuntimeShader(AGSL);
            shader.setInputBuffer("uBackdrop",
                    new BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            return shader;
        } catch (Throwable t) {
            shaderUnusable = true;
            return null;
        }
    }

    private static boolean paintInternal(Canvas canvas, Rect bounds, View host, float radiusPx,
                                         int tintColor, float tintAmount,
                                         RuntimeShader ownShader, Bitmap ownSource,
                                         float liquid, float wobble, float phase,
                                         float pressX, float pressY) {
        Bitmap backdrop = ownSource != null ? ownSource : Backdrop.blurred();
        if (backdrop == null || bounds.width() <= 0 || bounds.height() <= 0) {
            // Counted so the settings readout can tell a missing backdrop from
            // a pane that is simply too small to read.
            missed++;
            return false;
        }
        painted++;

        float scale = Backdrop.captureScale();
        float offsetX = 0f;
        float offsetY = 0f;
        if (host != null) {
            host.getLocationInWindow(SCRATCH_LOCATION);
            offsetX = (SCRATCH_LOCATION[0] - Backdrop.originX()) * scale;
            offsetY = (SCRATCH_LOCATION[1] - Backdrop.originY()) * scale;
        }

        if (sharedPaint == null) {
            sharedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
        Paint paint = sharedPaint;
        paint.setShader(null);
        paint.setColorFilter(null);
        paint.setAlpha(255);
        RectF oval = SCRATCH_RECT;
        oval.set(bounds);

        // Frosted panes — which is what almost everything is, almost all of the
        // time — do not run the lens shader at all. A plain bitmap sample plus a
        // colour matrix produces the same tint for a fraction of the cost, and
        // the records page is full of these panes: one per record card, all
        // repainting whenever the backdrop is recaptured.
        boolean liquidPath = liquid > 0.001f;
        RuntimeShader shader = ownShader;
        if (liquidPath && shader == null
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !shaderUnusable) {
            shader = obtainShader(backdrop);
        }
        if (liquidPath && shader != null) {
            float minSide = Math.min(oval.width(), oval.height());
            shader.setFloatUniform("uOffset", offsetX, offsetY);
            shader.setFloatUniform("uSize", oval.width(), oval.height());
            // The pane is measured in its own pixels, the backdrop in
            // downscaled ones. This converts between them.
            shader.setFloatUniform("uScale", scale);
            // How far in from the edge the glass starts bending, and how much
            // it magnifies there.
            shader.setFloatUniform("uDepth", minSide * 0.90f);
            shader.setFloatUniform("uStrength", 0.90f);
            shader.setFloatUniform("uAberration", Theme.LIQUID_ABERRATION);
            // Below one the pane sits darker than what is behind it; the light
            // palette keeps this near one so the pale field survives.
            shader.setFloatUniform("uExposure", Theme.GLASS_EXPOSURE);
            // Heavy, but not opaque: the tint multiplies what is behind it,
            // so the refraction still reads through the colour.
            shader.setFloatUniform("uTint", Theme.GLASS_TINT_STRENGTH);
            shader.setFloatUniform("uTintColor",
                    ((tintColor >> 16) & 0xFF) / 255f,
                    ((tintColor >> 8) & 0xFF) / 255f,
                    (tintColor & 0xFF) / 255f);
            shader.setFloatUniform("uLiquid", liquid);
            shader.setFloatUniform("uWobble", wobble);
            shader.setFloatUniform("uPhase", phase);
            shader.setFloatUniform("uPress", pressX, pressY);
            paint.setShader(shader);
        } else {
            // Frosted, or a device without AGSL: sample the backdrop directly
            // and fold the exposure and tint into a colour matrix. Both the
            // shader and the matrix are reused across panes; only the
            // translation below is per-pane.
            if (sampleShader == null || sampleBound != backdrop) {
                sampleShader = new BitmapShader(
                        backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                sampleBound = backdrop;
            }
            SAMPLE_MATRIX.setScale(1f / scale, 1f / scale);
            SAMPLE_MATRIX.postTranslate(-offsetX / scale, -offsetY / scale);
            sampleShader.setLocalMatrix(SAMPLE_MATRIX);
            paint.setShader(sampleShader);
            paint.setColorFilter(frostFilter(tintColor));
        }
        canvas.save();
        Path outline = SCRATCH_PATH;
        outline.reset();
        outline.addRoundRect(oval, radiusPx, radiusPx, Path.Direction.CW);
        canvas.clipPath(outline);
        canvas.drawRect(oval, paint);
        canvas.restore();
        return true;
    }

    /**
     * Colour matrix that applies the glass brightness and tint to a sample.
     *
     * Matches what the shader computes for the same two numbers:
     * out = c * exposure * (1 - tint + tint * tintColor), which is a per
     * channel multiply and therefore a diagonal matrix. Cached because the
     * values only change when the theme does.
     */
    private static ColorMatrixColorFilter frostFilter(int tintColor) {
        float exposure = Theme.GLASS_EXPOSURE;
        float tint = Theme.GLASS_TINT_STRENGTH;
        if (frostFilter != null && frostTintColor == tintColor
                && frostExposure == exposure && frostStrength == tint) {
            return frostFilter;
        }
        float inv = 1f - tint;
        float cr = ((tintColor >> 16) & 0xFF) / 255f;
        float cg = ((tintColor >> 8) & 0xFF) / 255f;
        float cb = (tintColor & 0xFF) / 255f;
        ColorMatrix matrix = new ColorMatrix();
        matrix.setScale(exposure * (inv + tint * cr),
                exposure * (inv + tint * cg),
                exposure * (inv + tint * cb),
                1f);
        frostFilter = new ColorMatrixColorFilter(matrix);
        frostTintColor = tintColor;
        frostExposure = exposure;
        frostStrength = tint;
        return frostFilter;
    }

    private static RuntimeShader obtainShader(Bitmap backdrop) {
        try {
            // Rebuilt whenever the backdrop bitmap changes identity. The
            // backdrop is replaced every refresh and the old bitmap is
            // recycled, so a cached shader kept sampling freed memory: the
            // panes froze on the first frame they ever saw, and repainting only
            // re-drew that same dead frame.
            if (sharedShader == null || boundBackdrop != backdrop) {
                RuntimeShader created = new RuntimeShader(AGSL);
                created.setInputBuffer("uBackdrop",
                        new BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                sharedShader = created;
                boundBackdrop = backdrop;
            }
            return sharedShader;
        } catch (Throwable t) {
            // The program is compiled by the driver on first use. A driver that
            // rejects it must not take the whole interface down with it.
            shaderUnusable = true;
            sharedShader = null;
            return null;
        }
    }
}
