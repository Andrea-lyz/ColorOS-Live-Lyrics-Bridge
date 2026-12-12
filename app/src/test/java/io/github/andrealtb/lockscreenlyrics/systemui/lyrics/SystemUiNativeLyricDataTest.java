package io.github.andrealtb.lockscreenlyrics.systemui.lyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public final class SystemUiNativeLyricDataTest {
    /** Mirrors the setter shape of C17 {@code OplusMediaLyricData}. */
    public static final class FakeLyricData {
        public String oriLyric = "[00:01.00]old line";
        public int lines = 1;

        public void setOriLyric(String value) {
            oriLyric = value;
            lines = value == null || value.trim().isEmpty() ? 0 : 1;
        }
    }

    public static final class NoSetter {
        public String oriLyric = "[00:01.00]old line";
    }

    @Test
    public void confirmedNoLyricEmptiesTheNativeLines() {
        FakeLyricData data = new FakeLyricData();
        assertSame(data, SystemUiNativeLyricData.clearLyricLines(data));
        assertEquals("", data.oriLyric);
        assertEquals(0, data.lines);
    }

    @Test
    public void otherShapesAndNullAreLeftAlone() {
        NoSetter data = new NoSetter();
        assertSame(data, SystemUiNativeLyricData.clearLyricLines(data));
        assertEquals("[00:01.00]old line", data.oriLyric);
        assertNull(SystemUiNativeLyricData.clearLyricLines(null));
    }
}
