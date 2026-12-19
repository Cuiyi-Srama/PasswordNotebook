package com.cuiyi.passwordnotebook.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * A soft field of colour for the glass style to refract.
 *
 * <p>Glass needs something behind it. A lens over a black screen is just a grey
 * smudge, so this paints a few large, low saturation blooms instead. Each one
 * is cheap (a radial gradient), they overlap into a broad wash of colour, and
 * the panes then have something worth transmitting.
 *
 * <p>Two palettes: a dark one for a dark system theme and a pale one for a
 * light one. The glass style follows the system's dark mode, so the field has
 * to come along — dark blooms under dark text, or pale ones under light text,
 * would just be unreadable.
 *
 * <p>This is a renderer, not a view. It is painted straight into the backdrop
 * bitmap, so there is no second copy on screen to drift out of step with the
 * one the panes sample, and no dependency on the view pipeline having laid the
 * widget out first. Drawing a view that has never been painted returns an empty
 * rectangle, which is a failure mode worth designing out rather than guarding
 * against.
 */
public final class AuroraBackdrop {

    /** Dark theme: deep blue base, cool saturated blooms. */
    private static final int[] DARK_WASH = {0xFF0A1020, 0xFF120A1E, 0xFF08161A};
    private static final float[][] DARK_BLOOMS = {
            {0.18f, 0.16f, 0.62f, 0xFF1E5F6E},
            {0.86f, 0.24f, 0.58f, 0xFF2A3A7A},
            {0.28f, 0.72f, 0.66f, 0xFF1B6B5A},
            {0.78f, 0.88f, 0.60f, 0xFF3A2A6E},
            {0.50f, 0.46f, 0.44f, 0xFF17505C},
    };

    /** Light theme: pale base, pastel blooms. Kept light enough for dark ink. */
    private static final int[] LIGHT_WASH = {0xFFE7EEF9, 0xFFF2ECF9, 0xFFE6F3F3};
    private static final float[][] LIGHT_BLOOMS = {
            {0.18f, 0.16f, 0.62f, 0xFF9CC8E8},
            {0.86f, 0.24f, 0.58f, 0xFFB6A8E8},
            {0.28f, 0.72f, 0.66f, 0xFF9ADCC8},
            {0.78f, 0.88f, 0.60f, 0xFFE0AEBB},
            {0.50f, 0.46f, 0.44f, 0xFFA8CFE0},
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float phase;

    /** Advances the drift and paints the field into {@code canvas}. */
    public void draw(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        phase += 0.09f;
        if (phase > 6.2831855f) {
            phase -= 6.2831855f;
        }
        boolean night = Theme.NIGHT;
        float[][] blooms = night ? DARK_BLOOMS : LIGHT_BLOOMS;
        int[] wash = night ? DARK_WASH : LIGHT_WASH;
        canvas.drawColor(night ? 0xFF070A12 : 0xFFE9EEF6);

        // A broad diagonal wash, so the corners do not sink to a flat tone and
        // undo the point of having a backdrop at all.
        paint.setShader(new LinearGradient(0, 0, width, height,
                wash, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);

        float longest = Math.max(width, height);
        for (int i = 0; i < blooms.length; i++) {
            float[] bloom = blooms[i];
            float cx = bloom[0] * width;
            float cy = bloom[1] * height;
            // Slow breathing, so what the glass transmits is not a still image.
            float radius = bloom[2] * longest * (1f + 0.10f * (float) Math.sin(phase + i));
            int colour = (int) bloom[3];
            int alpha = (colour >>> 24) & 0xFF;
            // Lighter pass, so the bloom reads as depth rather than as a shape.
            // On the pale palette a weaker falloff keeps the field bright.
            float pass = night ? 0.55f : 0.42f;
            int faded = (colour & 0x00FFFFFF) | (Math.round(alpha * pass) << 24);
            paint.setShader(new RadialGradient(cx, cy, Math.max(1f, radius),
                    new int[]{colour, faded, 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, paint);
        }
    }
}