package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public final class LyricInfoContractTest {
    @Test
    public void replacingTranslationRemovesLegacyAliases() throws Exception {
        JSONObject object = new JSONObject();
        object.put("lyric", "[00:01.000]Hello");
        object.put("translatedLyric", "[00:01.000]旧翻译");

        LyricInfoContract.replaceTranslationLyric(
                object,
                "[00:01.000]新翻译");

        LyricInfoContract.Payload payload = LyricInfoContract.parse(object.toString());
        assertEquals("[00:01.000]新翻译", payload.translationLyric);
        assertEquals(false, object.has("translatedLyric"));
    }

    @Test
    public void confirmedNoLyricNeedsAStatedReason() throws Exception {
        JSONObject confirmed = new JSONObject()
                .put("songName", "Song")
                .put("noLyric", true)
                .put("lyric", "")
                .put("noLyricReason", "userConfirmed");
        assertNull(LyricInfoContract.parse(confirmed.toString()));
        assertTrue(LyricInfoContract.isConfirmedNoLyric(confirmed.toString()));

        // QQ Music sets noLyric from an empty lyric field, also while the lyric is loading.
        JSONObject loading = new JSONObject()
                .put("songName", "Song")
                .put("noLyric", true)
                .put("lyric", "");
        assertFalse(LyricInfoContract.isConfirmedNoLyric(loading.toString()));
        assertFalse(LyricInfoContract.isConfirmedNoLyric(
                new JSONObject(confirmed.toString()).put("noLyric", false).toString()));
        assertFalse(LyricInfoContract.isConfirmedNoLyric(
                new JSONObject(confirmed.toString()).put("noLyricReason", " ").toString()));
        assertFalse(LyricInfoContract.isConfirmedNoLyric("{\"noLyricReason\": broken"));
        assertFalse(LyricInfoContract.isConfirmedNoLyric(null));
    }
}
