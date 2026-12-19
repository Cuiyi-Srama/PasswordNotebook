package com.cuiyi.passwordnotebook.ui;

/**
 * Central place for every colour and dimension used by the UI.
 *
 * The previous build hard-coded these values at each call site (as raw ints
 * such as 0xFF0A0A14), which made the theme impossible to adjust and hid the
 * intent of each number. Grouping them here keeps the drawing code readable
 * and makes it obvious when two colours are meant to match.
 */
public final class Theme {

    private Theme() {
        throw new AssertionError("no instance");
    }

    // ---- background ----
    /** Base canvas colour behind the rain. */
    public static int BG_DEEP = 0xFF04070C;
    /** The rain overlay tint, drawn each frame before the glyphs. */
    public static final int RAIN_BASE = 0xFF04A0F2;
    /** Horizontal scanline colour, low alpha. */
    public static int SCANLINE = 0x1100FF88;

    /**
     * Scrim drawn between the rain and the interface.
     *
     * The rain is deliberately high contrast, which makes it unreadable as a
     * backdrop for text. This layer sits on top of it and pulls the contrast
     * down without hiding the animation entirely.
     */
    public static int SCRIM = 0xD904070C;
    /** Extra scrim under dense areas such as list rows. */
    public static int SCRIM_STRONG = 0xE604070C;

    // ---- cyber rain palette ----

    /** Leading glyph. Bright mint green. */
    public static final int RAIN_HEAD = 0xFF00FF88;
    /** Head glow colour. */
    public static final int RAIN_GLOW = 0xCC00FF88;
    /** Trail base colour, modulated per glyph by the caller. */
    public static final int RAIN_TRAIL_R = 15;
    public static final int RAIN_TRAIL_G = 240;
    public static final int RAIN_TRAIL_B = 30;
    /** Maximum alpha for the first trailing glyph. */
    public static final int RAIN_TRAIL_ALPHA = 200;
    /** Floor so the tail never disappears entirely. */
    public static final float RAIN_TRAIL_MIN = 0.05f;

    public static final float RAIN_CHAR_SIZE = 56f;
    public static final float RAIN_COL_GAP = 26f;
    public static final int RAIN_SPEED_MIN = 800;
    public static final int RAIN_SPEED_MAX = 1600;
    public static final int RAIN_TAIL_MIN = 12;
    public static final int RAIN_TAIL_MAX = 37;
    public static final int RAIN_RESPAWN_ABOVE = 80;
    /** Longest frame delta we will honour, to avoid a jump after a pause. */
    public static final float RAIN_MAX_DELTA = 0.1f;
    /** Scroll speed of the scanlines, px per second. */
    public static final float SCANLINE_SPEED = 4f;

    // ---- surfaces ----

    /** Translucent card behind content. */
    public static int SURFACE = 0x661A3A2A;
    /** Slightly stronger card used for inputs. */
    public static int SURFACE_STRONG = 0xCC0A1220;
    /** Inner field colour. */
    public static int FIELD = 0x441A3A2A;
    /** Hairline around recessed wells (inputs, password display). */
    public static int WELL_STROKE = 0x4480FFA0;
    /** Border of glass cards. */
    public static int SURFACE_STROKE = 0x4480FFA0;

