package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkTrackIdentityPolicyTest {
    private final ArtworkTrackIdentityPolicy policy = new ArtworkTrackIdentityPolicy();
    private ArtworkCardIdentity card(String title) { return new ArtworkCardIdentity("player-key", "pkg", title, "Artist"); }
    private ArtworkTrackIdentityPolicy.Metadata meta(String id, String title, String album, long duration) {
        return new ArtworkTrackIdentityPolicy.Metadata(id, title, "Artist", album, duration);
    }

    @Test public void hostsBoundToOneSessionNumberTheSameSongAlike() {
        // Device log: the long-lived card host reached generation 2 for a song while the large cover,
        // attached anew for that song, started at 1, so the decoder was never handed between them.
        var songs = new ArtworkTrackIdentityPolicy.SessionSongs();
        var cardHost = new ArtworkTrackIdentityPolicy();
        var coverHost = new ArtworkTrackIdentityPolicy();
        var one = meta("id-1", "One", "Album", 1000);
        var two = meta("id-2", "Two", "Album", 1000);
        assertTrue(cardHost.observe(card("One"), one, 0).ready());
        assertEquals(1, songs.generation(one));
        assertEquals(2, cardHost.observe(card("Two"), two, 1).generation());
        long cardGeneration = songs.generation(two);
        assertEquals(1, coverHost.observe(card("Two"), two, 2).generation());
        long coverGeneration = songs.generation(two);
        assertEquals(cardGeneration, coverGeneration);
        assertTrue(ArtworkResolveLifetime.sameSong(
                new ArtworkRequestStamp(0, 0, 1, 1, 1, cardGeneration, 3, 0),
                new ArtworkRequestStamp(0, 0, 1, 5, 1, coverGeneration, 1, 0)));
        assertEquals("replaying an earlier song is a new generation", 3, songs.generation(one));
    }

    @Test public void sessionSongKeyFollowsObserveSongIdentity() {
        var songs = new ArtworkTrackIdentityPolicy.SessionSongs();
        long initial = songs.generation(meta("", "Song", "", 1000));
        assertEquals(initial, songs.generation(meta("", "Song", "Album", 1000)));
        assertNotEquals(initial, songs.generation(meta("id", "Song", "Album", 1000)));
    }

    @Test public void sameAlbumDifferentMediaIdsAreRealTrackChanges() {
        assertEquals(1, policy.observe(card("One"), meta("id-1", "One", "Album", 1000), 0).generation());
        var next = policy.observe(card("Two"), meta("id-2", "Two", "Album", 1000), 1);
        assertEquals(2, next.generation());
        assertTrue(next.ready());
    }

    @Test public void albumAndDurationCompletionOnlyAdvanceRequestRevision() {
        var initial = policy.observe(card("Song"), meta("id", "Song", "", 0), 0);
        var enriched = policy.observe(card("Song"), meta("id", "Song", "Album", 1234), 1);
        assertEquals(initial.generation(), enriched.generation());
        assertTrue(enriched.revision() > initial.revision());
        assertFalse(policy.observe(card("Song"), meta("id", "Song", "Album", 1234), 2).changed());
    }

    @Test public void tornMetadataImmediatelyInvalidatesOldResultsAndNeverFillsFromOldSong() {
        var initial = policy.observe(card("One"), meta("one", "One", "Album", 1000), 0);
        var torn = policy.observe(card("Two"), meta("one", "One", "Album", 1000), 1);
        assertFalse(torn.ready());
        assertTrue(torn.revision() > initial.revision());
        assertNull(policy.accepted());
        assertTrue(policy.observe(card("Two"), meta("two", "Two", "", 0), 2).ready());
        assertEquals("", policy.accepted().album());
    }

    @Test public void controllerTextDriftForTheSameIdKeepsTheAcceptedSongWhileTheCardIsUnchanged() {
        // Device log: NetEase metadata for the playing song carried other title/artist text every few
        // seconds (same media ID and duration) and each update stopped the playing motion cover.
        var initial = policy.observe(card("Song"), meta("id", "Song", "Album", 198266), 0);
        var drifted = new ArtworkTrackIdentityPolicy.Metadata("id", "Lyric line", "Someone", "Album", 198266);
        assertEquals("metadata_text_drift_retained", policy.diagnosticReason(card("Song"), drifted, 1));
        var kept = policy.observe(card("Song"), drifted, 1);
        assertTrue(kept.ready());
        assertFalse(kept.changed());
        assertEquals(initial.generation(), kept.generation());
        assertEquals(initial.revision(), kept.revision());
        assertEquals("the query keeps the verified text", "Song", policy.accepted().title());
        assertEquals("Artist", policy.accepted().artist());
        var back = policy.observe(card("Song"), meta("id", "Song", "Album", 198266), 2);
        assertTrue(back.ready());
        assertFalse(back.changed());
    }

    @Test public void driftIsNotRetainedForAnotherIdDurationOrBeforeAcceptance() {
        var fresh = new ArtworkTrackIdentityPolicy();
        assertFalse("nothing accepted yet", fresh.observe(card("Song"), meta("id", "Other", "Album", 1000), 0).ready());
        policy.observe(card("Song"), meta("id", "Song", "Album", 100_000), 0);
        assertFalse("a far duration is another recording",
                policy.observe(card("Song"), meta("id", "Other", "Album", 140_000), 1).ready());
        policy.observe(card("Song"), meta("id", "Song", "Album", 100_000), 2);
        assertFalse("a new media ID is a track change",
                policy.observe(card("Song"), meta("id-2", "Other", "Album", 100_000), 3).ready());
    }

    @Test public void stableIdTitleProjectionDoesNotCreateANewSong() {
        policy.observe(card("Song"), meta("id", "Song", "Album", 1000), 0);
        var projection = policy.observe(card("Lyric line"), meta("id", "Lyric line", "Album", 1000), 1000);
        assertFalse(projection.ready());
        assertEquals(1, projection.generation());
    }

    @Test public void fallbackNeedsCompleteTimedStableObservations() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        assertFalse(policy.observe(card("Song"), meta("", "Song", "Album", 0), 0).ready());
        assertFalse(policy.observe(card("Song"), meta("", "Song", "Album", 1000), 10).ready());
        assertFalse(policy.observe(card("Song"), meta("", "Song", "Album", 1000), 100).ready());
        assertTrue(policy.observe(card("Song"), meta("", "Song", "Album", 1000), 510).ready());
        assertFalse(policy.observe(card("Next"), meta("", "Next", "Album", 10_000), 520).ready());
        assertTrue(policy.observe(card("Next"), meta("", "Next", "Album", 10_000), 1020).ready());
        assertEquals(2, policy.observe(card("Next"), meta("", "Next", "Album", 10_000), 1030).generation());
    }

    @Test public void defaultDoesNotTreatStableLyricTitleProjectionAsVerifiedIdentity() {
        assertFalse(policy.observe(card("Lyric line"), meta("", "Lyric line", "Album", 1000), 0).ready());
        assertFalse(policy.observe(card("Lyric line"), meta("", "Lyric line", "Album", 1000), 10_000).ready());
    }

    @Test public void separateSessionPoliciesDoNotShareMediaIdNamespace() {
        policy.observe(card("One"), meta("7", "One", "Album", 1000), 0);
        var other = new ArtworkTrackIdentityPolicy();
        assertEquals(1, other.observe(card("Two"), meta("7", "Two", "Album", 1000), 1).generation());
        assertEquals("One", policy.accepted().title());
    }

    @Test public void diagnosticReasonSeparatesMissingIdFromTornTextWithoutChangingState() {
        var initial = policy.observe(card("Song"), meta("id", "Song", "Album", 1000), 0);
        assertEquals("media_id_missing_fallback_disabled", policy.diagnosticReason(card("Song"), meta("", "Song", "Album", 1000), 1));
        assertEquals("card_title_mismatch", policy.diagnosticReason(card("Other"), meta("id", "Song", "Album", 1000), 1));
        assertEquals("same_id_text_changed", policy.diagnosticReason(card("Projected"), meta("id", "Projected", "Album", 1000), 1));
        var unchanged = policy.observe(card("Song"), meta("id", "Song", "Album", 1000), 2);
        assertEquals(initial.generation(), unchanged.generation());
        assertEquals(initial.revision(), unchanged.revision());
        assertFalse(unchanged.changed());
    }

    @Test public void idlessTitleProjectionWithSameArtistAndDurationRemainsStatic() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        policy.observe(card("Song"), meta("", "Song", "Album", 100_000), 0);
        assertTrue(policy.observe(card("Song"), meta("", "Song", "Album", 100_000), 500).ready());
        assertFalse(policy.observe(card("Lyric line"), meta("", "Lyric line", "Album", 100_000), 1000).ready());
        assertFalse(policy.observe(card("Lyric line"), meta("", "Lyric line", "Album", 100_000), 10_000).ready());
        assertEquals("fallback_title_change_ambiguous", policy.diagnosticReason(card("Lyric line"), meta("", "Lyric line", "Album", 100_000), 10_000));
        assertNull(policy.accepted());
    }

    @Test public void conflictingDisplayFieldsRejectInitialProjectedTitle() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        var projected = new ArtworkTrackIdentityPolicy.Metadata("", "Lyric line", "Artist", "Album", 100_000, "Song", "Artist");
        assertFalse(policy.observe(card("Lyric line"), projected, 0).ready());
        assertFalse(policy.observe(card("Lyric line"), projected, 1000).ready());
        assertEquals("display_metadata_conflict", policy.diagnosticReason(card("Lyric line"), projected, 1000));
    }

    @Test public void missingPreviouslyReliableIdCannotChangeNamespace() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        policy.observe(card("Song"), meta("id", "Song", "Album", 1000), 0);
        assertFalse(policy.observe(card("Song"), meta("", "Song", "Album", 1000), 1000).ready());
        assertFalse(policy.observe(card("Song"), meta("", "Song", "Album", 1000), 2000).ready());
        assertEquals(1, policy.observe(card("Song"), meta("id", "Song", "Album", 1000), 3000).generation());
    }

    @Test public void supplementalFieldsDoNotCreateAnIdlessTrackGeneration() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        policy.observe(card("Song"), meta("", "Song", "", 100_000), 0);
        var initial = policy.observe(card("Song"), meta("", "Song", "", 100_000), 500);
        assertFalse(policy.observe(card("Song"), meta("", "Song", "Album", 100_100), 600).ready());
        var complete = policy.observe(card("Song"), meta("", "Song", "Album", 100_100), 1100);
        assertEquals(initial.generation(), complete.generation());
        assertTrue(complete.revision() > initial.revision());
    }

    @Test public void idlessTransitionWaitsForSourceCardAndControllerInsteadOfInventingANewSession() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        var first = meta("", "One", "Album", 100_000);
        policy.observe(card("One"), first, 0);
        assertTrue(policy.observe(card("One"), first, 500).ready());
        var source = new ArtworkSessionAssociation.Entry<>("player-key", "pkg", 0, "same-token", "Two", "Artist", 120_000, true);
        assertSame(source, ArtworkSessionAssociation.matchSession(card("One"), java.util.List.of(source)));
        assertFalse(ArtworkSessionAssociation.matchesSong(card("One"), source));
        policy.invalidate();
        assertFalse(policy.observe(card("Two"), first, 1000).ready());
        var second = meta("", "Two", "Album", 120_000);
        assertFalse(policy.observe(card("Two"), second, 1100).ready());
        var next = policy.observe(card("Two"), second, 1650);
        assertTrue(next.ready());
        assertEquals(2, next.generation());
        assertSame(source, ArtworkSessionAssociation.matchSession(card("Two"), java.util.List.of(source)));
    }

    @Test public void idlessBluetoothLiveLyricDriftRetainsGenerationAndAcceptedMetadataAcrossFormats() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        var songs = new ArtworkTrackIdentityPolicy.SessionSongs();
        var canonical = new ArtworkTrackIdentityPolicy.Metadata("", "Song", "Artist", "Album", 240_000);
        policy.observe(card("Song"), canonical, 0);
        var ready = policy.observe(card("Song"), canonical, 500);
        assertTrue(ready.ready());
        long expectedGen = songs.generation(policy.accepted());

        // F1/F2 controller & card drifted simultaneously without media ID
        var f1 = new ArtworkTrackIdentityPolicy.Metadata("", "Lyric line 1", "Song - Artist", "Album", 240_000);
        var drift1 = policy.observe(new ArtworkCardIdentity("player-key", "pkg", "Lyric line 2", "Song"), f1, 1000);
        assertTrue(drift1.ready());
        assertFalse(drift1.changed());
        assertEquals(ready.generation(), drift1.generation());
        assertEquals(expectedGen, songs.generation(policy.accepted()));

        // F4 combined title & F5 blank title with title-only artist
        var f4 = new ArtworkTrackIdentityPolicy.Metadata("", "Song | Artist", "", "Album", 240_000);
        var drift4 = policy.observe(new ArtworkCardIdentity("player-key", "pkg", "Song - Artist", "Artist"), f4, 1500);
        assertTrue(drift4.ready());
        assertFalse(drift4.changed());

        var f5 = new ArtworkTrackIdentityPolicy.Metadata("", "", "Song", "Album", 240_000);
        var drift5 = policy.observe(new ArtworkCardIdentity("player-key", "pkg", " ", "Song - Artist"), f5, 2000);
        assertTrue(drift5.ready());
        assertFalse(drift5.changed());
        assertEquals("Song", policy.accepted().title());
        assertEquals("Artist", policy.accepted().artist());
    }

    @Test public void coldStartStableIdSelfHealsFromLiveLyricToCanonicalSong() {
        var policy = new ArtworkTrackIdentityPolicy();
        var drifted = new ArtworkTrackIdentityPolicy.Metadata("id-1", "Lyric line", "Song - Artist", "Album", 240_000);
        var initial = policy.observe(
                new ArtworkCardIdentity("player-key", "pkg", "Lyric line", "Song - Artist"), drifted, 0);
        assertTrue(initial.ready());
        var canonical = new ArtworkTrackIdentityPolicy.Metadata("id-1", "Song", "Artist", "Album", 240_000);
        assertEquals("identity_consistent", policy.diagnosticReason(card("Song"), canonical, 500));
        var healed = policy.observe(card("Song"), canonical, 500);
        assertTrue(healed.ready());
        assertTrue(healed.changed());
        assertEquals(initial.generation(), healed.generation());
        assertEquals("Song", policy.accepted().title());
        assertEquals("Artist", policy.accepted().artist());
        assertEquals("same_id_text_changed",
                policy.diagnosticReason(card("Projected"), meta("id-1", "Projected", "Album", 240_000), 600));
    }

    @Test public void idlessNextTrackByAnArtistNamedLikeThePreviousTitleIsNotLyricDrift() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        var queenCard = new ArtworkCardIdentity("player-key", "pkg", "Queen", "Perfume Genius");
        var queen = new ArtworkTrackIdentityPolicy.Metadata("", "Queen", "Perfume Genius", "Too Bright", 200_000);
        policy.observe(queenCard, queen, 0);
        var ready = policy.observe(queenCard, queen, 500);
        assertTrue(ready.ready());

        var nextCard = new ArtworkCardIdentity("player-key", "pkg", "Bohemian Rhapsody", "Queen");
        var next = new ArtworkTrackIdentityPolicy.Metadata(
                "", "Bohemian Rhapsody", "Queen", "A Night at the Opera", 201_500);
        assertNotEquals("live_lyric_drift_retained", policy.diagnosticReason(nextCard, next, 1000));
        assertFalse(policy.observe(nextCard, next, 1000).ready());
        var settled = policy.observe(nextCard, next, 1600);
        assertTrue(settled.ready());
        assertEquals(ready.generation() + 1, settled.generation());
    }

    @Test public void idlessArtistCarryingOnlyTheTitleIsRetainedOnlyWithTheSameAlbum() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        var canonical = new ArtworkTrackIdentityPolicy.Metadata("", "Song", "Artist", "Album", 240_000);
        policy.observe(card("Song"), canonical, 0);
        var ready = policy.observe(card("Song"), canonical, 500);
        assertTrue(ready.ready());

        var lyricCard = new ArtworkCardIdentity("player-key", "pkg", "Lyric line", "Song");
        var sameAlbum = new ArtworkTrackIdentityPolicy.Metadata("", "Lyric line", "Song", "Album", 240_000);
        assertEquals("live_lyric_drift_retained", policy.diagnosticReason(lyricCard, sameAlbum, 1000));
        var kept = policy.observe(lyricCard, sameAlbum, 1000);
        assertTrue(kept.ready());
        assertFalse(kept.changed());
        assertEquals(ready.generation(), kept.generation());

        var otherAlbum = new ArtworkTrackIdentityPolicy.Metadata("", "Lyric line", "Song", "Other", 240_000);
        assertNotEquals("live_lyric_drift_retained", policy.diagnosticReason(lyricCard, otherAlbum, 1500));
    }

    @Test public void weakFormWithEmptyAlbumIsRetainedWhenSameMediaIdAndDurationAgree() {
        var policy = new ArtworkTrackIdentityPolicy(true);
        var canonical = new ArtworkTrackIdentityPolicy.Metadata("ne-1", "Song", "Artist", "", 240_000);
        policy.observe(card("Song"), canonical, 0);
        var ready = policy.observe(card("Song"), canonical, 500);
        assertTrue(ready.ready());

        var lyricCard = new ArtworkCardIdentity("player-key", "pkg", "Lyric line", "Song");
        var sameIdBlankAlbum = new ArtworkTrackIdentityPolicy.Metadata("ne-1", "Lyric line", "Song", "", 241_000);
        assertEquals("live_lyric_drift_retained", policy.diagnosticReason(lyricCard, sameIdBlankAlbum, 1000));
        var kept = policy.observe(lyricCard, sameIdBlankAlbum, 1000);
        assertTrue(kept.ready());
        assertFalse(kept.changed());
        assertEquals(ready.generation(), kept.generation());

        var differentIdBlankAlbum = new ArtworkTrackIdentityPolicy.Metadata("ne-2", "Lyric line", "Song", "", 240_000);
        assertNotEquals("live_lyric_drift_retained", policy.diagnosticReason(lyricCard, differentIdBlankAlbum, 1500));
    }
}
