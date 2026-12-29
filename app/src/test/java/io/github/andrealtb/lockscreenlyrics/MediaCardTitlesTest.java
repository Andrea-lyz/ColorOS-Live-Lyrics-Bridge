package io.github.andrealtb.lockscreenlyrics;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Fakes follow the two shapes in the plugin: ColorOS 17 (tag first, immediate flag) and 16. */
public final class MediaCardTitlesTest {
    static final class LiveAlertTextView {
    }

    static final class UiConfig {
        final boolean notificationCard;

        UiConfig(boolean notificationCard) {
            this.notificationCard = notificationCard;
        }

        @Override
        public String toString() {
            return "UIConfig(needDisplayStroke=false, isNotificationCard=" + notificationCard
                    + ", allowTransition=true)";
        }
    }

    /** Wrapper and interface flow types both occur in the view model. */
    interface StateFlow {
        Object getValue();
    }

    static final class Flow implements StateFlow {
        Object value;

        Flow(Object value) {
            this.value = value;
        }

        @Override
        public Object getValue() {
            return value;
        }
    }

    static final class ViewModel {
        final StateFlow config;
        final Object scope = new Object();
        final Flow appName = new Flow("Player");
        final Flow lines = new Flow(new ArrayList<>());
        final Flow artist = new Flow("Artist");
        final Flow deviceName = new Flow("Artist");
        final Flow song = new Flow("Song");

        ViewModel(boolean notificationCard) {
            config = new Flow(new UiConfig(notificationCard));
        }
    }

    static final class PageEntity {
        final Flow visible = new Flow(true);
    }

    static final class Switcher17 {
        final String tag;
        String pending;
        LiveAlertTextView current;

        Switcher17(String tag, LiveAlertTextView a, LiveAlertTextView b) {
            this.tag = tag;
            current = a;
        }

        static void layout(LiveAlertTextView view, boolean wrap) {
        }

        void block(boolean block) {
        }

        void show(String text, boolean immediate) {
            pending = text;
        }
    }

    static final class Card17 {
        // Declared content first: field order says nothing about which one is the title.
        final Switcher17 content;
        final Switcher17 title;
        final ViewModel model;

        Card17(StringBuilder context, ViewModel model, PageEntity entity) {
            this.model = model;
            String suffix = ((UiConfig) model.config.getValue()).notificationCard ? "_Ntf" : "_Bar";
            title = new Switcher17("title" + suffix, new LiveAlertTextView(), new LiveAlertTextView());
            content = new Switcher17("content" + suffix, new LiveAlertTextView(), new LiveAlertTextView());
        }
    }

    static final class Switcher16 {
        final String tag;
        String pending;

        Switcher16(LiveAlertTextView a, LiveAlertTextView b, String tag) {
            this.tag = tag;
        }

        void show(String text) {
            pending = text;
        }
    }

    static final class Card16 {
        final Switcher16 a;
        final Switcher16 z;

        Card16(StringBuilder context, ViewModel model) {
            z = new Switcher16(new LiveAlertTextView(), new LiveAlertTextView(), "title");
            a = new Switcher16(new LiveAlertTextView(), new LiveAlertTextView(), "content");
        }
    }

    static final class CardWithoutModel {
        final Switcher17 title = new Switcher17("title_Bar", null, null);
        final Switcher17 content = new Switcher17("content_Bar", null, null);

        CardWithoutModel(StringBuilder context, PageEntity entity) {
        }
    }

    private final ViewModel model = new ViewModel(false);
    private final Card17 card = new Card17(new StringBuilder(), model, new PageEntity());
    private MediaCardTitles titles;

    private void start(boolean fluidCloudLyric) throws Exception {
        start(fluidCloudLyric, true);
    }

    private void start(boolean fluidCloudLyric, boolean notificationCardLyric) throws Exception {
        titles = new MediaCardTitles(
                MediaCardTitleTargets.bind(Card17.class, UiConfig.class), fluidCloudLyric, notificationCardLyric);
        titles.onCardCreated(card, model);
    }

