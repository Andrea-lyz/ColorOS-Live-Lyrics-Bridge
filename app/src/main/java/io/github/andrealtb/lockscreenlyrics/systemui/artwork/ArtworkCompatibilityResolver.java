package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.ViewGroup;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindField;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.FieldMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.FieldUsingType;
import org.luckypray.dexkit.result.MethodData;
import org.luckypray.dexkit.result.MethodDataList;
import org.luckypray.dexkit.result.UsingFieldData;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/** Independent artwork capabilities. Shape/transition readiness is not implied by model resolution. */
public final class ArtworkCompatibilityResolver {
    private static final String ALBUM_LOG = "[updateAlbumArtView] animation is running, pending new drawable";
    private static final String R8_PACKAGE = "com.oplus.systemui.plugins.r8.";
    private static final String SECTION_PACKAGE = "com.oplus.systemui.plugins.shared.template.section.media.";
    /** Kotlin keeps these coroutine class names; their first constructor argument is the owner. */
    private static final String IMMERSIVE_BIND_COROUTINE = SECTION_PACKAGE + "MediaPlayerImmersiveSection$bind$";
    private static final String IMMERSIVE_VM_COROUTINE = SECTION_PACKAGE + "MPImmersiveSectionViewModel$";
    private static final String SPRING_CANCEL_GUARD = "Animations may only be canceled on the main thread";
    private static final String SPRING_START_GUARD = "Animations may only be started on the main thread";

    /**
     * @param constructors section constructors taking {@code (Context, ..., VM, ViewGroup)}
     * @param bindCaptures used when the section has no such constructor: constructors of the
     *     section's own bind coroutine, whose first argument is the fully assigned section
     *     (SystemUIPlugin 17.000.002 on ColorOS 17.0.2 builds the immersive section in a factory)
     */
    public record SurfaceTargets(Class<?> sectionClass, Field sectionViewModel,
            List<Constructor<?>> constructors, List<Constructor<?>> bindCaptures, Method dispose,
            String imageResource, ArtworkPlaybackPolicy.Surface surface) {}

    /**
     * @param c17Status why the C17 profile or its DexKit roles are missing; empty when resolved by DexKit
     * @param cardSpringRunning C17 card spring running flag bound from DexKit, or {@code null}
     */
    public record Targets(ArtworkModelAccess model, SurfaceTargets card, SurfaceTargets immersive,
            ArtworkC17Access c17, String c17Status, Field cardSpringRunning) {}

    private ArtworkCompatibilityResolver() {}

