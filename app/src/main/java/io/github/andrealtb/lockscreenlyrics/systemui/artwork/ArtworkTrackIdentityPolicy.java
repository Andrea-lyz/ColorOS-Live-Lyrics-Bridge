package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import io.github.andrealtb.lockscreenlyrics.TrackIdentity;

/** Conservative identity observations, scoped by the registry's exact session epoch. */
public final class ArtworkTrackIdentityPolicy {
    public record Metadata(String mediaId, String title, String artist, String album, long durationMs,
            String displayTitle, String displayArtist) {
        public Metadata(String mediaId, String title, String artist, String album, long durationMs) {
            this(mediaId, title, artist, album, durationMs, "", "");
        }
        public Metadata {
            mediaId = ArtworkCardIdentity.clean(mediaId);
            title = ArtworkCardIdentity.clean(title);
            artist = ArtworkCardIdentity.clean(artist);
            album = ArtworkCardIdentity.clean(album);
            durationMs = Math.max(0, durationMs);
            displayTitle = ArtworkCardIdentity.clean(displayTitle);
            displayArtist = ArtworkCardIdentity.clean(displayArtist);
        }
    }
    public record Update(long generation, long revision, boolean ready, boolean changed) {}

    /**
     * Song generations shared by every host bound to one session. A host's own counter starts with the
     * host, so a card that lived through earlier songs and a freshly attached large cover would number
     * the same song differently. Hosts only accept the session's current metadata, so the latest
     * accepted song is the session's song.
     */
    public static final class SessionSongs {
        private String key;
        private long generation;

        public long generation(Metadata accepted) {
            String next = songKey(accepted);
            if (!next.equals(key)) { key = next; generation++; }
            return generation;
        }
    }

    /** The identity observe() treats as one song: the stable ID, or title and artist without one. */
    static String songKey(Metadata metadata) {
        return metadata.mediaId().isEmpty() ? "fallback\n" + metadata.title() + "\n" + metadata.artist()
                : "id\n" + metadata.mediaId();
    }
    private Metadata accepted;
    private Metadata candidate;
    private long candidateSince;
    private long generation;
    private long revision;
    private boolean ready;
    private final boolean allowStableFallback;
    private record SourceSong(String title, String artist, long durationMs) {
        boolean matches(Metadata metadata) {
            return metadata != null && title.equals(metadata.title()) && artist.equals(metadata.artist())
                    && durationMs > 0 && metadata.durationMs() > 0 && Math.abs(durationMs - metadata.durationMs()) <= 3000;
        }
    }
    private SourceSong sourceSong;
    private SourceSong replacementSource;
    private Metadata freshCandidate;

    public ArtworkTrackIdentityPolicy() { this(false); }

    /** Only a separately verified stable metadata origin may enable fallback observations. */
    public ArtworkTrackIdentityPolicy(boolean allowStableFallback) {
        this.allowStableFallback = allowStableFallback;
    }

    public boolean stableFallbackAllowed() { return allowStableFallback; }

    /** Called only after unique, same-session association, before checking the card/controller agreement. */
    public boolean observeSource(String title, String artist, long durationMs) {
        SourceSong next = new SourceSong(ArtworkCardIdentity.clean(title), ArtworkCardIdentity.clean(artist), durationMs);
        if (next.title().isEmpty() || next.artist().isEmpty() || durationMs <= 0) {
            sourceSong = null; replacementSource = null; freshCandidate = null;
            return false;
        }
        boolean changed = sourceSong != null && (!sourceSong.title().equals(next.title()) || !sourceSong.artist().equals(next.artist()));
        boolean anchored = accepted != null && accepted.mediaId().isEmpty()
                && (sourceSong != null && sourceSong.matches(accepted) || sourceSong != null && sourceSong.equals(replacementSource));
        if (changed) {
            replacementSource = anchored && !next.matches(accepted) ? next : null;
            freshCandidate = null;
            candidate = null;
        } else if (replacementSource != null && replacementSource.equals(sourceSong) && !next.equals(sourceSong)) {
            replacementSource = next;
            freshCandidate = null;
        }
        sourceSong = next;
        return changed && replacementSource != null;
    }

    /** A timed off-main controller read must independently confirm the exact pending snapshot. */
    public void confirmFreshMetadata(Metadata metadata, long now) {
        if (metadata != null && metadata.equals(candidate) && sourceReplacement(metadata)
                && now >= candidateSince && now - candidateSince >= 500) freshCandidate = metadata;
    }

