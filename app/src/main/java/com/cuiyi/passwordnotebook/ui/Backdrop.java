package com.cuiyi.passwordnotebook.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

/**
 * One blurred still of the background, shared by every glass pane on screen.
 *
 * <p>This exists because Android has no way to blur what is painted behind a
 * view. {@code View.setRenderEffect} blurs a view own content and
 * {@code Window.setBackgroundBlurRadius} blurs the window behind the app, so
 * neither produces glass. Every real implementation renders the backdrop
 * itself and samples it instead, which is what this class prepares.
 *
 * <p>The still is refreshed on a timer rather than per frame, at a cadence
 * fast enough that the rain still reads as moving behind the glass.
 */
public final class Backdrop {

    /**
     * The backdrop is captured at half resolution.
     *
     * It is going to be blurred anyway, so the lost detail is invisible in the
     * result, while the capture, the blur and the texture upload all shrink by
     * four. That saving is what makes a fast refresh affordable, and a fast
     * refresh is what makes the rain look alive through the glass.
     */
    private static final float CAPTURE_SCALE = 0.5f;

    private static Bitmap blurred;
    /**
     * The last capture before blur, kept for the liquid state.
     *
     * Frosted panes sample the blurred still; a pressed button turns into a
     * lens and samples this sharp one instead, because magnifying something
     * that is already blurred shows no refraction at all.
     */
    private static Bitmap sharp;
    /**
     * Reusable full-size bitmaps, three of them.
     *
     * The backdrop is rebuilt about eight times a second. Allocating a fresh
     * bitmap each time cost a few megabytes of churn per second and, worse,
     * forced a collection right when the next frame was due. Three slots is
     * the minimum that works: one being written, one being blurred into, and
     * one still on screen.
     */
    private static final Bitmap[] POOL = new Bitmap[3];
    private static int poolNext;
    private static Bitmap poolSource;

    /**
     * Returns a bitmap of the given size, reusing one when it fits.
     *
     * A size change happens on rotation or split screen; the pool is dropped
     * rather than resized, since a bitmap cannot be reallocated in place.
     */
    private static Bitmap obtain(int width, int height) {
        if (poolSource == null
                || poolSource.getWidth() != width
                || poolSource.getHeight() != height
                || poolSource.isRecycled()) {
            for (int i = 0; i < POOL.length; i++) {
                if (POOL[i] != null && !POOL[i].isRecycled()) {
                    POOL[i].recycle();
                }
                POOL[i] = null;
            }
            poolNext = 0;
            poolSource = null;
            sharp = null;
        }
        for (int attempt = 0; attempt < POOL.length; attempt++) {
            int index = (poolNext + attempt) % POOL.length;
            Bitmap candidate = POOL[index];
            if (candidate == null || candidate.isRecycled()
                    || candidate.getWidth() != width
                    || candidate.getHeight() != height) {
                candidate = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                POOL[index] = candidate;
            }
            // A bitmap still handed out as a live backdrop is skipped, so the
            // next frame cannot paint over what the panes (or the liquid
            // shader) are sampling.
            if (candidate != blurred && candidate != sharp) {
                poolNext = (index + 1) % POOL.length;
                if (poolSource == null) {
                    poolSource = candidate;
                }
                return candidate;
            }
        }
        // Every slot is the visible backdrop, which cannot happen with three
        // slots and one visible frame, but the fallback keeps it safe.
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    }
    /** Reused between refreshes so a tick allocates nothing. */
    private static RenderNode blurNode;
    private static int blurWidth;
    private static int blurHeight;
    private static float blurRadiusSet = -1f;
    private static int originX;
    private static int originY;
    private static float captureScale = 1f;

    private Backdrop() {
    }

    /** The blurred backdrop, or null before the first {@link #capture}. */
    public static Bitmap blurred() {
        return blurred;
    }

    /**
     * The sharp capture, for the liquid state. Null before the first capture.
     *
     * The shader samples this while a button is pressed; see {@link #sharp}.
     */
    public static Bitmap sharp() {
        return sharp;
    }

    /** Where the captured region sits in window coordinates. */
    public static int originX() {
        return originX;
    }

    public static int originY() {
        return originY;
    }

    /**
     * Scale of the captured bitmap relative to window coordinates.
     *
     * Panes multiply their offsets by this before sampling, because the shader
     * indexes pixels of the scaled bitmap, not pixels of the window.
     */
    public static float captureScale() {
        return captureScale;
    }

