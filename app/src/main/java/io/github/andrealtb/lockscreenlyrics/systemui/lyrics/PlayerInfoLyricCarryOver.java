package io.github.andrealtb.lockscreenlyrics.systemui.lyrics;

import java.util.Objects;

/**
 * Decides when SystemUI's own lyric data may survive a player-info media reload.
 *
 * <p>C17 {@code LegacyMediaDataManagerImpl.loadPlayerMediaDataInBg} rebuilds a player's
 * {@code MediaData} from the OPlus player-info source with a fresh {@code OplusMediaDataEx}, whose
 * {@code OplusMediaLyricData} is the empty default, and never loads lyrics. It is reported to
 * {@code onMediaDataLoaded} with this reason. A lyric is only attached again on the next metadata
 * change, so a seek that triggers this reload drops the lock-screen lyric until the player
 * republishes metadata (seen with KuWo: the immersive card falls back to album mode until
 * pause/resume).
 *
 * <p>The existing lyric data is kept only for the same track: same package, no duration change over
 * {@link #MAX_DURATION_DELTA_MS}, and the same media ID when both carry one, else the same title
 * and artist. Nothing is carried onto a different track, and an incoming lyric is never replaced.
 */
public final class PlayerInfoLyricCarryOver {
    /** {@code onMediaDataLoaded} reason that {@code loadPlayerMediaDataInBg} passes. */
    public static final String PLAYER_INFO_RELOAD_REASON = "loadPlayerMediaDataInBg";
    static final long MAX_DURATION_DELTA_MS = 3_000L;

    /** What the decision reads from one {@code MediaData}. */
    public static final class Snapshot {
        final String packageName;
        final String title;
        final String artist;
        final String mediaId;
        final long durationMs;
        final int lyricLineCount;
        final boolean hasOriginalLyric;

        public Snapshot(
                String packageName,
                String title,
                String artist,
                String mediaId,
                long durationMs,
                int lyricLineCount,
                boolean hasOriginalLyric) {
            this.packageName = packageName;
            this.title = title;
            this.artist = artist;
            this.mediaId = mediaId;
            this.durationMs = durationMs;
            this.lyricLineCount = lyricLineCount;
            this.hasOriginalLyric = hasOriginalLyric;
        }
    }

    /** Why the existing lyric is the same track's, for the log. */
    public enum Basis {
        MEDIA_ID,
        TITLE_ARTIST
    }

    private PlayerInfoLyricCarryOver() {
    }

    public static boolean isPlayerInfoReload(Object reason) {
        return PLAYER_INFO_RELOAD_REASON.equals(reason);
    }

    /**
     * The basis on which {@code existing}'s lyric data may be kept for {@code incoming}, or
     * {@code null} when it must not be.
     */
    public static Basis carryOverBasis(Snapshot incoming, Snapshot existing) {
        if (incoming == null || existing == null) {
            return null;
        }
        if (incoming.lyricLineCount > 0 || incoming.hasOriginalLyric) {
            return null;
        }
        if (existing.lyricLineCount <= 0) {
            return null;
        }
        if (isEmpty(incoming.packageName) || !incoming.packageName.equals(existing.packageName)) {
            return null;
        }
        if (incoming.durationMs > 0L
                && existing.durationMs > 0L
                && Math.abs(incoming.durationMs - existing.durationMs) > MAX_DURATION_DELTA_MS) {
            return null;
        }
        if (!isEmpty(incoming.mediaId) && !isEmpty(existing.mediaId)) {
            return incoming.mediaId.equals(existing.mediaId) ? Basis.MEDIA_ID : null;
        }
        if (isEmpty(incoming.title)
                || !incoming.title.equals(existing.title)
                || !Objects.equals(emptyToNull(incoming.artist), emptyToNull(existing.artist))) {
            return null;
        }
        return Basis.TITLE_ARTIST;
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    private static String emptyToNull(String value) {
        return isEmpty(value) ? null : value;
    }
}