    // Originals, kept so the palette can be switched back and forth.
    private static final int CYBER_BG_DEEP = 0xFF04070C;
    private static final int CYBER_SCANLINE = 0x1100FF88;
    private static final int CYBER_SCRIM = 0xD904070C;
    private static final int CYBER_SCRIM_STRONG = 0xE604070C;
    private static final int CYBER_SURFACE = 0x661A3A2A;
    private static final int CYBER_SURFACE_STRONG = 0xCC0A1220;
    private static final int CYBER_FIELD = 0x441A3A2A;
    private static final int CYBER_SURFACE_STROKE = 0x4480FFA0;
    private static final int CYBER_TEXT_PRIMARY = 0xFFD0FFD0;
    private static final int CYBER_TEXT_SECONDARY = 0x88A0FFA0;
    private static final int CYBER_TEXT_ACCENT = 0xFF00FF88;
    private static final int CYBER_TEXT_DANGER = 0xFFFFA0A0;
    private static final int CYBER_TEXT_MUTED = 0xFF6A8A7A;
    private static final int CYBER_BUTTON_BG = 0xFF1A3A2A;
    private static final int CYBER_BUTTON_BG_DANGER = 0xFF3A1A1A;
    private static final int CYBER_BUTTON_PRIMARY = 0xFF1A5A3A;
    private static final int CYBER_TAG_FILL = 0x2E00FF88;
    private static final int CYBER_TAG_FILL_ACTIVE = 0x6600FF88;
    private static final int CYBER_TAG_STROKE = 0x5510C060;
    /**
     * Switches the whole palette.
     *
     * The colours are mutable statics rather than constants so that one call
     * repaints everything that reads them. Views already built keep the colour
     * they were handed, so callers must rebuild the page afterwards: the
     * settings picker does exactly that.
     *
     * MINIMAL is a graphite blue: quiet, low contrast, but not literally grey.
     * Pure black and white reads as unfinished rather than calm, so the base
     * is a deep blue grey and the accent is a muted steel blue.
     */
    public static void useStyle(int style) {
        useStyle(style, NIGHT);
    }

