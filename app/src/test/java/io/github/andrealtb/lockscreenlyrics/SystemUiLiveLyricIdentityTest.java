package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SystemUiLiveLyricIdentityTest {
    @Test
    public void sameMediaIdAndDurationRetainsStableTrackAndVetoesHardChanges() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload bound = payload("读心术", "卓文萱", "[00:10.00]仿佛我只须轻轻地闭上眼\n");

        SystemUiLiveLyricIdentity.Resolution initial = identity.resolveLoad(
                "id-1", 240_000L, null, bound, "", "", "读心术", "卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, initial.basis);
        assertEquals("id-1", identity.mediaId());
        assertEquals(240_000L, identity.durationMs());

        SystemUiLiveLyricIdentity.Resolution kept = identity.resolveLoad(
                "id-1", 241_000L, bound, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK, kept.basis);
        assertEquals("读心术", kept.title);
        assertEquals("卓文萱", kept.artist);

        SystemUiLiveLyricIdentity.Resolution mediaIdChanged = identity.resolveLoad(
                "id-2", 240_000L, bound, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, mediaIdChanged.basis);
        assertEquals("仿佛我只须轻轻地闭上眼", mediaIdChanged.title);
        assertEquals("id-2", identity.mediaId());

        identity.resolveLoad("id-2", 240_000L, null, bound, "", "", "读心术", "卓文萱");
        SystemUiLiveLyricIdentity.Resolution durationChanged = identity.resolveLoad(
                "id-2", 180_000L, bound, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, durationChanged.basis);
    }

    @Test
    public void skippingTrackInLiveLyricModeWithNewIncomingPayloadResolvesToPayloadTrack() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload previous = payload("读心术", "卓文萱", "[00:10.00]仿佛我只须轻轻地闭上眼\n");
        LyricInfoContract.Payload next = payload("晴天", "周杰伦", "[00:10.00]故事的小黄花\n");

        identity.resolveLoad("id-1", 240_000L, null, previous, "", "", "读心术", "卓文萱");

        // Skipping to a brand-new track whose metadata already starts in Bluetooth lyric mode
        // naturally changes mediaId/duration vs the previous song, yet incomingPayload proves it.
        SystemUiLiveLyricIdentity.Resolution skipped = identity.resolveLoad(
                "id-2", 269_000L, previous, next, "读心术", "卓文萱", "故事的小黄花", "晴天 - 周杰伦");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.PAYLOAD_TRACK, skipped.basis);
        assertEquals("晴天", skipped.title);
        assertEquals("周杰伦", skipped.artist);
        assertEquals("id-2", identity.mediaId());
        assertEquals(269_000L, identity.durationMs());
    }

    @Test
    public void payloadTrackBackedOnlyByPreviousBoundPayloadIsVetoedOnHardChange() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload previous = payload("读心术", "卓文萱", "[00:10.00]仿佛我只须轻轻地闭上眼\n");

        identity.resolveLoad("id-1", 240_000L, null, previous, "", "", "读心术", "卓文萱");
        SystemUiLiveLyricIdentity.Resolution vetoed = identity.resolveLoad(
                "id-2", 269_000L, previous, null, "", "", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, vetoed.basis);
    }

    @Test
    public void liveLyricTickAndBlankInterludePreservePreviousAnchors() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload previous = payload("读心术", "卓文萱", "[00:10.00]仿佛我只须轻轻地闭上眼\n");

        identity.resolveLoad("id-1", 240_000L, null, previous, "", "", "读心术", "卓文萱");

        SystemUiLiveLyricIdentity.Resolution tickWithoutAnchors = identity.resolveLoad(
                "", 0L, previous, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK, tickWithoutAnchors.basis);
        assertEquals("id-1", identity.mediaId());
        assertEquals(240_000L, identity.durationMs());

        SystemUiLiveLyricIdentity.Resolution blankTitleSameArtist = identity.resolveLoad(
                "", 0L, previous, null, "读心术", "卓文萱", "\u200B", "卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK, blankTitleSameArtist.basis);
        assertEquals("读心术", blankTitleSameArtist.title);
        assertEquals("id-1", identity.mediaId());
        assertEquals(240_000L, identity.durationMs());

        SystemUiLiveLyricIdentity.Resolution blankInterlude = identity.resolveLoad(
                "", 0L, previous, null, "读心术", "卓文萱", "   ", "");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, blankInterlude.basis);
        assertEquals("id-1", identity.mediaId());
        assertEquals(240_000L, identity.durationMs());

        SystemUiLiveLyricIdentity.Resolution laterNewTrack = identity.resolveLoad(
                "id-2", 200_000L, previous, null, "读心术", "卓文萱", "仿佛我只须轻轻地闭上眼", "读心术 - 卓文萱");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, laterNewTrack.basis);

        identity.clear();
        assertEquals("", identity.mediaId());
        assertEquals(0L, identity.durationMs());
    }

    @Test
    public void weakFormBackedBySameMediaIdAndDurationIsRetainedAndVetoedOnMismatch() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload canonical = payload("Perfect", "Ed Sheeran", "[00:10.00]Found a love for me\n");
        identity.resolveLoad("ne-123", 240_000L, null, canonical, "", "", "Perfect", "Ed Sheeran");

        SystemUiLiveLyricIdentity.Resolution weakSameId = identity.resolveLoad(
                "ne-123",
                241_500L,
                canonical,
                null,
                "Perfect",
                "Ed Sheeran",
                "Baby I am dancing in the dark tonight",
                "Perfect");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.STABLE_TRACK, weakSameId.basis);
        assertEquals("Perfect", weakSameId.title);
        assertEquals("Ed Sheeran", weakSameId.artist);

        SystemUiLiveLyricIdentity.Resolution vetoedDifferentId = identity.resolveLoad(
                "ne-999",
                240_000L,
                canonical,
                null,
                "Perfect",
                "Ed Sheeran",
                "Baby I am dancing in the dark tonight",
                "Perfect");
        assertEquals(LyricInfoTrackMatcher.LiveLyricIdentity.NONE, vetoedDifferentId.basis);
    }

    @Test
    public void preCleanupOriginalPayloadLifecycleWorksWithoutMutatingCleanedFallback() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload original = payload("勇气", "梁静茹",
                "[00:01.00]作词：瑞业\n[00:10.00]终于做了这个决定\n");
        LyricInfoContract.Payload cleaned = payload("勇气", "梁静茹",
                "[00:10.00]终于做了这个决定\n");

        assertSame(cleaned, identity.matchingPayload(cleaned));

        identity.rememberBoundOriginalPayload(original, cleaned);
        assertSame(original, identity.matchingPayload(cleaned));
        assertTrue(identity.isSeedlingLiveLyric(
                identity.matchingPayload(cleaned), "勇气", "梁静茹", "作词：瑞业", "梁静茹"));

        identity.clearBoundOriginalPayload();
        assertSame(cleaned, identity.matchingPayload(cleaned));
        assertFalse(identity.isSeedlingLiveLyric(
                identity.matchingPayload(cleaned), "勇气", "梁静茹", "作词：瑞业", "梁静茹"));
    }

    @Test
    public void seedlingLiveLyricChecksTextEvidenceOnly() {
        SystemUiLiveLyricIdentity identity = new SystemUiLiveLyricIdentity();
        LyricInfoContract.Payload bound = payload("阴天", "莫文蔚", "[00:10.00]当所有思绪都一点一点沉淀\n");

        assertTrue(identity.isSeedlingLiveLyric(
                bound, "阴天", "莫文蔚", "当所有思绪都一点一点沉淀", "阴天"));
        assertFalse(identity.isSeedlingLiveLyric(
                null, "阴天", "莫文蔚", "当所有思绪都一点一点沉淀", "阴天"));
    }

    private static LyricInfoContract.Payload payload(String title, String artist, String lyric) {
        return new LyricInfoContract.Payload(
                title,
                artist,
                "",
                "ne-id",
                lyric,
                lyric,
                "",
                "com.netease.cloudmusic",
                TrackIdentity.buildKey(title, artist),
                0L,
                "netease");
    }
}
