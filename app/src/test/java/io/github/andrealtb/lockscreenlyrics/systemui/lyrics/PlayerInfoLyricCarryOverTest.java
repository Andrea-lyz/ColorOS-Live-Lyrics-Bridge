package io.github.andrealtb.lockscreenlyrics.systemui.lyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class PlayerInfoLyricCarryOverTest {
    private static final String KUWO = "cn.kuwo.player";

    @Test
    public void onlyThePlayerInfoReloadReasonQualifies() {
        assertTrue(PlayerInfoLyricCarryOver.isPlayerInfoReload("loadPlayerMediaDataInBg"));
        assertFalse(PlayerInfoLyricCarryOver.isPlayerInfoReload("updateState"));
        assertFalse(PlayerInfoLyricCarryOver.isPlayerInfoReload(null));
    }

    @Test
    public void sameMediaIdKeepsLyricEvenWhenTheTitleChanged() {
        PlayerInfoLyricCarryOver.Snapshot existing = existing("Song", "Artist", "512915150", 261_000L);
        PlayerInfoLyricCarryOver.Snapshot incoming =
                incoming(KUWO, "A lyric line in the title", "Song - Artist", "512915150", 261_000L);

        assertEquals(
                PlayerInfoLyricCarryOver.Basis.MEDIA_ID,
                PlayerInfoLyricCarryOver.carryOverBasis(incoming, existing));
    }

    @Test
    public void differentMediaIdIsANewTrack() {
        PlayerInfoLyricCarryOver.Snapshot existing = existing("Song", "Artist", "1", 261_000L);
        PlayerInfoLyricCarryOver.Snapshot incoming = incoming(KUWO, "Song", "Artist", "2", 261_000L);

        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(incoming, existing));
    }

    @Test
    public void withoutMediaIdsTitleAndArtistMustMatch() {
        PlayerInfoLyricCarryOver.Snapshot existing = existing("Song", "Artist", null, 0L);

        assertEquals(
                PlayerInfoLyricCarryOver.Basis.TITLE_ARTIST,
                PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, "Song", "Artist", null, 0L), existing));
        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, "Next", "Artist", null, 0L), existing));
        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, "Song", "Other", null, 0L), existing));
        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, null, "Artist", null, 0L), existing));
    }

    @Test
    public void durationChangeOverThreeSecondsVetoes() {
        PlayerInfoLyricCarryOver.Snapshot existing = existing("Song", "Artist", "7", 261_000L);

        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, "Song", "Artist", "7", 264_001L), existing));
        assertEquals(
                PlayerInfoLyricCarryOver.Basis.MEDIA_ID,
                PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, "Song", "Artist", "7", 263_500L), existing));
    }

    @Test
    public void otherPackageNeverReceivesTheLyric() {
        PlayerInfoLyricCarryOver.Snapshot existing = existing("Song", "Artist", "7", 261_000L);

        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(
                incoming("com.salt.music", "Song", "Artist", "7", 261_000L), existing));
    }

    @Test
    public void incomingLyricIsNeverReplaced() {
        PlayerInfoLyricCarryOver.Snapshot existing = existing("Song", "Artist", "7", 261_000L);
        PlayerInfoLyricCarryOver.Snapshot withLines =
                new PlayerInfoLyricCarryOver.Snapshot(KUWO, "Song", "Artist", "7", 261_000L, 3, true);
        PlayerInfoLyricCarryOver.Snapshot withOriginalOnly =
                new PlayerInfoLyricCarryOver.Snapshot(KUWO, "Song", "Artist", "7", 261_000L, 0, true);

        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(withLines, existing));
        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(withOriginalOnly, existing));
    }

    @Test
    public void nothingToCarryWhenTheExistingEntryHasNoLines() {
        PlayerInfoLyricCarryOver.Snapshot existingWithoutLines =
                new PlayerInfoLyricCarryOver.Snapshot(KUWO, "Song", "Artist", "7", 261_000L, 0, false);

        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(
                incoming(KUWO, "Song", "Artist", "7", 261_000L), existingWithoutLines));
        assertNull(PlayerInfoLyricCarryOver.carryOverBasis(incoming(KUWO, "Song", "Artist", "7", 261_000L), null));
    }

    private static PlayerInfoLyricCarryOver.Snapshot existing(
            String title, String artist, String mediaId, long durationMs) {
        return new PlayerInfoLyricCarryOver.Snapshot(KUWO, title, artist, mediaId, durationMs, 40, true);
    }

    private static PlayerInfoLyricCarryOver.Snapshot incoming(
            String packageName, String title, String artist, String mediaId, long durationMs) {
        return new PlayerInfoLyricCarryOver.Snapshot(packageName, title, artist, mediaId, durationMs, 0, false);
    }
}