    /**
     * Applies both the interface style and the light/dark choice.
     *
     * <p>Only the glass style follows the system: its backdrop is a field of
     * colour, and a pale field under dark text is just as much a "glass"
     * look as a dark one. The cyber and minimal styles keep their fixed
     * palettes, which are the point of those styles.
     */
    public static void useStyle(int style, boolean night) {
        STYLE = style;
        NIGHT = night;
        if (style == STYLE_GLASS) {
            if (night) {
                BG_DEEP = 0xFF070A12;
                SCANLINE = 0;
                SCRIM = 0x00000000;
                SCRIM_STRONG = 0x00000000;
                SURFACE = 0x33FFFFFF;
                SURFACE_STRONG = 0xCC101826;
                TABS_BG = 0x00000000;
                // Recessed wells are darker than the base, not lighter: a well
                // has to read as a hole in the surface, never as a raised pane.
                FIELD = 0x66000000;
                WELL_STROKE = 0x1FFFFFFF;
                SURFACE_STROKE = 0x33FFFFFF;
                TEXT_PRIMARY = 0xFFEAF2FF;
                TEXT_SECONDARY = 0xFF9FB4CC;
                TEXT_ACCENT = 0xFF7FD4FF;
                TEXT_DANGER = 0xFFFF9AA2;
                TEXT_MUTED = 0xFF6C8095;
                BUTTON_BG = 0xFF1A2433;
                BUTTON_BG_DANGER = 0xFF3A1A22;
                BUTTON_PRIMARY = 0xFF1E4E7A;
                TAG_FILL = 0x2E7FD4FF;
                TAG_FILL_ACTIVE = 0x667FD4FF;
                TAG_STROKE = 0x557FD4FF;
                // Liquid glass: nearly clear, only a cool hint and a lift in
                // saturation so what is behind reads brighter, not greyer.
                GLASS_CLEAR_TINT_COLOR = 0xFFCFE2FF;
                GLASS_CLEAR_TINT = 0.09f;
                GLASS_CLEAR_EXPOSURE = 1.06f;
                GLASS_CLEAR_SATURATION = 1.22f;
                GLASS_CLEAR_SHEEN = 0.55f;
                // Frosted: a smoked panel. It has to sit clearly below the
                // backdrop's brightness or light text on top loses contrast.
                GLASS_FROST_TINT_COLOR = 0xFF0E1828;
                GLASS_FROST_TINT = 0.44f;
                GLASS_FROST_EXPOSURE = 0.98f;
                GLASS_FROST_SATURATION = 1.06f;
                GLASS_RIM_TOP = 0x80FFFFFF;
                GLASS_RIM_MID = 0x12FFFFFF;
                GLASS_RIM_BOTTOM = 0x2EFFFFFF;
            } else {
                BG_DEEP = 0xFFE9EEF6;
                SCANLINE = 0;
                SCRIM = 0x00000000;
                SCRIM_STRONG = 0x00000000;
                SURFACE = 0x33FFFFFF;
                SURFACE_STRONG = 0xF2FFFFFF;
                TABS_BG = 0x00000000;
                FIELD = 0x14000000;
                WELL_STROKE = 0x1A000000;
                SURFACE_STROKE = 0x22000000;
                TEXT_PRIMARY = 0xFF1A2230;
                TEXT_SECONDARY = 0xFF5B6B80;
                TEXT_ACCENT = 0xFF1E6FD9;
                TEXT_DANGER = 0xFFC0392B;
                TEXT_MUTED = 0xFF8A98AA;
                BUTTON_BG = 0xFFDCE5F0;
                BUTTON_BG_DANGER = 0xFFF2D7D7;
                BUTTON_PRIMARY = 0xFF2A7BD4;
                TAG_FILL = 0x1F1E6FD9;
                TAG_FILL_ACTIVE = 0x4D1E6FD9;
                TAG_STROKE = 0x331E6FD9;
                GLASS_CLEAR_TINT_COLOR = 0xFFFFFFFF;
                GLASS_CLEAR_TINT = 0.12f;
                GLASS_CLEAR_EXPOSURE = 1.02f;
                GLASS_CLEAR_SATURATION = 1.14f;
                GLASS_CLEAR_SHEEN = 0.85f;
                GLASS_FROST_TINT_COLOR = 0xFFFFFFFF;
                GLASS_FROST_TINT = 0.56f;
                GLASS_FROST_EXPOSURE = 1.0f;
                GLASS_FROST_SATURATION = 1.06f;
                GLASS_RIM_TOP = 0xE6FFFFFF;
                GLASS_RIM_MID = 0x40FFFFFF;
                GLASS_RIM_BOTTOM = 0x14000000;
            }
            return;
        }
        if (style == STYLE_MINIMAL) {
            BG_DEEP = 0xFF0B0D11;
            SCANLINE = 0x0CFFFFFF;
            SCRIM = 0xB80B0D11;
            SCRIM_STRONG = 0xE00B0D11;
            SURFACE = 0xF2171A20;
            SURFACE_STRONG = 0xFA0D1014;
            TABS_BG = 0xFA0D1014;
            FIELD = 0x1FFFFFFF;
            WELL_STROKE = 0x1FFFFFFF;
            SURFACE_STROKE = 0x1FFFFFFF;
            TEXT_PRIMARY = 0xFFE3E6EB;
            TEXT_SECONDARY = 0xFF9BA3AE;
            TEXT_ACCENT = 0xFF8AB4E8;
            TEXT_DANGER = 0xFFD48A8A;
            TEXT_MUTED = 0xFF6B7280;
            BUTTON_BG = 0xFF1C2027;
            BUTTON_BG_DANGER = 0xFF2A1B1E;
            BUTTON_PRIMARY = 0xFF2A3542;
            TAG_FILL = 0x1F8AB4E8;
            TAG_FILL_ACTIVE = 0x4D8AB4E8;
            TAG_STROKE = 0x338AB4E8;
            return;
        }
        BG_DEEP = CYBER_BG_DEEP;
        SCANLINE = CYBER_SCANLINE;
        SCRIM = CYBER_SCRIM;
        SCRIM_STRONG = CYBER_SCRIM_STRONG;
        SURFACE = CYBER_SURFACE;
        SURFACE_STRONG = CYBER_SURFACE_STRONG;
        TABS_BG = SURFACE_STRONG;
        FIELD = CYBER_FIELD;
        WELL_STROKE = CYBER_SURFACE_STROKE;
        SURFACE_STROKE = CYBER_SURFACE_STROKE;
        TEXT_PRIMARY = CYBER_TEXT_PRIMARY;
        TEXT_SECONDARY = CYBER_TEXT_SECONDARY;
        TEXT_ACCENT = CYBER_TEXT_ACCENT;
        TEXT_DANGER = CYBER_TEXT_DANGER;
        TEXT_MUTED = CYBER_TEXT_MUTED;
        BUTTON_BG = CYBER_BUTTON_BG;
        BUTTON_BG_DANGER = CYBER_BUTTON_BG_DANGER;
        BUTTON_PRIMARY = CYBER_BUTTON_PRIMARY;
        TAG_FILL = CYBER_TAG_FILL;
        TAG_FILL_ACTIVE = CYBER_TAG_FILL_ACTIVE;
        TAG_STROKE = CYBER_TAG_STROKE;
    }
    // ---- interface styles ----
    /**
     * Three looks, chosen in settings.
     *
     * CYBER is the original: rain, neon edges, translucent panels.
     * MINIMAL drops the animation and makes the panels almost opaque, which
     * is both the calmest to read and the cheapest to draw.
     * GLASS paints each panel from a blurred capture of the backdrop behind
     * it, so the rain shows through the way it would through a real pane.
     */
    public static final int STYLE_CYBER = 0;
    public static final int STYLE_MINIMAL = 1;
    public static final int STYLE_GLASS = 2;
    public static final int STYLE_DEFAULT = STYLE_CYBER;