    public Update observe(ArtworkCardIdentity card, Metadata metadata, long now) {
        if (metadataDrift(card, metadata)) return new Update(generation, revision, true, false);
        if (card == null || metadata == null || !card.complete()
                || !card.title().equals(metadata.title()) || !card.artist().equals(metadata.artist())) {
            return invalidate();
        }
        if (metadata.mediaId().isEmpty()) {
            if (!allowStableFallback) return invalidate();
            if (accepted != null && !accepted.mediaId().isEmpty()) return invalidate();
            if (displayConflict(metadata) || ambiguousFallbackTitle(metadata) && !sourceReplacement(metadata)) return invalidate();
            // No ID: require two separately timed, identical full observations with a known duration.
            if (metadata.durationMs() == 0) return invalidate();
            if (!metadata.equals(candidate)) {
                candidate = metadata;
                candidateSince = now;
                freshCandidate = null;
                return invalidateReadyOnly();
            }
            if (now < candidateSince || now - candidateSince < 500) return invalidateReadyOnly();
            if (ambiguousFallbackTitle(metadata) && !metadata.equals(freshCandidate)) return invalidateReadyOnly();
        } else {
            candidate = null;
        }
        boolean sameSong = accepted != null && (metadata.mediaId().isEmpty()
                ? accepted.mediaId().isEmpty() && accepted.title().equals(metadata.title())
                    && accepted.artist().equals(metadata.artist())
                : metadata.mediaId().equals(accepted.mediaId()));
        // A stable ID with a different title/artist is torn or projected metadata, unless the
        // previously accepted snapshot had latched onto a live-lyric drift of this real track.
        boolean selfHealedFromLyricDrift = sameSong
                && (!accepted.title().equals(metadata.title())
                || !accepted.artist().equals(metadata.artist()))
                && isMetadataLyricDrift(metadata, accepted);
        if (sameSong && !selfHealedFromLyricDrift && (!accepted.title().equals(metadata.title())
                || !accepted.artist().equals(metadata.artist()))) return invalidate();
        boolean changed = !ready || !metadata.equals(accepted);
        if (!sameSong) generation++;
        if (changed) revision++;
        accepted = metadata;
        replacementSource = null;
        freshCandidate = null;
        ready = true;
        return new Update(generation, revision, true, changed);
    }

    /**
     * The accepted song is still on the card while the controller's text drifts for the same stable ID and
     * duration. Device log (NetEase, C17): metadata updates every few seconds carried other title/artist
     * text for the playing song (sourceDuration == metadataDuration, media ID unchanged) and each one
     * stopped a playing motion cover until the host view was recreated. Nothing is updated from the
     * drifted text: the accepted identity, generation and revision stay as they are.
     *
     * <p>Also protects players (with or without a media ID) when controller metadata, card text,
     * or both carry an explicit Bluetooth/car live-lyric or blank-title mutation of the accepted
     * song.
     */
    private boolean metadataDrift(ArtworkCardIdentity card, Metadata metadata) {
        return idTextDrift(card, metadata) || liveLyricDrift(card, metadata);
    }

    private boolean durationAnchored(Metadata metadata) {
        return ready && accepted != null && metadata != null
                && accepted.durationMs() > 0 && metadata.durationMs() > 0
                && Math.abs(accepted.durationMs() - metadata.durationMs()) <= 3000;
    }

    /** The 5.1.2 path: same stable ID and duration, the card still shows the accepted song. */
    private boolean idTextDrift(ArtworkCardIdentity card, Metadata metadata) {
        return durationAnchored(metadata) && card != null && card.complete()
                && !accepted.mediaId().isEmpty() && accepted.mediaId().equals(metadata.mediaId())
                && card.title().equals(accepted.title()) && card.artist().equals(accepted.artist())
                && (!metadata.title().equals(accepted.title())
                || !metadata.artist().equals(accepted.artist()));
    }

    /** Card text, controller text or both carry a live-lyric or blank-title form of the song. */
    private boolean liveLyricDrift(ArtworkCardIdentity card, Metadata metadata) {
        if (!durationAnchored(metadata) || card == null) {
            return false;
        }
        boolean cardMatchesAccepted = card.complete()
                && card.title().equals(accepted.title())
                && card.artist().equals(accepted.artist());
        boolean metadataMatchesAccepted = metadata.title().equals(accepted.title())
                && metadata.artist().equals(accepted.artist());
        boolean idCompatible = accepted.mediaId().isEmpty()
                || metadata.mediaId().isEmpty()
                || accepted.mediaId().equals(metadata.mediaId());
        if (!idCompatible || (cardMatchesAccepted && metadataMatchesAccepted)) {
            return false;
        }
        boolean cardOk = cardMatchesAccepted
                || isCardLyricDrift(accepted, card.title(), card.artist());
        boolean metadataOk = metadataMatchesAccepted || isMetadataLyricDrift(accepted, metadata);
        return cardOk && metadataOk;
    }

