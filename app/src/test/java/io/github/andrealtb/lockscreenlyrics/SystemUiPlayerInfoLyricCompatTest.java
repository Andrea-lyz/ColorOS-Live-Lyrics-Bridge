package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.media.MediaMetadata;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.andrealtb.lockscreenlyrics.systemui.lyrics.PlayerInfoLyricCarryOver;

/**
 * C17 {@code loadPlayerMediaDataInBg} hands {@code onMediaDataLoaded} a media data whose lyric is
 * the empty default. The compat hook reads SystemUI's {@code mediaEntries} and moves the same
 * track's lyric data onto the incoming media data before SystemUI stores it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class SystemUiPlayerInfoLyricCompatTest {
    private static final String KUWO = "cn.kuwo.player";

    @Test
    public void sameTrackReloadKeepsTheExistingLyricData() {
        FakeLyric lyric = new FakeLyric(Arrays.asList("a", "b", "c"), "[00:00.00]a");
        FakeManager manager = new FakeManager();
        manager.mediaEntries.put("key", media(KUWO, "Song", "Artist", "42", lyric));
        FakeMediaData incoming = media(KUWO, "Song", "Artist", "42", FakeLyric.emptyDefault());

        PlayerInfoLyricCarryOver.Basis basis =
                SystemUiPlayerInfoLyricCompat.carryOver(manager, "key", "key", incoming);

        assertEquals(PlayerInfoLyricCarryOver.Basis.MEDIA_ID, basis);
        assertSame(lyric, incoming.ex.lyric);
    }

    @Test
    public void oldKeyIsUsedWhenTheKeyIsNotYetStored() {
        FakeLyric lyric = new FakeLyric(Arrays.asList("a", "b"), "[00:00.00]a");
        FakeManager manager = new FakeManager();
        manager.mediaEntries.put("old", media(KUWO, "Song", "Artist", null, lyric));
        FakeMediaData incoming = media(KUWO, "Song", "Artist", null, FakeLyric.emptyDefault());

        assertEquals(
                PlayerInfoLyricCarryOver.Basis.TITLE_ARTIST,
                SystemUiPlayerInfoLyricCompat.carryOver(manager, "new", "old", incoming));
        assertSame(lyric, incoming.ex.lyric);
    }

    @Test
    public void newTrackKeepsItsEmptyLyric() {
        FakeManager manager = new FakeManager();
        manager.mediaEntries.put("key", media(KUWO, "Song", "Artist", "42", new FakeLyric(Arrays.asList("a"), "x")));
        FakeLyric empty = FakeLyric.emptyDefault();
        FakeMediaData incoming = media(KUWO, "Next", "Artist", "43", empty);

        assertNull(SystemUiPlayerInfoLyricCompat.carryOver(manager, "key", "key", incoming));
        assertSame(empty, incoming.ex.lyric);
    }

    @Test
    public void missingEntryCarriesNothing() {
        FakeLyric empty = FakeLyric.emptyDefault();
        FakeMediaData incoming = media(KUWO, "Song", "Artist", "42", empty);

        assertNull(SystemUiPlayerInfoLyricCompat.carryOver(new FakeManager(), "key", "key", incoming));
        assertSame(empty, incoming.ex.lyric);
    }

    @Test
    public void findsOnlyTheReasonOverloadOfOnMediaDataLoaded() {
        Method method = SystemUiPlayerInfoLyricCompat.findMediaDataLoaded(FakeManager.class);

        assertNotNull(method);
        assertEquals(4, method.getParameterCount());
        assertEquals(String.class, method.getParameterTypes()[3]);
    }

    private static FakeMediaData media(
            String packageName, String song, String artist, String mediaId, FakeLyric lyric) {
        MediaMetadata.Builder builder = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, song);
        if (mediaId != null) {
            builder.putString(MediaMetadata.METADATA_KEY_MEDIA_ID, mediaId);
        }
        return new FakeMediaData(packageName, song, artist, new FakeEx(builder.build(), 261_000L, lyric));
    }

    /** Stands in for SystemUI's {@code LegacyMediaDataManagerImpl}. */
    public static final class FakeManager {
        private final Map<String, Object> mediaEntries = new LinkedHashMap<>();

        public void onMediaDataLoaded(String key, String oldKey, Object data) {
        }

        public void onMediaDataLoaded(String key, String oldKey, Object data, String reason) {
        }
    }

    /** Stands in for {@code MediaData}. */
    public static final class FakeMediaData {
        final String packageName;
        final CharSequence song;
        final CharSequence artist;
        final FakeEx ex;

        FakeMediaData(String packageName, CharSequence song, CharSequence artist, FakeEx ex) {
            this.packageName = packageName;
            this.song = song;
            this.artist = artist;
            this.ex = ex;
        }

        public String getPackageName() {
            return packageName;
        }

        public CharSequence getSong() {
            return song;
        }

        public CharSequence getArtist() {
            return artist;
        }

        public FakeEx getMediaDataEx() {
            return ex;
        }
    }

    /** Stands in for {@code OplusMediaDataEx}. */
    public static final class FakeEx {
        final MediaMetadata metadata;
        final long duration;
        FakeLyric lyric;

        FakeEx(MediaMetadata metadata, long duration, FakeLyric lyric) {
            this.metadata = metadata;
            this.duration = duration;
            this.lyric = lyric;
        }

        public MediaMetadata getMetadata() {
            return metadata;
        }

        public long getDuration() {
            return duration;
        }

        public FakeLyric getLyricData() {
            return lyric;
        }

        public void setLyricData(FakeLyric lyric) {
            this.lyric = lyric;
        }
    }

    /** Stands in for {@code OplusMediaLyricData}. */
    public static final class FakeLyric {
        final List<String> lines;
        final String oriLyric;

        FakeLyric(List<String> lines, String oriLyric) {
            this.lines = lines;
            this.oriLyric = oriLyric;
        }

        static FakeLyric emptyDefault() {
            return new FakeLyric(Collections.emptyList(), null);
        }

        public List<String> getLines() {
            return lines;
        }

        public String getOriLyric() {
            return oriLyric;
        }
    }
}