    /**
     * Renders the live backdrop layers into one bitmap and blurs it.
     *
     * @return false when the views have no size yet, which is normal on the
     *         first pass and simply means there is nothing to capture.
     */
    public static boolean capture(View sizeSource, CyberRainView rain,
                                  AuroraBackdrop aurora, View scrim,
                                  int baseColor, float blurRadius) {
        // The size source is whatever covers the window (the root layout), not
        // the rain: the glass style has no rain any more, and its view would
        // measure zero while hidden.
        if (sizeSource == null) {
            return false;
        }
        int fullWidth = sizeSource.getWidth();
        int fullHeight = sizeSource.getHeight();
        if (fullWidth <= 0 || fullHeight <= 0) {
            return false;
        }
        int width = Math.max(1, Math.round(fullWidth * CAPTURE_SCALE));
        int height = Math.max(1, Math.round(fullHeight * CAPTURE_SCALE));

        Bitmap raw;
        try {
            raw = obtain(width, height);
        } catch (OutOfMemoryError oom) {
            // Half a screen of ARGB is still a few megabytes. Giving up on
            // glass is the right answer when memory is this tight.
            return false;
        }

        Canvas canvas = new Canvas(raw);
        canvas.scale(CAPTURE_SCALE, CAPTURE_SCALE);
        int[] location = new int[2];
        sizeSource.getLocationInWindow(location);
        originX = location[0];
        originY = location[1];
        captureScale = CAPTURE_SCALE;

        canvas.drawColor(baseColor);
        // Order matters. The aurora paints its own opaque base colour, so
        // drawing it after the rain would erase the rain completely.
        if (aurora != null) {
            aurora.draw(canvas, fullWidth, fullHeight);
        }
        // Painted by the view itself rather than through View.draw. That route
        // replays a display list, and for this view, which sits in an alpha
        // layer, the replay onto a software canvas produced nothing at all.
        // The rain is skipped entirely while hidden: the glass style dropped
        // it in favour of the aurora field alone.
        if (rain != null && rain.getVisibility() == View.VISIBLE) {
            rain.render(canvas, fullWidth, fullHeight);
        }
        if (scrim != null && scrim.getVisibility() == View.VISIBLE) {
            scrim.draw(canvas);
        }

        // Kept for the liquid state before it is blurred; see sharp().
        sharp = raw;
        Bitmap result = blur(raw, blurRadius * CAPTURE_SCALE);
        // Nothing is recycled here. The shader samples whatever blurred points
        // at until it is told otherwise, so freeing the previous bitmap could
        // pull the texture out from under a frame that is still on screen.
        // The pool of three keeps the cost of not freeing anything at zero
        // allocations per refresh.
        blurred = result;
        return true;
    }

    /**
     * Gaussian blur through a render node.
     *
     * <p>Below API 31 there is no RenderEffect at all, so the still is handed
     * back untouched: the glass then shows a sharp backdrop, which is wrong but
     * harmless, and the styles that do not rely on blur are unaffected.
     */
    private static Bitmap blur(Bitmap source, float radius) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radius <= 0f) {
            return source;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        try {
            // The node, the render effect and the destination bitmap are kept
            // between refreshes. Building them anew on every tick meant three
            // allocations plus a render-node setup per refresh, which is what
            // made the whole screen stutter each time the backdrop moved.
            if (blurNode == null || blurWidth != width || blurHeight != height) {
                blurNode = new RenderNode("glass-backdrop");
                blurNode.setPosition(0, 0, width, height);
                blurWidth = width;
                blurHeight = height;
                blurNode.setRenderEffect(RenderEffect.createBlurEffect(
                        radius, radius, Shader.TileMode.CLAMP));
                blurRadiusSet = radius;
            } else if (blurRadiusSet != radius) {
                // Cheap to change; recreating the effect is not needed.
                blurNode.setRenderEffect(RenderEffect.createBlurEffect(
                        radius, radius, Shader.TileMode.CLAMP));
                blurRadiusSet = radius;
            }

            RecordingCanvas recording = blurNode.beginRecording(width, height);
            // Cleared first: ending a recording on a node that still holds the
            // previous frame would paint both.
            recording.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            recording.drawBitmap(source, 0f, 0f, null);
            blurNode.endRecording();

            Bitmap out = obtain(width, height);
            Canvas canvas = new Canvas(out);
            canvas.drawRenderNode(blurNode);
            return out;
        } catch (Throwable t) {
            return source;
        }
    }

    /** Frees the shared still. Called when the style no longer needs it. */
    public static void release() {
        // The bitmap is not freed here. The shader samples whatever it was
        // last handed, and this is called while the activity is still
        // rendering, so freeing it would leave a live texture pointing at
        // released memory. Dropping the reference is enough: the pool owns the
        // storage and will reuse it.
        blurred = null;
        sharp = null;
    }
}
