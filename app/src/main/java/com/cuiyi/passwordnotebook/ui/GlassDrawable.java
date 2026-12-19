package com.cuiyi.passwordnotebook.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/**
 * Background for buttons in the glass style.
 *
 * <p>Liquid lenses are the clear grade: the backdrop is seen through a bezel
 * that bends at the rim while the middle stays clear. A press adds a ripple
 * spreading from the touch point and a little extra refraction, both decaying
 * on their own so nothing keeps ticking when the finger is lifted.
 *
 * <p>Frosted controls are the regular grade, the same material as the cards.
 * They only squash on press.
 */
public class GlassDrawable extends Drawable {

    private final float density;
    private final float radiusDp;
    private final boolean liquidGlass;

    /** Ripple amplitude, decays to zero; the phase keeps sweeping meanwhile. */
    private float wobble;
    private float phase;
    /** 0..1, rises while held. */
    private float pressBoost;
    private float pressX = -1f;
    private float pressY = -1f;

    private ValueAnimator rippleAnim;
    private ValueAnimator pressAnim;

    private RuntimeShader ownShader;
    private Bitmap ownShaderSource;
    private boolean ownShaderUnusable;

    private static final Paint FALLBACK_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF FALLBACK_RECT = new RectF();

    private final Rect bounds = new Rect();

    public GlassDrawable(float density, float radiusDp, boolean liquidGlass) {
        this.density = density;
        this.radiusDp = radiusDp;
        this.liquidGlass = liquidGlass;
    }

    /** Kept for callers that broadcast backdrop updates; lenses repaint lazily. */
    public static void invalidateAll() {
    }

    /** Called from the touch listener the moment a finger lands. */
    public void press(float x, float y) {
        if (!liquidGlass) {
            return;
        }
        pressX = x;
        pressY = y;
        animatePress(1f, Theme.LIQUID_IN_MS);
        startRipple(1f);
    }

    /** Called when the finger lifts or the gesture is cancelled. */
    public void release() {
        if (!liquidGlass) {
            return;
        }
        animatePress(0f, Theme.LIQUID_OUT_MS);
        startRipple(0.55f);
    }

    public boolean isLiquid() {
        return liquidGlass;
    }

    private void animatePress(final float target, long duration) {
        if (pressAnim != null) {
            pressAnim.cancel();
            pressAnim = null;
        }
        final float from = pressBoost;
        if (Math.abs(from - target) < 0.001f) {
            pressBoost = target;
            invalidateSelf();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(from, target);
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                pressBoost = (Float) animation.getAnimatedValue();
                invalidateSelf();
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                pressBoost = target;
                invalidateSelf();
            }
        });
        pressAnim = animator;
        animator.start();
    }

    /**
     * Ripples running out from the press point: one short run per press /
     * release, not a repeating animator, so the pane stops invalidating when
     * it ends.
     */
    private void startRipple(final float amplitude) {
        if (rippleAnim != null) {
            rippleAnim.cancel();
            rippleAnim = null;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(Theme.LIQUID_WOBBLE_MS);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float t = (Float) animation.getAnimatedValue();
                float decay = 1f - t;
                wobble = amplitude * decay * decay;
                phase = t * Theme.LIQUID_WOBBLE_SWEEP;
                invalidateSelf();
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) {
                    return;
                }
                wobble = 0f;
                invalidateSelf();
            }
        });
        rippleAnim = animator;
        animator.start();
    }

    @Override
    public void draw(Canvas canvas) {
        bounds.set(getBounds());
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            return;
        }
        View host = getCallback() instanceof View ? (View) getCallback() : null;
        float radius = dp(radiusDp);
        float stroke = Math.max(1f, dp(Theme.GLASS_RIM_DP));
        boolean painted = false;
        if (liquidGlass) {
            Bitmap sharp = Backdrop.sharp();
            RuntimeShader shader = sharp == null ? null : ownShaderFor(sharp);
            if (shader != null) {
                painted = GlassPainter.paintLiquid(canvas, bounds, host, radius, stroke,
                        dp(Theme.GLASS_BEZEL_DP), shader, sharp,
                        wobble, phase, pressX, pressY, pressBoost);
            }
        }
        if (!painted) {
            painted = GlassPainter.paint(canvas, bounds, host, radius, stroke);
        }
        if (!painted) {
            FALLBACK_PAINT.setColor(Theme.SURFACE_ON_GLASS);
            FALLBACK_RECT.set(bounds);
            canvas.drawRoundRect(FALLBACK_RECT, radius, radius, FALLBACK_PAINT);
        }
    }

    private RuntimeShader ownShaderFor(Bitmap source) {
        if (ownShaderUnusable || source == null
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null;
        }
        if (ownShader == null || ownShaderSource != source) {
            RuntimeShader created = GlassPainter.createShader(source);
            if (created == null) {
                ownShaderUnusable = true;
                return null;
            }
            ownShader = created;
            ownShaderSource = source;
        }
        return ownShader;
    }

    @Override
    public void setAlpha(int alpha) {
        // The backdrop supplies its own opacity.
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    private float dp(float value) {
        return value * density + 0.5f;
    }
}