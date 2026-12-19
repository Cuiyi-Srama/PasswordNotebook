package com.cuiyi.passwordnotebook.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

/**
 * Snapshots of the background, sampled by every glass pane on screen.
 *
 * <p>Android cannot blur what is painted behind a view, so the glass style
 * paints its own backdrop (the aurora field) into bitmaps and the panes sample
 * those. Two snapshots are kept per refresh:
 *
 * <ul>
 *   <li><b>sharp</b> — half resolution, for the liquid lens. It has to stay
 *       sharp: magnifying something already blurred shows no refraction.</li>
 *   <li><b>soft</b> — one eighth resolution, drawn with the same code but so
 *       few pixels that upscaling it with bilinear filtering gives the frosted
 *       look for free. No blur pass, no GPU readback, no RenderEffect that
 *       may or may not run on a bitmap canvas.</li>
 * </ul>
 *
 * <p>Each snapshot is one stable Bitmap that is repainted in place. Panes bind
 * their shaders to these objects once; handing out a new Bitmap every refresh
 * would force every shader to be rebuilt five times a second.
 */
public final class Backdrop {

    /** Sharp capture: half resolution. */
    public static final float SHARP_SCALE = 0.5f;

    private static Bitmap sharp;
    private static Bitmap soft;
    private static int sharpW = -1;
    private static int sharpH = -1;
    private static int softW = -1;
    private static int softH = -1;
    private static float softScale = 0.125f;
    private static int originX;
    private static int originY;

    private Backdrop() {
    }

    /** The sharp capture, for the liquid lens. Null before the first capture. */
    public static Bitmap sharp() {
        return sharp;
    }

    /** The low-resolution capture, for frosted panes. */
    public static Bitmap blurred() {
        return soft;
    }

    /** Backdrop pixels per window pixel for {@link #sharp()}. */
    public static float sharpScale() {
        return SHARP_SCALE;
    }

    /** Backdrop pixels per window pixel for {@link #blurred()}. */
    public static float blurredScale() {
        return softScale;
    }

    /** Where the captured region sits in window coordinates. */
    public static int originX() {
        return originX;
    }

    public static int originY() {
        return originY;
    }

    /**
     * Which fraction of the screen the frosted snapshot is rendered at.
     * Lower is softer: 0 crisp-ish, 1 medium, 2 very soft.
     */
    public static void setSoftnessLevel(int level) {
        float wanted = level <= 0 ? 0.25f : (level >= 2 ? 0.0625f : 0.125f);
        if (wanted != softScale) {
            softScale = wanted;
            soft = null;
            softW = -1;
            softH = -1;
        }
    }

    /**
     * Renders the live backdrop into both snapshots.
     *
     * @return false when the views have no size yet or memory is too tight.
     */
    public static boolean capture(View sizeSource, CyberRainView rain,
                                  AuroraBackdrop aurora, View scrim, int baseColor) {
        if (sizeSource == null) {
            return false;
        }
        int fullWidth = sizeSource.getWidth();
        int fullHeight = sizeSource.getHeight();
        if (fullWidth <= 0 || fullHeight <= 0) {
            return false;
        }
        int sw = Math.max(1, Math.round(fullWidth * SHARP_SCALE));
        int sh = Math.max(1, Math.round(fullHeight * SHARP_SCALE));
        int bw = Math.max(1, Math.round(fullWidth * softScale));
        int bh = Math.max(1, Math.round(fullHeight * softScale));

        if (sharp == null || sharpW != sw || sharpH != sh) {
            sharp = allocate(sw, sh);
            sharpW = sw;
            sharpH = sh;
        }
        if (soft == null || softW != bw || softH != bh) {
            soft = allocate(bw, bh);
            softW = bw;
            softH = bh;
        }
        if (sharp == null || soft == null) {
            return false;
        }

        int[] location = new int[2];
        sizeSource.getLocationInWindow(location);
        originX = location[0];
        originY = location[1];

        // Advance the drift once per refresh, so the sharp and soft snapshots
        // show the same moment.
        if (aurora != null) {
            aurora.tick();
        }
        render(sharp, SHARP_SCALE, fullWidth, fullHeight, rain, aurora, scrim, baseColor);
        render(soft, softScale, fullWidth, fullHeight, rain, aurora, scrim, baseColor);
        return true;
    }

    private static Bitmap allocate(int width, int height) {
        try {
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError oom) {
            return null;
        }
    }

    private static void render(Bitmap target, float scale, int fullWidth, int fullHeight,
                               CyberRainView rain, AuroraBackdrop aurora, View scrim,
                               int baseColor) {
        Canvas canvas = new Canvas(target);
        canvas.scale(scale, scale);
        canvas.drawColor(baseColor);
        if (aurora != null) {
            aurora.draw(canvas, fullWidth, fullHeight);
        }
        if (rain != null && rain.getVisibility() == View.VISIBLE) {
            rain.render(canvas, fullWidth, fullHeight);
        }
        if (scrim != null && scrim.getVisibility() == View.VISIBLE) {
            scrim.draw(canvas);
        }
    }

    /** Drops the current snapshots. Called when the glass style is left. */
    public static void release() {
        sharp = null;
        soft = null;
        sharpW = -1;
        sharpH = -1;
        softW = -1;
        softH = -1;
    }
}