package io.github.andrealtb.lockscreenlyrics;

import android.media.MediaMetadata;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Locates SystemUI's {@code getArtWorkIconByMediaMetaData} and carries the Kotlin coroutine
 * bookkeeping its C17 form needs.
 *
 * <p>Up to C16 the lookup is a plain {@code (MediaMetadata, String): Icon}. ColorOS 17 compiles
 * it as an open {@code suspend fun (MediaMetadata, String, UserHandle)}: the instance method only
 * forwards to the static {@code $suspendImpl(owner, MediaMetadata, String, UserHandle,
 * Continuation)}, which holds the state machine. Its first call may return
 * {@code COROUTINE_SUSPENDED} while {@code MediaDataLoader.loadBitmapFromUri} runs; the
 * continuation later re-enters the same {@code $suspendImpl} with null arguments and its own
 * continuation, and that re-entry returns the real {@code Icon} (or null) to the caller. Hooking
 * the state-machine method therefore sees both the entry and the final result.
 *
 * <p>Kotlin classes are matched by name because SystemUI and this module may carry different
 * copies of the Kotlin stdlib.
 */
final class KuWoArtworkLookupTarget {
    static final String METHOD_NAME = "getArtWorkIconByMediaMetaData";
    static final String SUSPEND_IMPL_NAME = METHOD_NAME + "$suspendImpl";
    private static final String CONTINUATION_CLASS = "kotlin.coroutines.Continuation";
    private static final String USER_HANDLE_CLASS = "android.os.UserHandle";
    private static final String COROUTINE_SINGLETONS_CLASS =
            "kotlin.coroutines.intrinsics.CoroutineSingletons";

    final Method method;
    /** True when {@link #method} is a suspend state machine rather than the legacy lookup. */
    final boolean suspending;
    final int metadataIndex;
    final int packageIndex;
    /** Continuation argument index, or -1 for the legacy lookup. */
    final int continuationIndex;

    private KuWoArtworkLookupTarget(
            Method method,
            boolean suspending,
            int metadataIndex,
            int packageIndex,
            int continuationIndex) {
        this.method = method;
        this.suspending = suspending;
        this.metadataIndex = metadataIndex;
        this.packageIndex = packageIndex;
        this.continuationIndex = continuationIndex;
    }

    /**
     * Walks {@code ownerClass} and its superclasses. In each class the legacy two-argument
     * lookup wins, then the static {@code $suspendImpl} state machine, then a final (non-open)
     * suspend method that keeps its state machine inline. Returns null when none is present.
     */
    static KuWoArtworkLookupTarget resolve(Class<?> ownerClass) {
        for (Class<?> current = ownerClass; current != null; current = current.getSuperclass()) {
            Method[] methods = current.getDeclaredMethods();
            for (Method candidate : methods) {
                if (isLegacyLookup(candidate)) {
                    return new KuWoArtworkLookupTarget(candidate, false, 0, 1, -1);
                }
            }
            for (Method candidate : methods) {
                if (isSuspendImpl(candidate)) {
                    return new KuWoArtworkLookupTarget(candidate, true, 1, 2, 4);
                }
            }
            for (Method candidate : methods) {
                if (isInlineSuspendLookup(candidate) && !hasSuspendImpl(methods)) {
                    return new KuWoArtworkLookupTarget(candidate, true, 0, 1, 3);
                }
            }
        }
        return null;
    }

    static boolean isLegacyLookup(Method method) {
        Class<?>[] types = method.getParameterTypes();
        return METHOD_NAME.equals(method.getName())
                && !Modifier.isStatic(method.getModifiers())
                && types.length == 2
                && types[0] == MediaMetadata.class
                && types[1] == String.class;
    }

    static boolean isSuspendImpl(Method method) {
        Class<?>[] types = method.getParameterTypes();
        return SUSPEND_IMPL_NAME.equals(method.getName())
                && Modifier.isStatic(method.getModifiers())
                && types.length == 5
                && types[0].isAssignableFrom(method.getDeclaringClass())
                && types[1] == MediaMetadata.class
                && types[2] == String.class
                && USER_HANDLE_CLASS.equals(types[3].getName())
                && CONTINUATION_CLASS.equals(types[4].getName());
    }

    /**
     * A suspend lookup whose body is the state machine itself. Open members delegate to
     * {@code $suspendImpl}; abstract or default stubs are excluded by requiring a concrete
     * method in a class that has no {@code $suspendImpl}.
     */
    static boolean isInlineSuspendLookup(Method method) {
        Class<?>[] types = method.getParameterTypes();
        return METHOD_NAME.equals(method.getName())
                && !Modifier.isStatic(method.getModifiers())
                && !Modifier.isAbstract(method.getModifiers())
                && Modifier.isFinal(method.getModifiers())
                && types.length == 4
                && types[0] == MediaMetadata.class
                && types[1] == String.class
                && USER_HANDLE_CLASS.equals(types[2].getName())
                && CONTINUATION_CLASS.equals(types[3].getName());
    }

    private static boolean hasSuspendImpl(Method[] methods) {
        for (Method method : methods) {
            if (isSuspendImpl(method)) {
                return true;
            }
        }
        return false;
    }

    /** True for Kotlin's {@code COROUTINE_SUSPENDED} marker from any classloader. */
    static boolean isCoroutineSuspended(Object result) {
        return result instanceof Enum<?>
                && COROUTINE_SINGLETONS_CLASS.equals(result.getClass().getName())
                && "COROUTINE_SUSPENDED".equals(((Enum<?>) result).name());
    }

    /**
     * Returns the continuation's caller ({@code BaseContinuationImpl.getCompletion()}), or null
     * when the object is not a compiled Kotlin continuation.
     */
    static Object completionOf(Object continuation) {
        if (continuation == null) {
            return null;
        }
        try {
            Method getter = continuation.getClass().getMethod("getCompletion");
            getter.setAccessible(true);
            return getter.invoke(continuation);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Lookups that suspended, keyed by the caller's continuation. The state machine wraps that
     * caller as its completion, so the resumed call (which carries only the state machine's own
     * continuation) finds its context through {@link #completionOf}. Weak keys drop lookups
     * whose coroutine was cancelled and never resumed.
     */
    static final class PendingLookups<T> {
        private final Map<Object, T> pending = Collections.synchronizedMap(new WeakHashMap<>());

        void park(Object callerContinuation, T context) {
            if (callerContinuation != null && context != null) {
                pending.put(callerContinuation, context);
            }
        }

        /** Removes and returns the context of a resumed lookup, or null for any other call. */
        T takeResumed(Object stateMachineContinuation) {
            Object caller = completionOf(stateMachineContinuation);
            return caller == null ? null : pending.remove(caller);
        }

        int size() {
            return pending.size();
        }
    }
}
