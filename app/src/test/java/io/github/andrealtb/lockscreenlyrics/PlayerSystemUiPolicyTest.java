package io.github.andrealtb.lockscreenlyrics;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class PlayerSystemUiPolicyTest {
    @Test
    public void qqMusicKeepsItsNativeCardActionRow() {
        assertTrue(PlayerSystemUiPolicy.preservesNativeActionRow(PlayerSystemUiPolicy.QQ_MUSIC));
        assertFalse(PlayerSystemUiPolicy.preservesNativeActionRow(PlayerSystemUiPolicy.KUWO));
        assertFalse(PlayerSystemUiPolicy.preservesNativeActionRow(PlayerSystemUiPolicy.POWERAMP));
        assertFalse(PlayerSystemUiPolicy.preservesNativeActionRow(PlayerSystemUiPolicy.NETEASE_MUSIC));
        assertFalse(PlayerSystemUiPolicy.preservesNativeActionRow(null));
    }

    @Test
    public void nativePlayerPackagesReceiveOnlySystemUiCompatibility() {
        Set<String> packages = new HashSet<>(
                Arrays.asList(PlayerSystemUiPolicy.oplusHistoryPackages()));

        assertEquals(24, packages.size());
        assertTrue(packages.contains(PlayerSystemUiPolicy.MD3_MUSIC));
        assertTrue(packages.contains(PlayerSystemUiPolicy.CONE_GO));
        for (String packageName : new String[]{
                PlayerSystemUiPolicy.HALCYON,
                PlayerSystemUiPolicy.FLAMINGO,
                PlayerSystemUiPolicy.QZ_MUSIC,
                PlayerSystemUiPolicy.PRISM_MUSIC,
                PlayerSystemUiPolicy.MELOX,
                PlayerSystemUiPolicy.READIFY
        }) {
            assertTrue(packages.contains(packageName));
            assertFalse(PlayerSystemUiPolicy
                    .supportsFavoriteTranslationOverride(packageName));
        }
    }

    @Test
    public void meloxAdmissionMatchesOnlyTheReleasePackage() {
        assertTrue(PlayerSystemUiPolicy.isHistoryPackage("com.melox.player"));
        assertFalse(PlayerSystemUiPolicy.isHistoryPackage("com.melox.player.debug"));
    }

    @Test
    public void readifyAdmissionDoesNotIncludeProviderOrOtherPackages() {
        assertTrue(PlayerSystemUiPolicy.isHistoryPackage("com.readin.app"));
        assertFalse(PlayerSystemUiPolicy.isHistoryPackage("de.sqlsec.readifylyrics"));
        assertFalse(PlayerSystemUiPolicy.isHistoryPackage("com.readin.app.preview"));
        assertFalse(PlayerSystemUiPolicy.supportsFavoriteTranslationOverride("com.readin.app"));
    }
}
