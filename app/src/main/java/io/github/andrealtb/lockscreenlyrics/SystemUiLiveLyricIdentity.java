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

    // SystemUI media id, duration, and pre-cleanup bound payload for the current track.
    // Seedling exposes only title/artist, so media id/duration serve as strong anchors.
    private volatile String mediaId = "";
    private volatile long durationMs;
    private volatile LyricInfoContract.Payload boundOriginalPayload;
    private volatile long lastLogAt;

    String mediaId() {
        return mediaId;
    }

    long durationMs() {
        return durationMs;
    }

    void rememberBoundOriginalPayload(
            LyricInfoContract.Payload originalPayload,
            LyricInfoContract.Payload cleanedPayload) {
        boundOriginalPayload = originalPayload != null ? originalPayload : cleanedPayload;
    }

    void clearBoundOriginalPayload() {
        boundOriginalPayload = null;
    }

    LyricInfoContract.Payload matchingPayload(LyricInfoContract.Payload fallbackPayload) {
        LyricInfoContract.Payload original = boundOriginalPayload;
        return original != null ? original : fallbackPayload;
    }

    void clear() {
        mediaId = "";
        durationMs = 0L;
        boundOriginalPayload = null;
    }

    /**
     * Records the anchors of a SystemUI metadata load and resolves its identity. A live-lyric
     * reading relying on the previous track's identity is vetoed when the media ID or the duration
     * says this is another track.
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
        boolean hardIdentityChanged = LyricInfoTrackMatcher.hasHardIdentityChange(
                previousMediaId, previousDurationMs, mediaId, durationMs);
        boolean sameNonEmptyMediaId = !mediaId.isEmpty() && mediaId.equals(previousMediaId);
        boolean durationCompatible = previousDurationMs <= 0L
                || durationMs <= 0L
                || Math.abs(previousDurationMs - durationMs)
                        <= LyricInfoTrackMatcher.LIVE_LYRIC_DURATION_TOLERANCE_MS;
        LyricInfoTrackMatcher.LiveLyricIdentity basis = LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                boundPayload, incomingPayload, stableTitle, stableArtist, title, artist);
        boolean blankInterludePreserveAnchors = false;
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.NONE
                && TrackIdentity.isBlankDisplayText(title)
                && !TrackIdentity.isBlankDisplayText(stableTitle)
                && !hardIdentityChanged) {
            if (TrackIdentity.isBlankTitleSameTrackMutation(stableTitle, stableArtist, title, artist)) {
                basis = LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK;
            } else {
                blankInterludePreserveAnchors = true;
            }
        }
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.NONE
                && sameNonEmptyMediaId
                && durationCompatible
                && !TrackIdentity.isBlankDisplayText(stableTitle)
                && !TrackIdentity.isBlankDisplayText(title)
                && TrackIdentity.isWeakLiveLyricInTitleIdentity(
                        stableTitle, stableArtist, title, artist)) {
            basis = LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK;
        }
        boolean usesPreviousTrackAnchor =
                basis == LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK
                        || (basis == LyricInfoTrackMatcher.LiveLyricIdentity.PAYLOAD_TRACK
                        && incomingPayload == null);
        if (usesPreviousTrackAnchor && hardIdentityChanged) {
            log("load", basis, true, title, artist);
            basis = LyricInfoTrackMatcher.LiveLyricIdentity.NONE;
        }
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK) {
            if (mediaId.isEmpty() && !previousMediaId.isEmpty()) {
                mediaId = previousMediaId;
            }
            if (durationMs <= 0L && previousDurationMs > 0L) {
                durationMs = previousDurationMs;
            }
            log("load", basis, false, stableTitle, stableArtist);
            return new Resolution(basis, stableTitle, stableArtist);
        }
        if (basis == LyricInfoTrackMatcher.LiveLyricIdentity.PAYLOAD_TRACK) {
            LyricInfoContract.Payload named = incomingPayload != null ? incomingPayload : boundPayload;
            log("load", basis, false, named.songName, named.artist);
            return new Resolution(basis, named.songName, named.artist);
        }
        if (blankInterludePreserveAnchors) {
            if (mediaId.isEmpty() && !previousMediaId.isEmpty()) {
                mediaId = previousMediaId;
            }
            if (durationMs <= 0L && previousDurationMs > 0L) {
                durationMs = previousDurationMs;
            }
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
