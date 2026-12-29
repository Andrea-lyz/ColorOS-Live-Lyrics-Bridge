package io.github.andrealtb.lockscreenlyrics;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class MediaTitleLyricSettingTest {
    @Test
    public void lyricsStayInTitlesByDefaultAndForConfigsSavedBeforeTheSettings() {
        Map<String, Object> stored = new HashMap<>(LyricUiConfigCodec.encode(LyricUiConfig.defaults()));
        stored.remove(LyricUiConfigCodec.FLUID_CLOUD_TITLE_LYRIC_ENABLED);
        stored.remove(LyricUiConfigCodec.MEDIA_PANEL_TITLE_LYRIC_ENABLED);
        stored.remove(LyricUiConfigCodec.NOTIFICATION_CARD_TITLE_LYRIC_ENABLED);
        LyricUiConfig decoded = LyricUiConfigCodec.decode(stored, LyricUiConfig.defaults(), false);
        assertTrue(decoded.fluidCloudTitleLyricEnabled);
        assertTrue(decoded.mediaPanelTitleLyricEnabled);
        assertTrue(decoded.notificationCardTitleLyricEnabled);
    }

    /** Guards against a crossed key: each switch must come back as itself. */
    @Test
    public void eachSettingIsStoredOnItsOwn() {
        LyricUiConfig fluidOff = roundTrip(
                LyricUiConfig.defaults().buildUpon().fluidCloudTitleLyricEnabled(false).build());
        assertFalse(fluidOff.fluidCloudTitleLyricEnabled);
        assertTrue(fluidOff.mediaPanelTitleLyricEnabled && fluidOff.notificationCardTitleLyricEnabled);
        LyricUiConfig panelOff = roundTrip(
                LyricUiConfig.defaults().buildUpon().mediaPanelTitleLyricEnabled(false).build());
        assertFalse(panelOff.mediaPanelTitleLyricEnabled);
        assertTrue(panelOff.fluidCloudTitleLyricEnabled && panelOff.notificationCardTitleLyricEnabled);
        LyricUiConfig cardOff = roundTrip(
                LyricUiConfig.defaults().buildUpon().notificationCardTitleLyricEnabled(false).build());
        assertFalse(cardOff.notificationCardTitleLyricEnabled);
        assertTrue(cardOff.fluidCloudTitleLyricEnabled && cardOff.mediaPanelTitleLyricEnabled);
    }

    private static LyricUiConfig roundTrip(LyricUiConfig config) {
        return LyricUiConfigCodec.decode(
                new HashMap<>(LyricUiConfigCodec.encode(config)), LyricUiConfig.defaults(), true);
    }

    @Test
    public void presetsKeepTheSettings() {
        LyricUiConfig off = LyricUiConfig.defaults().buildUpon()
                .fluidCloudTitleLyricEnabled(false)
                .mediaPanelTitleLyricEnabled(false)
                .notificationCardTitleLyricEnabled(false)
                .build();
        assertEquals(LyricUiPreset.detect(LyricUiConfig.defaults()), LyricUiPreset.detect(off));
        for (LyricUiPreset preset : LyricUiPreset.values()) {
            LyricUiConfig applied = preset.apply(off);
            assertFalse(preset.name(), applied.fluidCloudTitleLyricEnabled
                    || applied.mediaPanelTitleLyricEnabled
                    || applied.notificationCardTitleLyricEnabled);
        }
    }

    @Test
    public void entranceIsUnchangedWhileLyricsStayInTitles() {
        assertEquals(52, OplusMediaPolicyHooks.lyricEntrance(0, true, true));
        assertEquals(0, OplusMediaPolicyHooks.lyricEntrance(0, false, true));
        assertEquals(48, OplusMediaPolicyHooks.lyricEntrance(48, true, true));
    }

    /** 4 is panoramic AOD and 16 the lock screen lyrics: neither may follow this setting. */
    @Test
    public void turningLyricsOffRemovesOnlyTheMediaPanelEntrance() {
        assertEquals(4 | 16, OplusMediaPolicyHooks.lyricEntrance(0, true, false));
        assertEquals(4 | 16, OplusMediaPolicyHooks.lyricEntrance(52, false, false));
        assertEquals(16, OplusMediaPolicyHooks.lyricEntrance(48, false, false));
        assertEquals(16, OplusMediaPolicyHooks.lyricEntrance(16, false, false));
        assertEquals(0, OplusMediaPolicyHooks.lyricEntrance(0, false, false));
    }
}