    @Test
    public void bindsBothPluginShapes() {
        MediaCardTitleTargets c17 = MediaCardTitleTargets.bind(Card17.class, UiConfig.class);
        assertEquals(1, c17.viewModelParameter);
        assertEquals(6, c17.viewModelValues.size());
        assertEquals("tag", c17.switcherTag.getName());
        assertEquals("show", c17.setText.getName());
        assertEquals(2, c17.setText.getParameterCount());

        MediaCardTitleTargets c16 = MediaCardTitleTargets.bind(Card16.class, UiConfig.class);
        assertEquals("tag", c16.switcherTag.getName());
        assertEquals(1, c16.setText.getParameterCount());
    }

    @Test
    public void refusesACardWhoseShapeChanged() {
        for (Class<?> type : new Class<?>[] {CardWithoutModel.class, ViewModel.class}) {
            try {
                MediaCardTitleTargets.bind(type, UiConfig.class);
                fail(type.getSimpleName());
            } catch (IllegalStateException expected) {
                // The hooks then stay out and the vendor text is kept.
            }
        }
    }

    @Test
    public void lyricsOnKeepsEveryVendorText() throws Exception {
        start(true);
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        assertEquals("Song - Artist", titles.onVendorText(card.content, "Song - Artist"));
        assertNull(titles.staleTitleAfter(card.content));
        assertTrue(titles.staleTexts().isEmpty());
    }

    @Test
    public void lyricsOffShowsSongAndArtist() throws Exception {
        start(false);
        // The vendor writes the title first; the content then tells which properties hold the names.
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        assertEquals("Artist", titles.onVendorText(card.content, "Song - Artist"));
        MediaCardTitles.Rewrite title = titles.staleTitleAfter(card.content);
        assertSame(card.title, title.switcher);
        assertEquals("Song", titles.onVendorText(title.switcher, title.vendorText));
        assertNull(titles.staleTitleAfter(card.content));

        assertEquals("Song", titles.onVendorText(card.title, "the next lyric"));
        assertEquals("Song", titles.onVendorText(card.title, "Song - Artist"));
        // Without lyric lines the vendor already writes the plain values.
        assertEquals("Song", titles.onVendorText(card.title, "Song"));
        assertEquals("Artist", titles.onVendorText(card.content, "Artist"));
    }

    @Test
    public void anotherPropertyWithTheArtistsTextIsDroppedOnTheNextSong() throws Exception {
        start(false);
        titles.onVendorText(card.content, "Song - Artist");
        model.song.value = "Next";
        model.artist.value = "Someone";
        assertEquals("Next", titles.onVendorText(card.title, "next lyric"));
        assertEquals("Someone", titles.onVendorText(card.content, "Next - Someone"));
    }

    @Test
    public void lyricLinesArrivingBeforeTheNextNameAreCorrectedByTheContent() throws Exception {
        start(false);
        titles.onVendorText(card.content, "Song - Artist");
        assertEquals("Song", titles.onVendorText(card.title, "first line of the next song"));
        model.song.value = "Next";
        titles.onVendorText(card.content, "Next - Artist");
        MediaCardTitles.Rewrite title = titles.staleTitleAfter(card.content);
        assertEquals("Next", titles.onVendorText(title.switcher, title.vendorText));
    }

    @Test
    public void changingTheSettingUpdatesOpenCardsBothWays() throws Exception {
        start(true);
        titles.onVendorText(card.title, "a lyric");
        titles.onVendorText(card.content, "Song - Artist");

        assertTrue(titles.setLyricEnabled(false, true));
        assertEquals(List.of("Artist", "Song"), rewriteAll());
        assertTrue(titles.setLyricEnabled(true, true));
        assertEquals(List.of("Song - Artist", "a lyric"), rewriteAll());
    }

    @Test
    public void textsWrittenInsideTheCardConstructorAreCorrectedAfterwards() throws Exception {
        titles = new MediaCardTitles(MediaCardTitleTargets.bind(Card17.class, UiConfig.class), false, true);
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        assertEquals("Song - Artist", titles.onVendorText(card.content, "Song - Artist"));
        titles.onCardCreated(card, model);
        assertEquals(List.of("Artist", "Song"), rewriteAll());
    }