    @SuppressLint("DuplicateCreateDexKit")
    public static Targets resolve(ClassLoader loader) throws ReflectiveOperationException {
        System.loadLibrary("dexkit");
        // One scan per ready plugin generation, owned by the independent artwork runtime.
        try (DexKitBridge dex = DexKitBridge.create(loader, true)) {
            ClassDataList flat = dex.findClass(FindClass.create().matcher(
                    ClassMatcher.create().usingEqStrings("MediaModel(uniqueId=", ", songName=", ", pkg=")));
            if (flat.size() > 1) throw new IllegalArgumentException("flat_model_ambiguous");
            Class<?> identity;
            Class<?> model;
            if (flat.size() == 1) {
                model = identity = flat.get(0).getInstance(loader);
            } else {
                identity = singleClass(dex, loader, "MediaInfo(uniqueId=", ", songName=", ", pkg=");
                model = singleClass(dex, loader, "MediaModel(info=", ", progress=");
            }
            ClassDataList cards = dex.findClass(FindClass.create().matcher(ClassMatcher.create().anyOf(
                    ClassMatcher.create().usingEqStrings("LACardModel(key=", ", mediaModel="),
                    ClassMatcher.create().usingEqStrings("LACardModel(key=", ", progressBarModel=null, mediaModel="))));
            if (cards.size() != 1) throw new IllegalArgumentException("card_model_ambiguous");
            Class<?> card = cards.get(0).getInstance(loader);
            Class<?> immersiveCard = null;
            ClassDataList wrappers = dex.findClass(FindClass.create().matcher(ClassMatcher.create()
                    .usingEqStrings("LAImmersiveCardModel(contentModel=", ", laCardModel=")));
            if (wrappers.size() == 1) immersiveCard = wrappers.get(0).getInstance(loader);
            Field albumArt = null;
            if (flat.size() != 1) {
                try { albumArt = albumArtField(dex, loader, identity); }
                catch (ReflectiveOperationException | RuntimeException ignored) { /* reviewed letter fallback */ }
            }
            ArtworkModelAccess access = new ArtworkModelAccess(card, model, identity, immersiveCard, albumArt);
            MethodDataList albumUpdates = dex.findMethod(FindMethod.create().matcher(
                    MethodMatcher.create().usingEqStrings("updateAlbumArtIcon iconBitmap is null")
                            .returnType(void.class).paramCount(1)));
            if (albumUpdates.size() != 1) throw new IllegalArgumentException("card_section_ambiguous");
            Class<?> section = albumUpdates.get(0).getMethodInstance(loader).getDeclaringClass();
            SurfaceTargets ordinary = bindSurface(section, "img_album_art", ArtworkPlaybackPolicy.Surface.LOCKSCREEN_CARD);
            SurfaceTargets immersive = null;
            if (immersiveCard != null) {
                try {
                    Class<?> owner = singleClass(dex, loader, "MediaPlayerImmersiveSection",
                            "albumSectionAnimationRunner called, curMode=");
                    immersive = bindSurface(owner, "img_large_album_art", ArtworkPlaybackPolicy.Surface.IMMERSIVE);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // ColorOS 17.0.2 moved that log line into a lambda and dropped the section's
                    // constructor. Fall back to the section's named bind coroutine.
                    try {
                        immersive = boundImmersiveSurface(dex, loader);
                    } catch (ReflectiveOperationException | RuntimeException alsoIgnored) {
                        // Independent capability: an immersive miss never enables a guessed host or drops the card.
                    }
                }
            }
            ArtworkC17Access c17 = null;
            String c17Status = immersive == null ? "immersive_unresolved" : "sdk_unsupported";
            Field cardSpringRunning = null;
            if (access.splitModel && android.os.Build.VERSION.SDK_INT >= 33) {
                try { cardSpringRunning = cardSpringRunning(dex, loader); }
                catch (ReflectiveOperationException | RuntimeException ignored) { /* reviewed letter fallback */ }
            }
            if (access.splitModel && immersive != null && android.os.Build.VERSION.SDK_INT >= 33) {
                try {
                    Class<?> control = singleClass(dex, loader, "ImmersiveBackgroundController", ALBUM_LOG);
                    Class<?> background = singleClass(dex, loader, "MediaFullScreenView");
                    ArtworkC17Roles roles = null;
                    String roleFailure = "";
                    try { roles = controllerRoles(dex, loader, control, background); }
                    catch (ReflectiveOperationException | RuntimeException error) { roleFailure = describe(error); }
                    c17 = new ArtworkC17Access(immersive.sectionClass(), control, background,
                            albumUpdate(dex, loader, control), roles);
                    c17Status = roleFailure.isEmpty() ? "" : "dexkit_roles=" + roleFailure;
                } catch (ReflectiveOperationException | RuntimeException error) {
                    // Retain read-only model binding; the reason is reported by the runtime.
                    c17Status = describe(error);
                }
            }
            return new Targets(access, ordinary, immersive, c17, c17Status, cardSpringRunning);
        }
    }

