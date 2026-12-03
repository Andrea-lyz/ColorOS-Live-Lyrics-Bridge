package io.github.andrealtb.lockscreenlyrics;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class LyricInfoTrackMatcher {
    private static final Pattern ANY_LRC_TIME_TAG =
            Pattern.compile("[\\[<][0-9]{1,3}:[0-9]{2}(?:[.:][0-9]{1,3})?[\\]>]");
    private static final Pattern LRC_TITLE_TAG = Pattern.compile(
            "(?im)^\\s*\\[ti\\s*:(.*?)]\\s*$");
    private static final Pattern LRC_ARTIST_TAG = Pattern.compile(
            "(?im)^\\s*\\[ar\\s*:(.*?)]\\s*$");
    private static final Pattern TITLE_ARTIST_SEPARATOR = Pattern.compile(
            "\\s+[-–—]\\s+");

    private LyricInfoTrackMatcher() {
    }

    static boolean payloadMatchesTrack(
            LyricInfoContract.Payload payload,
            String title,
            String artist) {
        if (payload == null || isEmpty(title)) {
            return false;
        }
        String actualKey = TrackIdentity.buildKey(title, artist);
        String payloadTrackHintKey = normalizePayloadTrackHintKey(payload.trackKey);
        boolean trackKeyMatched = !isEmpty(payloadTrackHintKey)
                && (TrackIdentity.matchesHintKey(payloadTrackHintKey, actualKey)
                || isLiveLyricInTitleForHintKey(payload, payloadTrackHintKey, title, artist));
        if (!isEmpty(payload.trackKey)
                && !trackKeyMatched) {
            return false;
        }

        // A Provider stable key is authoritative. Ordinary lyric text must never veto an
        // already matched identity merely because an early line happens to contain "A - B".
        if (trackKeyMatched) {
            return true;
        }

        String lyricHintKey = inferTrackHintKey(firstNonEmpty(payload.rawLyric, payload.lyric));
        boolean lyricHintMatched = !isEmpty(lyricHintKey)
                && (TrackIdentity.matchesHintKey(lyricHintKey, actualKey)
                || isLiveLyricInTitleForHintKey(payload, lyricHintKey, title, artist));
        if (!isEmpty(lyricHintKey)
                && !lyricHintMatched) {
            return false;
        }

        if (lyricHintMatched) {
            return true;
        }

        if (isEmpty(payload.songName)) {
            // Identity-less timed text is bound to the observed SystemUI metadata when accepted.
            // It cannot independently authorize retaining a model for an arbitrary later track.
            return false;
        }
        String payloadNameKey = TrackIdentity.buildKey(payload.songName, payload.artist);
        return TrackIdentity.matchesHintKey(payloadNameKey, actualKey)
                || isLiveLyricInTitleForHintKey(payload, payloadNameKey, title, artist);
    }

    /**
     * Returns {@code true} when incoming SystemUI metadata represents the active track in
     * live-lyric-in-title mode (e.g. Bluetooth/car lyrics setting {@code title = <lyric line>}
     * and {@code artist = <Song Title>} or {@code <Song - Artist>}) rather than a track change.
     */
    static boolean isLiveLyricInTitleMutation(
            LyricInfoContract.Payload payload,
            String stableTitle,
            String stableArtist,
            String incomingTitle,
            String incomingArtist) {
        if (TrackIdentity.isBlankDisplayText(incomingTitle)) {
            return false;
        }
        String actualKey = TrackIdentity.buildKey(incomingTitle, incomingArtist);
        if (!TrackIdentity.isBlankDisplayText(stableTitle)) {
            String stableKey = TrackIdentity.buildKey(stableTitle, stableArtist);
            if (TrackIdentity.matchesHintKey(stableKey, actualKey)) {
                return false;
            }
            if (TrackIdentity.isLiveLyricInTitleIdentity(
                    stableTitle,
                    stableArtist,
                    incomingTitle,
                    incomingArtist)) {
                return true;
            }
            if (payload != null
                    && TrackIdentity.isLiveLyricInTitleCandidateNeedingTextCheck(
                            stableTitle,
                            stableArtist,
                            incomingTitle,
                            incomingArtist)
                    && payloadContainsLyricLine(payload, incomingTitle)) {
                return true;
            }
        }
        if (payload != null) {
            String payloadHintKey = normalizePayloadTrackHintKey(payload.trackKey);
            if (isEmpty(payloadHintKey)) {
                payloadHintKey = isEmpty(payload.songName)
                        ? inferTrackHintKey(firstNonEmpty(payload.rawLyric, payload.lyric))
                        : TrackIdentity.buildKey(payload.songName, payload.artist);
            }
            if (!isEmpty(payloadHintKey)) {
                if (TrackIdentity.matchesHintKey(payloadHintKey, actualKey)) {
                    return false;
                }
                return isLiveLyricInTitleForHintKey(
                        payload,
                        payloadHintKey,
                        incomingTitle,
                        incomingArtist);
            }
        }
        return false;
    }

    static boolean isLiveLyricInTitleForHintKey(
            LyricInfoContract.Payload payload,
            String hintKey,
            String incomingTitle,
            String incomingArtist) {
        if (isEmpty(hintKey) || isEmpty(incomingTitle)) {
            return false;
        }
        String[] expected = TrackIdentity.splitKey(hintKey);
        String expectedTitle = expected[0];
        String expectedArtist = expected[1];
        if (TrackIdentity.isLiveLyricInTitleIdentity(
                expectedTitle,
                expectedArtist,
                incomingTitle,
                incomingArtist)) {
            return true;
        }
        return payload != null
                && TrackIdentity.isLiveLyricInTitleCandidateNeedingTextCheck(
                        expectedTitle,
                        expectedArtist,
                        incomingTitle,
                        incomingArtist)
                && payloadContainsLyricLine(payload, incomingTitle);
    }

    static boolean payloadContainsLyricLine(
            LyricInfoContract.Payload payload,
            String candidateLine) {
        if (payload == null) {
            return false;
        }
        String normQuery = normalizeCompactLyricText(candidateLine);
        if (normQuery.isEmpty()) {
            return false;
        }
        if (timedTextContainsLine(payload.lyric, normQuery)) {
            return true;
        }
        if (timedTextContainsLine(payload.translationLyric, normQuery)) {
            return true;
        }
        return !isEmpty(payload.rawLyric)
                && !payload.rawLyric.equals(payload.lyric)
                && timedTextContainsLine(payload.rawLyric, normQuery);
    }

    private static boolean timedTextContainsLine(String timedText, String normQuery) {
        if (isEmpty(timedText)) {
            return false;
        }
        for (String rawLine : splitRawLyricLines(timedText)) {
            String plain = ANY_LRC_TIME_TAG.matcher(rawLine).replaceAll("");
            String normLine = normalizeCompactLyricText(plain);
            if (normLine.isEmpty()) {
                continue;
            }
            if (normLine.equals(normQuery)) {
                return true;
            }
            if (normQuery.length() >= 4
                    && normLine.length() >= 4
                    && (normLine.contains(normQuery) || normQuery.contains(normLine))) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeCompactLyricText(String value) {
        if (isEmpty(value)) {
            return "";
        }
        String nfkc = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder compact = new StringBuilder(nfkc.length());
        for (int i = 0; i < nfkc.length(); i++) {
            char ch = nfkc.charAt(i);
            if (Character.isLetterOrDigit(ch)) {
                compact.append(ch);
            }
        }
        return compact.toString();
    }

    /** A native-only refresh must not evict a complete model bound to this player and track. */
    static boolean canRetainModelForNativeOnlyUpdate(
            LyricInfoContract.Payload previousPayload,
            String boundTrackKey,
            String previousPackage,
            LyricInfoContract.Payload incomingPayload,
            String incomingPackage,
            String observedTitle,
            String observedArtist) {
        return nativeOnlyModelRetention(
                previousPayload, boundTrackKey, previousPackage, incomingPayload,
                incomingPackage, observedTitle, observedArtist) == NativeOnlyModelRetention.RETAIN;
    }

    enum NativeOnlyModelRetention {
        RETAIN,
        MISSING_PAYLOAD,
        PLAYER_MISMATCH,
        UNBOUND_TRACK,
        OBSERVED_TRACK_MISMATCH,
        SENTENCE_WINDOW,
        MEDIA_ID_MISMATCH,
        GENERATION_MISMATCH,
        NO_COMPLETE_SOURCE,
        COMPLETE_UPDATE,
        NO_TIMED_DISPLAY,
        PREVIOUS_IDENTITY_MISMATCH,
        NATIVE_IDENTITY_MISMATCH
    }

    static NativeOnlyModelRetention nativeOnlyModelRetention(
            LyricInfoContract.Payload previousPayload,
            String boundTrackKey,
            String previousPackage,
            LyricInfoContract.Payload incomingPayload,
            String incomingPackage,
            String observedTitle,
            String observedArtist) {
        if (previousPayload == null || incomingPayload == null) {
            return NativeOnlyModelRetention.MISSING_PAYLOAD;
        }
        if (isEmpty(previousPackage) || !previousPackage.equals(incomingPackage)) {
            return NativeOnlyModelRetention.PLAYER_MISMATCH;
        }
        if (isEmpty(boundTrackKey)
                || TrackIdentity.isBlankDisplayText(observedTitle)) {
            return NativeOnlyModelRetention.UNBOUND_TRACK;
        }
        if (!boundTrackKey.equals(TrackIdentity.buildKey(observedTitle, observedArtist))
                && !isLiveLyricInTitleForHintKey(
                        previousPayload, boundTrackKey, observedTitle, observedArtist)) {
            return NativeOnlyModelRetention.OBSERVED_TRACK_MISMATCH;
        }
        if (previousPayload.snapshotPositionMillis >= 0L
                || incomingPayload.snapshotPositionMillis >= 0L) {
            return NativeOnlyModelRetention.SENTENCE_WINDOW;
        }
        if (!isEmpty(previousPayload.songId) && !isEmpty(incomingPayload.songId)
                && !previousPayload.songId.equals(incomingPayload.songId)) {
            return NativeOnlyModelRetention.MEDIA_ID_MISMATCH;
        }
        if (previousPayload.sessionGeneration > 0L
                && incomingPayload.sessionGeneration > 0L
                && previousPayload.sessionGeneration != incomingPayload.sessionGeneration) {
            return NativeOnlyModelRetention.GENERATION_MISMATCH;
        }
        if (!LyricInfoContract.containsTimedLrc(SentenceWindowContract.renderSource(previousPayload))) {
            return NativeOnlyModelRetention.NO_COMPLETE_SOURCE;
        }
        if (LyricInfoContract.containsTimedLrc(SentenceWindowContract.renderSource(incomingPayload))) {
            return NativeOnlyModelRetention.COMPLETE_UPDATE;
        }
        if (!LyricInfoContract.containsTimedLrc(incomingPayload.lyric)) {
            return NativeOnlyModelRetention.NO_TIMED_DISPLAY;
        }
        if (!payloadMatchesTrack(previousPayload, observedTitle, observedArtist)) {
            return NativeOnlyModelRetention.PREVIOUS_IDENTITY_MISMATCH;
        }
        return nativeIdentityAgreesWithObservation(
                previousPayload, incomingPayload, observedTitle, observedArtist)
                ? NativeOnlyModelRetention.RETAIN
                : NativeOnlyModelRetention.NATIVE_IDENTITY_MISMATCH;
    }

    private static boolean nativeIdentityAgreesWithObservation(
            LyricInfoContract.Payload previousPayload,
            LyricInfoContract.Payload payload,
            String observedTitle,
            String observedArtist) {
        String observedKey = TrackIdentity.buildKey(observedTitle, observedArtist);
        if (!isEmpty(payload.trackKey)) {
            String normalizedKey = normalizePayloadTrackHintKey(payload.trackKey);
            return TrackIdentity.matchesHintKey(normalizedKey, observedKey)
                    || isLiveLyricInTitleForHintKey(
                            previousPayload, normalizedKey, observedTitle, observedArtist)
                    || isLiveLyricInTitleForHintKey(
                            previousPayload, observedKey, payload.songName, payload.artist);
        }
        // UI7's loader falls back to the metadata song/artist when native JSON omits them.
        // The existing model has already proved that binding; a lyric title banner is display
        // content and must not independently veto it. Explicit JSON identities still must agree.
        String payloadTitle = isEmpty(payload.songName) ? observedTitle : payload.songName;
        if (TrackIdentity.matchesHintKey(
                TrackIdentity.buildKey(payloadTitle, payload.artist),
                observedKey)) {
            return true;
        }
        if (!isEmpty(payload.songName)
                && isLiveLyricInTitleForHintKey(
                        previousPayload,
                        TrackIdentity.buildKey(payload.songName, payload.artist),
                        observedTitle,
                        observedArtist)) {
            return true;
        }
        return !isEmpty(payload.songName)
                && isLiveLyricInTitleForHintKey(
                        previousPayload, observedKey, payload.songName, payload.artist);
    }

    /**
     * provider-core publishes TrackIdentity.buildStableKey as
     * {@code id|title|artist|durationSeconds}. Bridge's display matcher uses
     * {@code title|artist}; normalize the standard Provider form before applying the strict
     * track gate instead of treating the leading id as a title.
     */
    static String normalizePayloadTrackHintKey(String trackKey) {
        if (isEmpty(trackKey)) {
            return "";
        }
        String[] parts = trackKey.split("\\|", -1);
        if (parts.length != 4 || !isNonNegativeLong(parts[3])) {
            return trackKey;
        }
        return TrackIdentity.buildKey(parts[1], parts[2]);
    }

    private static boolean isNonNegativeLong(String value) {
        if (isEmpty(value)) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    static String inferTrackHintKey(String rawLyric) {
        if (isEmpty(rawLyric)) {
            return "";
        }
        java.util.regex.Matcher titleTag = LRC_TITLE_TAG.matcher(rawLyric);
        java.util.regex.Matcher artistTag = LRC_ARTIST_TAG.matcher(rawLyric);
        String taggedTitle = titleTag.find() ? titleTag.group(1).trim() : "";
        String taggedArtist = artistTag.find() ? artistTag.group(1).trim() : "";
        if (!isEmpty(taggedTitle)) {
            return TrackIdentity.buildLrcHintKey(taggedTitle, taggedArtist);
        }

        int checked = 0;
        for (String rawLine : splitRawLyricLines(rawLyric)) {
            if (checked++ >= 8) {
                break;
            }
            String text = ANY_LRC_TIME_TAG.matcher(rawLine).replaceAll("").trim();
            if (isEmpty(text) || text.length() > 160) {
                continue;
            }
            java.util.regex.Matcher separator = TITLE_ARTIST_SEPARATOR.matcher(text);
            if (!separator.find() || separator.start() <= 0 || separator.end() >= text.length()) {
                continue;
            }
            String title = text.substring(0, separator.start()).trim();
            String artist = text.substring(separator.end()).trim();
            artist = artist.replaceFirst("\\s*[\\(（].*$", "").trim();
            if (!isEmpty(title) && !isEmpty(artist)) {
                return TrackIdentity.buildKey(title, artist);
            }
        }
        return "";
    }

    private static String[] splitRawLyricLines(String rawLyric) {
        return rawLyric.replace("\r\n", "\n").replace('\r', '\n').split("\n");
    }

    private static String firstNonEmpty(String first, String second) {
        return isEmpty(first) ? nullToEmpty(second) : first;
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