    @Test
    public void turningOffFluidCloudKeepsLyricsOnTheLockScreenCard() throws Exception {
        start(false, true);
        Card17 lockCard = addLockScreenCard();
        assertEquals("Artist", titles.onVendorText(card.content, "Song - Artist"));
        assertEquals("Song", titles.onVendorText(card.title, "a lyric"));
        assertEquals("a lyric", titles.onVendorText(lockCard.title, "a lyric"));
        assertEquals("Song - Artist", titles.onVendorText(lockCard.content, "Song - Artist"));
        assertNull(titles.staleTitleAfter(lockCard.content));
    }

    @Test
    public void turningOffTheLockScreenCardKeepsLyricsInFluidCloud() throws Exception {
        start(true, false);
        Card17 lockCard = addLockScreenCard();
        titles.onVendorText(lockCard.title, "a lyric");
        assertEquals("Artist", titles.onVendorText(lockCard.content, "Song - Artist"));
        MediaCardTitles.Rewrite title = titles.staleTitleAfter(lockCard.content);
        assertEquals("Song", titles.onVendorText(title.switcher, title.vendorText));
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        assertEquals("Song - Artist", titles.onVendorText(card.content, "Song - Artist"));
    }

    @Test
    public void changingOneSettingRewritesOnlyItsOwnCards() throws Exception {
        start(true, true);
        Card17 lockCard = addLockScreenCard();
        for (Card17 each : List.of(card, lockCard)) {
            titles.onVendorText(each.title, "a lyric");
            titles.onVendorText(each.content, "Song - Artist");
        }
        assertTrue(titles.setLyricEnabled(true, false));
        for (MediaCardTitles.Rewrite rewrite : titles.staleTexts()) {
            assertTrue(rewrite.switcher == lockCard.title || rewrite.switcher == lockCard.content);
        }
        assertEquals(2, titles.staleTexts().size());
        assertFalse(titles.setLyricEnabled(true, false));
    }

    private Card17 addLockScreenCard() throws Exception {
        // The hooks hold the view model weakly; the card keeps it alive as in the plugin.
        ViewModel lockModel = new ViewModel(true);
        Card17 lockCard = new Card17(new StringBuilder(), lockModel, new PageEntity());
        titles.onCardCreated(lockCard, lockModel);
        return lockCard;
    }

    @Test
    public void cardsWithUnknownStateOrNamesKeepTheVendorText() throws Exception {
        start(false);
        titles.onVendorText(card.content, "Song - Artist");
        model.song.value = "";
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        model.song.value = "Song";
        ((Flow) model.config).value = null;
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        titles.setLyricEnabled(false, false);
        assertEquals("a lyric", titles.onVendorText(card.title, "a lyric"));
        Switcher17 other = new Switcher17("title_Bar", null, null);
        assertEquals("a lyric", titles.onVendorText(other, "a lyric"));
    }

    @Test
    public void eachPlayersCardUsesItsOwnNames() throws Exception {
        start(false);
        titles.onVendorText(card.content, "Song - Artist");
        ViewModel second = new ViewModel(false);
        second.song.value = "Other song";
        Card17 secondCard = new Card17(new StringBuilder(), second, new PageEntity());
        titles.onCardCreated(secondCard, second);
        assertEquals("Other song", titles.onVendorText(secondCard.title, "a lyric"));
        assertEquals("Song", titles.onVendorText(card.title, "a lyric"));
    }

    @Test
    public void colorOs16CardIsHandledTheSameWay() throws Exception {
        Card16 card16 = new Card16(new StringBuilder(), model);
        titles = new MediaCardTitles(MediaCardTitleTargets.bind(Card16.class, UiConfig.class), false, true);
        titles.onCardCreated(card16, model);
        assertEquals("Artist", titles.onVendorText(card16.a, "Song - Artist"));
        assertEquals("Song", titles.onVendorText(card16.z, "a lyric"));
    }

    /** Rewrites as the hooks do, content before title only for a stable order in the assertion. */
    private List<String> rewriteAll() throws Exception {
        List<String> shown = new ArrayList<>(List.of("", ""));
        List<MediaCardTitles.Rewrite> rewrites = titles.staleTexts();
        assertEquals(2, rewrites.size());
        for (MediaCardTitles.Rewrite rewrite : rewrites) {
            shown.set(rewrite.switcher == card.content ? 0 : 1,
                    titles.onVendorText(rewrite.switcher, rewrite.vendorText));
        }
        assertTrue(titles.staleTexts().isEmpty());
        return shown;
    }
}
