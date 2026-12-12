package io.github.andrealtb.lockscreenlyrics.systemui.lyrics;

/**
 * SystemUI's own lyric data ({@code OplusMediaLyricData}) as returned by {@code loadLyricInBg}.
 *
 * <p>SystemUI keeps a track's lyric lines while new lyricInfo carries no lyric text. In C17,
 * {@code OplusMediaDataManagerExImpl.loadLyricInBg} returns the previous data unchanged when the
 * song info is unchanged and {@code lyric} is empty. {@code OplusMediaLyricData.updateIfNeed} also
 * keeps the old data whenever the new data's {@code oriLyric} is {@code null}. So a Provider's
 * confirmed "no lyric" removed the Bridge word model but left SystemUI's line list on screen.
 */
public final class SystemUiNativeLyricData {
    private SystemUiNativeLyricData() {
    }

    /**
     * Empties the lyric lines of {@code lyricData} for a track a Provider confirmed has no lyric.
     * An empty, non-null {@code oriLyric} parses to no lines, and {@code updateIfNeed} then takes
     * this data instead of keeping the old lines. Leaves anything without a
     * {@code setOriLyric(String)} method unchanged.
     *
     * @return {@code lyricData}, the object SystemUI goes on to use
     */
    public static Object clearLyricLines(Object lyricData) {
        if (lyricData == null) {
            return null;
        }
        try {
            lyricData.getClass().getMethod("setOriLyric", String.class).invoke(lyricData, "");
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Another SystemUI build: leave its lyric data as it is.
        }
        return lyricData;
    }
}