    /**
     * Card text has no album. A weak form (artist carrying only the title) is accepted here
     * because {@link #liveLyricDrift} also requires the controller metadata to agree.
     */
    private static boolean isCardLyricDrift(Metadata canonical, String title, String artist) {
        return canonical != null
                && (TrackIdentity.isLiveLyricInTitleIdentity(
                        canonical.title(), canonical.artist(), title, artist)
                || TrackIdentity.isBlankTitleSameTrackMutation(
                        canonical.title(), canonical.artist(), title, artist)
                || TrackIdentity.isWeakLiveLyricInTitleIdentity(
                        canonical.title(), canonical.artist(), title, artist));
    }

    /**
     * Controller metadata in a live-lyric form of {@code canonical}. The weak form also matches
     * the next track by an artist named like the previous title ("Queen" then a Queen song), so
     * it additionally needs the same non-empty album or the same non-empty host media ID.
     */
    private static boolean isMetadataLyricDrift(Metadata canonical, Metadata metadata) {
        if (canonical == null || metadata == null) {
            return false;
        }
        String title = metadata.title();
        String artist = metadata.artist();
        if (TrackIdentity.isLiveLyricInTitleIdentity(canonical.title(), canonical.artist(), title, artist)
                || TrackIdentity.isBlankTitleSameTrackMutation(
                        canonical.title(), canonical.artist(), title, artist)) {
            return true;
        }
        boolean sameAlbum = !canonical.album().isEmpty() && canonical.album().equals(metadata.album());
        boolean sameMediaId = !canonical.mediaId().isEmpty() && canonical.mediaId().equals(metadata.mediaId());
        return (sameAlbum || sameMediaId)
                && TrackIdentity.isWeakLiveLyricInTitleIdentity(
                        canonical.title(), canonical.artist(), title, artist);
    }

    public Update invalidate() {
        candidate = null;
        freshCandidate = null;
        return invalidateReadyOnly();
    }

    private Update invalidateReadyOnly() {
        boolean changed = ready;
        if (changed) revision++;
        ready = false;
        return new Update(generation, revision, false, changed);
    }

    public Metadata accepted() { return ready ? accepted : null; }

    /** Read-only explanation: does not observe, invalidate, advance a clock or change readiness. */
    public String diagnosticReason(ArtworkCardIdentity card, Metadata metadata, long now) {
        if (card == null || !card.complete()) return "card_incomplete";
        if (metadata == null) return "metadata_missing";
        if (idTextDrift(card, metadata)) return "metadata_text_drift_retained";
        if (liveLyricDrift(card, metadata)) return "live_lyric_drift_retained";
        if (!card.title().equals(metadata.title())) return "card_title_mismatch";
        if (!card.artist().equals(metadata.artist())) return "card_artist_mismatch";
        if (metadata.mediaId().isEmpty()) {
            if (!allowStableFallback) return "media_id_missing_fallback_disabled";
            if (accepted != null && !accepted.mediaId().isEmpty()) return "media_id_temporarily_missing";
            if (displayConflict(metadata)) return "display_metadata_conflict";
            if (ambiguousFallbackTitle(metadata) && !sourceReplacement(metadata)) return "fallback_title_change_ambiguous";
            if (metadata.durationMs() == 0) return "fallback_duration_missing";
            if (!metadata.equals(candidate)) return "fallback_candidate_changed";
            if (now < candidateSince || now - candidateSince < 500) return "fallback_stabilizing";
            if (ambiguousFallbackTitle(metadata) && !metadata.equals(freshCandidate)) return "fallback_source_recheck_required";
        }
        if (accepted != null && !metadata.mediaId().isEmpty() && metadata.mediaId().equals(accepted.mediaId())
                && (!metadata.title().equals(accepted.title()) || !metadata.artist().equals(accepted.artist()))
                && !isMetadataLyricDrift(metadata, accepted)) {
            return "same_id_text_changed";
        }
        return "identity_consistent";
    }

    private static boolean displayConflict(Metadata metadata) {
        return (!metadata.displayTitle().isEmpty() && !metadata.displayTitle().equals(metadata.title()))
                || (!metadata.displayArtist().isEmpty() && !metadata.displayArtist().equals(metadata.artist()));
    }

    private boolean ambiguousFallbackTitle(Metadata metadata) {
        return accepted != null && accepted.mediaId().isEmpty() && metadata.mediaId().isEmpty()
                && !accepted.title().equals(metadata.title()) && accepted.artist().equals(metadata.artist())
                && Math.abs(accepted.durationMs() - metadata.durationMs()) <= 3000;
    }

    private boolean sourceReplacement(Metadata metadata) {
        return allowStableFallback && replacementSource != null && replacementSource.equals(sourceSong)
                && replacementSource.matches(metadata) && !metadata.album().isEmpty() && !displayConflict(metadata);
    }
}
