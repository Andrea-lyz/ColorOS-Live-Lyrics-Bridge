package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.andrealtb.lockscreenlyrics.render.LyricTimingMode;
import io.github.andrealtb.lockscreenlyrics.render.WordLine;
import java.util.ArrayList;
import org.junit.Test;

public final class LyricModelTraceSupportTest {
    @Test
    public void logLineDescriptionKeepsTimingWithoutLyricContent() {
        WordLine line = new WordLine(
                1_000L, "main lane sample", new ArrayList<>(), 3_500L, LyricTimingMode.LINE_TIMED);
        line.displayText = "display lane sample";
        line.translation = "translation lane sample";

        String safe = LyricModelTraceSupport.describeWordLineForLog(line);

        assertTrue(safe.contains("time=00:01.000 end=00:03.500 mode=LINE_TIMED words=0"));
        assertTrue(safe.contains("text=" + LyricModelTraceSupport.describeSensitiveText(line.text)));
        assertTrue(safe.contains("translation=chars=23,hash="));
        assertFalse(safe.contains("lane sample"));
    }

    @Test
    public void traceKeepsStructureWithoutLyricContent() {
        String raw = "raw-split#4 [00:01.000]private lyric token=secret1234567890123456";
        String safe = LyricModelTraceSupport.sanitizeTraceMessage(raw);

        assertTrue(safe.startsWith("raw-split#4"));
        assertTrue(safe.contains("chars="));
        assertTrue(safe.contains("hash="));
        assertFalse(safe.contains("private lyric"));
        assertFalse(safe.contains("secret1234567890123456"));
    }
}