    /**
     * The style currently in force.
     *
     * Declared after the style constants so it can be initialised from one of
     * them: static initialisers run in source order, and referencing a constant
     * defined further down the file silently yields zero.
     */
    public static int STYLE = STYLE_DEFAULT;
    /** True when the system is in dark mode; only the glass style reads it. */
    public static boolean NIGHT = true;
    /** Nearly opaque: the minimal style wants legibility, not depth. */
    public static final int SURFACE_MINIMAL = 0xF20C1218;

    /** Tab strip fill; transparent in the glass style so it floats on the field. */
    public static int TABS_BG = 0xCC0A1220;

    // ---- glass material (glass style) ----

    /** Fill used when no backdrop is available yet. */
    public static final int SURFACE_ON_GLASS = 0x33FFFFFF;

    /**
     * Two grades of the material.
     *
     * FROST: blurred backdrop + a fairly strong tint. Every card is this.
     * CLEAR: sharp backdrop seen through a lens that bends at the rim; the
     * middle stays almost untouched, only slightly lifted in brightness and
     * saturation. Action buttons are this.
     *
     * Both are set per light / dark in useStyle().
     */
    public static int GLASS_FROST_TINT_COLOR = 0xFF0E1828;
    public static float GLASS_FROST_TINT = 0.44f;
    public static float GLASS_FROST_EXPOSURE = 0.98f;
    public static float GLASS_FROST_SATURATION = 1.06f;

    public static int GLASS_CLEAR_TINT_COLOR = 0xFFCFE2FF;
    public static float GLASS_CLEAR_TINT = 0.09f;
    public static float GLASS_CLEAR_EXPOSURE = 1.06f;
    public static float GLASS_CLEAR_SATURATION = 1.22f;
    /** Brightness of the rim sheen on a clear lens; 0 disables it. */
    public static float GLASS_CLEAR_SHEEN = 0.55f;

    /** Highlights drawn along the border of every frosted pane. */
    public static int GLASS_RIM_TOP = 0x80FFFFFF;
    public static int GLASS_RIM_MID = 0x12FFFFFF;
    public static int GLASS_RIM_BOTTOM = 0x2EFFFFFF;

    /** Width of the refracting bezel of a clear lens, in dp. */
    public static final int GLASS_BEZEL_DP = 18;
    /** How strongly the bezel pulls the backdrop, 0..1. */
    public static final float GLASS_REFRACT = 0.90f;
    /** Corner radius for the small rim stroke. */
    public static final int GLASS_RIM_DP = 1;

    // ---- liquid press (clear lenses) ----

    /** How long the lens takes to reach full press. */
    public static final long LIQUID_IN_MS = 140L;
    /** How long it takes to settle after release. */
    public static final long LIQUID_OUT_MS = 260L;
    /** How long the ripple from one press / release lasts. */
    public static final long LIQUID_WOBBLE_MS = 520L;
    /** How far the ripple phase sweeps during that run (radians, about 2 turns). */
    public static final float LIQUID_WOBBLE_SWEEP = 12.6f;
    /** RGB split of the liquid lens; bigger, more colour fringe at the bend. */
    public static final float LIQUID_ABERRATION = 0.06f;
    /** Squash applied to the button while held; release springs back to 1. */
    public static final float LIQUID_PRESS_SCALE = 0.95f;

    // ---- glassmorphism ----