    /**
     * Controller and fullscreen-view roles from the log lines that read or write them. Verified
     * offline against SystemUIPlugin 17.000.002 reference and PYB110 binaries: every role is
     * unique and equals the reviewed letter on both.
     */
    private static ArtworkC17Roles controllerRoles(DexKitBridge dex, ClassLoader loader, Class<?> control,
            Class<?> background) throws ReflectiveOperationException {
        Class<?> slot = loader.loadClass(
                "com.oplus.systemui.plugins.shared.template.component.media.view.SmartShapeableImageView");
        List<Field> switchWrites = accessed(dex, loader, control, "[switchRender] anim:", true);
        List<Field> pendingWrites = accessed(dex, loader, control, "[updateFromState] pending ", true);
        Field current = ArtworkC17Roles.ofType(
                accessed(dex, loader, control, "[updateFromState] ", false), slot, "c17_current");
        return new ArtworkC17Roles(
                current,
                ArtworkC17Roles.otherSlot(accessed(dex, loader, control, ALBUM_LOG, false), current, slot),
                ArtworkC17Roles.pendingModel(switchWrites, pendingWrites),
                ArtworkC17Roles.ofType(switchWrites, boolean.class, "c17_switching"),
                ArtworkC17Roles.ofType(pendingWrites, boolean.class, "c17_waiting_layout"),
                ArtworkC17Roles.ofType(accessedOrViaLogLambda(dex, loader, control,
                                "[onEnterImmersive] activeRenderer: ", true),
                        boolean.class, "c17_immersive"),
                ArtworkC17Roles.ofType(accessed(dex, loader, control, "[onLyricModeChanged] lyricVis: ", true),
                        boolean.class, "c17_lyric_mode"),
                ArtworkC17Roles.renderer(switchWrites),
                ArtworkC17Roles.ofType(accessed(dex, loader, background, "MediaFullScreenView#SwitchBg", true),
                        boolean.class, "c17_background_running"));
    }

    /**
     * The card spring is the RotatableImageView field typed in the r8 package; its running flag
     * is the base-class boolean that cancel() reads and start() writes (AndroidX DynamicAnimation
     * main-thread guard messages).
     */
    private static Field cardSpringRunning(DexKitBridge dex, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> image = loader.loadClass(
                "com.oplus.systemui.plugins.shared.template.component.media.view.RotatableImageView");
        Class<?> base;
        try {
            Field spring = ArtworkC17Roles.single(List.of(image.getDeclaredFields()),
                    field -> field.getType().getName().startsWith(R8_PACKAGE), "card_spring");
            base = spring.getType().getSuperclass();
        } catch (NoSuchFieldException ambiguous) {
            // ColorOS 17.0.2 gives RotatableImageView more r8-typed fields. The spring base is
            // the plugin's AndroidX DynamicAnimation copy, named by its main-thread guard.
            base = singleClass(dex, loader, SPRING_CANCEL_GUARD);
            Class<?> springBase = base;
            ArtworkC17Roles.single(List.of(image.getDeclaredFields()),
                    field -> springBase.isAssignableFrom(field.getType()), "card_spring");
        }
        if (base == null) throw new NoSuchFieldException("card_spring_base");
        return ArtworkC17Roles.common(
                accessed(dex, loader, base, SPRING_CANCEL_GUARD, false),
                accessed(dex, loader, base, SPRING_START_GUARD, true),
                boolean.class, "card_spring_running");
    }

    /**
     * Instance fields of {@code owner} read or written by any method using {@code anchor}.
     * Types are filtered in Java on the loaded Field, not by DexKit type matching.
     */
    private static List<Field> accessed(DexKitBridge dex, ClassLoader loader, Class<?> owner, String anchor,
            boolean write) throws ReflectiveOperationException {
        MethodMatcher method = MethodMatcher.create().usingEqStrings(anchor);
        FieldMatcher matcher = FieldMatcher.create().declaredClass(owner.getName());
        if (write) matcher.addWriteMethod(method);
        else matcher.addReadMethod(method);
        List<Field> fields = new ArrayList<>();
        for (FieldData data : dex.findField(FindField.create().matcher(matcher))) {
            Field field = data.getFieldInstance(loader);
            if (field.getDeclaringClass() == owner && !Modifier.isStatic(field.getModifiers())) fields.add(field);
        }
        return fields;
    }

