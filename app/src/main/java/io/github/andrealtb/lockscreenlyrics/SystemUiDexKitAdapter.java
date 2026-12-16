package io.github.andrealtb.lockscreenlyrics;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.os.Bundle;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;
import org.luckypray.dexkit.result.MethodDataList;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

@SuppressLint("PrivateApi") // This resolver only targets LSPosed-hosted vendor SystemUI classes.
public final class SystemUiDexKitAdapter {
    private static final Object DEXKIT_LOAD_LOCK = new Object();

    private static volatile boolean dexKitLoaded;

    private SystemUiDexKitAdapter() {
    }

    @SuppressLint({"DuplicateCreateDexKit", "PrivateApi"})
    static Targets resolve(ClassLoader classLoader) throws ReflectiveOperationException {
        // DexKit share of the SystemUI cold start (plan §15.4 P-8); a no-op unless tracing is on.
        boolean traced = BridgePerfTrace.begin("CLL:systemUiDexKitResolve");
        try {
            return resolveTargets(classLoader);
        } finally {
            BridgePerfTrace.end(traced);
        }
    }

    private static Targets resolveTargets(ClassLoader classLoader) throws ReflectiveOperationException {
        ensureDexKitLoaded();
        // Resolution is cached by LockscreenLyricsModule; the bridge only lives for this
        // one initialization transaction.
        //noinspection DuplicateCreateDexKit -- all targets resolve in one initialization transaction.
        try (DexKitBridge bridge = DexKitBridge.create(classLoader, true)) {
            Class<?> rusManagerClass = findSingleClass(
                    bridge,
                    classLoader,
                    "OPlus media RUS manager",
                    "com.oplus.systemui.media",
                    new String[]{
                            "parseSaveXmlValue whiteList: ",
                            "getRusWhiteList: cache is empty",
                            "app_systemui_oplus_media_controller_config.xml"},
                    new String[]{
                            "parseSaveXmlValue whiteList: ",
                            "parseSaveXmlValue pkgRuleMap: ",
                            "applyConfig version="});
            Class<?> selectorClass = findSingleClass(
                    bridge,
                    classLoader,
                    "OPlus media action selector",
                    "com.oplus.systemui.media",
                    new String[]{
                            "not rule, use Actions",
                            "oplusActionConfig=",
                            "Test MediaAction, but not rule, use notification Actions"});
            Class<?> strategyClass = findSingleClass(
                    bridge,
                    classLoader,
                    "OPlus media action strategy",
                    "com.oplus.systemui.media",
                    new String[]{"createActionsFromState. oplusActionConfigList = "});
            // SystemUI 17.99.02.1020 (ColorOS 17.0.2) builds its log messages in lazy lambdas
            // (OplusMediaDataManagerExImpl$loadLyricInBg$1$1), so the two "loadLyricInBg reason"
            // lines left the loader class. The parse-failure line and the lyricInfo JSON keys
            // stayed in loadLyricInBg; that set is unique in com.oplus.systemui.media on both
            // 17.99.02 builds that were checked offline.
            Class<?> lyricLoaderClass = findSingleClass(
                    bridge,
                    classLoader,
                    "OPlus lyric loader",
                    "com.oplus.systemui.media",
                    new String[]{
                            "loadLyricInBg reason: lyric is avilable, lyric= ",
                            "loadLyricInBg reason: song changed, lyric= ",
                            "Failed to parse lyric data: "},
                    new String[]{
                            "Failed to parse lyric data: ",
                            "lyricInfo",
                            "songId"});
            Class<?> seedlingBundleClass = findSingleClass(
                    bridge,
                    classLoader,
                    "Seedling media bundle mapper",
                    "com.oplus.systemui.seedlingservice",
                    new String[]{
                            "mediaId",
                            "currentLyric",
                            "lastPositionUpdateTime",
                            "shouldShowLyric"});

            Method dealEndTag = requireUniqueMethod(
                    rusManagerClass,
                    "RUS end-tag handler",
                    SystemUiDexKitAdapter::isDealEndTagShape);
            Method saveListToSp = requireUniqueMethod(
                    rusManagerClass,
                    "RUS persistence",
                    SystemUiDexKitAdapter::isSaveListToSpShape);
            Method getRusWhiteList = findOptionalMethod(
                    rusManagerClass,
                    "RUS whitelist getter",
                    SystemUiDexKitAdapter::isRusWhiteListGetterShape);
            Method mediaRusConfigWhiteListGetter = findMediaRusConfigWhiteListGetter(classLoader);
            Method getLyricEntrance = requireUniqueMethod(
                    selectorClass,
                    "lyric entrance lookup",
                    SystemUiDexKitAdapter::isLyricEntranceLookupShape);
            Method resolveLyricSupport = findOptionalMethod(
                    selectorClass,
                    "lyric support gate",
                    SystemUiDexKitAdapter::isLyricSupportGateShape);
            Method updatePkgActionsRule = requireUniqueMethod(
                    selectorClass,
                    "media action rule update",
                    SystemUiDexKitAdapter::isUpdatePkgActionsRuleShape);
            Method createActionsFromState = requireUniqueMethod(
                    strategyClass,
                    "media action builder",
                    method -> !Modifier.isStatic(method.getModifiers())
                            && method.getReturnType() != void.class
                            && method.getParameterCount() == 3
                            && method.getParameterTypes()[0] == String.class
                            && method.getParameterTypes()[2] == MediaController.class);
            Method loadLyricInBg = requireUniqueMethod(
                    lyricLoaderClass,
                    "lyricInfo loader",
                    method -> !Modifier.isStatic(method.getModifiers())
                            && method.getParameterCount() == 6
                            && method.getParameterTypes()[0] == String.class
                            && method.getParameterTypes()[1] == MediaMetadata.class
                            && method.getParameterTypes()[2] == String.class
                            && method.getParameterTypes()[3] == String.class
                            && method.getParameterTypes()[4] == String.class
                            && method.getReturnType() == method.getParameterTypes()[5]);
            Method metadataChanged = findMetadataChanged(bridge, classLoader, lyricLoaderClass);
            Method mediaDataToBundle = requireUniqueMethod(
                    seedlingBundleClass,
                    "Seedling media bundle mapper",
                    method -> Modifier.isStatic(method.getModifiers())
                            && method.getReturnType() == Bundle.class
                            && method.getParameterCount() == 3
                            && List.class.isAssignableFrom(method.getParameterTypes()[0])
                            && method.getParameterTypes()[1] == boolean.class
                            && method.getParameterTypes()[2] == boolean.class);

            return new Targets(
                    dealEndTag,
                    saveListToSp,
                    getRusWhiteList,
                    mediaRusConfigWhiteListGetter,
                    getLyricEntrance,
                    resolveLyricSupport,
                    updatePkgActionsRule,
                    createActionsFromState,
                    loadLyricInBg,
                    metadataChanged,
                    mediaDataToBundle,
                    true,
                    getRusWhiteList != null ? RUS_VARIANT_OLD : RUS_VARIANT_NEW);
        }
    }

