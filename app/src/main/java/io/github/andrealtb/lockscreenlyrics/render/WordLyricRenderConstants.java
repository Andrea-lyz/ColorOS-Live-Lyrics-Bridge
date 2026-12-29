package io.github.andrealtb.lockscreenlyrics.render;

/**
 * Shared render constants consumed by {@link WordLine}, {@link WordLyricModel},
 * and {@link OfficialLyricTextRenderer}. They used to live as private static
 * finals on {@code LockscreenLyricsModule} but were promoted here in step 3.1 of
 * the LockscreenLyricsModule split. Keep values identical to the original
 * literals so the AOD baseline (180 ms suppression, 0.9 inactive row scale)
 * is preserved.
 */
public final class WordLyricRenderConstants {

    private WordLyricRenderConstants() {
    }

    /**
     * Upper bound for one lyric row: 1600 code points plus normalization spaces and surrogate
     * pairs. Credits and spoken interludes run past 240 characters, and a row over the bound is
     * drawn blank, so the bound only guards against text that is not a lyric at all.
     */
    public static final int LYRIC_ROW_LENGTH_LIMIT = 4800;

    public static final float OFFICIAL_LYRIC_INACTIVE_ROW_SCALE = 0.9f;

    public static final boolean OFFICIAL_SLOT_ALIAS_REUSE_ENABLED = true;

    /**
     * Easing of a lyric line change, shared by the vendor scroll and scale / colour animators
     * (see LineChangeEasing) and the Bridge row opacity transition. Compared with the vendor
     * (0.3, 0, 0.1, 1) it spreads the travel across the duration and lands gradually instead
     * of covering most of it early and braking. Device-tuned comfort value.
     */
    public static final float LINE_CHANGE_EASE_X1 = 0.4f;

    public static final float LINE_CHANGE_EASE_Y1 = 0f;

    public static final float LINE_CHANGE_EASE_X2 = 0.5f;

    public static final float LINE_CHANGE_EASE_Y2 = 1f;

    /**
     * Easing of the row leaving focus (shrinking back to the inactive scale). It starts later
     * and peaks later than the row growing into focus, so the two rows never change size at
     * full speed in opposite directions at the same moment.
     */
    public static final float LINE_CHANGE_OUTGOING_EASE_X1 = 0.6f;

    public static final float LINE_CHANGE_OUTGOING_EASE_Y1 = 0f;

    public static final float LINE_CHANGE_OUTGOING_EASE_X2 = 0.45f;

    public static final float LINE_CHANGE_OUTGOING_EASE_Y2 = 1f;

    public static final float OFFICIAL_LYRIC_ROW_EASE_X1 = LINE_CHANGE_EASE_X1;

    public static final float OFFICIAL_LYRIC_ROW_EASE_Y1 = LINE_CHANGE_EASE_Y1;

    public static final float OFFICIAL_LYRIC_ROW_EASE_X2 = LINE_CHANGE_EASE_X2;

    public static final float OFFICIAL_LYRIC_ROW_EASE_Y2 = LINE_CHANGE_EASE_Y2;

    public static final float LYRIC_SLOT_HEIGHT_DP = 80f;

    public static final float LYRIC_SLOT_MIN_HEIGHT_DP = 56f;

    public static final float LYRIC_SLOT_VERTICAL_PADDING_DP = 12f;

    public static final float LYRIC_SLOT_BOTTOM_SAFETY_DP = 1f;

    public static final float OFFICIAL_LYRIC_ACTIVE_ROW_SCALE = 1.0f;

    /**
     * Duration written to the vendor LyricsRecyclerView for a line change. The vendor reads it
     * on every change and uses it for both the scroll and the row scale / colour animators, so
     * the two stay in step. Its own default is 300 ms, which reads as abrupt at large font
     * sizes; this is a device-tuned comfort value, not a platform constant.
     */
    public static final long OFFICIAL_LYRIC_LINE_CHANGE_MS = 460L;

    /** Opacity / blur transition of a row; runs on the same clock as the vendor line change. */
    public static final long OFFICIAL_LYRIC_ROW_SCALE_ANIMATION_MS = OFFICIAL_LYRIC_LINE_CHANGE_MS;

    /**
     * Share of the line change in which the row becoming active reaches full sharpness. The
     * row being read must be a stable, sharp target well before it stops growing; a row that
     * stays soft while it zooms keeps the eye refocusing.
     */
    public static final float OFFICIAL_LYRIC_ROW_SHARPEN_FRACTION = 0.45f;

    /**
     * How far unsung characters rest below the baseline, as a fraction of the
     * text size. Salt Player's {@code floatUpPercentage} default.
     */
    public static final float CHAR_LIFT_MAX_FACTOR = 0.10f;

    /**
     * Width of the raised-cosine transition window as a fraction of the text
     * size, so the wave touches the character being sung plus one or two on
     * each side. Salt Player uses exactly 3.0.
     */
    public static final float CHAR_LIFT_WAVE_WIDTH_FACTOR = 3.0f;

    /**
     * How long the wave takes to run off the end of the text once the last word
     * is revealed. Without it the front parks at the end of the line with the
     * final characters still inside the transition window, leaving them
     * permanently short of the baseline.
     */
    public static final long CHAR_LIFT_FINISH_MS = 240L;

    /** Clearance kept between sunk glyphs and whatever sits below them. */
    public static final float CHAR_LIFT_MIN_CLEARANCE_DP = 1f;

    /**
     * Tiny canvas rotation applied while a grapheme is mid-transition. Skia
     * snaps the baseline of axis-aligned text to whole device pixels (only x is
     * sub-pixel positioned), so a slow rise over ~10 physical pixels during a
     * held note advances in visible one-pixel steps. A non-axis-aligned matrix
     * switches glyph positioning to sub-pixel on both axes. At this angle a
     * 100px glyph is displaced by under 0.04px, far below visibility.
     */
    public static final float CHAR_LIFT_SUBPIXEL_TILT_DEGREES = 0.02f;
}