    /**
     * {@link #accessed}, falling back to the lazy log lambdas of ColorOS 17.0.2: there the log
     * line lives in a small lambda class, and the owner method that constructs that lambda is
     * the one that reads or writes the role. Only owner methods that construct a lambda using
     * {@code anchor} count, so a direct hit on older builds keeps its exact previous result.
     */
    private static List<Field> accessedOrViaLogLambda(DexKitBridge dex, ClassLoader loader, Class<?> owner,
            String anchor, boolean write) throws ReflectiveOperationException {
        List<Field> direct = accessed(dex, loader, owner, anchor, write);
        if (!direct.isEmpty()) return direct;
        List<Field> fields = new ArrayList<>();
        ClassDataList lambdas = dex.findClass(FindClass.create().matcher(ClassMatcher.create().usingEqStrings(anchor)));
        if (lambdas.size() > 4) throw new IllegalArgumentException("log_lambda_ambiguous");
        for (ClassData lambda : lambdas) {
            for (MethodData constructor : lambda.getMethods()) {
                if (!constructor.isConstructor()) continue;
                for (MethodData caller : constructor.getCallers()) {
                    if (!owner.getName().equals(caller.getClassName())) continue;
                    for (UsingFieldData use : caller.getUsingFields()) {
                        boolean isWrite = use.getUsingType() == FieldUsingType.Write;
                        if (isWrite != write || !owner.getName().equals(use.getField().getClassName())) continue;
                        Field field = use.getField().getFieldInstance(loader);
                        if (field.getDeclaringClass() == owner && !Modifier.isStatic(field.getModifiers())
                                && !fields.contains(field)) {
                            fields.add(field);
                        }
                    }
                }
            }
        }
        return fields;
    }

    /**
     * Immersive section reached through its bind coroutine
     * {@code MediaPlayerImmersiveSection$bind$N(section, Continuation)}, whose class name Kotlin
     * keeps. The view model is the one MPImmersiveSectionViewModel coroutine owner type the
     * section holds exactly one field of.
     */
    private static SurfaceTargets boundImmersiveSurface(DexKitBridge dex, ClassLoader loader)
            throws ReflectiveOperationException {
        Class<?> section = null;
        List<Constructor<?>> captures = new ArrayList<>();
        for (ClassData data : dex.findClass(FindClass.create().matcher(
                ClassMatcher.create().className(IMMERSIVE_BIND_COROUTINE, StringMatchType.StartsWith)))) {
            Class<?> coroutine = data.getInstance(loader);
            boolean outer = coroutine.getName().indexOf('$', IMMERSIVE_BIND_COROUTINE.length()) < 0;
            for (Constructor<?> constructor : coroutine.getDeclaredConstructors()) {
                Class<?> owner = coroutineOwner(constructor);
                if (owner == null) continue;
                if (section != null && section != owner) throw new IllegalArgumentException("immersive_bind_owner_ambiguous");
                section = owner;
                if (outer) {
                    constructor.setAccessible(true);
                    captures.add(constructor);
                }
            }
        }
        if (section == null || captures.isEmpty()) throw new NoSuchMethodException("immersive_bind_missing");
        if (captures.size() > 4) throw new IllegalArgumentException("immersive_bind_budget");
        Field viewModel = null;
        for (ClassData data : dex.findClass(FindClass.create().matcher(
                ClassMatcher.create().className(IMMERSIVE_VM_COROUTINE, StringMatchType.StartsWith)))) {
            for (Constructor<?> constructor : data.getInstance(loader).getDeclaredConstructors()) {
                Class<?> owner = coroutineOwner(constructor);
                if (owner == null) continue;
                Field field;
                try {
                    field = ArtworkModelAccess.uniqueField(section, owner);
                } catch (NoSuchFieldException notHeld) {
                    continue;
                }
                if (viewModel != null && !viewModel.equals(field)) throw new IllegalArgumentException("immersive_vm_ambiguous");
                viewModel = field;
            }
        }
        if (viewModel == null) throw new NoSuchFieldException("immersive_vm_missing");
        return new SurfaceTargets(section, viewModel, List.of(), List.copyOf(captures), sectionDispose(section),
                "img_large_album_art", ArtworkPlaybackPolicy.Surface.IMMERSIVE);
    }

