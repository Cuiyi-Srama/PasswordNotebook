package com.cuiyi.passwordnotebook.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * The colourful field the glass style refracts.
 *
 * <p>A lens only shows itself when there is structure behind it. A flat
 * gradient refracts to the same flat gradient, which is why earlier attempts
 * at this style read as tinted fog. This field is therefore built in three
 * layers: big drifting colour blooms, a few small defined discs (what a real
 * wallpaper would call bokeh), and two thin diagonal light streaks. The discs
 * and streaks have edges, and edges are what make the bent rim of a lens
 * visible.
 *
 * <p>Two palettes, dark and light, following the system setting. Painted by
 * the backdrop snapshot code, never shown as a view.
 */
public final class AuroraBackdrop {

    private static final float TAU = 6.2831855f;

    // ---- dark ----
    private static final int DARK_BASE = 0xFF070B16;
    private static final int[] DARK_WASH = {0xFF0A1226, 0xFF150C2A, 0xFF071620};
    /** cx, cy, radius, colour, driftX, driftY, phase. */
    private static final float[][] DARK_BLOOMS = {
            {0.16f, 0.14f, 0.58f, 0xFF1BA8A8, 0.030f, 0.020f, 0.0f},
            {0.88f, 0.20f, 0.52f, 0xFF4A4BE0, 0.026f, 0.024f, 1.3f},
            {0.22f, 0.84f, 0.62f, 0xFF1F66D6, 0.024f, 0.020f, 2.4f},
            {0.86f, 0.88f, 0.54f, 0xFFB53F86, 0.028f, 0.018f, 3.1f},
            {0.52f, 0.50f, 0.44f, 0xFF5A34C8, 0.022f, 0.026f, 4.2f},
    };
    private static final float[][] DARK_ORBS = {
            {0.30f, 0.33f, 0.105f, 0x9966E0FF},
            {0.71f, 0.21f, 0.080f, 0x99FF8FD0},
            {0.83f, 0.62f, 0.095f, 0x99FFC46B},
            {0.17f, 0.63f, 0.085f, 0x997BFFC8},
            {0.52f, 0.81f, 0.070f, 0x808E9BFF},
    };
    private static final int DARK_STREAK = 0x1CFFFFFF;
    private static final int DARK_VIGNETTE = 0x66000000;

    // ---- light ----
    private static final int LIGHT_BASE = 0xFFEEF3FB;
    private static final int[] LIGHT_WASH = {0xFFEAF1FC, 0xFFF6EFFB, 0xFFE8F4F4};
    private static final float[][] LIGHT_BLOOMS = {
            {0.16f, 0.14f, 0.58f, 0xFF6FB4F0, 0.030f, 0.020f, 0.0f},
            {0.88f, 0.20f, 0.52f, 0xFF9C90F0, 0.026f, 0.024f, 1.3f},
            {0.22f, 0.84f, 0.62f, 0xFF58C8E6, 0.024f, 0.020f, 2.4f},
            {0.86f, 0.88f, 0.54f, 0xFFF0A88F, 0.028f, 0.018f, 3.1f},
            {0.52f, 0.50f, 0.44f, 0xFFB79DF5, 0.022f, 0.026f, 4.2f},
    };
    private static final float[][] LIGHT_ORBS = {
            {0.30f, 0.33f, 0.105f, 0x80607FC0},
            {0.71f, 0.21f, 0.080f, 0xCCFFFFFF},
            {0.83f, 0.62f, 0.095f, 0x80FF9E66},
            {0.17f, 0.63f, 0.085f, 0x8060A8FF},
            {0.52f, 0.81f, 0.070f, 0x8090E0D0},
    };
    private static final int LIGHT_STREAK = 0x70FFFFFF;
    private static final int LIGHT_VIGNETTE = 0x1833507A;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float phase;

    /** Advances the drift by one capture step. Call once per refresh. */
    public void tick() {
        phase += 0.09f;
        if (phase > TAU) {
            phase -= TAU;
        }
    }

    /** Paints the field into {@code canvas} at its current drift position. */
    public void draw(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        boolean night = Theme.NIGHT;
        canvas.drawColor(night ? DARK_BASE : LIGHT_BASE);

        int[] wash = night ? DARK_WASH : LIGHT_WASH;
        paint.setShader(new LinearGradient(0, 0, width, height, wash,
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);

        float longest = Math.max(width, height);
        float[][] blooms = night ? DARK_BLOOMS : LIGHT_BLOOMS;
        for (int i = 0; i < blooms.length; i++) {
            float[] b = blooms[i];
            float cx = (b[0] + b[4] * (float) Math.sin(phase + b[6])) * width;
            float cy = (b[1] + b[5] * (float) Math.cos(phase * 0.8f + b[6] * 1.7f)) * height;
            float radius = Math.max(1f, b[2] * longest
                    * (1f + 0.07f * (float) Math.sin(phase * 0.7f + b[6])));
            int colour = (int) b[3];
            paint.setShader(new RadialGradient(cx, cy, radius,
                    new int[]{colour, withAlpha(colour, 0.55f), 0x00000000},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
        }

        float[][] orbs = night ? DARK_ORBS : LIGHT_ORBS;
        for (int i = 0; i < orbs.length; i++) {
            float[] o = orbs[i];
            float cx = (o[0] + 0.018f * (float) Math.sin(phase * 0.9f + i * 1.9f)) * width;
            float cy = (o[1] + 0.014f * (float) Math.cos(phase * 0.7f + i * 2.3f)) * height;
            float radius = Math.max(1f, o[2] * width
                    * (1f + 0.05f * (float) Math.sin(phase + i)));
            int colour = (int) o[3];
            paint.setShader(new RadialGradient(cx, cy, radius,
                    new int[]{colour, colour, withAlpha(colour, 0.55f), 0x00000000},
                    new float[]{0f, 0.66f, 0.86f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
        }

        int streak = night ? DARK_STREAK : LIGHT_STREAK;
        drawStreak(canvas, width, height, -28f, 0.42f + 0.10f * (float) Math.sin(phase * 0.6f), streak);
        drawStreak(canvas, width, height, 31f, 0.60f + 0.09f * (float) Math.cos(phase * 0.5f), streak);

        float reach = (float) Math.hypot(width * 0.5f, height * 0.5f);
        paint.setShader(new RadialGradient(width * 0.5f, height * 0.42f, Math.max(1f, reach),
                new int[]{0x00000000, 0x00000000, night ? DARK_VIGNETTE : LIGHT_VIGNETTE},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);
        paint.setShader(null);
    }

    private void drawStreak(Canvas canvas, int width, int height, float angle,
                            float pos, int colour) {
        float clamped = Math.max(0.16f, Math.min(0.84f, pos));
        float len = (float) Math.hypot(width, height);
        float half = len * 0.5f;
        canvas.save();
        canvas.rotate(angle, width * 0.5f, height * 0.5f);
        paint.setShader(new LinearGradient(width * 0.5f - half, height * 0.5f,
                width * 0.5f + half, height * 0.5f,
                new int[]{0x00FFFFFF, 0x00FFFFFF, colour, 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0f, clamped - 0.09f, clamped, clamped + 0.09f, 1f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(-len, -len, width + len, height + len, paint);
        canvas.restore();
    }

    private static int withAlpha(int colour, float factor) {
        int a = Math.round(((colour >>> 24) & 0xFF) * factor);
        return (colour & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }
}