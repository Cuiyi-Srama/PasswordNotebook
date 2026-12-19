package com.cuiyi.passwordnotebook.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * A frosted glass container: the regular grade of the material, used for
 * everything that holds content.
 */
public class GlassCard extends LinearLayout {

    /**
     * Every attached pane, so the backdrop timer can repaint them. Invalidating
     * the parent is not enough: a view whose display list is unchanged keeps
     * its cached drawing and onDraw never runs again.
     */
    private static final List<GlassCard> LIVE = new ArrayList<>();
    private static int repaintCount;

    private static final Paint FALLBACK_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF FALLBACK_RECT = new RectF();

    private final float radiusDp;
    private final Rect bounds = new Rect();

    public GlassCard(Context context, float radiusDp) {
        super(context);
        this.radiusDp = radiusDp;
        setWillNotDraw(false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!LIVE.contains(this)) {
            LIVE.add(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        LIVE.remove(this);
    }

    /** Panes currently attached, for the settings probe. */
    public static int liveCount() {
        return LIVE.size();
    }

    public static int repaintCount() {
        return repaintCount;
    }

    /** Repaints every pane. Called each time a new backdrop is captured. */
    public static void invalidateAll() {
        repaintCount++;
        for (int i = 0; i < LIVE.size(); i++) {
            LIVE.get(i).invalidate();
        }
        GlassDrawable.invalidateAll();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        bounds.set(0, 0, getWidth(), getHeight());
        float r = dp(radiusDp);
        boolean painted = GlassPainter.paint(canvas, bounds, this, r, Math.max(1f, dp(1)));
        if (!painted) {
            FALLBACK_PAINT.setColor(Theme.SURFACE);
            FALLBACK_RECT.set(bounds);
            canvas.drawRoundRect(FALLBACK_RECT, r, r, FALLBACK_PAINT);
        }
        super.onDraw(canvas);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density + 0.5f;
    }
}