    static Targets resolveLegacy(ClassLoader classLoader) throws ReflectiveOperationException {
        Class<?> rusManagerClass = classLoader.loadClass(
                "com.oplus.systemui.media.seedling.rus.OplusMediaRusUpdateManager");
        Class<?> selectorClass = classLoader.loadClass(
                "com.oplus.systemui.media.controls.pipeline.MediaActionPrioritySelectorImpl");
        Class<?> strategyClass = classLoader.loadClass(
                "com.oplus.systemui.media.controls.pipeline.OplusMediaDataManagerStrategy");
        Class<?> mediaDataClass = classLoader.loadClass(
                "com.android.systemui.media.controls.shared.model.MediaData");
        Class<?> managerClass = classLoader.loadClass(
                "com.oplus.systemui.media.controls.pipeline.OplusMediaDataManagerExImpl");
        Class<?> lyricDataClass = classLoader.loadClass(
                "com.android.systemui.media.controls.models.player.OplusMediaLyricData");
        Class<?> seedlingBundleClass = classLoader.loadClass(
                "com.oplus.systemui.seedlingservice.utils.SeedlingMediaDataHandleUtils");

        Method dealEndTag = findDeclaredMethod(
                rusManagerClass,
                "dealEndTag",
                new Class<?>[]{
                        String.class,
                        Set.class,
                        Set.class,
                        List.class,
                        List.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class},
                new Class<?>[]{
                        String.class,
                        Set.class,
                        Set.class,
                        List.class,
                        List.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class});
        Method saveListToSp = findDeclaredMethod(
                rusManagerClass,
                "saveListToSP",
                new Class<?>[]{
                        Context.class,
                        Set.class,
                        Set.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class},
                new Class<?>[]{
                        Context.class,
                        Set.class,
                        Set.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        int.class},
                new Class<?>[]{
                        Context.class,
                        Set.class,
                        Set.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        int.class});
        Method getRusWhiteList = findOptionalDeclaredMethod(rusManagerClass, "getRusWhiteList");
        Method mediaRusConfigWhiteListGetter = findMediaRusConfigWhiteListGetter(classLoader);
        Method updatePkgActionsRule = findDeclaredMethod(
                selectorClass,
                "updatePkgActionsRule",
                new Class<?>[]{
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class},
                new Class<?>[]{
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class},
                new Class<?>[]{
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class,
                        Map.class});

        return new Targets(
                dealEndTag,
                saveListToSp,
                getRusWhiteList,
                mediaRusConfigWhiteListGetter,
                selectorClass.getDeclaredMethod("getLyricEntrance", String.class),
                findOptionalMethod(
                        selectorClass,
                        "lyric support gate",
                        SystemUiDexKitAdapter::isLyricSupportGateShape),
                updatePkgActionsRule,
                strategyClass.getDeclaredMethod(
                        "createActionsFromState",
                        String.class,
                        mediaDataClass,
                        MediaController.class),
                managerClass.getDeclaredMethod(
                        "loadLyricInBg",
                        String.class,
                        MediaMetadata.class,
                        String.class,
                        String.class,
                        String.class,
                        lyricDataClass),
                findMetadataChangedEntry(managerClass),
                seedlingBundleClass.getDeclaredMethod(
                        "mediaDataToBundle",
                        List.class,
                        boolean.class,
                        boolean.class),
                false,
                getRusWhiteList != null ? RUS_VARIANT_OLD : RUS_VARIANT_NEW);
    }

