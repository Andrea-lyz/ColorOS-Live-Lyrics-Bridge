package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import io.github.andrealtb.lockscreenlyrics.TrackIdentity;
import java.util.List;

/** Exact matching across the entire current active set, including duplicate IDs/users. */
public final class ArtworkSessionAssociation {
    public record Entry<T>(String playerId, String packageName, int userId, T token,
            String title, String artist, long durationMs, boolean active) {}

    private ArtworkSessionAssociation() {}

    public static <T> Entry<T> match(ArtworkCardIdentity card, List<Entry<T>> entries) {
        Entry<T> selected = matchSession(card, entries);
        return matchesSong(card, selected) ? selected : null;
    }

    public static <T> Entry<T> matchSession(ArtworkCardIdentity card, List<Entry<T>> entries) {
        if (card == null || card.playerId().isEmpty() || card.packageName().isEmpty()
                || entries == null || entries.size() > 32) return null;
        Entry<T> selected = null;
        for (Entry<T> entry : entries) {
            if (!entry.active() || !card.playerId().equals(entry.playerId())
                    || !card.packageName().equals(entry.packageName())) continue;
            // Even duplicate copies of the same token are ambiguous source data; never choose the first.
            if (selected != null) return null;
            selected = entry;
        }
        if (selected == null || selected.token() == null || selected.userId() < 0) return null;
        return selected;
    }

    public static boolean matchesSong(ArtworkCardIdentity card, Entry<?> entry) {
        return card != null && card.complete() && entry != null
                && card.title().equals(ArtworkCardIdentity.clean(entry.title()))
                && card.artist().equals(ArtworkCardIdentity.clean(entry.artist()));
    }

    /**
     * Checks whether incoming metadata represents a Bluetooth/car live-lyric or blank-title
     * mutation of {@code (canonicalTitle, canonicalArtist)} within matching duration tolerance.
     */
    public static boolean isLiveLyricDriftOfTrack(
            String canonicalTitle,
            String canonicalArtist,
            long canonicalDurationMs,
            String incomingTitle,
            String incomingArtist,
            long incomingDurationMs) {
        String cleanTitle = ArtworkCardIdentity.clean(canonicalTitle);
        String cleanArtist = ArtworkCardIdentity.clean(canonicalArtist);
        if (cleanTitle.isEmpty() || cleanArtist.isEmpty()) {
            return false;
        }
        if (canonicalDurationMs > 0 && (incomingDurationMs <= 0
                || Math.abs(canonicalDurationMs - incomingDurationMs) > 3000)) {
            return false;
        }
        return TrackIdentity.isLiveLyricInTitleIdentity(
                cleanTitle, cleanArtist, incomingTitle, incomingArtist)
                || TrackIdentity.isBlankTitleSameTrackMutation(
                cleanTitle, cleanArtist, incomingTitle, incomingArtist);
    }

    /**
     * Variant of {@link #matchesSong} for active bound hosts: retains association when either
     * Seedling {@code entry}, the host {@code card}, or both temporarily display a Bluetooth/car
     * live-lyric mutation of the same track.
     */
    public static boolean matchesOrLiveLyricDrift(
            ArtworkCardIdentity card,
            Entry<?> entry,
            ArtworkTrackIdentityPolicy.Metadata accepted) {
        if (matchesSong(card, entry)) {
            return true;
        }
        if (card == null || entry == null) {
            return false;
        }
        String entryTitle = ArtworkCardIdentity.clean(entry.title());
        String entryArtist = ArtworkCardIdentity.clean(entry.artist());
        if (card.complete()
                && entry.durationMs() > 0
                && (accepted == null || accepted.durationMs() <= 0
                || Math.abs(entry.durationMs() - accepted.durationMs()) <= 3000)
                && isLiveLyricDriftOfTrack(
                        card.title(), card.artist(),
                        accepted == null ? entry.durationMs() : accepted.durationMs(),
                        entryTitle, entryArtist, entry.durationMs())) {
            return true;
        }
        if (accepted != null
                && accepted.title().equals(entryTitle)
                && accepted.artist().equals(entryArtist)
                && isLiveLyricDriftOfTrack(
                        accepted.title(), accepted.artist(), accepted.durationMs(),
                        card.title(), card.artist(),
                        entry.durationMs() > 0 ? entry.durationMs() : accepted.durationMs())) {
            return true;
        }
        return accepted != null
                && isLiveLyricDriftOfTrack(
                        accepted.title(), accepted.artist(), accepted.durationMs(),
                        entryTitle, entryArtist, entry.durationMs())
                && isLiveLyricDriftOfTrack(
                        accepted.title(), accepted.artist(), accepted.durationMs(),
                        card.title(), card.artist(),
                        entry.durationMs() > 0 ? entry.durationMs() : accepted.durationMs());
    }
}
