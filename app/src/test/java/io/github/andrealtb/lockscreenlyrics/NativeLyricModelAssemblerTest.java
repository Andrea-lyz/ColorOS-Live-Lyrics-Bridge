package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import io.github.andrealtb.lockscreenlyrics.render.LyricTimingMode;
import io.github.andrealtb.lockscreenlyrics.render.WordLine;
import io.github.andrealtb.lockscreenlyrics.render.WordLyricModel;

/**
 * Behavior coverage for the Phase 6 slice 5 native lyric payload assembler:
 * inline word-timed parsing, official display aliases, indexed supplemental
 * translation merging, nearby-translation propagation, and the lyrics-core
 * fallback for line-timed payloads.
 */
public final class NativeLyricModelAssemblerTest {
    private static final LyricParseTraceSink SILENT = new LyricParseTraceSink() {
        @Override
        public boolean traceEnabled() {
            return false;
        }

        @Override
        public void trace(String message) {
        }

        @Override
        public void onCoreParseFailure(boolean primarySource, Throwable failure) {
        }
    };

    private static NativeLyricModelAssembler assembler() {
        return new NativeLyricModelAssembler(SILENT);
    }

    @Test
    public void snapshotWithoutRawLyricBuildsModelAndSelectsExactCurrentRow() throws Exception {
        String lrc = "[00:00.000]previous\n[00:01.000]current\n[00:02.000]next\n";
        for (int index = 0; index < 3; index++) {
            org.json.JSONObject json = new org.json.JSONObject().put("lyric", lrc)
                    .put("displayMode", "sentence-window-v1").put("currentLine", index);
            LyricInfoContract.Payload payload = LyricInfoContract.parse(json.toString());
            String source = SentenceWindowContract.renderSource(payload);
            assertTrue(LyricInfoContract.containsTimedLrc(source));
            WordLyricModel model = assembler().assemble(source, true, payload.lyric, true, "").model;
            assertEquals(3, model.lines.size());
            assertEquals(index, model.indexOfLine(model.findActiveLine(payload.snapshotPositionMillis)));
            assertEquals(index, SentenceWindowContract.visualIndex(payload.snapshotPositionMillis, index, 2));
        }
        LyricInfoContract.Payload music = LyricInfoContract.parse(
                new org.json.JSONObject().put("lyric", lrc).toString());
        assertEquals("", SentenceWindowContract.renderSource(music));
        assertEquals(2, SentenceWindowContract.visualIndex(-1L, 0, 2));
    }

    @Test
    public void assemblesWordTimedPayloadWithAliasesAndSupplementalTranslations() {
        String raw = "[00:01.000] <00:01.000>Hel <00:01.300>lo<00:01.800>\n"
                + "[00:01.000]你好\n"
                + "[00:05.000] <00:05.000>Wor<00:05.400>ld<00:05.900>\n"
                + "[00:05.000]世界\n"
                + "[00:09.000] <00:09.000>Wie <00:09.200>der <00:09.400>sehen<00:09.900>\n";
        String display = "[00:01.000]Hello\n"
                + "[00:01.000]你好\n"
                + "[00:05.000]World\n"
                + "[00:05.000]世界\n";
        String translation = "[00:09.030]再次见到你\n";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                LyricInfoContract.containsTimedLrc(raw),
                display,
                LyricInfoContract.containsTimedLrc(display),
                translation);

        WordLyricModel model = result.model;
        assertEquals(3, model.lines.size());
        assertEquals("inline-lrc", model.parserName);

        WordLine hello = model.lines.get(0);
        assertEquals(1_000L, hello.timeMillis);
        assertEquals("Hello", hello.displayText);
        assertEquals("你好", hello.translation);
        assertEquals("Hel lo", hello.text);

        WordLine world = model.lines.get(1);
        assertEquals(5_000L, world.timeMillis);
        assertEquals("World", world.displayText);
        assertEquals("世界", world.translation);
        assertEquals("Wor ld", world.text);

