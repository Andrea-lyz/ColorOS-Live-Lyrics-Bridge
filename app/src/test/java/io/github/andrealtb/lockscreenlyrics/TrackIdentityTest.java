package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class TrackIdentityTest {
    @Test
    public void lrcTitleTagCanContainCompositeTitleAndArtist() {
        assertEquals(
                TrackIdentity.buildKey("Alma Mater [Explicit]", "Bleachers"),
                TrackIdentity.buildLrcHintKey(
                        "Alma Mater (Explicit) - Bleachers",
                        ""));
    }

    @Test
    public void saltRelayArtistRestoresStableTrackIdentity() {
        TrackIdentity.SaltRelayIdentity identity =
                TrackIdentity.parseSaltRelayArtist(
                        "William Black/Fairlane - Broken");

        assertEquals("Broken", identity.title);
        assertEquals("William Black/Fairlane", identity.artist);
    }

    @Test
    public void saltRelayArtistKeepsAdditionalTitleSeparators() {
        TrackIdentity.SaltRelayIdentity identity =
                TrackIdentity.parseSaltRelayArtist(
                        "Porter Robinson - Kitsune Maison Freestyle - Live");

        assertEquals("Kitsune Maison Freestyle - Live", identity.title);
        assertEquals("Porter Robinson", identity.artist);
    }

    @Test
    public void saltRelayIdentityMatchesExplicitLrcHintDuringMetadataHandoff() {
        TrackIdentity.SaltRelayIdentity identity =
                TrackIdentity.parseSaltRelayArtist("Adele - All I Ask");

        assertTrue(TrackIdentity.relayIdentityMatchesHint(
                identity,
                TrackIdentity.buildKey("All I Ask", "Adele")));
        assertFalse(TrackIdentity.relayIdentityMatchesHint(
                identity,
                TrackIdentity.buildKey("Actually Romantic", "Taylor Swift")));
    }

    @Test
    public void explicitSuffixDoesNotChangeTrackIdentity() {
        assertEquals(
                TrackIdentity.buildKey("Modern Girl", "Bleachers"),
                TrackIdentity.buildKey(
                        "Modern Girl [Explicit]",
                        "Bleachers"));
        assertEquals(
                TrackIdentity.buildKey("Jesus Is Dead", "Bleachers"),
                TrackIdentity.buildKey(
                        "Jesus Is Dead (Explicit)",
                        "Bleachers"));
    }

    @Test
    public void ordinaryBracketedTitleTextIsPreserved() {
        assertEquals(
                "song [live]|artist",
                TrackIdentity.buildKey("Song [Live]", "Artist"));
    }

    @Test
    public void missingLrcArtistStillMatchesTheSameTitle() {
        assertTrue(TrackIdentity.matchesHintKey(
                "alma mater|",
                TrackIdentity.buildKey("Alma Mater [Explicit]", "Bleachers")));
        assertFalse(TrackIdentity.matchesHintKey(
                "alma mater|",
                TrackIdentity.buildKey("Tiny Moves", "Bleachers")));
    }

    @Test
    public void featuredTitleAndArtistSeparatorsStillMatchMetadata() {
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildLrcHintKey(
                        "2step (feat. Lil Baby)",
                        "Ed Sheeran,Lil Baby"),
                TrackIdentity.buildKey(
                        "2step",
                        "Ed Sheeran/Lil Baby")));
    }

    @Test
    public void qishuiBulletSeparatedArtistsMatchProviderArtists() {
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey(
                        "NO BATIDÃO",
                        "PROPHECY/棍圣"),
                TrackIdentity.buildKey(
                        "NO BATIDÃO",
                        "PROPHECY• 棍圣")));
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey(
                        "Angel",
                        "윤미래/Bizzy/Tiger JK"),
                TrackIdentity.buildKey(
                        "Angel",
                        "윤미래• Bizzy• Tiger JK")));
    }

    @Test
    public void saltMetadataMatchesTimeStyleTitleAndOmittedFeaturedArtist() {
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey(
                        "8:22am (feat. La Force)",
                        "Big Red Machine/La Force"),
                TrackIdentity.buildKey(
                        "8 22am (feat. La Force)",
                        "Big Red Machine")));
    }

    @Test
    public void omittedArtistDoesNotMatchWithoutAnExplicitFeaturedCredit() {
        assertFalse(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("A Duet", "Singer/Guest"),
                TrackIdentity.buildKey("A Duet", "Singer")));
    }

    @Test
    public void featureNormalizationDoesNotMergeDifferentBaseTitles() {
        assertFalse(TrackIdentity.matchesHintKey(
                TrackIdentity.buildLrcHintKey(
                        "2step (feat. Lil Baby)",
                        "Ed Sheeran,Lil Baby"),
                TrackIdentity.buildKey(
                        "Shivers",
                        "Ed Sheeran/Lil Baby")));
    }

    @Test
    public void artistNormalizationStillRejectsDifferentCollaborators() {
        assertFalse(TrackIdentity.matchesHintKey(
                TrackIdentity.buildLrcHintKey(
                        "2step (feat. Lil Baby)",
                        "Ed Sheeran,Lil Baby"),
                TrackIdentity.buildKey(
                        "2step",
                        "Ed Sheeran/Stormzy")));
    }

    @Test
    public void translatedTitleSuffixMatchesPlainLrcTitle() {
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("Boulevard of Broken Dreams", "Green Day"),
                TrackIdentity.buildKey(
                        "Boulevard of Broken Dreams（碎梦大道）",
                        "Green Day")));
    }

    @Test
    public void japaneseTitleMatchesChineseTranslatedSuffixFromSaltMetadata() {
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("17さいのうた。", "『ユイカ』"),
                TrackIdentity.buildKey(
                        "17さいのうた。 (17岁的歌。)",
                        "『ユイカ』")));
    }

    @Test
    public void pureChineseTitleDoesNotTreatBracketedTextAsAnAlias() {
        assertFalse(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("我的歌", "歌手"),
                TrackIdentity.buildKey("我的歌（另一个名字）", "歌手")));
    }

    @Test
    public void versionSuffixIsNotTreatedAsTranslationAlias() {
        assertFalse(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("Sunny Boy", "Artist"),
                TrackIdentity.buildKey("Sunny Boy（日语翻唱）", "Artist")));
        assertFalse(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("Song", "Artist"),
                TrackIdentity.buildKey("Song (Live)", "Artist")));
    }

    @Test
    public void saltHintMatchesCurlyApostropheVaultEditionMetadata() {
        assertTrue(TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey("You're Losing Me", "Taylor Swift"),
                TrackIdentity.buildKey(
                        "You’re Losing Me (From The Vault)",
                        "Taylor Swift")));
    }

    @Test
    public void blankDisplayTextTreatsWhitespaceAndZeroWidthMarkersAsBlank() {
        assertTrue(TrackIdentity.isBlankDisplayText(null));
        assertTrue(TrackIdentity.isBlankDisplayText(""));
        assertTrue(TrackIdentity.isBlankDisplayText("   \t\u3000"));
        assertTrue(TrackIdentity.isBlankDisplayText("\u200B\u2060\uFEFF"));
        assertFalse(TrackIdentity.isBlankDisplayText("读心术"));
    }

    @Test
    public void liveLyricInTitleIdentityMatchesCompositeAndRejectsSwappedOrSelfTitled() {
        assertTrue(TrackIdentity.isLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱"));
        assertTrue(TrackIdentity.isLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "卓文萱 - 读心术"));
        assertTrue(TrackIdentity.isLiveLyricInTitleIdentity(
                "晴天", "周杰伦", "故事的小黄花", "晴天 | 周杰伦"));
        assertTrue(TrackIdentity.isLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "读心术 - 卓文萱", ""));
        // An artist carrying only the title is weak: callers must add independent evidence.
        assertFalse(TrackIdentity.isLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术"));
        assertTrue(TrackIdentity.isWeakLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术"));
        assertTrue(TrackIdentity.isWeakLiveLyricInTitleIdentity(
                "Queen", "Perfume Genius", "Bohemian Rhapsody", "Queen"));
        assertFalse(TrackIdentity.isLiveLyricInTitleIdentity(
                "Queen", "Perfume Genius", "Bohemian Rhapsody", "Queen"));
        assertFalse(TrackIdentity.isWeakLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱"));
        assertFalse(TrackIdentity.isLiveLyricInTitleIdentity(
                "读心术", "卓文萱", "卓文萱", "读心术"));
        assertFalse(TrackIdentity.isLiveLyricInTitleIdentity(
                "Bad Company", "Bad Company", "Feel Like Makin' Love", "Bad Company"));
    }

    @Test
    public void saltRelayAndLrcTitleParsingDoNotSplitOnPipe() {
        assertNull(TrackIdentity.parseSaltRelayArtist("Artist | Title"));
        assertEquals(
                TrackIdentity.buildKey("Song | Live", ""),
                TrackIdentity.buildLrcHintKey("Song | Live", ""));
    }

    @Test
    public void blankTitleSameTrackMutationRequiresTrackCompatibleArtist() {
        assertTrue(TrackIdentity.isBlankTitleSameTrackMutation(
                "读心术", "卓文萱", "", "读心术 - 卓文萱"));
        assertTrue(TrackIdentity.isBlankTitleSameTrackMutation(
                "读心术", "卓文萱", "\u200B", "读心术"));
        assertFalse(TrackIdentity.isBlankTitleSameTrackMutation(
                "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱"));
        assertFalse(TrackIdentity.isBlankTitleSameTrackMutation(
                "七里香", "周杰伦", "", "晴天"));
    }

}
