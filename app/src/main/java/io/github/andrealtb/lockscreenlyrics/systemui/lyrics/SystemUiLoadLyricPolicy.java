package io.github.andrealtb.lockscreenlyrics.systemui.lyrics;

import io.github.andrealtb.lockscreenlyrics.players.kuwo.KuWoMediaIdentityPolicy;

/**
 * Official {@code loadLyricInBg} decisions. The hook still reads MediaMetadata, applies
 * cleanup, and writes the chosen args back. Do not add recycler alpha/size readiness
 * gates here.
 */
public final class SystemUiLoadLyricPolicy {
    public enum Action {
        ACCEPT_PAYLOAD,
        /** No usable lyric; the current model may be kept while the same track's lyric reloads. */
        CLEAR_PROVIDER,
        /**
         * The provider confirmed the track has no lyric ({@code LyricInfoContract.isConfirmedNoLyric}),
         * so the current model goes at once instead of being kept for the same track.
         */
        CLEAR_CONFIRMED_NO_LYRIC;

        public boolean confirmedNoLyric() {
            return this == CLEAR_CONFIRMED_NO_LYRIC;
        }
    }

    private SystemUiLoadLyricPolicy() {
    }

    public static boolean shouldNormalizeKuWoCarLyricIdentity(
            String packageName,
            String lastTitle,
            String lastArtist,
            String incomingTitle,
            String incomingArtist) {
        return KuWoMediaIdentityPolicy.isPlayerPackage(packageName)
                && KuWoMediaIdentityPolicy.isCarLyricMetadataMutation(
                lastTitle,
                lastArtist,
                incomingTitle,
                incomingArtist);
    }

    public static Action decide(boolean hasPayload) {
        return decide(hasPayload, false);
    }

    public static Action decide(boolean hasPayload, boolean confirmedNoLyric) {
        if (hasPayload) {
            return Action.ACCEPT_PAYLOAD;
        }
        return confirmedNoLyric ? Action.CLEAR_CONFIRMED_NO_LYRIC : Action.CLEAR_PROVIDER;
    }

    public static boolean shouldRewriteMetadataLyricInfo(
            String originalLyricInfo,
            String normalizedLyricInfo) {
        return !textEquals(originalLyricInfo, normalizedLyricInfo);
    }
    private static boolean textEquals(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }
}
