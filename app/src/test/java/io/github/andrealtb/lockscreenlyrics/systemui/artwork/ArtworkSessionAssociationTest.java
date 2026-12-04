package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ArtworkSessionAssociationTest {
    private final ArtworkCardIdentity card = new ArtworkCardIdentity("player-key", "music.pkg", "Song", "Artist");

    private ArtworkSessionAssociation.Entry<String> entry(String key, String pkg, int user, String token, boolean active) {
        return new ArtworkSessionAssociation.Entry<>(key, pkg, user, token, "Song", "Artist", 240_000, active);
    }

    @Test public void resolvesByExactCardIdAcrossSeveralSessionsOfTheSamePackage() {
        var wanted = entry("player-key", "music.pkg", 10, "token-B", true);
        assertSame(wanted, ArtworkSessionAssociation.match(card, List.of(
                entry("other-key", "music.pkg", 10, "token-A", true), wanted)));
    }

    @Test public void rejectsDuplicatePlayerKeysEvenAcrossUsersOrIdenticalTokens() {
        var first = entry("player-key", "music.pkg", 0, "same", true);
        assertNull(ArtworkSessionAssociation.match(card, List.of(first,
                entry("player-key", "music.pkg", 10, "other", true))));
        assertNull(ArtworkSessionAssociation.match(card, List.of(first, first)));
    }

    @Test public void rejectsInactiveMissingTokenAndDifferentPackage() {
        assertNull(ArtworkSessionAssociation.match(card, List.of(entry("player-key", "music.pkg", 0, "token", false))));
        assertNull(ArtworkSessionAssociation.match(card, List.of(entry("player-key", "other.pkg", 0, "token", true))));
        assertNull(ArtworkSessionAssociation.match(card, List.of(entry("player-key", "music.pkg", 0, null, true))));
        assertNull(ArtworkSessionAssociation.match(card, List.of(entry("player-key", "music.pkg", -1, "token", true))));
    }

    @Test public void waitsForCardAndSeedlingTitlesToAgreeDuringFastTrackChanges() {
        var next = new ArtworkSessionAssociation.Entry<>("player-key", "music.pkg", 0, "token", "Next", "Artist", 240_000, true);
        assertNull(ArtworkSessionAssociation.match(card, List.of(next)));
        assertSame(next, ArtworkSessionAssociation.match(new ArtworkCardIdentity("player-key", "music.pkg", "Next", "Artist"), List.of(next)));
        assertNull(ArtworkSessionAssociation.match(new ArtworkCardIdentity("player-key", "music.pkg", "Next", ""), List.of(next)));
    }

    @Test public void songTransitionRetainsExactTokenUntilCardCatchesUp() {
        var next = new ArtworkSessionAssociation.Entry<>("player-key", "music.pkg", 0, "token", "Next", "Artist", 250_000, true);
        assertSame(next, ArtworkSessionAssociation.matchSession(card, List.of(next)));
        assertFalse(ArtworkSessionAssociation.matchesSong(card, next));
        var updated = new ArtworkCardIdentity("player-key", "music.pkg", "Next", "Artist");
        assertSame(next, ArtworkSessionAssociation.matchSession(updated, List.of(next)));
        assertTrue(ArtworkSessionAssociation.matchesSong(updated, next));
    }

    @Test public void incompleteSongKeepsSessionButCannotBecomeReady() {
        var session = entry("player-key", "music.pkg", 0, "token", true);
        var partial = new ArtworkCardIdentity("player-key", "music.pkg", "", "");
        assertSame(session, ArtworkSessionAssociation.matchSession(partial, List.of(session)));
        assertFalse(ArtworkSessionAssociation.matchesSong(partial, session));
        assertNull(ArtworkSessionAssociation.matchSession(partial, List.of(session, session)));
    }

    @Test public void matchesOrLiveLyricDriftRetainsAssociationForBluetoothLyricsAndRejectsNextTrack() {
        var cardNe = new ArtworkCardIdentity("player-key", "com.netease.cloudmusic", "读心术", "卓文萱");
        var accepted = new ArtworkTrackIdentityPolicy.Metadata("", "读心术", "卓文萱", "幸福氧气", 260_000);

        var driftedEntry = new ArtworkSessionAssociation.Entry<>(
                "player-key", "com.netease.cloudmusic", 0, "token", "仿佛我只须轻轻地闭上眼", "读心术", 260_000, true);
        assertFalse(ArtworkSessionAssociation.matchesSong(cardNe, driftedEntry));
        assertTrue(ArtworkSessionAssociation.matchesOrLiveLyricDrift(cardNe, driftedEntry, accepted));

        var driftedCard = new ArtworkCardIdentity("player-key", "com.netease.cloudmusic", "就能感受你说的爱我", "读心术 - 卓文萱");
        var stableEntry = new ArtworkSessionAssociation.Entry<>(
                "player-key", "com.netease.cloudmusic", 0, "token", "读心术", "卓文萱", 260_000, true);
        assertTrue(ArtworkSessionAssociation.matchesOrLiveLyricDrift(driftedCard, stableEntry, accepted));
        assertTrue(ArtworkSessionAssociation.matchesOrLiveLyricDrift(driftedCard, driftedEntry, accepted));

        var nextSongEntry = new ArtworkSessionAssociation.Entry<>(
                "player-key", "com.netease.cloudmusic", 0, "token", "阴天", "莫文蔚", 240_000, true);
        assertFalse(ArtworkSessionAssociation.matchesOrLiveLyricDrift(cardNe, nextSongEntry, accepted));
        var wrongDurationEntry = new ArtworkSessionAssociation.Entry<>(
                "player-key", "com.netease.cloudmusic", 0, "token", "仿佛我只须轻轻地闭上眼", "读心术", 200_000, true);
        assertFalse(ArtworkSessionAssociation.matchesOrLiveLyricDrift(cardNe, wrongDurationEntry, accepted));
    }

    @Test public void isLiveLyricDriftOfTrackChecksCanonicalIdentityAndDurationTolerance() {
        assertTrue(ArtworkSessionAssociation.isLiveLyricDriftOfTrack(
                "读心术", "卓文萱", 260_000, "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱", 261_500));
        assertFalse(ArtworkSessionAssociation.isLiveLyricDriftOfTrack(
                "读心术", "卓文萱", 260_000, "卓文萱", "读心术", 260_000));
        assertFalse(ArtworkSessionAssociation.isLiveLyricDriftOfTrack(
                "读心术", "", 260_000, "仿佛我只须轻轻地闭上眼", "读心术", 260_000));
        assertFalse(ArtworkSessionAssociation.isLiveLyricDriftOfTrack(
                "读心术", "卓文萱", 260_000, "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱", 250_000));
    }

    @Test public void liveLyricAssociationNeedsAnAcceptedSongAndKnownDurations() {
        var card = new ArtworkCardIdentity("player-key", "com.netease.cloudmusic", "读心术", "卓文萱");
        var drifted = new ArtworkSessionAssociation.Entry<>(
                "player-key", "com.netease.cloudmusic", 0, "token", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱", 260_000, true);
        assertFalse(ArtworkSessionAssociation.matchesOrLiveLyricDrift(card, drifted, null));
        assertFalse(ArtworkSessionAssociation.isLiveLyricDriftOfTrack(
                "读心术", "卓文萱", 0, "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱", 260_000));
        var accepted = new ArtworkTrackIdentityPolicy.Metadata("", "读心术", "卓文萱", "幸福氧气", 260_000);
        assertTrue(ArtworkSessionAssociation.matchesOrLiveLyricDrift(card, drifted, accepted));
    }
}