    /** First argument of a Kotlin coroutine constructor {@code (owner, Continuation)}, or null. */
    static Class<?> coroutineOwner(Constructor<?> constructor) {
        Class<?>[] types = constructor.getParameterTypes();
        if (types.length != 2 || types[0].isPrimitive() || types[0].isInterface()
                || !types[1].getName().equals(kotlinContinuationName())) return null;
        return types[0];
    }

    /** Built from characters so R8 cannot rewrite it when this APK's own Kotlin is renamed. */
    private static String kotlinContinuationName() {
        return new String(new char[]{
                'k', 'o', 't', 'l', 'i', 'n', '.', 'c', 'o', 'r', 'o', 'u', 't', 'i', 'n', 'e', 's', '.',
                'C', 'o', 'n', 't', 'i', 'n', 'u', 'a', 't', 'i', 'o', 'n'});
    }

    private static Method sectionDispose(Class<?> section) throws NoSuchMethodException {
        Method dispose = section.getMethod("dispose");
        if (dispose.getReturnType() != void.class || Modifier.isStatic(dispose.getModifiers())) {
            throw new IllegalArgumentException("section_dispose_shape");
        }
        return dispose;
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null || message.isEmpty() ? "" : ":" + message);
    }

    private static SurfaceTargets bindSurface(Class<?> section, String imageResource,
            ArtworkPlaybackPolicy.Surface surface) throws ReflectiveOperationException {
            List<Constructor<?>> constructors = new ArrayList<>();
            Class<?> viewModel = null;
            for (Constructor<?> constructor : section.getDeclaredConstructors()) {
                Class<?>[] types = constructor.getParameterTypes();
                int vmIndex = viewModelIndex(types);
                if (vmIndex < 0) continue;
                if (viewModel != null && viewModel != types[vmIndex]) throw new IllegalArgumentException("section_vm_ambiguous");
                viewModel = types[vmIndex];
                constructor.setAccessible(true);
                constructors.add(constructor);
            }
            if (constructors.size() != 1) throw new IllegalArgumentException("section_constructor_ambiguous");
            Field field = ArtworkModelAccess.uniqueField(section, viewModel);
            return new SurfaceTargets(section, field, List.copyOf(constructors), List.of(),
                    sectionDispose(section), imageResource, surface);
    }

    /**
     * {@code MediaInfo} keeps several fields of the album-art object type. The toString label
     * is unique on both the reviewed and PYB110 17.000.002 binaries.
     */
    private static Field albumArtField(DexKitBridge dex, ClassLoader loader, Class<?> info)
            throws ReflectiveOperationException {
        List<Field> fields = new ArrayList<>();
        for (FieldData data : dex.findField(FindField.create().matcher(
                FieldMatcher.create()
                        .declaredClass(info.getName())
                        .addReadMethod(MethodMatcher.create().usingEqStrings(", albumArt="))))) {
            Field field = data.getFieldInstance(loader);
            if (field.getDeclaringClass() == info && !Modifier.isStatic(field.getModifiers())
                    && !field.getType().isPrimitive()) {
                fields.add(field);
            }
        }
        if (fields.size() == 1) {
            Field selected = fields.get(0);
            selected.setAccessible(true);
            return selected;
        }
        if (fields.isEmpty()) {
            throw new NoSuchFieldException("album_art_missing");
        }
        // The toString reader also touches every other object property. Narrow by the
        // MultiIcon type and then let the probe prove which of its fields owns the label.
        Class<?> multiIcon = singleClass(
                dex, loader, "MultiIconModel(staticIcon=", ", lottieIcon=");
        List<Field> typed = new ArrayList<>();
        for (Field field : fields) {
            if (field.getType() == multiIcon) {
                typed.add(field);
            }
        }
        if (typed.size() == 1) {
            Field selected = typed.get(0);
            selected.setAccessible(true);
            return selected;
        }
        if (typed.isEmpty()) {
            throw new NoSuchFieldException("album_art_type_missing");
        }
        return probeAlbumArtField(info, typed, multiIcon);
    }

    /**
     * Sets one candidate at a time to a distinctive MultiIcon probe and reads the exact
     * {@code , albumArt=...} segment. Unlike a letter or declaration-order guess this follows
     * the actual toString property association; ambiguity fails closed.
     */
    static Field probeAlbumArtField(Class<?> info, List<Field> candidates, Class<?> multiIcon)
            throws ReflectiveOperationException {
        Object probe = ArtworkModelAccess.newIdentityProbe(info);
        Constructor<?> constructor = null;
        for (Constructor<?> candidate : multiIcon.getDeclaredConstructors()) {
            if (candidate.getParameterCount() == 2) {
                constructor = candidate;
                break;
            }
        }
        if (constructor == null) {
            throw new NoSuchFieldException("album_art_probe_ctor");
        }
        constructor.setAccessible(true);
        Object sentinel = constructor.newInstance(null, null);
        String value = String.valueOf(sentinel);
        String marker = ", albumArt=";
        String next = ", rotate=";
        for (Field field : candidates) {
            field.setAccessible(true);
            try {
                field.set(probe, sentinel);
                String text = probe.toString();
                int start = text.indexOf(marker);
                int end = start < 0 ? -1 : text.indexOf(next, start + marker.length());
                if (start >= 0 && end > start
                        && value.equals(text.substring(start + marker.length(), end))) {
                    return field;
                }
            } catch (Throwable ignored) {
                // Try the next candidate; an unreadable field cannot be used safely.
            } finally {
                try {
                    field.set(probe, null);
                } catch (Throwable ignored) {
                    // Best effort reset before the next candidate.
                }
            }
        }
        throw new NoSuchFieldException("album_art_probe_missing");
    }

    /**
     * The album-art writer is found by its log line, not its obfuscated name. PYB110 17.000.002
     * moved the reviewed {@code e(Drawable, boolean)} body to {@code f} and reused {@code e}.
     */
    private static Method albumUpdate(DexKitBridge dex, ClassLoader loader, Class<?> control)
            throws ReflectiveOperationException {
        MethodDataList methods = dex.findMethod(FindMethod.create().matcher(
                MethodMatcher.create()
                        .declaredClass(control.getName())
                        .usingEqStrings(ALBUM_LOG)
                        .returnType(void.class)
                        .paramTypes(Drawable.class, boolean.class)));
        if (methods.size() != 1) {
            throw new NoSuchMethodException(methods.size() == 0
                    ? "c17_album_update_missing" : "c17_album_update_ambiguous");
        }
        Method method = methods.get(0).getMethodInstance(loader);
        if (method.getDeclaringClass() != control || !ArtworkC17Access.isAlbumUpdate(method)) {
            throw new NoSuchMethodException("c17_album_update_shape");
        }
        method.setAccessible(true);
        return method;
    }

    public static int viewModelIndex(Class<?>[] types) {
        if ((types.length == 3 || types.length == 4) && types[0] == Context.class
                && types[1] != Context.class && types[2] == ViewGroup.class) return 1;
        if (types.length == 4 && types[0] == Context.class && types[1] == Context.class
                && types[3] == ViewGroup.class) return 2;
        return -1;
    }

    private static Class<?> singleClass(DexKitBridge dex, ClassLoader loader, String... anchors)
            throws ReflectiveOperationException {
        ClassDataList classes = dex.findClass(FindClass.create().matcher(ClassMatcher.create().usingEqStrings(anchors)));
        if (classes.size() != 1) throw new IllegalArgumentException("model_anchor_ambiguous");
        return classes.get(0).getInstance(loader);
    }
}