        WordLine wiedersehen = model.lines.get(2);
        assertEquals(9_000L, wiedersehen.timeMillis);
        assertEquals("再次见到你", wiedersehen.translation);

        assertEquals(2, result.aliasesApplied);
        assertEquals("Hello", result.firstAlias);
        assertEquals(0, result.supplementalDisplayAdded);
        assertEquals(1, result.supplementalTranslationAdded);

        assertEquals(2, model.officialLines.size());
        assertEquals(hello, model.officialLines.get(0));
        assertEquals(world, model.officialLines.get(1));
    }

    @Test
    public void propagatesNearbyTranslationsAcrossRepeatedLines() {
        String raw = "[00:10.000] <00:10.000>Re <00:10.200>peat<00:10.800>\n"
                + "[00:10.000]重复\n"
                + "[00:20.000] <00:20.000>Mid <00:20.200>dle<00:20.800>\n"
                + "[00:40.000] <00:40.000>Re <00:40.200>peat<00:40.800>\n";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                LyricInfoContract.containsTimedLrc(raw),
                raw,
                LyricInfoContract.containsTimedLrc(raw),
                "");

        assertEquals(3, result.model.lines.size());
        assertEquals("重复", result.model.lines.get(0).translation);
        assertEquals("重复", result.model.lines.get(2).translation);
        assertTrue(result.propagatedTranslations >= 1);
    }

    @Test
    public void fallsBackToLyricsCoreForLineTimedPayload() {
        String raw = "[00:01.00]Hello\n[00:01.00]你好\n[00:05.00]World\n";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                LyricInfoContract.containsTimedLrc(raw),
                "",
                false,
                "");

        assertEquals("lyrics-core", result.model.parserName);
        assertTrue(result.model.lines.size() >= 2);
        WordLine hello = result.model.lines.get(0);
        assertEquals(1_000L, hello.timeMillis);
        assertEquals("你好", hello.translation);
        assertEquals(0, result.aliasesApplied);
        assertEquals(0, result.supplementalDisplayAdded);
        assertEquals(0, result.supplementalTranslationAdded);
    }

    @Test
    public void nativeDisplayWithoutRawSourceBuildsLineTimedModel() {
        String display = "[00:01.000]Hello world\n[00:05.000]Next line\n";
        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                "", false, display, true, "[00:01.000]你好世界\n");

        assertEquals(2, result.model.lines.size());
        WordLine hello = result.model.lines.get(0);
        assertEquals("Hello world", hello.text);
        assertEquals(1_000L, hello.timeMillis);
        assertEquals(LyricTimingMode.LINE_TIMED, hello.timingMode);
        assertEquals(1, hello.words.size());
        assertEquals("你好世界", hello.translation);
        assertEquals(0, result.supplementalDisplayAdded);
        assertEquals(1, result.supplementalTranslationAdded);
        assertEquals(LyricTimingMode.LINE_TIMED, result.model.lines.get(1).timingMode);
        assertEquals(5_000L, result.model.lines.get(1).timeMillis);
    }

    @Test
    public void completeSourceReplacesNativeLineTimingWithRealWordTiming() {
        String display = "[00:01.000]Hello world\n[00:05.000]Next line\n";
        String raw = "[00:01.000]<00:01.000>Hello <00:02.000>world<00:03.000>\n"
                + "[00:05.000]Next line\n";
        NativeLyricModelAssembler parser = assembler();
        WordLyricModel nativeModel = parser.assemble(
                "", false, display, true, "").model;
        WordLyricModel completeModel = parser.assemble(
                raw, true, display, true, "").model;

        assertEquals(2, nativeModel.lines.size());
        assertEquals(LyricTimingMode.LINE_TIMED, nativeModel.lines.get(0).timingMode);
        assertEquals(1, nativeModel.lines.get(0).words.size());
        WordLine timed = completeModel.lines.get(0);
        assertEquals(LyricTimingMode.WORD_TIMED, timed.timingMode);
        assertEquals(2, timed.words.size());
        assertEquals(2_000L, timed.words.get(1).timeMillis);
        assertEquals("Hello world", timed.displayText);
    }

    @Test
    public void untimedRawFieldDoesNotBlockTheValidNativeDisplay() {
        String display = "[00:01.000]Current song\n[00:05.000]Next line\n";
        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                "unusable raw text", false, display, true, "");

        assertEquals(2, result.model.lines.size());
        assertEquals("Current song", result.model.lines.get(0).text);
        assertEquals(LyricTimingMode.LINE_TIMED, result.model.lines.get(0).timingMode);
        assertEquals(0, result.supplementalDisplayAdded);
    }

    @Test
    public void explicitTranslationLaneIsNotFilteredByBridgeContentText() {
        String raw = "[00:01.000]Hello\n[00:05.000]World\n";
        String translation = "[00:01.000]以下歌词翻译由 Salt Player 提供\n";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                LyricInfoContract.containsTimedLrc(raw),
                raw,
                LyricInfoContract.containsTimedLrc(raw),
                translation);

        assertEquals(2, result.model.lines.size());
        assertEquals("以下歌词翻译由 Salt Player 提供",
                result.model.lines.get(0).translation);
    }

    @Test
    public void untimedPayloadProducesEmptyModel() {
        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                "plain text without timing",
                false,
                "",
                false,
                "");
        assertNotNull(result.model);
        assertTrue(result.model.lines.isEmpty());
        assertEquals(0, result.aliasesApplied);
        assertEquals(0, result.supplementalDisplayAdded);
        assertEquals(0, result.supplementalTranslationAdded);
        assertEquals(0, result.propagatedTranslations);
        assertNull(result.model.findActiveLine(1_000L));
    }

    @Test
    public void skipsSupplementalMergeWhenDisplayEqualsRaw() {
        String raw = "[00:01.000] <00:01.000>Hel <00:01.300>lo<00:01.800>\n";
        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                true,
                raw,
                true,
                "");
        assertEquals(1, result.model.lines.size());
        assertEquals(0, result.supplementalDisplayAdded);
    }

    @Test
    public void qqFrenchWordTimedLinesKeepDelayedFirstWordInsideTheLine() {
        String raw = "[00:07.228]<00:07.668>L'océan<00:08.084>sera"
                + "<00:08.508>mon<00:08.832>cavalier<00:09.592>\n"
                + "[00:11.209]<00:11.713>Couronnée<00:12.656>de"
                + "<00:12.976>lumière<00:13.488>\n"
                + "[01:08.208]<01:08.664>Condamnée<01:09.263>douce-"
                + "<01:10.023>amère<01:10.656>\n"
                + "[01:40.737]<01:41.272>Même<01:41.472>après"
                + "<01:41.760>la<01:41.959>fin<01:42.199>du"
                + "<01:42.415>spectacle<01:42.776>\n"
                + "[01:50.938]<01:51.482>Décidée<01:51.947>et"
                + "<01:52.362>sincère<01:53.274>";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                true,
                raw,
                true,
                "");

        assertEquals(5, result.model.lines.size());
        assertEquals("L'océan sera mon cavalier", result.model.lines.get(0).text);
        assertEquals(4, result.model.lines.get(0).words.size());
        assertEquals("Couronnée de lumière", result.model.lines.get(1).text);
        assertEquals("Condamnée douce-amère", result.model.lines.get(2).text);
        assertEquals("Même après la fin du spectacle", result.model.lines.get(3).text);
        assertEquals("Décidée et sincère", result.model.lines.get(4).text);
    }

    @Test
    public void kugouTitleAliasDoesNotBecomeFirstLyricTranslation() {
        String raw = "[ti:回家的路 The Long Way Home]\n"
                + "[00:00.670]<00:00.670>当<00:00.903>你<00:01.150>走"
                + "<00:01.723>上<00:02.074>回<00:02.425>家"
                + "<00:02.776>的<00:03.127>路<00:03.479>";
        String display = "[00:00.700]回家的路 The Long Way Home - HOYO-MiX\n"
                + "[00:00.670]当你走上回家的路\n"
                + "[00:08.670]" + LyricTextSanitizer.ZERO_WIDTH_SPACE;

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                true,
                display,
                true,
                "");

        assertEquals(1, result.model.lines.size());
        WordLine firstLyric = result.model.lines.get(0);
        assertEquals("当你走上回家的路", firstLyric.text);
        assertEquals("", firstLyric.translation);
        assertEquals(3, result.model.officialLines.size());
        assertNull(result.model.officialLines.get(0));
        assertEquals(firstLyric, result.model.officialLines.get(1));
        assertNull(result.model.officialLines.get(2));
    }

    @Test
    public void kugouOpeningTitleSlotReusesDelayedRealFirstLineWithoutTranslation() {
        String raw = "[00:00.290]<00:00.290>Lyrics by<00:00.377>\n"
                + "[00:00.300]<00:00.300>Composed by<00:00.399>\n"
                + "[00:00.670]<00:00.670>当<00:00.903>你<00:01.150>走"
                + "<00:01.723>上<00:02.074>回<00:02.425>家"
                + "<00:02.776>的<00:03.127>路<00:03.479>";
        String display = "[00:00.700]回家的路 The Long Way Home - HOYO-MiX\n"
                + "[00:00.290]Lyrics by\n"
                + "[00:00.300]Composed by\n"
                + "[00:00.670]当你走上回家的路\n"
                + "[00:08.670]" + LyricTextSanitizer.ZERO_WIDTH_SPACE;

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw, true, display, true, "");
        WordLine firstLyric = result.model.lines.get(2);

        assertEquals("当你走上回家的路", firstLyric.text);
        assertEquals("", firstLyric.translation);
        assertEquals(firstLyric, result.model.officialLines.get(0));
        assertNull(result.model.officialLines.get(3));
        assertEquals(0, result.model.adapterIndexOfLine(firstLyric));
        assertEquals(firstLyric, result.model.lineAtBoundRow(
                0, "回家的路 The Long Way Home - HOYO-MiX", 700L));
    }

    @Test
    public void ordinaryOfficialTranslationAliasStillAttaches() {
        String raw = "[00:01.000]<00:01.000>Hello<00:01.800>";
        String display = "[00:01.030]你好";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                true,
                display,
                true,
                "");

        assertEquals(1, result.model.lines.size());
        assertEquals("你好", result.model.lines.get(0).translation);
    }

    @Test
    public void zeroWidthTailPlaceholderKeepsOfficialSlotAlignment() {
        String raw = "[01:53.274]<01:53.458>La<01:53.658>ballerine"
                + "<01:53.970>solitaire<01:54.434>sera<01:55.250>la"
                + "<01:55.530>clef<01:57.346>";
        String display = "[01:53.270]La ballerine solitaire sera la clef\n"
                + "[02:01.270]" + LyricTextSanitizer.ZERO_WIDTH_SPACE;

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw,
                true,
                display,
                true,
                "");

        assertEquals(1, result.model.lines.size());
        assertEquals(2, result.model.officialLines.size());
        assertEquals(result.model.lines.get(0), result.model.officialLines.get(0));
        assertNull(result.model.officialLines.get(1));
    }

    @Test
    public void nbspTailPlaceholderKeepsSlotWithoutCreatingTranslation() {
        String raw = "[00:01.000]<00:01.000>Hello<00:01.800>";
        String display = "[00:01.000]Hello\n[00:02.000]\u00A0";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw, true, display, true, "");

        assertEquals(1, result.model.lines.size());
        assertEquals(0, result.model.translationCount());
        assertEquals(2, result.model.officialLines.size());
        assertEquals(result.model.lines.get(0), result.model.officialLines.get(0));
        assertNull(result.model.officialLines.get(1));
    }
    @Test
    public void bracketedAdlibKeepsFollowingNativeAndModelIndicesAligned() {
        String raw = "[00:00.000]<00:00.000>Opening<00:01.000>\n"
                + "[01:31.440]<01:31.440>[so simple and clean]<01:36.110>\n"
                + "[01:36.660]<01:36.660>The daily things like this<01:40.290>\n"
                + "[01:40.290]<01:40.290>and that and what is what<01:41.880>";
        String display = OplusLyricNormalizer.normalizeForOfficialList(raw);
        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw, true, display, true, "");
        io.github.andrealtb.lockscreenlyrics.render.OfficialLyricDataset nativeRows =
                result.model.officialDataset;

        assertEquals(result.model.officialLines.size(), nativeRows.size());
        assertEquals(5, nativeRows.size());
        WordLine daily = result.model.findActiveLine(97_945L);
        assertEquals("The daily things like this", daily.text);
        assertEquals(2, result.model.adapterIndexOfLine(daily));
        assertEquals(daily, result.model.lineAtBoundRow(2, nativeRows.textAt(2),
                nativeRows.timeMillisAt(2)));
    }

    @Test
    public void censoredWordTimedRowBindsToTimeAlignedOfficialDisplayVariant() {
        // NetEase YRC censors the word while the display LRC keeps it, and the two
        // sources disagree on the row start by a few hundred milliseconds.
        String raw = "[00:51.770]<00:51.770>His <00:52.300>happiness<00:59.000>\n"
                + "[01:00.440]<01:00.440>And <01:01.000>mindless <01:01.500>*** "
                + "<01:02.000>is <01:02.500>how <01:03.000>he <01:03.500>feels<01:07.000>\n"
                + "[01:07.850]<01:07.850>When <01:08.300>it's <01:08.800>time<01:11.000>\n";
        String display = "[00:51.660]His happiness\n"
                + "[01:00.210]And mindless sex is how he feels\n"
                + "[01:07.820]When it's time\n";

        NativeLyricModelAssembler.AssemblyResult result = assembler().assemble(
                raw, true, display, true, "");
        WordLyricModel model = result.model;

        assertEquals(3, model.lines.size());
        assertEquals(3, model.officialLines.size());
        WordLine censored = model.lines.get(1);
        assertEquals(censored, model.officialLines.get(1));
        String nativeText = io.github.andrealtb.lockscreenlyrics.render.WordLyricRenderSupport
                .normalizeLine("And mindless sex is how he feels");
        assertTrue(model.matchesOfficialDisplayAlias(1, nativeText));
        assertEquals(censored, model.lineAtAdapterIndexMatchingText(1, nativeText));
        assertEquals(censored, model.lineAtBoundRow(1, nativeText, 60_210L));
        assertEquals(model.lines.get(2), model.officialLines.get(2));
    }

    /** Every native row must resolve to a line that spells it, or it is drawn blank. */
    private static void assertEveryRowHasItsLine(WordLyricModel model, String... rows) {
        assertEquals(rows.length, model.officialLines.size());
        for (int i = 0; i < rows.length; i++) {
            WordLine line = model.officialLines.get(i);
            assertNotNull("row " + i + " is blank: " + rows[i], line);
            assertEquals(rows[i], line.text);
            assertEquals(i, model.indexOfLine(line));
        }
    }

    @Test
    public void loneRowWithoutWordTimingKeepsItsOwnLine() {
        String raw = "[00:36.000]<00:36.000>너를<00:36.400>사랑해<00:37.000>\n"
                + "[00:37.210]있었나\n"
                + "[00:38.500]<00:38.500>그대로<00:38.900>있어<00:39.500>";
        String display = "[00:36.000]너를사랑해\n[00:37.210]있었나\n[00:38.500]그대로있어";

        WordLyricModel model = assembler().assemble(raw, true, display, true, "").model;

        assertEveryRowHasItsLine(model, "너를사랑해", "있었나", "그대로있어");
        assertEquals("", model.lines.get(0).translation);
        assertEquals(LyricTimingMode.LINE_TIMED, model.lines.get(1).timingMode);
        assertEquals(38_500L, model.lines.get(1).endTimeMillis);
    }

    @Test
    public void creditRowsBeforeWordTimedLyricsKeepTheirLines() {
        String raw = "[00:00.000]作词: 姚若龙\n[00:01.000]作曲: 林俊杰\n"
                + "[00:17.230]<00:17.230>泪<00:17.500>有<00:17.800>点<00:18.100>咸<00:18.600>";
        String display = "[00:00.000]作词: 姚若龙\n[00:01.000]作曲: 林俊杰\n[00:17.230]泪有点咸";

        assertEveryRowHasItsLine(
                assembler().assemble(raw, true, display, true, "").model,
                "作词: 姚若龙", "作曲: 林俊杰", "泪有点咸");
    }

    @Test
    public void rowsThatStartCloseTogetherKeepTheirLines() {
        String lyric = "[00:44.880]Lock me up and throw away the key\n"
                + "[00:45.000]Give me tough love\n"
                + "[00:49.000]Tell nobody I control you";

        assertEveryRowHasItsLine(
                assembler().assemble(lyric, true, lyric, true, "").model,
                "Lock me up and throw away the key",
                "Give me tough love",
                "Tell nobody I control you");
    }

    @Test
    public void repeatedRowBindsToItsOwnTimeInsteadOfAnEarlierRepeat() {
        String lyric = "[00:10.000]Give me tough love\n"
                + "[00:44.880]Lock me up and throw away the key\n"
                + "[00:45.000]Give me tough love\n"
                + "[00:49.000]Tell nobody I control you";

        WordLyricModel model = assembler().assemble(lyric, true, lyric, true, "").model;

        assertEquals(10_000L, model.officialLines.get(0).timeMillis);
        assertEquals(45_000L, model.officialLines.get(2).timeMillis);
    }

    @Test
    public void restoredRowLeavesTheRealTranslationToTheTranslationLane() {
        String raw = "[00:36.000]<00:36.000>너를<00:36.400>사랑해<00:37.000>\n[00:37.210]있었나";
        String display = "[00:36.000]너를사랑해\n[00:37.210]있었나";
        String translation = "[00:36.000]我爱你\n[00:37.210]有过吗";

        WordLyricModel model = assembler().assemble(raw, true, display, true, translation).model;

        assertEquals("我爱你", model.officialLines.get(0).translation);
        assertEquals("有过吗", model.officialLines.get(1).translation);
    }

    @Test
    public void delayedTranslationWithoutItsOwnRowStillAttaches() {
        String raw = "[00:01.000]<00:01.000>Hello <00:01.400>world<00:01.900>\n[00:01.900]你好世界";
        String display = "[00:01.000]Hello world";

        WordLyricModel model = assembler().assemble(raw, true, display, true, "").model;

        assertEveryRowHasItsLine(model, "Hello world");
        assertEquals("你好世界", model.lines.get(0).translation);
    }

    @Test
    public void separatelyTimedSpacesStayInTheLine() {
        String raw = "[01:30.980]<01:30.980>木星も<01:31.300> <01:31.350>月も<01:31.700> "
                + "<01:31.750>突き抜けなきゃ<01:33.000>";
        String display = "[01:30.980]木星も 月も 突き抜けなきゃ";

        WordLine line = assembler().assemble(raw, true, display, true, "").model.lines.get(0);

        assertEquals("木星も 月も 突き抜けなきゃ", line.text);
        assertEquals(3, line.words.size());
        assertEquals(93_000L, line.endTimeMillis);
    }
}
