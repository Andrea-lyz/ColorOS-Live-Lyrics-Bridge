package io.github.andrealtb.lockscreenlyrics;

/**
 * Package-only SystemUI compatibility policy.
 *
 * <p>This class intentionally knows only player packages. It does not identify Provider APKs,
 * accept Provider source ids, or define a lyric transport. Player-process lyric differences
 * belong in the independent Provider modules.</p>
 */
final class PlayerSystemUiPolicy {
    static final String QQ_MUSIC = "com.tencent.qqmusic";
    static final String NETEASE_MUSIC = "com.netease.cloudmusic";
    static final String NETEASE_HONOR = "com.hihonor.cloudmusic";
    static final String APPLE_MUSIC = "com.apple.android.music";
    static final String LX_MUSIC = "cn.toside.music.mobile";
    static final String LX_WALNUT = "com.lxwalnut.music.mobile";
    static final String POWERAMP = "com.maxmpz.audioplayer";
    static final String SPOTIFY = "com.spotify.music";
    static final String QISHUI = "com.luna.music";
    static final String KUGOU = "com.kugou.android";
    static final String KUGOU_LITE = "com.kugou.android.lite";
    static final String METROLIST = "com.metrolist.music";
    static final String KUWO = "cn.kuwo.player";
    static final String SALT = "com.salt.music";
    static final String CONE = "ink.trantor.coneplayer";
    static final String CONE_GP = "ink.trantor.coneplayer.gp";
    // 光锥 GO v1.3.0(0ea0fd837): same publisher and card actions as the formal build.
    static final String CONE_GO = "ink.trantor.coneplayer.go";
    static final String HALCYON = "com.ella.music";
    static final String FLAMINGO = "yos.music.player";
    static final String QZ_MUSIC = "love.qz.music";
    static final String PRISM_MUSIC = "com.lg.sllocalmusic";
    // On ColorOS 17, SystemUI parses Melox's lyricInfo but hides the lock-screen lyric entry.
    static final String MELOX = "com.melox.player";
    static final String MD3_MUSIC = "com.md3music.md3music";
    // Readify 3.1.0: on-device lyricInfo publication succeeds, but OPlus admission
    // requires the same package-only compatibility as other native publishers.
    static final String READIFY = "com.readin.app";

    private static final String[] OPLUS_HISTORY_PACKAGES = {
            QQ_MUSIC,
            NETEASE_MUSIC,
            NETEASE_HONOR,
            APPLE_MUSIC,
            LX_MUSIC,
            LX_WALNUT,
            POWERAMP,
            SPOTIFY,
            QISHUI,
            KUGOU,
            KUGOU_LITE,
            METROLIST,
            KUWO,
            SALT,
            CONE,
            CONE_GP,
            CONE_GO,
            HALCYON,
            FLAMINGO,
            QZ_MUSIC,
            PRISM_MUSIC,
            MELOX,
            MD3_MUSIC,
            READIFY
    };

    private PlayerSystemUiPolicy() {
    }

    static String[] oplusHistoryPackages() {
        return OPLUS_HISTORY_PACKAGES.clone();
    }

    static boolean isHistoryPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        for (String candidate : OPLUS_HISTORY_PACKAGES) {
            if (candidate.equals(packageName)) {
                return true;
            }
        }
        return UniversalPlayerBridgeContract.isExtraHistoryPackage(packageName);
    }

    static boolean supportsFavoriteTranslationOverride(String packageName) {
        return QQ_MUSIC.equals(packageName)
                || NETEASE_MUSIC.equals(packageName)
                || NETEASE_HONOR.equals(packageName)
                || APPLE_MUSIC.equals(packageName)
                || QISHUI.equals(packageName)
                || KUGOU.equals(packageName)
                || KUGOU_LITE.equals(packageName)
                || KUWO.equals(packageName)
                || SALT.equals(packageName)
                || CONE.equals(packageName)
                || CONE_GP.equals(packageName)
                || CONE_GO.equals(packageName)
                || LX_MUSIC.equals(packageName)
                || LX_WALNUT.equals(packageName)
                || POWERAMP.equals(packageName)
                || MD3_MUSIC.equals(packageName);
    }

    /**
     * Players whose card must keep the action rule ColorOS picked for them.
     *
     * Forcing OPlus Rule0 switches the card to {@code PreferSemanticActionsRule0}, which recomposes
     * the whole transport row instead of only the favorite slot. QQ Music is the observed case
     * (PJZ110 2026-09-17): with Rule0 forced and even with the translation button disabled, the card
     * resolved to {@code PreferSemanticActionsRule0} and its buttons rendered as
     * next/translate/previous/pause. Do not trade the player's control row for a toggle slot.
     */
    static boolean preservesNativeActionRow(String packageName) {
        return QQ_MUSIC.equals(packageName);
    }

    static boolean isPoweramp(String packageName) {
        return POWERAMP.equals(packageName);
    }
}
