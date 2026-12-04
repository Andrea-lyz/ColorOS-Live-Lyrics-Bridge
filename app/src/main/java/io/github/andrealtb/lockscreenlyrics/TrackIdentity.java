package io.github.andrealtb.lockscreenlyrics;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TrackIdentity {
    private static final String[] SALT_RELAY_SEPARATORS = {
            " - ",
            " – ",
            " — "
    };
    // Live-lyric composites also use a spaced pipe. Kept apart from the Salt relay and LRC [ti]
    // separators so those existing parsers do not start splitting on it.
    private static final String[] COMPOSITE_SEPARATORS = {
            " - ",
            " – ",
            " — ",
            " | "
    };
    private static final String[] TIGHT_RELAY_SEPARATORS = {
            "-",
            "–",
            "—",
            "|"
    };

    private static final Pattern CONTENT_RATING_SUFFIX = Pattern.compile(
            "(?i)\\s*[\\[\\(（【]\\s*(?:explicit|clean)"
                    + "\\s*[\\]\\)）】]\\s*$");
    private static final Pattern SAME_RECORDING_EDITION_SUFFIX = Pattern.compile(
            "(?i)\\s*[\\(（]\\s*from\\s+the\\s+vault"
                    + "\\s*[\\)）]\\s*$");
    private static final Pattern BRACKETED_FEATURE_SUFFIX = Pattern.compile(
            "(?i)\\s*[\\[\\(（【]\\s*"
                    + "(?:feat(?:uring)?|ft)\\.?\\s+.*"
                    + "[\\]\\)）】]\\s*$");
    private static final Pattern BARE_FEATURE_SUFFIX = Pattern.compile(
            "(?i)\\s+(?:feat(?:uring)?|ft)\\.?\\s+.*$");
    private static final Pattern FEATURED_ARTIST_SUFFIX = Pattern.compile(
            "(?i)\\s*[\\[\\(（【]\\s*"
                    + "(?:feat(?:uring)?|ft)\\.?\\s+(.+?)"
                    + "[\\]\\)）】]\\s*$");
    private static final Pattern ARTIST_FEATURE_SEPARATOR = Pattern.compile(
            "(?i)\\s+(?:feat(?:uring)?|ft)\\.?\\s+");
    private static final Pattern ARTIST_SEPARATOR = Pattern.compile(
            "\\s*[/,&;·•‧∙⋅・"
                    + "，；、]\\s*");
    private static final Pattern TRANSLATED_TITLE_SUFFIX = Pattern.compile(
            "^(.*?)[\\(（]([^\\)）]+)[\\)）]\\s*$");
    private static final Pattern TIME_OF_DAY_TITLE_SEPARATOR = Pattern.compile(
            "(?i)(?<!\\d)(\\d{1,2})\\s*:\\s*(\\d{2})(?=\\s*(?:a\\.?m\\.?|p\\.?m\\.?)\\b)");
    private static final Pattern VERSION_MARKER = Pattern.compile(
            "(?i)(?:live|remix|remaster(?:ed)?|version|edit|acoustic|demo|"
                    + "instrumental|karaoke|cover|sped\\s*up|slowed|reverb|radio|"
                    + "现场|版本|重制|混音|"
                    + "伴奏|纯音乐|翻唱|"
                    + "カバー)");

    private TrackIdentity() {
    }

    static String buildKey(String title, String artist) {
        return normalizeTitle(title) + '|' + normalizeComponent(artist);
    }

    static String buildLrcHintKey(String titleTag, String artistTag) {
        String title = titleTag == null ? "" : titleTag.trim();
        String artist = artistTag == null ? "" : artistTag.trim();
        if (title.isEmpty()) {
            return "";
        }
        if (artist.isEmpty()) {
            int separatorIndex = -1;
            String matchedSeparator = null;
            for (String separator : SALT_RELAY_SEPARATORS) {
                int candidateIndex = title.indexOf(separator);
                if (candidateIndex > 0
                        && candidateIndex + separator.length() < title.length()
                        && (separatorIndex < 0 || candidateIndex < separatorIndex)) {
                    separatorIndex = candidateIndex;
                    matchedSeparator = separator;
                }
            }
            if (separatorIndex > 0 && matchedSeparator != null) {
                artist = title.substring(separatorIndex + matchedSeparator.length()).trim();
                title = title.substring(0, separatorIndex).trim();
            }
        }
        return buildKey(title, artist);
    }

    static boolean matchesHintKey(String hintKey, String actualKey) {
        String[] hint = splitKey(hintKey);
        String[] actual = splitKey(actualKey);
        if (!titlesMatch(hint[0], actual[0])) {
            return false;
        }
        // LRC files frequently provide [ti] without [ar]. A missing artist is unknown,
        // not evidence that the lyric belongs to a different song.
        return hint[1].isEmpty()
                || actual[1].isEmpty()
                || artistsMatch(hint[1], actual[1])
                || artistsMatchWhenOnlyFeaturedArtistsAreMissing(
                hint[0], actual[0], hint[1], actual[1]);
    }

    static SaltRelayIdentity parseSaltRelayArtist(String compositeArtist) {
        if (compositeArtist == null) {
            return null;
        }
        String value = compositeArtist.trim();
        int separatorIndex = -1;
        String matchedSeparator = null;
        for (String separator : SALT_RELAY_SEPARATORS) {
            int candidateIndex = value.indexOf(separator);
            if (candidateIndex > 0
                    && (separatorIndex < 0 || candidateIndex < separatorIndex)) {
                separatorIndex = candidateIndex;
                matchedSeparator = separator;
            }
        }
        if (separatorIndex < 0 || matchedSeparator == null) {
            return null;
        }

        String artist = value.substring(0, separatorIndex).trim();
        String title = value.substring(separatorIndex + matchedSeparator.length()).trim();
        if (artist.isEmpty() || title.isEmpty()) {
            return null;
        }
        return new SaltRelayIdentity(title, artist);
    }

    static boolean relayIdentityMatchesHint(SaltRelayIdentity identity, String hintKey) {
        return identity != null
                && hintKey != null
                && !hintKey.isEmpty()
                && matchesHintKey(hintKey, buildKey(identity.title, identity.artist));
    }

    public static boolean isBlankDisplayText(CharSequence text) {
        if (text == null || text.length() == 0) {
            return true;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (!Character.isWhitespace(ch)
                    && ch != '\u00A0'
                    && ch != '\u200B'
                    && ch != '\u200C'
                    && ch != '\u200D'
                    && ch != '\u2060'
                    && ch != '\uFEFF'
                    && ch != '\u3000') {
                return false;
            }
        }
        return true;
    }

    /**
     * Matches composite Bluetooth/car/relay artist fields carrying both song title and artist in
     * either order ({@code "Artist - Title"}, {@code "Title - Artist"}, {@code "Title-Artist"},
     * {@code "Artist-Title"}) against a canonical {@code title|artist} hint key.
     */
    static boolean compositeArtistMatchesHint(String compositeArtist, String hintKey) {
        if (isBlankDisplayText(compositeArtist) || hintKey == null || hintKey.isEmpty()) {
            return false;
        }
        String[] hint = splitKey(hintKey);
        if (hint[0].isEmpty()) {
            return false;
        }
        String trimmed = compositeArtist.trim();
        if (matchesCompositeSplit(trimmed, COMPOSITE_SEPARATORS, hintKey, hint)
                || matchesCompositeSplit(trimmed, TIGHT_RELAY_SEPARATORS, hintKey, hint)) {
            return true;
        }
        // Fallback when composite artist embeds extra album/edition suffix alongside title and artist.
        if (!hint[1].isEmpty() && !artistsMatch(hint[1], normalizeComponent(trimmed))) {
            String compactComposite = compactToken(trimmed);
            String compactTitle = compactToken(hint[0]);
            String compactArtist = compactToken(hint[1]);
            // One-character tokens occur inside unrelated names too often to prove anything.
            if (compactTitle.length() >= 2
                    && compactArtist.length() >= 2
                    && compactContainsDistinctPair(compactComposite, compactTitle, compactArtist)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether an incoming artist field carries the expected song title either directly
     * (e.g. car/Bluetooth lyric mode sets {@code artist = title}) or as the left component of a
     * composite string such as {@code "Title - Artist"} or {@code "Title - Album"}.
     */
    static boolean artistCarriesTrackTitle(String incomingArtist, String expectedTitle) {
        if (isBlankDisplayText(incomingArtist) || isBlankDisplayText(expectedTitle)) {
            return false;
        }
        String normExpectedTitle = normalizeTitle(expectedTitle);
        if (normExpectedTitle.isEmpty()) {
            return false;
        }
        String trimmed = incomingArtist.trim();
        if (titlesMatch(normExpectedTitle, normalizeTitle(trimmed))) {
            return true;
        }
        String[] parts = splitFirstComposite(trimmed, COMPOSITE_SEPARATORS);
        if (parts == null) {
            parts = splitFirstComposite(trimmed, TIGHT_RELAY_SEPARATORS);
        }
        return parts != null && titlesMatch(normExpectedTitle, normalizeTitle(parts[0]));
    }

    static boolean isSwappedTitleAndArtist(String expectedArtist, String incomingTitle) {
        String normExpectedArtist = normalizeComponent(expectedArtist);
        return !normExpectedArtist.isEmpty()
                && !isBlankDisplayText(incomingTitle)
                && artistsMatch(normExpectedArtist, normalizeComponent(incomingTitle));
    }

    static boolean isSameArtist(String expectedArtist, String incomingArtist) {
        String normExpectedArtist = normalizeComponent(expectedArtist);
        String normIncomingArtist = normalizeComponent(incomingArtist);
        return !normExpectedArtist.isEmpty()
                && !normIncomingArtist.isEmpty()
                && artistsMatch(normExpectedArtist, normIncomingArtist);
    }

    /**
     * Detects car/Bluetooth/status-bar live-lyric updates whose text alone proves the expected
     * track: the player places the current lyric line in {@code incomingTitle} and moves both the
     * expected title and artist into {@code incomingArtist} ({@code "Title - Artist"},
     * {@code "Artist - Title"}, {@code "Title | Artist"}), or combines them in
     * {@code incomingTitle} ({@code "Title - Artist"} with a blank or unchanged artist).
     *
     * <p>An artist field carrying only the expected title is deliberately excluded; see
     * {@link #isWeakLiveLyricInTitleIdentity}.
     */
    public static boolean isLiveLyricInTitleIdentity(
            String expectedTitle,
            String expectedArtist,
            String incomingTitle,
            String incomingArtist) {
        if (isBlankDisplayText(expectedTitle) || isBlankDisplayText(incomingTitle)) {
            return false;
        }
        String expectedKey = buildKey(expectedTitle, expectedArtist);
        String actualKey = buildKey(incomingTitle, incomingArtist);
        if (matchesHintKey(expectedKey, actualKey)) {
            return false;
        }
        if (isSwappedTitleAndArtist(expectedArtist, incomingTitle)) {
            return false;
        }
        if ((isBlankDisplayText(incomingArtist)
                || isSameArtist(expectedArtist, incomingArtist)
                || artistCarriesTrackTitle(incomingArtist, expectedTitle))
                && compositeArtistMatchesHint(incomingTitle, expectedKey)) {
            return true;
        }
        if (isBlankDisplayText(incomingArtist)) {
            return false;
        }
        String normExpectedArtist = normalizeComponent(expectedArtist);
        if (!normExpectedArtist.isEmpty()
                && artistsMatch(normExpectedArtist, normalizeComponent(incomingArtist))) {
            return false;
        }
        return compositeArtistMatchesHint(incomingArtist, expectedKey);
    }

    /**
     * The incoming artist carries only the expected title ({@code artist = "Title"},
     * {@code "Title - Album"} or a hyphen-joined prefix). A later track by an artist whose name
     * equals or starts with the previous title has the same shape (for example the song "Queen"
     * followed by a track by Queen), so this is never sufficient on its own: callers must add
     * independent evidence such as an exact lyric line of the bound track or an unchanged album.
     */
    public static boolean isWeakLiveLyricInTitleIdentity(
            String expectedTitle,
            String expectedArtist,
            String incomingTitle,
            String incomingArtist) {
        if (isBlankDisplayText(expectedTitle)
                || isBlankDisplayText(incomingTitle)
                || isBlankDisplayText(incomingArtist)
                || normalizeComponent(expectedArtist).isEmpty()) {
            return false;
        }
        if (matchesHintKey(
                buildKey(expectedTitle, expectedArtist),
                buildKey(incomingTitle, incomingArtist))
                || isSwappedTitleAndArtist(expectedArtist, incomingTitle)
                || isSameArtist(expectedArtist, incomingArtist)
                || isLiveLyricInTitleIdentity(
                        expectedTitle, expectedArtist, incomingTitle, incomingArtist)) {
            return false;
        }
        return artistCarriesTrackTitle(incomingArtist, expectedTitle);
    }

    public static boolean isBlankTitleSameTrackMutation(
            String expectedTitle,
            String expectedArtist,
            String incomingTitle,
            String incomingArtist) {
        if (isBlankDisplayText(expectedTitle)
                || !isBlankDisplayText(incomingTitle)
                || isBlankDisplayText(incomingArtist)) {
            return false;
        }
        String expectedKey = buildKey(expectedTitle, expectedArtist);
        return compositeArtistMatchesHint(incomingArtist, expectedKey)
                || artistCarriesTrackTitle(incomingArtist, expectedTitle)
                || isSameArtist(expectedArtist, incomingArtist);
    }

    private static boolean compactContainsDistinctPair(String composite, String a, String b) {
        String longer = a.length() >= b.length() ? a : b;
        String shorter = a.length() >= b.length() ? b : a;
        int idx = composite.indexOf(longer);
        if (idx < 0) {
            return false;
        }
        String remainder = composite.substring(0, idx) + composite.substring(idx + longer.length());
        return remainder.contains(shorter);
    }

    static boolean isLiveLyricInTitleCandidateNeedingTextCheck(
            String expectedTitle,
            String expectedArtist,
            String incomingTitle,
            String incomingArtist) {
        if (isBlankDisplayText(expectedTitle) || isBlankDisplayText(incomingTitle)) {
            return false;
        }
        String expectedKey = buildKey(expectedTitle, expectedArtist);
        String actualKey = buildKey(incomingTitle, incomingArtist);
        if (matchesHintKey(expectedKey, actualKey)) {
            return false;
        }
        if (isSwappedTitleAndArtist(expectedArtist, incomingTitle)) {
            return false;
        }
        return artistCarriesTrackTitle(incomingArtist, expectedTitle)
                || isSameArtist(expectedArtist, incomingArtist);
    }

    private static boolean matchesCompositeSplit(
            String value,
            String[] separators,
            String hintKey,
            String[] hint) {
        for (String separator : separators) {
            int searchFrom = 1;
            while (searchFrom < value.length() - separator.length()) {
                int idx = value.indexOf(separator, searchFrom);
                if (idx <= 0 || idx + separator.length() >= value.length()) {
                    break;
                }
                String left = value.substring(0, idx).trim();
                String right = value.substring(idx + separator.length()).trim();
                if (!left.isEmpty() && !right.isEmpty()) {
                    // Salt Player order: "Artist - Title"
                    if (matchesHintKey(hintKey, buildKey(right, left))) {
                        return true;
                    }
                    // QQ / NetEase / KuWo / Car lyric order: "Title - Artist"
                    if (matchesHintKey(hintKey, buildKey(left, right))) {
                        return true;
                    }
                    // When hint has no artist, accept either side matching title cleanly.
                    if (hint[1].isEmpty()
                            && (titlesMatch(hint[0], normalizeTitle(left))
                            || titlesMatch(hint[0], normalizeTitle(right)))) {
                        return true;
                    }
                }
                searchFrom = idx + separator.length();
            }
        }
        return false;
    }

    private static String[] splitFirstComposite(String value, String[] separators) {
        int bestIndex = -1;
        String bestSeparator = null;
        for (String separator : separators) {
            int idx = value.indexOf(separator);
            if (idx > 0
                    && idx + separator.length() < value.length()
                    && (bestIndex < 0 || idx < bestIndex)) {
                bestIndex = idx;
                bestSeparator = separator;
            }
        }
        if (bestIndex <= 0 || bestSeparator == null) {
            return null;
        }
        String left = value.substring(0, bestIndex).trim();
        String right = value.substring(bestIndex + bestSeparator.length()).trim();
        if (left.isEmpty() || right.isEmpty()) {
            return null;
        }
        return new String[]{left, right};
    }

    private static String compactToken(String value) {
        String normalized = normalizeComponent(value);
        StringBuilder compact = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                compact.append(ch);
            }
        }
        return compact.toString();
    }

    static String[] splitKey(String key) {
        String value = key == null ? "" : key;
        int separator = value.indexOf('|');
        if (separator < 0) {
            return new String[]{value, ""};
        }
        return new String[]{
                value.substring(0, separator),
                value.substring(separator + 1)
        };
    }

    private static String normalizeTitle(String title) {
        String normalized = normalizeComponent(title);
        normalized = TIME_OF_DAY_TITLE_SEPARATOR.matcher(normalized).replaceAll("$1 $2");
        Matcher matcher = CONTENT_RATING_SUFFIX.matcher(normalized);
        while (matcher.find()) {
            normalized = normalized.substring(0, matcher.start()).trim();
            matcher = CONTENT_RATING_SUFFIX.matcher(normalized);
        }
        matcher = SAME_RECORDING_EDITION_SUFFIX.matcher(normalized);
        while (matcher.find()) {
            normalized = normalized.substring(0, matcher.start()).trim();
            matcher = SAME_RECORDING_EDITION_SUFFIX.matcher(normalized);
        }
        return normalized;
    }

    private static boolean titlesMatch(String hintTitle, String actualTitle) {
        if (hintTitle.equals(actualTitle)) {
            return true;
        }
        String hintBase = stripFeatureSuffix(hintTitle);
        String actualBase = stripFeatureSuffix(actualTitle);
        if (hintBase.equals(actualBase)) {
            return true;
        }
        return stripTranslatedTitleSuffix(hintBase).equals(actualBase)
                || hintBase.equals(stripTranslatedTitleSuffix(actualBase));
    }

    private static String stripFeatureSuffix(String title) {
        String normalized = title == null ? "" : title;
        Matcher bracketed = BRACKETED_FEATURE_SUFFIX.matcher(normalized);
        if (bracketed.find()) {
            return normalized.substring(0, bracketed.start()).trim();
        }
        Matcher bare = BARE_FEATURE_SUFFIX.matcher(normalized);
        if (bare.find()) {
            return normalized.substring(0, bare.start()).trim();
        }
        return normalized;
    }

    private static String stripTranslatedTitleSuffix(String title) {
        String normalized = title == null ? "" : title;
        Matcher matcher = TRANSLATED_TITLE_SUFFIX.matcher(normalized);
        if (!matcher.matches()) {
            return normalized;
        }
        String base = matcher.group(1).trim();
        String suffix = matcher.group(2).trim();
        if ((!containsAsciiLetter(base) && !containsJapaneseKana(base))
                || !containsNonAsciiLetter(suffix)
                || VERSION_MARKER.matcher(suffix).find()) {
            return normalized;
        }
        return base;
    }

    private static boolean containsJapaneseKana(String value) {
        final int hiraganaBlockStartCodePoint = 0x3040;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if ((ch >= hiraganaBlockStartCodePoint && ch <= 'ゟ')
                    || (ch >= '゠' && ch <= 'ヿ')
                    || (ch >= 'ｦ' && ch <= 'ﾝ')) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAsciiLetter(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsNonAsciiLetter(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch > 0x7f && Character.isLetter(ch)) {
                return true;
            }
        }
        return false;
    }

    private static boolean artistsMatch(String hintArtist, String actualArtist) {
        if (hintArtist.equals(actualArtist)) {
            return true;
        }
        Set<String> hintArtists = splitArtists(hintArtist);
        Set<String> actualArtists = splitArtists(actualArtist);
        return !hintArtists.isEmpty() && hintArtists.equals(actualArtists);
    }

    private static boolean artistsMatchWhenOnlyFeaturedArtistsAreMissing(
            String hintTitle,
            String actualTitle,
            String hintArtist,
            String actualArtist) {
        Set<String> hintArtists = splitArtists(hintArtist);
        Set<String> actualArtists = splitArtists(actualArtist);
        if (hintArtists.isEmpty()
                || actualArtists.isEmpty()
                || !hintArtists.containsAll(actualArtists)) {
            return false;
        }

        Set<String> missingArtists = new TreeSet<>(hintArtists);
        missingArtists.removeAll(actualArtists);
        if (missingArtists.isEmpty()) {
            return true;
        }

        Set<String> featuredArtists = featuredArtistsFromTitle(hintTitle);
        if (featuredArtists.isEmpty()) {
            featuredArtists = featuredArtistsFromTitle(actualTitle);
        }
        return !featuredArtists.isEmpty() && featuredArtists.containsAll(missingArtists);
    }

    private static Set<String> featuredArtistsFromTitle(String title) {
        Matcher matcher = FEATURED_ARTIST_SUFFIX.matcher(title == null ? "" : title);
        return matcher.find() ? splitArtists(matcher.group(1)) : new TreeSet<>();
    }

    private static Set<String> splitArtists(String artist) {
        String normalized = ARTIST_FEATURE_SEPARATOR.matcher(
                artist == null ? "" : artist).replaceAll("/");
        Set<String> artists = new TreeSet<>();
        for (String part : ARTIST_SEPARATOR.split(normalized)) {
            String value = normalizeComponent(part);
            if (!value.isEmpty()) {
                artists.add(value);
            }
        }
        return artists;
    }

    private static String normalizeComponent(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        StringBuilder normalized = new StringBuilder(trimmed.length());
        boolean inWhitespace = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char character = trimmed.charAt(i);
            if (character == '‘'
                    || character == '’'
                    || character == 'ʼ'
                    || character == '＇') {
                character = '\'';
            }
            boolean whitespace = character == ' ' || character == '\t';
            if (whitespace) {
                if (!inWhitespace) {
                    normalized.append(' ');
                }
            } else {
                normalized.append(Character.toLowerCase(character));
            }
            inWhitespace = whitespace;
        }
        return normalized.toString().toLowerCase(Locale.ROOT);
    }

    static final class SaltRelayIdentity {
        final String title;
        final String artist;

        SaltRelayIdentity(String title, String artist) {
            this.title = title;
            this.artist = artist;
        }
    }
}
