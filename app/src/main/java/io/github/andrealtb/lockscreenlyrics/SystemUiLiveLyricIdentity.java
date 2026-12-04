package io.github.andrealtb.lockscreenlyrics;

import android.os.SystemClock;

import io.github.andrealtb.lockscreenlyrics.diagnostics.BridgeDebugArea;
import io.github.andrealtb.lockscreenlyrics.diagnostics.BridgeEvents;
import io.github.andrealtb.lockscreenlyrics.diagnostics.SensitiveFieldRedactor;
import io.github.andrealtb.lockscreenlyrics.diagnostics.StructuredBridgeLog;

/**
 * SystemUI-side handling of live-lyric-in-title metadata (Bluetooth/car/status-bar lyrics put the
 * current line into the title). Holds the host media ID and duration of the last metadata load as
 * hard identity anchors and resolves which track an incoming title stands for. The text rules
 * live in {@link LyricInfoTrackMatcher}.
 */
final class SystemUiLiveLyricIdentity {
    private static final long LOG_INTERVAL_MS = 1_500L;

    /** The title/artist a metadata load stands for, and why. */
    static final class Resolution {
        final LyricInfoTrackMatcher.LiveLyricIdentity basis;
        final String title;
        final String artist;

        Resolution(LyricInfoTrackMatcher.LiveLyricIdentity basis, String title, String artist) {
            this.basis = basis;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
        }
    }

    // SystemUI media id for the current track. Seedling exposes only title/artist, so this is
    // the strong identity used to reject a same-name cover captured for another track.
    private volatile String mediaId = "";
    private volatile long durationMs;
    private volatile long lastLogAt;

    String mediaId() {
        return mediaId;
    }

    void clear() {
        mediaId = "";
        durationMs = 0L;
    }

    /**
     * Records the anchors of a SystemUI metadata load and resolves its identity. A live-lyric
     * reading is vetoed when the media ID or the duration says this is another track.
     *
     * @param boundPayload    the payload bound to {@code stableTitle}/{@code stableArtist}
     * @param incomingPayload the payload carried by this metadata, or {@code null}
     */
    Resolution resolveLoad(
            String incomingMediaId,
            long incomingDurationMs,
            LyricInfoContract.Payload boundPayload,
            LyricInfoContract.Payload incomingPayload,
            String stableTitle,
            String stableArtist,
            String title,
            String artist) {
        String previousMediaId = mediaId;
        long previousDurationMs = durationMs;
        mediaId = incomingMediaId == null ? "" : incomingMediaId;
        durationMs = Math.max(0L, incomingDurationMs);
        LyricInfoTrackMatcher.LiveLyricIdentity basis = LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                boundPayload, incomingPayload, stableTitle, stableArtist, title, artist);
        if (basis != LyricInfoTrackMatcher.LiveLyricIdentity.NONE
                && LyricInfoTrackMatcher.hasHardIdentityChange(
                        previousMediaId, previousDurationMs, mediaId, durationMs)) {
            log("load", basis, true, title, artist);
            basis = LyricInfoTrackMatcher.LiveLyricIdentity.NONE;
        }
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK) {
            log("load", basis, false, stableTitle, stableArtist);
            return new Resolution(basis, stableTitle, stableArtist);
        }
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.PAYLOAD_TRACK) {
            LyricInfoContract.Payload named = incomingPayload != null ? incomingPayload : boundPayload;
            log("load", basis, false, named.songName, named.artist);
            return new Resolution(basis, named.songName, named.artist);
        }
        return new Resolution(basis, title, artist);
    }

    /**
     * Seedling carries no media ID or duration. The metadata load vets those anchors and moves the
     * stable identity to a genuinely new track, so only the text evidence is checked here.
     */
    boolean isSeedlingLiveLyric(
            LyricInfoContract.Payload boundPayload,
            String stableTitle,
            String stableArtist,
            String songName,
            String artistName) {
        LyricInfoTrackMatcher.LiveLyricIdentity basis = LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                boundPayload, null, stableTitle, stableArtist, songName, artistName);
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.NONE) {
            return false;
        }
        log("seedling", basis, false, stableTitle, stableArtist);
        return true;
    }

    /** Device evidence for this path; throttled, with the track identity hashed only. */
    private void log(
            String source,
            LyricInfoTrackMatcher.LiveLyricIdentity basis,
            boolean vetoed,
            String title,
            String artist) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastLogAt < LOG_INTERVAL_MS) {
            return;
        }
        lastLogAt = now;
        StructuredBridgeLog.info(BridgeDebugArea.MEDIA, BridgeEvents.SESSION_REDUCED,
                (vetoed
                        ? "Rejected live-lyric title reading after media id/duration change"
                        : "Kept track identity for live-lyric title")
                        + " | source=" + source
                        + ", basis=" + basis
                        + ", track=" + SensitiveFieldRedactor.trackHash(
                                TrackIdentity.buildKey(title, artist)));
    }
}
