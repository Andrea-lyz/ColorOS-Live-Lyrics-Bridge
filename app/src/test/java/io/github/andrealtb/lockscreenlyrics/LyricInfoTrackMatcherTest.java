package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class LyricInfoTrackMatcherTest {
    @Test
    public void rawTrackHintMismatchMakesPayloadStale() throws Exception {
        LyricInfoContract.Payload payload = payload(
                "Instrumental Gap",
                "Artist B",
                "",
                "[ti:Previous Song]\n[ar:Artist A]\n[00:00]old line");

        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload,
                "Instrumental Gap",
                "Artist B"));
    }

    @Test
    public void nativePayloadUsesOriginalTrackKeyAfterDisplayCleanup() {
        String originalKey = TrackIdentity.buildKey("Song (Live)", "Artist feat. Guest");
        LyricInfoContract.Payload payload = new LyricInfoContract.Payload(
                "Song",
                "Artist",
                "Album",
                "id",
                "[00:00]line",
                "[00:00]line",
                "",
                "native-test",
                originalKey,
                1L,
                "test");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload,
                "Song (Live)",
                "Artist feat. Guest"));
    }

    @Test
    public void providerCoreStableTrackKeyMatchesItsSystemUiTitleAndArtist() {
        LyricInfoContract.Payload payload = new LyricInfoContract.Payload(
                "I Knew It, I Knew You (Piano Version)",
                "Taylor Swift",
                "",
                "",
                "[00:00]line",
                "[00:00]line",
                "",
                "com.lxwalnut.music.mobile",
                "noid|i knew it, i knew you (piano version)|taylor swift|190",
                4L,
                "com.lxwalnut.music.mobile-v5");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload,
                "I Knew It, I Knew You (Piano Version)",
                "Taylor Swift"));
        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload,
                "I Knew It, I Knew You (Acoustic Version)",
                "Taylor Swift"));
    }

    @Test
    public void matchingStableKeyWinsOverDashedFirstLyric() {
        LyricInfoContract.Payload payload = new LyricInfoContract.Payload(
                "Song", "Artist", "", "", "[00:01]A - B", "[00:01]A - B", "",
                "provider", "id|song|artist|180", 7L, "provider-v5");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(payload, "Song", "Artist"));
    }

    @Test
    public void identitylessPayloadDoesNotMatchArbitraryTrack() {
        LyricInfoContract.Payload payload = payload("", "", "", "[00:01]old line");

        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(payload, "New Song", "Artist"));
    }

    @Test
    public void samePlayerNativeOnlyRefreshCanKeepTheCompleteIdentityBoundPayload() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]<00:01>Hello<00:02>\n");
        LyricInfoContract.Payload nativeOnly = nativeOnly("Song", "Artist");

        assertTrue(LyricInfoContract.containsTimedLrc(nativeOnly.lyric));
        assertFalse(nativeOnly.hasWordTiming());
        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, TrackIdentity.buildKey("Song", "Artist"), "player",
                nativeOnly, "player", "Song", "Artist"));
    }

    @Test
    public void trackChangesAndPlayerChangesCannotReuseThePreviousModel() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        String bound = TrackIdentity.buildKey("Song", "Artist");

        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly("Next Song", "Artist"),
                "player", "Next Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly("Song", "Other Artist"),
                "player", "Song", "Other Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly("Song", "Artist"),
                "other-player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly("Song", "Artist"),
                "", "Song", "Artist"));
    }

    @Test
    public void nativePacketMustAgreeWithTheObservedIdentity() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        String bound = TrackIdentity.buildKey("Song", "Artist");

        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly("Wrong Song", "Artist"),
                "player", "Song", "Artist"));
    }

    @Test
    public void completeAndSentenceWindowUpdatesStillUseTheNormalPublishPath() throws Exception {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        String bound = TrackIdentity.buildKey("Song", "Artist");
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", complete, "player", "Song", "Artist"));

        LyricInfoContract.Payload snapshot = LyricInfoContract.parse(
                new org.json.JSONObject()
                        .put("songName", "Song").put("artist", "Artist")
                        .put("lyric", "[00:00.000]Hello\n[00:01.000]World\n")
                        .put("displayMode", "sentence-window-v1").put("currentLine", 1)
                        .toString());
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", snapshot, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                snapshot, bound, "player", nativeOnly("Song", "Artist"),
                "player", "Song", "Artist"));
    }

    @Test
    public void conflictingExplicitMediaIdOrGenerationRejectsSameTitleReuse() {
        String lrc = "[00:01]Hello\n";
        String bound = TrackIdentity.buildKey("Song", "Artist");
        LyricInfoContract.Payload complete = new LyricInfoContract.Payload(
                "Song", "Artist", "", "host-id", lrc, lrc, "", "player",
                "host-id|song|artist|180", 7L, "player-v5");
        LyricInfoContract.Payload sameId = new LyricInfoContract.Payload(
                "Song", "Artist", "", "host-id", lrc, "", "", "", "", 0L, "");
        LyricInfoContract.Payload differentId = new LyricInfoContract.Payload(
                "Song", "Artist", "", "other-id", lrc, "", "", "", "", 0L, "");
        LyricInfoContract.Payload nextGeneration = new LyricInfoContract.Payload(
                "Song", "Artist", "", "host-id", lrc, "", "", "", "", 8L, "");

        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", sameId, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", differentId, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nextGeneration, "player", "Song", "Artist"));
    }

    @Test
    public void missingCompletePayloadOrObservedBindingCannotAuthorizeRetention() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        LyricInfoContract.Payload nativeOnly = nativeOnly("Song", "Artist");
        String bound = TrackIdentity.buildKey("Song", "Artist");

        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                null, bound, "player", nativeOnly, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                nativeOnly, bound, "player", nativeOnly, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, "", "player", nativeOnly, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly, "player", " ", "Artist"));
    }

    @Test
    public void nativeIdentityCanFallBackToTheAlreadyBoundObservation() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        String bound = TrackIdentity.buildKey("Song", "Artist");
        LyricInfoContract.Payload nativeOnly = nativeOnly("", "");

        // UI7 keeps the observed song/artist when the native JSON omits those fields.
        // The packet still cannot establish a binding or match an arbitrary new track.
        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(nativeOnly, "Song", "Artist"));
        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly, "player", "Next Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, "", "player", nativeOnly, "player", "Song", "Artist"));
    }

    @Test
    public void nativeLyricHeaderCannotOverrideAnEstablishedMetadataBinding() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        String bound = TrackIdentity.buildKey("Song", "Artist");
        String display = "[00:00]Long Display Title - Artist\n[00:01]Hello\n";
        LyricInfoContract.Payload nativeOnly = new LyricInfoContract.Payload(
                "", "", "", "", display, "", "", "", "", 0L, "");
        LyricInfoContract.Payload namedNative = new LyricInfoContract.Payload(
                "Song", "Artist", "", "", display, "", "", "", "", 0L, "");

        // Native title banners are display text, whereas the accepted model is already bound.
        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(nativeOnly, "Song", "Artist"));
        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", nativeOnly, "player", "Song", "Artist"));
        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", namedNative, "player", "Song", "Artist"));
    }

    @Test
    public void nativeExplicitIdentityConflictsCannotUseMetadataFallback() {
        LyricInfoContract.Payload complete = payload(
                "Song", "Artist", "player", "[00:01]Hello\n");
        String bound = TrackIdentity.buildKey("Song", "Artist");
        LyricInfoContract.Payload differentArtist = nativeOnly("", "Other Artist");
        LyricInfoContract.Payload differentKey = new LyricInfoContract.Payload(
                "", "", "", "", "[00:01]Hello\n", "", "", "",
                TrackIdentity.buildKey("Next Song", "Artist"), 0L, "");

        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", differentArtist, "player", "Song", "Artist"));
        assertFalse(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, bound, "player", differentKey, "player", "Song", "Artist"));
    }

    @Test
    public void officialJsonWithoutSongAndArtistKeepsTheMatchingCompleteModel() throws Exception {
        String display = "[00:00]Long Display Title - Artist\n[00:01]Hello\n";
        LyricInfoContract.Payload nativeOnly = LyricInfoContract.parse(
                new org.json.JSONObject()
                        .put("id", 0).put("songId", "host-id").put("lyricType", 0)
                        .put("lyric", display).put("noLyric", false)
                        .toString());
        LyricInfoContract.Payload complete = new LyricInfoContract.Payload(
                "Song", "Artist", "", "host-id", "[00:01]Hello\n", "[00:01]Hello\n",
                "", "player", TrackIdentity.buildKey("Song", "Artist"), 7L, "player-v5");

        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                complete, TrackIdentity.buildKey("Song", "Artist"), "player",
                nativeOnly, "player", "Song", "Artist"));
    }

    @Test
    public void compositeArtistLiveLyricInTitleMatchesPayloadAndDetectsMutation() {
        LyricInfoContract.Payload payload = netEasePayload(
                "读心术",
                "卓文萱",
                "[00:10.00]仿佛我只须轻轻地闭上眼\n",
                "[00:10.00]Just closing my eyes\n");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload, "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                payload, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                null, null,
                "Lonely (Remastered)",
                "NANA DARKMAN/Booya Family",
                "I'm lonely, lonely, lonely",
                "Lonely (Remastered) - NANA DARKMAN/Booya Family"));
    }

    @Test
    public void titleOnlyAndTitleAlbumArtistLiveLyricInTitleMatchAndDetectMutation() {
        LyricInfoContract.Payload payload = netEasePayload(
                "读心术",
                "卓文萱",
                "[00:10.00]仿佛我只须轻轻地闭上眼\n[00:14.00]就能感受你说的爱我\n",
                "");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload, "仿佛我只须轻轻地闭上眼", "读心术"));
        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload, "就能感受你说的爱我", "读心术 - 幸福氧气"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                payload, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术"));
    }

    @Test
    public void sameArtistLiveLyricInTitleRequiresLyricLineMatch() {
        LyricInfoContract.Payload payload = netEasePayload(
                "读心术",
                "卓文萱",
                "[00:10.00]仿佛我只须轻轻地闭上眼\n",
                "[00:10.00]像能够透视你心理的猫眼\n");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload, "仿佛我只须轻轻地闭上眼", "卓文萱"));
        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload, "像能够透视你心理的猫眼", "卓文萱"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                payload, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "卓文萱"));
        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(
                payload, "梁山伯与茱丽叶", "卓文萱"));
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                payload, null, "读心术", "卓文萱", "梁山伯与茱丽叶", "卓文萱"));
    }

    @Test
    public void selfTitledSongRejectsDifferentTrackBySameArtist() {
        LyricInfoContract.Payload selfTitled = netEasePayload(
                "Bad Company",
                "Bad Company",
                "[00:10.00]Company always on the run\n",
                "");

        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(
                selfTitled, "Feel Like Makin' Love", "Bad Company"));
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                selfTitled, null, "Bad Company", "Bad Company", "Feel Like Makin' Love", "Bad Company"));
        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                selfTitled, "Company always on the run", "Bad Company"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                selfTitled, null, "Bad Company", "Bad Company", "Company always on the run", "Bad Company"));
    }

    @Test
    public void pipeSeparatedCombinedTitleAndNativeOnlyRetentionHandleLiveLyricInTitle() {
        LyricInfoContract.Payload qingTian = netEasePayload(
                "晴天",
                "周杰伦",
                "[00:10.00]故事的小黄花\n",
                "");

        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                qingTian, "故事的小黄花", "晴天 | 周杰伦"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                qingTian, null, "晴天", "周杰伦", "故事的小黄花", "晴天 | 周杰伦"));
        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                qingTian, "晴天 - 周杰伦", "周杰伦"));
        assertTrue(LyricInfoTrackMatcher.payloadMatchesTrack(
                qingTian, "晴天 | 周杰伦", ""));

        String bound = TrackIdentity.buildKey("晴天", "周杰伦");
        LyricInfoContract.Payload nativeDrifted = nativeOnly("故事的小黄花", "晴天 - 周杰伦");
        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                qingTian, bound, "player", nativeDrifted, "player", "晴天", "周杰伦"));
        assertTrue(LyricInfoTrackMatcher.canRetainModelForNativeOnlyUpdate(
                qingTian, bound, "player", nativeOnly("晴天", "周杰伦"),
                "player", "故事的小黄花", "晴天 - 周杰伦"));
    }

    @Test
    public void artistCarryingOnlyTheTitleNeedsALyricLineOfTheBoundTrack() {
        // "Title in the artist field" alone also describes the next track by an artist named like
        // the previous title, so it is accepted only with a lyric line of the bound track.
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                null, null, "阴天", "莫文蔚", "当所有思绪都一点一点沉淀", "阴天"));
        LyricInfoContract.Payload yinTian = netEasePayload(
                "阴天", "莫文蔚", "[00:10.00]当所有思绪都一点一点沉淀\n", "");
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                yinTian, null, "阴天", "莫文蔚", "当所有思绪都一点一点沉淀", "阴天"));
    }

    @Test
    public void sameArtistNextTrackWhoseTitleOccursInsidePreviousLyricsIsATrackChange() {
        LyricInfoContract.Payload previous = netEasePayload(
                "Song A", "Artist", "[00:10.00]I will always love you\n", "");

        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(previous, "Love", "Artist"));
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                previous, null, "Song A", "Artist", "Love", "Artist"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                previous, null, "Song A", "Artist", "I will always love you!", "Artist"));
    }

    @Test
    public void newPayloadLyricsNeverVouchForThePreviousTrack() {
        LyricInfoContract.Payload previous = netEasePayload(
                "Song A", "Artist", "[00:10.00]Nothing about the next song\n", "");
        LyricInfoContract.Payload incomingWithoutIdentity = new LyricInfoContract.Payload(
                "", "", "", "",
                "[00:10.00]Love story\n", "[00:10.00]Love story\n", "",
                "", "", 0L, "");

        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE,
                LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                        previous, incomingWithoutIdentity,
                        "Song A", "Artist", "Love Story", "Artist"));
    }

    @Test
    public void incomingPayloadNamingTheIncomingTitleIsATrackChange() {
        LyricInfoContract.Payload previous = netEasePayload(
                "Song A", "Artist", "[00:10.00]Love story\n", "");
        LyricInfoContract.Payload next = netEasePayload(
                "Love Story", "Artist", "[00:10.00]Love story\n", "");

        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE,
                LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                        previous, next, "Song A", "Artist", "Love Story", "Artist"));
    }

    @Test
    public void newTrackStartingInLiveLyricModeTakesTheIdentityOfItsPayload() {
        LyricInfoContract.Payload previous = netEasePayload(
                "读心术", "卓文萱", "[00:10.00]仿佛我只须轻轻地闭上眼\n", "");
        LyricInfoContract.Payload next = netEasePayload(
                "晴天", "周杰伦", "[00:10.00]故事的小黄花\n", "");

        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.PAYLOAD_TRACK,
                LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                        previous, next, "读心术", "卓文萱", "故事的小黄花", "晴天 - 周杰伦"));
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK,
                LyricInfoTrackMatcher.classifyLiveLyricInTitle(
                        previous, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱"));
    }

    @Test
    public void nextArtistNamedLikeThePreviousTitleIsATrackChange() {
        LyricInfoContract.Payload previous = netEasePayload(
                "Queen", "Perfume Genius", "[00:10.00]No family is safe\n", "");

        assertFalse(LyricInfoTrackMatcher.payloadMatchesTrack(
                previous, "Bohemian Rhapsody", "Queen"));
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                previous, null, "Queen", "Perfume Genius", "Bohemian Rhapsody", "Queen"));
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                netEasePayload("Run", "Snow Patrol", "[00:10.00]Light up, light up\n", ""),
                null, "Run", "Snow Patrol", "It's Tricky", "Run-DMC"));
    }

    @Test
    public void mediaIdOrDurationChangeIsAHardTrackChange() {
        assertTrue(LyricInfoTrackMatcher.hasHardIdentityChange("id-1", 240_000L, "id-2", 240_000L));
        assertTrue(LyricInfoTrackMatcher.hasHardIdentityChange("", 240_000L, "", 200_000L));
        assertFalse(LyricInfoTrackMatcher.hasHardIdentityChange("id-1", 240_000L, "id-1", 242_500L));
        assertFalse(LyricInfoTrackMatcher.hasHardIdentityChange("", 0L, "id-2", 200_000L));
        assertFalse(LyricInfoTrackMatcher.hasHardIdentityChange("id-1", 240_000L, "", 0L));
    }

    @Test
    public void truncatedBluetoothPrefixAndBilingualCombinedLineMatchSafely() {
        LyricInfoContract.Payload song = netEasePayload(
                "勇气", "梁静茹",
                "[00:01.00]作词：瑞业\n[00:10.00]我们都需要勇气去相信会在一起\n[00:20.00]I will always love you forever\n",
                "[00:20.00]我会永远爱你直到永远\n");

        // Bluetooth-truncated prefix (>= 6 chars and >= 10 chars or >= 50% of line) matches.
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                song, null, "勇气", "梁静茹", "我们都需要勇气去相信", "梁静茹"));
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                song, null, "勇气", "梁静茹", "I will always love you", "梁静茹"));
        // Combined bilingual live-lyric line starting with a full >=6 char line matches.
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                song, null, "勇气", "梁静茹", "我们都需要勇气去相信会在一起 We all need courage", "梁静茹"));
        // Short word or mid-line substring stays rejected.
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                song, null, "勇气", "梁静茹", "Love", "梁静茹"));
        assertFalse(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                song, null, "勇气", "梁静茹", "always love you", "梁静茹"));
        // Credit/attribution line kept on the pre-cleanup payload matches.
        assertTrue(LyricInfoTrackMatcher.isLiveLyricInTitleMutation(
                song, null, "勇气", "梁静茹", "作词：瑞业", "梁静茹"));
    }

    private static LyricInfoContract.Payload netEasePayload(
            String title,
            String artist,
            String lyric,
            String translation) {
        return new LyricInfoContract.Payload(
                title,
                artist,
                "",
                "",
                lyric,
                lyric,
                translation,
                "com.netease.cloudmusic",
                TrackIdentity.buildKey(title, artist),
                1L,
                "netease");
    }

    private static LyricInfoContract.Payload nativeOnly(String title, String artist) {
        return new LyricInfoContract.Payload(
                title, artist, "", "", "[00:01]Hello\n", "", "", "", "", 0L, "");
    }

    private static LyricInfoContract.Payload payload(
            String title,
            String artist,
            String provider,
            String rawLyric) {
        return new LyricInfoContract.Payload(
                title,
                artist,
                "",
                "",
                rawLyric,
                rawLyric,
                "",
                provider,
                "",
                0L,
                "");
    }
}
