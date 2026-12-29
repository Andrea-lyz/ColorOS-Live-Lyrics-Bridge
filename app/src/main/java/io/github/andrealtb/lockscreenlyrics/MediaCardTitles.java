package io.github.andrealtb.lockscreenlyrics;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * What the media cards of one plugin generation show as title and content.
 *
 * <p>As soon as a song has lyric lines the vendor card writes the current lyric as its title and
 * {@code song - artist} as its content; it has no switch for that. With lyrics turned off this
 * class answers with what the card shows for a song without lyrics: song and artist. The setting
 * is separate for Fluid Cloud cards and for the card on the lock screen and in the notification
 * shade ({@code isNotificationCard}). A card whose state cannot be read is never changed.</p>
 *
 * <p>Song and artist come from the card's own view model, so the text always belongs to that card's
 * player. Which properties hold them is not visible in the obfuscated model; it follows from the
 * content text the vendor builds from exactly these two values.</p>
 */
final class MediaCardTitles {
    private static final String SEPARATOR = " - ";
    private static final String NOTIFICATION_CARD = ", isNotificationCard=true";

    /** A vendor text to write again because the text to show for it changed. */
    static final class Rewrite {
        final Object switcher;
        final String vendorText;

        Rewrite(Object switcher, String vendorText) {
            this.switcher = switcher;
            this.vendorText = vendorText;
        }
    }

    private static final class Text {
        final WeakReference<Object> switcher;
        Card card;
        boolean written;
        String vendor;
        String shown;

        Text(Object switcher) {
            this.switcher = new WeakReference<>(switcher);
        }
    }

    private static final class Card {
        final WeakReference<Object> viewModel;
        Text title;
        Text content;
        WeakReference<Object> uiConfig = new WeakReference<>(null);
        boolean notificationCard;

        Card(Object viewModel) {
            this.viewModel = new WeakReference<>(viewModel);
        }
    }

    private static final class Names {
        final MediaCardTitleTargets.Value song;
        final MediaCardTitleTargets.Value artist;

        Names(MediaCardTitleTargets.Value song, MediaCardTitleTargets.Value artist) {
            this.song = song;
            this.artist = artist;
        }
    }

    final MediaCardTitleTargets targets;
    private final Map<Object, Text> texts = new WeakHashMap<>();
    private boolean fluidCloudLyric;
    private boolean notificationCardLyric;
    /** Property pairs that explained every content text so far; usually one after the first. */
    private List<Names> names = Collections.emptyList();
    private MediaCardTitleTargets.Value uiConfig;

    MediaCardTitles(
            MediaCardTitleTargets targets, boolean fluidCloudLyric, boolean notificationCardLyric) {
        this.targets = targets;
        this.fluidCloudLyric = fluidCloudLyric;
        this.notificationCardLyric = notificationCardLyric;
    }

    /** Returns true when a setting changed; {@link #staleTexts} then lists what to rewrite. */
    synchronized boolean setLyricEnabled(boolean fluidCloud, boolean notificationCard) {
        boolean changed = fluidCloudLyric != fluidCloud || notificationCardLyric != notificationCard;
        fluidCloudLyric = fluidCloud;
        notificationCardLyric = notificationCard;
        return changed;
    }

    synchronized void onCardCreated(Object card, Object viewModel) throws ReflectiveOperationException {
        Card created = new Card(viewModel);
        for (java.lang.reflect.Field field : targets.switcherFields) {
            Object switcher = field.get(card);
            Object tag = switcher == null ? null : targets.switcherTag.get(switcher);
            if (!(tag instanceof String)) continue;
            Text text = texts.computeIfAbsent(switcher, Text::new);
            if (((String) tag).startsWith("title")) {
                created.title = text;
            } else if (((String) tag).startsWith("content")) {
                created.content = text;
            } else {
                continue;
            }
            text.card = created;
        }
    }

    /** Records what the vendor writes and returns what the switcher should show for it. */
    synchronized String onVendorText(Object switcher, String vendorText)
            throws ReflectiveOperationException {
        Text text = texts.computeIfAbsent(switcher, Text::new);
        text.written = true;
        text.vendor = vendorText;
        text.shown = vendorText;
        text.shown = textToShow(text);
        return text.shown;
    }