    private static Method findDeclaredMethod(
            Class<?> owner,
            String name,
            Class<?>[]... parameterSets) throws NoSuchMethodException {
        NoSuchMethodException lastFailure = null;
        for (Class<?>[] parameterTypes : parameterSets) {
            try {
                return owner.getDeclaredMethod(name, parameterTypes);
            } catch (NoSuchMethodException e) {
                lastFailure = e;
            }
        }
        throw lastFailure;
    }

    private static Method findOptionalDeclaredMethod(Class<?> owner, String name) {
        for (Method method : owner.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                method.setAccessible(true);
                return method;
            }
        }
        return null;
    }

    private static void ensureDexKitLoaded() {
        if (dexKitLoaded) {
            return;
        }
        synchronized (DEXKIT_LOAD_LOCK) {
            if (dexKitLoaded) {
                return;
            }
            System.loadLibrary("dexkit");
            dexKitLoaded = true;
        }
    }

    private static Class<?> findSingleClass(
            DexKitBridge bridge,
            ClassLoader classLoader,
            String description,
            String packageName,
            String[]... anchorSets) throws ReflectiveOperationException {
        ClassDataList classes = bridge.findClass(FindClass.create()
                .searchPackages(packageName)
                .matcher(buildAnchorMatcher(anchorSets)));
        if (classes.size() != 1) {
            throw new IllegalStateException(
                    "Expected one " + description + ", found " + classes.size() + ": " + classes
                            + " (anchor sets=" + anchorSets.length + ")");
        }
        ClassData classData = classes.get(0);
        return classData.getInstance(classLoader);
    }

    /**
     * Each anchor set is an AND group (every string must be used by the same class); multiple
     * sets are combined with OR so one query tolerates structurally different builds.
     */
    static ClassMatcher buildAnchorMatcher(String[]... anchorSets) {
        if (anchorSets.length == 0) {
            throw new IllegalArgumentException("At least one anchor set required");
        }
        ClassMatcher matcher = ClassMatcher.create();
        if (anchorSets.length == 1) {
            matcher.usingEqStrings(anchorSets[0]);
        } else {
            ClassMatcher[] anchorMatchers = new ClassMatcher[anchorSets.length];
            for (int i = 0; i < anchorSets.length; i++) {
                anchorMatchers[i] = ClassMatcher.create().usingEqStrings(anchorSets[i]);
            }
            matcher.anyOf(anchorMatchers);
        }
        return matcher;
    }

    static Method findOptionalMethod(
            Class<?> owner,
            String description,
            Predicate<Method> predicate) {
        Method match = null;
        for (Method method : owner.getDeclaredMethods()) {
            if (!predicate.test(method)) {
                continue;
            }
            if (match != null) {
                throw new IllegalStateException(
                        "Expected one " + description + " in " + owner.getName()
                                + ", found at least " + match + " and " + method);
            }
            match = method;
        }
        if (match != null) {
            match.setAccessible(true);
        }
        return match;
    }

    /**
     * ColorOS 16.0.10.x moved the persisted media RUS whitelist into a dedicated config value
     * object; the old {@code OplusMediaRusUpdateManager.getRusWhiteList()} was removed. The
     * config class is a Kotlin data class, so shape matching is ambiguous (its synthetic
     * {@code component2()}/{@code component3()} and {@code getBlackList()} all return
     * zero-arg {@code List}); the class itself is resolved by un-obfuscated name, so the
     * getter is resolved by exact name as well.
     */
    private static Method findMediaRusConfigWhiteListGetter(ClassLoader classLoader)
            throws ReflectiveOperationException {
        Class<?> mediaRusConfigClass;
        try {
            mediaRusConfigClass = classLoader.loadClass(
                    "com.oplus.systemui.media.seedling.rus.MediaRusConfig");
        } catch (ClassNotFoundException e) {
            return null;
        }
        try {
            Method getWhiteList = mediaRusConfigClass.getDeclaredMethod("getWhiteList");
            getWhiteList.setAccessible(true);
            return getWhiteList;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Shared static form through the C17 17.99.02 reference. PYB110 17.0.0.155 keeps that
     * versionName and appends {@code pkgImmersiveFullBgMap}.
     */
    static boolean isDealEndTagShape(Method method) {
        return Modifier.isStatic(method.getModifiers())
                && method.getReturnType() == void.class
                && (hasParameterTypes(
                method,
                String.class,
                Set.class,
                Set.class,
                List.class,
                List.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class)
                || hasParameterTypes(
                method,
                String.class,
                Set.class,
                Set.class,
                List.class,
                List.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class));
    }

    /**
     * ColorOS 16.0.9.x: instance method with {@code (Context, Set, Set, Map x5)}.
     * ColorOS 16.0.10.x and the C17 reference: static {@code (Context, Set, Set, Map x6, int)}.
     * PYB110 17.0.0.155 inserts the immersive-background map before the action-config map.
     */
    static boolean isSaveListToSpShape(Method method) {
        if (method.getReturnType() != void.class) {
            return false;
        }
        if (!Modifier.isStatic(method.getModifiers())) {
            return hasParameterTypes(
                    method,
                    Context.class,
                    Set.class,
                    Set.class,
                    Map.class,
                    Map.class,
                    Map.class,
                    Map.class,
                    Map.class);
        }
        return hasParameterTypes(
                method,
                Context.class,
                Set.class,
                Set.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                int.class)
                || hasParameterTypes(
                method,
                Context.class,
                Set.class,
                Set.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                int.class);
    }

    /**
     * ColorOS 16.0.9.x passes five maps; 16.0.10.x adds lyric enable.
     * PYB110 17.0.0.155 appends immersive full-background after lyric enable.
     */
    static boolean isUpdatePkgActionsRuleShape(Method method) {
        if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class) {
            return false;
        }
        return hasParameterTypes(
                method,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class)
                || hasParameterTypes(
                method,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class)
                || hasParameterTypes(
                method,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class,
                Map.class);
    }

    /**
     * ColorOS 16.0.10.x added a sibling {@code getLyricEnable(String):int} lookup with the
     * same shape as the lyric-entrance lookup, so the exact name is required here; the class
     * itself is still resolved by DexKit anchors.
     */
    static boolean isLyricEntranceLookupShape(Method method) {
        return !Modifier.isStatic(method.getModifiers())
                && method.getReturnType() == int.class
                && hasParameterTypes(method, String.class)
                && "getLyricEntrance".equals(method.getName());
    }

    /**
     * {@code resolveLyricSupport(String, MediaMetadata)} applies the RUS lyricEnable gate:
     * lyricEnable 1 demands the player's own {@code oplus.media.config=1} metadata. Present on
     * SystemUI 16.99.12 (New) and 17.99.02, absent on older builds. The exact name is required;
     * the class itself is resolved by DexKit anchors.
     */
    static boolean isLyricSupportGateShape(Method method) {
        return !Modifier.isStatic(method.getModifiers())
                && method.getReturnType() == boolean.class
                && hasParameterTypes(method, String.class, MediaMetadata.class)
                && "resolveLyricSupport".equals(method.getName());
    }

    /**
     * Legacy {@code OplusMediaRusUpdateManager.getRusWhiteList()} on ColorOS 16.0.9.x style
     * builds. The exact name is required so a future sibling zero-arg {@code List} getter
     * cannot make optional resolution ambiguous (which would abort all SystemUI hooks).
     */
    static boolean isRusWhiteListGetterShape(Method method) {
        return "getRusWhiteList".equals(method.getName())
                && !Modifier.isStatic(method.getModifiers())
                && method.getParameterCount() == 0
                && List.class.isAssignableFrom(method.getReturnType());
    }

    /**
     * Same-versionName SystemUI builds keep the log line but rename the method: reviewed
     * {@code onMetaDataChanged(String, MediaMetadata)} versus PYB110
     * {@code access$onMetaDataChanged(ExImpl, String, MediaMetadata, Continuation)}.
     * {@code loadLyricInBg} also takes a key plus {@code MediaMetadata}, so the name fragment
     * is required when DexKit is unavailable.
     */
    static boolean isMetadataChangedEntry(Method method) {
        return method != null
                && method.getName().contains("onMetaDataChanged")
                && metadataParameterIndex(method) >= 0;
    }

    static boolean isReplayableMetadataChanged(Method method) {
        return method != null
                && !Modifier.isStatic(method.getModifiers())
                && method.getReturnType() == void.class
                && hasParameterTypes(method, String.class, MediaMetadata.class);
    }

    /**
     * ColorOS 17 (PYB110-class builds) replaced the instance metadata entry with a static
     * coroutine launcher: {@code access$updateMediaDataFromMetaData(impl, String, MediaMetadata)}.
     * It is the only non-suspending way to request the vendor rebuild; a void return does not
     * prove that the vendor actually scheduled or completed a job.
     */
    static boolean isMetadataScheduler(Method method) {
        if (method == null
                || !Modifier.isStatic(method.getModifiers())
                || method.getReturnType() != void.class) {
            return false;
        }
        Class<?>[] types = method.getParameterTypes();
        return types.length == 3
                && types[0] == method.getDeclaringClass()
                && types[1] == String.class
                && types[2] == MediaMetadata.class;
    }

    /** True for the legacy instance entry and for the C17 static scheduler. */
    static boolean isReplayableMetadataRefresh(Method method) {
        return isReplayableMetadataChanged(method) || isMetadataScheduler(method);
    }

    /** Resolves the unique C17 scheduler entry, or null when the build has none/ambiguous. */
    static Method findMetadataSchedulerEntry(Class<?> owner) {
        if (owner == null) {
            return null;
        }
        Method match = null;
        for (Method method : owner.getDeclaredMethods()) {
            if (!isMetadataScheduler(method)) {
                continue;
            }
            if (match != null) {
                return null;
            }
            match = method;
        }
        if (match != null) {
            match.setAccessible(true);
        }
        return match;
    }

    /**
     * The C17 scheduler is guarded by {@code getMediaPlayerIndex(key) != -1}; with -1 the vendor
     * silently does nothing. Check the same gate before reporting a replay as succeeded.
     */
    static boolean canInvokeMetadataScheduler(Object owner, Method method, String key) {
        if (owner == null || method == null || key == null || !isMetadataScheduler(method)) {
            return false;
        }
        Class<?>[] types = method.getParameterTypes();
        if (!types[0].isInstance(owner)) {
            return false;
        }
        Method index = findMethodByName(owner.getClass(), "getMediaPlayerIndex", String.class);
        if (index == null) {
            // Older variants have no public index helper; the vendor scheduler decides internally.
            return true;
        }
        try {
            index.setAccessible(true);
            Object value = index.invoke(owner, key);
            return value instanceof Number && ((Number) value).intValue() != -1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Invokes the C17 scheduler with the exact static argument order: owner is parameter 0, not
     * the reflection receiver. Keeping this in one place makes the arity machine-checkable.
     */
    static void invokeMetadataScheduler(
            Method method, Object owner, String key, MediaMetadata metadata)
            throws ReflectiveOperationException {
        if (!isMetadataScheduler(method)) {
            throw new NoSuchMethodException("metadata_scheduler_shape");
        }
        method.invoke(null, owner, key, metadata);
    }

    private static Method findMethodByName(
            Class<?> owner, String name, Class<?>... parameterTypes) {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                // Keep walking; the method may be declared by a superclass.
            }
        }
        return null;
    }

    static int metadataParameterIndex(Method method) {
        if (method == null) {
            return -1;
        }
        Class<?>[] types = method.getParameterTypes();
        int index = -1;
        for (int i = 0; i < types.length; i++) {
            if (types[i] != MediaMetadata.class) {
                continue;
            }
            if (index >= 0) {
                return -1;
            }
            index = i;
        }
        if (index < 1 || types[index - 1] != String.class) {
            return -1;
        }
        return index;
    }

    /**
     * Locate the metadata-changed entry by its unique error log. Missing or ambiguous hits
     * stay optional so bootstrap / RUS activation still proceeds.
     */
    private static Method findMetadataChanged(
            DexKitBridge bridge,
            ClassLoader classLoader,
            Class<?> owner) {
        try {
            MethodDataList methods = bridge.findMethod(FindMethod.create().matcher(
                    MethodMatcher.create()
                            .declaredClass(owner.getName())
                            .usingEqStrings("onMetaDataChanged error: metaData is null")));
            if (methods.size() == 1) {
                Method method = methods.get(0).getMethodInstance(classLoader);
                if (metadataParameterIndex(method) >= 0) {
                    method.setAccessible(true);
                    return method;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to the name-fragment scan.
        }
        return findMetadataChangedEntry(owner);
    }

    /**
     * Prefer the reviewed instance method when a synthetic {@code access$} twin is also
     * present. Two replayable methods still fail closed.
     */
    static Method findMetadataChangedEntry(Class<?> owner) {
        Method replayable = null;
        Method other = null;
        for (Method method : owner.getDeclaredMethods()) {
            if (!isMetadataChangedEntry(method)) {
                continue;
            }
            if (isReplayableMetadataChanged(method)) {
                if (replayable != null) {
                    throw new IllegalStateException(
                            "Expected one replayable metadata changed in " + owner.getName()
                                    + ", found at least " + replayable + " and " + method);
                }
                replayable = method;
            } else if (other != null) {
                throw new IllegalStateException(
                        "Expected one metadata changed in " + owner.getName()
                                + ", found at least " + other + " and " + method);
            } else {
                other = method;
            }
        }
        Method match = replayable != null ? replayable : other;
        if (match != null) {
            match.setAccessible(true);
        }
        return match;
    }

    private static Method requireUniqueMethod(
            Class<?> owner,
            String description,
            Predicate<Method> predicate) {
        Method match = null;
        for (Method method : owner.getDeclaredMethods()) {
            if (!predicate.test(method)) {
                continue;
            }
            if (match != null) {
                throw new IllegalStateException(
                        "Expected one " + description + " in " + owner.getName()
                                + ", found at least " + match + " and " + method);
            }
            match = method;
        }
        if (match == null) {
            throw new IllegalStateException(
                    "No " + description + " found in " + owner.getName());
        }
        match.setAccessible(true);
        return match;
    }

    private static boolean hasParameterTypes(Method method, Class<?>... parameterTypes) {
        return Arrays.equals(method.getParameterTypes(), parameterTypes);
    }

    public static final class Targets {
        final Method dealEndTag;
        final Method saveListToSp;
        /** Present on ColorOS 16.0.9.x style builds; {@code null} on 16.0.10.x style builds. */
        final Method getRusWhiteList;
        /** Present on ColorOS 16.0.10.x style builds; {@code null} on older builds. */
        final Method mediaRusConfigWhiteListGetter;
        final Method getLyricEntrance;
        /** Present where the RUS lyricEnable gate exists; {@code null} on older builds. */
        final Method resolveLyricSupport;
        final Method updatePkgActionsRule;
        final Method createActionsFromState;
        final Method loadLyricInBg;
        /** Present when the unique metadata-changed log (or name fragment) resolves; otherwise {@code null}. */
        final Method metadataChanged;
        final Method mediaDataToBundle;
        final boolean resolvedByDexKit;
        final String rusVariant;

        Targets(
                Method dealEndTag,
                Method saveListToSp,
                Method getRusWhiteList,
                Method mediaRusConfigWhiteListGetter,
                Method getLyricEntrance,
                Method resolveLyricSupport,
                Method updatePkgActionsRule,
                Method createActionsFromState,
                Method loadLyricInBg,
                Method metadataChanged,
                Method mediaDataToBundle,
                boolean resolvedByDexKit,
                String rusVariant) {
            this.dealEndTag = dealEndTag;
            this.saveListToSp = saveListToSp;
            this.getRusWhiteList = getRusWhiteList;
            this.mediaRusConfigWhiteListGetter = mediaRusConfigWhiteListGetter;
            this.getLyricEntrance = getLyricEntrance;
            this.resolveLyricSupport = resolveLyricSupport;
            this.updatePkgActionsRule = updatePkgActionsRule;
            this.createActionsFromState = createActionsFromState;
            this.loadLyricInBg = loadLyricInBg;
            this.metadataChanged = metadataChanged;
            this.mediaDataToBundle = mediaDataToBundle;
            this.resolvedByDexKit = resolvedByDexKit;
            this.rusVariant = rusVariant;
        }
    }

    static final String RUS_VARIANT_OLD = "OLD";
    static final String RUS_VARIANT_NEW = "NEW";
}
