package com.cuiyi.passwordnotebook.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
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
 * Glass as a button background: frosted at rest, liquid while pressed.
 *
 * <p>At rest this paints the same frosted pane the cards use — a blurred
 * sample of the backdrop, tinted, with no bending. While the button is held the
 * pane turns into a liquid lens: the shader samples the sharp backdrop with an
 * inward pull (the lens) and RGB split, the bend starts from the touch point and
 * spreads outwards, and a damped ripple rides on top of it. Everything hangs on
 * one float, so release is the same transition played backwards rather than a
 * second implementation.
 *
 * <p>Liquid uniforms differ per pane and the painter shared shader can only
 * carry one set of values per frame, so a pane that turns liquid owns its own
 * shader instance. One is created the first time it is needed and rebound when
 * the backdrop bitmap is replaced; panes that never turn liquid never create
 * one.
 */
public class GlassDrawable extends Drawable {

    /** Liquid amount: 0 frosted, 1 fully liquid. Animated by press / release. */
    private float liquid;
    /** Ripple amplitude, decays to zero; the phase keeps sweeping meanwhile. */
    private float wobble;
    /** Ripple phase in radians. */
    private float phase;
    private float pressX = -1f;
    private float pressY = -1f;

    private final float radiusDp;
    private final float thicknessDp;
    private final int tintColor;
    private final float tintAmount;
    private final float density;
    private final Rect bounds = new Rect();

    private ValueAnimator liquidAnim;
    private ValueAnimator wobbleAnim;

    /** Shader owned by this pane while liquid, and the bitmap it samples. */
    private RuntimeShader ownShader;
    private Bitmap ownShaderSource;
    private boolean ownShaderUnusable;

    public GlassDrawable(float density, float radiusDp, float thicknessDp,
                         int tintColor, float tintAmount) {
        this.density = density;
        this.radiusDp = radiusDp;
        this.thicknessDp = thicknessDp;
        this.tintColor = tintColor;
        this.tintAmount = tintAmount;
    }

    /**
     * Kept as a no-op.
     *
     * Buttons used to repaint on every backdrop tick, which meant rebuilding a
     * display list for every button several times a second. Now a button paints
     * itself only while its own press animation runs, which is the whole point
     * of the liquid design: at rest it is a still pane.
     */
    public static void invalidateAll() {
    }

    /** Called from the touch listener the moment a finger lands. */
    public void press(float x, float y) {
        pressX = x;
        pressY = y;
        animateLiquidTo(1f, Theme.LIQUID_IN_MS, new DecelerateInterpolator());
        startRipple(1f);
    }

    /** Called when the finger lifts or the gesture is cancelled. */
    public void release() {
        animateLiquidTo(0f, Theme.LIQUID_OUT_MS, new DecelerateInterpolator());
        startRipple(0.55f);
    }

    /** True while the pane is drawn as liquid rather than frosted. */
    public boolean isLiquid() {
        return liquid > 0.02f;
    }

    private void animateLiquidTo(final float target, long duration, TimeInterpolator interpolator) {
        if (liquidAnim != null) {
            liquidAnim.cancel();
            liquidAnim = null;
        }
        final float from = liquid;
        if (Math.abs(from - target) < 0.001f) {
            liquid = target;
            invalidateSelf();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(from, target);
        animator.setDuration(duration);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float value = (Float) animation.getAnimatedValue();
                if (value < 0f) {
                    value = 0f;
                }
                if (value > 1f) {
                    value = 1f;
                }
                liquid = value;
                invalidateSelf();
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (target <= 0f) {
                    liquid = 0f;
                    invalidateSelf();
                }
            }
        });
        liquidAnim = animator;
        animator.start();
    }

    /**
     * Ripples running out from the press point.
     *
     * One short run per press / release. Deliberately not a repeating animator:
     * when it ends the pane stops being invalidated and the liquid lens sits
     * still, costing nothing until the next touch.
     */
    private void startRipple(final float amplitude) {
        if (wobbleAnim != null) {
            wobbleAnim.cancel();
            wobbleAnim = null;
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
        wobbleAnim = animator;
        animator.start();
    }

    @Override
    public void draw(Canvas canvas) {
        bounds.set(getBounds());
        if (bounds.width() <= 0 || bounds.height() <= 0) {
            return;
        }
        View host = getCallback() instanceof View ? (View) getCallback() : null;
        boolean painted;
        if (liquid > 0.02f) {
            Bitmap sharp = Backdrop.sharp();
            if (sharp == null) {
                sharp = Backdrop.blurred();
            }
            RuntimeShader shader = ownShaderFor(sharp);
            if (shader != null) {
                painted = GlassPainter.paintLiquid(canvas, bounds, host,
                        dp(radiusDp), tintColor, tintAmount,
                        shader, sharp, liquid, wobble, phase, pressX, pressY);
            } else {
                painted = GlassPainter.paint(canvas, bounds, host,
                        dp(radiusDp), thicknessDp, tintColor, tintAmount);
            }
        } else {
            painted = GlassPainter.paint(canvas, bounds, host,
                    dp(radiusDp), thicknessDp, tintColor, tintAmount);
        }
        if (!painted) {
            Paint fallback = new Paint(Paint.ANTI_ALIAS_FLAG);
            fallback.setColor(Theme.SURFACE_ON_GLASS);
            canvas.drawRoundRect(new RectF(bounds), dp(radiusDp), dp(radiusDp), fallback);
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
        // The backdrop supplies its own opacity; nothing to scale here.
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