    /**
     * The title to rewrite after a content write, or null. The vendor writes the title first, so
     * the content is what confirms song and artist: on the first lyric card, and when the lyric
     * lines of the next song arrive before its name.
     */
    synchronized Rewrite staleTitleAfter(Object contentSwitcher) throws ReflectiveOperationException {
        Text text = texts.get(contentSwitcher);
        if (text == null || text.card == null || text.card.content != text) {
            return null;
        }
        return staleRewrite(text.card.title);
    }

    synchronized List<Rewrite> staleTexts() throws ReflectiveOperationException {
        List<Rewrite> rewrites = new ArrayList<>();
        for (Text text : texts.values()) {
            Rewrite rewrite = staleRewrite(text);
            if (rewrite != null) rewrites.add(rewrite);
        }
        return rewrites;
    }

    private Rewrite staleRewrite(Text text) throws ReflectiveOperationException {
        Object switcher = text == null || !text.written ? null : text.switcher.get();
        return switcher == null || Objects.equals(text.shown, textToShow(text))
                ? null
                : new Rewrite(switcher, text.vendor);
    }

    private String textToShow(Text text) throws ReflectiveOperationException {
        Card card = text.card;
        Object viewModel = card == null ? null : card.viewModel.get();
        if (viewModel == null || keepsLyric(card, viewModel)) {
            return text.vendor;
        }
        learnNames(viewModel, card.content == null ? null : card.content.vendor);
        String song = commonValue(viewModel, true);
        if (song == null || song.trim().isEmpty()) return text.vendor;
        if (text == card.title) return song;
        String artist = commonValue(viewModel, false);
        if (!(song + SEPARATOR + artist).equals(text.vendor)) return text.vendor;
        return artist == null ? "" : artist;
    }

    /** Also true for a card that cannot be told apart, so it keeps the vendor text. */
    private boolean keepsLyric(Card card, Object viewModel) throws ReflectiveOperationException {
        if (fluidCloudLyric && notificationCardLyric) return true;
        if (uiConfig == null) {
            for (MediaCardTitleTargets.Value value : targets.viewModelValues) {
                if (targets.uiConfigClass.isInstance(value.read(viewModel))) {
                    uiConfig = value;
                    break;
                }
            }
        }
        Object config = uiConfig == null ? null : uiConfig.read(viewModel);
        if (config == null) return true;
        if (card.uiConfig.get() != config) {
            card.notificationCard = String.valueOf(config).contains(NOTIFICATION_CARD);
            card.uiConfig = new WeakReference<>(config);
        }
        return card.notificationCard ? notificationCardLyric : fluidCloudLyric;
    }

    private void learnNames(Object viewModel, String contentText) throws ReflectiveOperationException {
        if (names.size() == 1 || contentText == null || !contentText.contains(SEPARATOR)) return;
        List<Names> matches = new ArrayList<>();
        if (names.isEmpty()) {
            for (MediaCardTitleTargets.Value song : targets.viewModelValues) {
                Object songValue = song.read(viewModel);
                if (!(songValue instanceof String) || !contentText.startsWith(songValue + SEPARATOR)) {
                    continue;
                }
                String rest = contentText.substring(((String) songValue).length() + SEPARATOR.length());
                for (MediaCardTitleTargets.Value artist : targets.viewModelValues) {
                    if (artist != song && rest.equals(artist.read(viewModel))) {
                        matches.add(new Names(song, artist));
                    }
                }
            }
        } else {
            for (Names pair : names) {
                if (contentText.equals(pair.song.read(viewModel) + SEPARATOR + pair.artist.read(viewModel))) {
                    matches.add(pair);
                }
            }
        }
        // No match means the content is older than the model right now; keep what is known.
        if (!matches.isEmpty()) names = matches;
    }

    /** The song or artist when all remaining pairs agree on it, otherwise null. */
    private String commonValue(Object viewModel, boolean song) throws ReflectiveOperationException {
        String common = null;
        for (int i = 0; i < names.size(); i++) {
            Names pair = names.get(i);
            Object value = (song ? pair.song : pair.artist).read(viewModel);
            if (!(value instanceof String) || i > 0 && !value.equals(common)) return null;
            common = (String) value;
        }
        return common;
    }
}
