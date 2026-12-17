package io.github.andrealtb.lockscreenlyrics;

import android.media.MediaMetadata;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import io.github.andrealtb.lockscreenlyrics.diagnostics.BridgeDebugArea;
import io.github.andrealtb.lockscreenlyrics.diagnostics.BridgeEvents;
import io.github.andrealtb.lockscreenlyrics.systemui.lyrics.PlayerInfoLyricCarryOver;
import io.github.libxposed.api.XposedInterface;

/**
 * Keeps SystemUI's own lyric data when C17 rebuilds a player's media data from the OPlus
 * player-info source. See {@link PlayerInfoLyricCarryOver} for why and when.
 */
final class SystemUiPlayerInfoLyricCompat {
    static final String LEGACY_MEDIA_DATA_MANAGER =
            "com.android.systemui.media.controls.domain.pipeline.LegacyMediaDataManagerImpl";
    private static final String HOOK_ID_PLAYER_INFO_LYRIC_CARRY_OVER = "systemui-player-info-lyric-carry-over";
    private static final String MEDIA_ENTRIES_FIELD = "mediaEntries";

    private final KuWoSystemUiCompat.Host host;

    SystemUiPlayerInfoLyricCompat(KuWoSystemUiCompat.Host host) {
        this.host = host;
    }

    void installPlayerInfoLyricCarryOverHook(ClassLoader classLoader) {
        try {
            Class<?> managerClass = classLoader.loadClass(LEGACY_MEDIA_DATA_MANAGER);
            Method entry = findMediaDataLoaded(managerClass);
            if (entry == null) {
                host.warn(
                        LyricLogFormatter.Area.SYSTEM_UI,
                        "lyric-policy",
                        "Skipped player-info lyric carry-over hook: no onMediaDataLoaded(String, String, MediaData, String)");
                return;
            }
            entry.setAccessible(true);
            host.hook(entry)
                    .setId(HOOK_ID_PLAYER_INFO_LYRIC_CARRY_OVER)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(this::onMediaDataLoaded);
            host.infoAlways(BridgeDebugArea.BOOTSTRAP, BridgeEvents.HOOK_INSTALLED,
                    "Hooked SystemUI player-info media reload for same-track lyric carry-over: "
                            + managerClass.getName() + "#" + entry.getName());
        } catch (Throwable t) {
            host.warn(
                    LyricLogFormatter.Area.SYSTEM_UI,
                    "lyric-policy",
                    "Failed to hook player-info lyric carry-over: " + t);
        }
    }

    static Method findMediaDataLoaded(Class<?> managerClass) {
        for (Method method : managerClass.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if ("onMediaDataLoaded".equals(method.getName())
                    && types.length == 4
                    && types[0] == String.class
                    && types[1] == String.class
                    && !types[2].isPrimitive()
                    && types[3] == String.class) {
                return method;
            }
        }
        return null;
    }

    private Object onMediaDataLoaded(XposedInterface.Chain chain) throws Throwable {
        if (PlayerInfoLyricCarryOver.isPlayerInfoReload(chain.getArg(3))) {
            PlayerInfoLyricCarryOver.Basis basis = carryOver(
                    chain.getThisObject(), chain.getArg(0), chain.getArg(1), chain.getArg(2));
            host.info(BridgeDebugArea.LYRIC, BridgeEvents.LYRIC_MODEL_RETAINED, basis == null
                    ? "Player-info media reload left SystemUI lyric data unchanged"
                    : "Kept same-track SystemUI lyric data across player-info media reload | basis="
                            + basis);
        }
        return chain.proceed();
    }

    /**
     * Moves the existing entry's lyric data onto {@code incoming} when the policy allows it, before
     * SystemUI stores and dispatches {@code incoming}. Returns the basis, or {@code null} when
     * nothing was carried.
     */
    static PlayerInfoLyricCarryOver.Basis carryOver(
            Object manager, Object key, Object oldKey, Object incoming) {
        Object existing = existingEntry(manager, key, oldKey);
        PlayerInfoLyricCarryOver.Basis basis =
                PlayerInfoLyricCarryOver.carryOverBasis(snapshot(incoming), snapshot(existing));
        if (basis == null) {
            return null;
        }
        Object existingLyric = LockscreenLyricsModule.invokeNoArgByName(mediaDataEx(existing), "getLyricData");
        Object incomingEx = mediaDataEx(incoming);
        if (existingLyric == null || incomingEx == null || !setLyricData(incomingEx, existingLyric)) {
            return null;
        }
        return basis;
    }

    static PlayerInfoLyricCarryOver.Snapshot snapshot(Object mediaData) {
        if (mediaData == null) {
            return null;
        }
        Object ex = mediaDataEx(mediaData);
        Object metadataObject = LockscreenLyricsModule.invokeNoArgByName(ex, "getMetadata");
        MediaMetadata metadata = metadataObject instanceof MediaMetadata
                ? (MediaMetadata) metadataObject : null;
        Object duration = LockscreenLyricsModule.invokeNoArgByName(ex, "getDuration");
        Object lyric = LockscreenLyricsModule.invokeNoArgByName(ex, "getLyricData");
        Object lines = LockscreenLyricsModule.invokeNoArgByName(lyric, "getLines");
        return new PlayerInfoLyricCarryOver.Snapshot(
                text(LockscreenLyricsModule.invokeNoArgByName(mediaData, "getPackageName")),
                text(LockscreenLyricsModule.invokeNoArgByName(mediaData, "getSong")),
                text(LockscreenLyricsModule.invokeNoArgByName(mediaData, "getArtist")),
                metadata == null ? null : metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID),
                duration instanceof Long ? (Long) duration : 0L,
                lines instanceof List ? ((List<?>) lines).size() : 0,
                LockscreenLyricsModule.invokeNoArgByName(lyric, "getOriLyric") != null);
    }

    private static Object existingEntry(Object manager, Object key, Object oldKey) {
        Map<?, ?> entries = mediaEntries(manager);
        if (entries == null) {
            return null;
        }
        Object existing = key == null ? null : entries.get(key);
        if (existing == null && oldKey != null) {
            existing = entries.get(oldKey);
        }
        return existing;
    }

    private static Map<?, ?> mediaEntries(Object manager) {
        Class<?> current = manager == null ? null : manager.getClass();
        while (current != null) {
            try {
                Field field = current.getDeclaredField(MEDIA_ENTRIES_FIELD);
                field.setAccessible(true);
                Object value = field.get(manager);
                return value instanceof Map ? (Map<?, ?>) value : null;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static Object mediaDataEx(Object mediaData) {
        return LockscreenLyricsModule.invokeNoArgByName(mediaData, "getMediaDataEx");
    }

    private static boolean setLyricData(Object mediaDataEx, Object lyricData) {
        for (Method method : mediaDataEx.getClass().getMethods()) {
            if ("setLyricData".equals(method.getName())
                    && method.getParameterCount() == 1
                    && method.getParameterTypes()[0].isInstance(lyricData)) {
                try {
                    method.invoke(mediaDataEx, lyricData);
                    return true;
                } catch (Throwable ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }
}