    /**
     * Real frosted glass, as opposed to the flat translucent panel this used to
     * be.
     *
     * A glass card is three things together: a fill transparent enough to let
     * the background through, a light one pixel edge standing in for the
     * highlight a real pane catches, and a blur of whatever sits behind it.
     * The first two only look right with the third; without the blur the card
     * reads as a plain coloured rectangle, which is exactly what the old
     * SURFACE value produced.
     */
    public static final int GLASS_FILL = 0x1F8FFFE0;
    /** Toward white, not toward the accent: glass edges bend light neutrally. */
    public static final int GLASS_STROKE = 0x4DFFFFFF;
    public static final int GLASS_STROKE_WIDTH = 1;

    /**
     * Softness of the frosted backdrop: 0 crisp, 1 medium, 2 very soft.
     * The scale each level stands for lives in Backdrop.
     */
    public static final int GLASS_BLUR_DEFAULT = 1;

    /**
     * Corner radius for cards and the buttons sitting on them.
     *
     * The cyber look wants hard edges: a fat radius reads as friendly and soft,
     * which fights the terminal aesthetic. The other styles keep the rounder
     * shape. This is a method rather than a constant because the value now
     * depends on the active style, and every call site already reads it late
     * enough that a plain field would go stale.
     */
    public static int cornerCard() {
        return STYLE == STYLE_CYBER ? 4 : 25;
    }
    /** Corner radius for text fields; sharpened along with the cards. */
    public static int cornerField() {
        return STYLE == STYLE_CYBER ? 2 : 10;
    }
    /** Border width for panels and buttons, before the style is considered. */
    public static final int STROKE_WIDTH = 2;

    /**
     * Border width in force for the active style.
     *
     * The minimal look drops borders entirely. A hairline outline around every
     * panel and button is the opposite of minimal: it adds an edge to look at
     * without carrying any information, and it reads as decoration rather than
     * structure.
     */
    public static int strokeWidth() {
        return STYLE == STYLE_MINIMAL ? 0 : STROKE_WIDTH;
    }

    // ---- tag chips ----

    /**
     * Tag pill colours.
     *
     * The tag used to be an unadorned line of text, which read as stray body
     * copy rather than as a label, and gave no hint that it could be tapped to
     * narrow the list. A filled pill with a border marks it as an object.
     */
    public static int TAG_FILL = 0x2E00FF88;
    /** Active filter pill: brighter fill, solid border. */
    public static int TAG_FILL_ACTIVE = 0x6600FF88;
    /** Border of an inactive pill. */
    public static int TAG_STROKE = 0x5510C060;
    public static final int RADIUS_CHIP = 999;
    public static final int CHIP_PAD_H = 12;
    public static final int CHIP_PAD_V = 5;
    public static final int CHIP_GAP = 6;

    /**
     * How many tags the record filter bar shows before it stops.
     *
     * The bar scrolls, so the cap is not about fitting the row. It is about
     * keeping the strip scannable: past roughly a dozen pills the eye stops
     * reading it and starts hunting, at which point the search box is the
     * better tool. Tags beyond the cap are still reachable by tapping the tag
     * on a record that carries it.
     */
    public static final int MAX_TAG_CHIPS = 12;

    /** Suggestions offered under the tag field when saving or editing. */
    public static final int MAX_TAG_SUGGESTIONS = 8;

    // ---- text ----

    public static int TEXT_PRIMARY = 0xFFD0FFD0;
    public static int TEXT_SECONDARY = 0x88A0FFA0;
    public static int TEXT_ACCENT = 0xFF00FF88;
    public static int TEXT_DANGER = 0xFFFFA0A0;
    public static int TEXT_MUTED = 0xFF6A8A7A;

    public static final float SIZE_TITLE = 17f;
    public static final float SIZE_BODY = 14f;
    public static final float SIZE_SMALL = 12f;
    public static final float SIZE_TINY = 11f;
    public static final float SIZE_PASSWORD = 32f;

    /**
     * Height reserved for the generated password. Fixed on purpose: the block
     * used to grow with the text, so a long password pushed every control below
     * it down and the whole page jumped on each regeneration. Sized for two
     * lines, which covers the default 16 characters at full size.
     */
    public static final int PASSWORD_BOX_DP = 108;

    /** Smallest size the password shrinks to before it starts truncating. */
    public static final float SIZE_PASSWORD_MIN = 17f;

    /** Longest password shown at full size before the type shrinks. */
    public static final int PASSWORD_FULL_FIT = 18;

    // ---- controls ----

    public static int BUTTON_BG = 0xFF1A3A2A;
    /** Minimal style: a flat grey panel instead of a tinted one. */
    public static final int BUTTON_BG_MINIMAL = 0xFF1C2027;
    public static int BUTTON_BG_DANGER = 0xFF3A1A1A;
    public static int BUTTON_PRIMARY = 0xFF1A5A3A;

    // ---- animation ----

    /** Press-in scale factor. */
    public static final float PRESS_IN = 0.92f;
    /** Overshoot scale after release. */
    public static final float RELEASE_OUT = 1.04f;
    public static final long PRESS_IN_MS = 120L;
    public static final long RELEASE_OUT_MS = 200L;
    public static final float PRESS_TENSION = 3.0f;
    public static final float RELEASE_TENSION = 2.0f;

    /** Delay between characters in the typing animation. */
    public static final long TYPING_STEP_MS = 35L;
    /** Scale pulse applied to each newly typed character. */
    public static final float TYPING_PULSE = 1.03f;
    public static final long TYPING_PULSE_MS = 60L;

    /** Debounce before running a search. */
    public static final long SEARCH_DEBOUNCE_MS = 220L;

    /** Delay before a periodic derivation is started, per keystroke. */
    public static final long GENERATE_DEBOUNCE_MS = 350L;

    // ---- layout scale ----

    /**
     * The four spacing steps everything is built from.
     *
     * Before this the file used seventeen distinct dp values (4, 6, 7, 8, 9,
     * 10, 11, 12, 14, 18, 20 ...) with no rule behind any of them. The damage
     * was not the count but the collisions: stacked cards elsewhere used 12 and
     * record cards used 14, so the same kind of thing sat at two different
     * indents on two screens. Restricting the vocabulary makes alignment a
     * property of the scale instead of something to remember at each call site.
     */
    public static final int SPACE_XS = 4;
    public static final int SPACE_S = 8;
    public static final int SPACE_M = 12;
    public static final int SPACE_L = 16;

    /**
     * Horizontal margin of the scrolling content from the screen edge.
     *
     * Paired with PAD_CARD / PAD_FIELD: text inside a card and text inside an
     * input both land at PAD_SCREEN + PAD_CARD, so the page has one left edge
     * instead of the two it had when cards used 14 and fields used 12.
     */
    public static final int PAD_SCREEN_H = 14;
    public static final int PAD_SCREEN_TOP = 10;
    public static final int PAD_SCREEN_BOTTOM = 24;

    /** Inside a card. Equal to PAD_FIELD on purpose: see PAD_SCREEN_H. */
    public static final int PAD_CARD_H = 14;
    public static final int PAD_CARD_V = 12;

    /** Inside an input field. Equal to PAD_CARD_H on purpose. */
    public static final int PAD_FIELD_H = 14;
    public static final int PAD_FIELD_V = 11;

    /**
     * Wrap on a wide screen.
     *
     * A phone never hits this. A tablet or an unfolded foldable would otherwise
     * stretch a line of body text across 900dp, which is past the point where
     * the eye can track from the end of one line to the start of the next.
     */
    public static final int MAX_CONTENT_WIDTH_DP = 560;

    /** Ceiling for the password box once the system font scale is applied. */
    public static final int PASSWORD_BOX_MAX_DP = 220;

    /**
     * Gap between side by side controls.
     *
     * Equal weight buttons otherwise expand to touch each other, so the glass
     * cards merge into one slab of border and the row stops reading as separate
     * targets. Applied as a half gap on every child so the outer edges stay
     * flush with the content margins.
     */
    public static final int SPACE_INLINE = 10;

    /** Vertical gap between stacked controls. */
    public static final int SPACE_BLOCK = 10;

    /** Shown while the periodic derivation runs off the main thread. */
    public static final String GENERATING_LABEL = "生成中";

    public static int dp(android.content.Context ctx, float value) {
        return (int) (value * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }
}
