package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.os.UserHandle;

import org.junit.Test;

import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.coroutines.intrinsics.CoroutineSingletons;
import kotlin.coroutines.intrinsics.IntrinsicsKt;
import kotlin.coroutines.jvm.internal.BaseContinuationImpl;

public final class KuWoArtworkLookupTargetTest {

    @Test
    public void legacyTwoArgumentLookupIsStillMatched() {
        KuWoArtworkLookupTarget target = KuWoArtworkLookupTarget.resolve(LegacyManager.class);

        assertNotNull(target);
        assertFalse(target.suspending);
        assertEquals("getArtWorkIconByMediaMetaData", target.method.getName());
        assertEquals(0, target.metadataIndex);
        assertEquals(1, target.packageIndex);
        assertEquals(-1, target.continuationIndex);
    }

    @Test
    public void legacyLookupIsFoundOnSuperclass() {
        KuWoArtworkLookupTarget target =
                KuWoArtworkLookupTarget.resolve(LegacyManagerSubclass.class);

        assertNotNull(target);
        assertSame(LegacyManager.class, target.method.getDeclaringClass());
    }

    @Test
    public void c17SuspendImplStateMachineIsPreferredOverForwardingMethod() {
        KuWoArtworkLookupTarget target = KuWoArtworkLookupTarget.resolve(C17ManagerImpl.class);

        assertNotNull(target);
        assertTrue(target.suspending);
        assertEquals("getArtWorkIconByMediaMetaData$suspendImpl", target.method.getName());
        assertEquals(1, target.metadataIndex);
        assertEquals(2, target.packageIndex);
        assertEquals(4, target.continuationIndex);
    }

    @Test
    public void finalSuspendLookupWithInlineStateMachineIsMatched() {
        KuWoArtworkLookupTarget target = KuWoArtworkLookupTarget.resolve(FinalSuspendManager.class);

        assertNotNull(target);
        assertTrue(target.suspending);
        assertEquals("getArtWorkIconByMediaMetaData", target.method.getName());
        assertEquals(0, target.metadataIndex);
        assertEquals(1, target.packageIndex);
        assertEquals(3, target.continuationIndex);
    }

    @Test
    public void openStubWithoutStateMachineAndUnrelatedShapesAreRejected() {
        assertNull(KuWoArtworkLookupTarget.resolve(C17ManagerBase.class));
        assertNull(KuWoArtworkLookupTarget.resolve(WrongShapes.class));
        assertNull(KuWoArtworkLookupTarget.resolve(Object.class));
    }

    @Test
    public void onlyKotlinSuspendMarkerCountsAsSuspended() {
        assertTrue(KuWoArtworkLookupTarget.isCoroutineSuspended(
                IntrinsicsKt.getCOROUTINE_SUSPENDED()));
        assertFalse(KuWoArtworkLookupTarget.isCoroutineSuspended(CoroutineSingletons.RESUMED));
        assertFalse(KuWoArtworkLookupTarget.isCoroutineSuspended(FakeSingleton.COROUTINE_SUSPENDED));
        assertFalse(KuWoArtworkLookupTarget.isCoroutineSuspended(null));
        assertFalse(KuWoArtworkLookupTarget.isCoroutineSuspended("COROUTINE_SUSPENDED"));
    }

    @Test
    public void resumedStateMachineFindsTheLookupParkedForItsCaller() {
        KuWoArtworkLookupTarget.PendingLookups<String> pending =
                new KuWoArtworkLookupTarget.PendingLookups<>();
        FakeContinuation caller = new FakeContinuation(null);
        FakeContinuation stateMachine = new FakeContinuation(caller);

        // Entry call: SystemUI passed the caller continuation and got COROUTINE_SUSPENDED.
        pending.park(caller, "kuwo-track");

        // Resumed call: only the state machine's own continuation is passed.
        assertEquals("kuwo-track", pending.takeResumed(stateMachine));
        assertNull("a lookup completes once", pending.takeResumed(stateMachine));
        assertEquals(0, pending.size());
    }

    @Test
    public void unrelatedCallsDoNotConsumeParkedLookups() {
        KuWoArtworkLookupTarget.PendingLookups<String> pending =
                new KuWoArtworkLookupTarget.PendingLookups<>();
        FakeContinuation caller = new FakeContinuation(null);
        pending.park(caller, "kuwo-track");

        // Another player's resumed lookup, a native null-metadata entry call and a
        // non-continuation argument must all miss.
        assertNull(pending.takeResumed(new FakeContinuation(new FakeContinuation(null))));
        assertNull(pending.takeResumed(caller));
        assertNull(pending.takeResumed(new Object()));
        assertNull(pending.takeResumed(null));
        assertEquals(1, pending.size());
    }

    @Test
    public void parkIgnoresMissingContinuationOrContext() {
        KuWoArtworkLookupTarget.PendingLookups<String> pending =
                new KuWoArtworkLookupTarget.PendingLookups<>();
        pending.park(null, "kuwo-track");
        pending.park(new FakeContinuation(null), null);
        assertEquals(0, pending.size());
    }

    @Test
    public void completionIsReadFromCompiledKotlinContinuations() {
        FakeContinuation caller = new FakeContinuation(null);
        assertSame(caller, KuWoArtworkLookupTarget.completionOf(new FakeContinuation(caller)));
        assertNull(KuWoArtworkLookupTarget.completionOf(new Object()));
        assertNull(KuWoArtworkLookupTarget.completionOf(null));
    }

    /** C16 and earlier: plain lookup. */
    static class LegacyManager {
        Icon getArtWorkIconByMediaMetaData(MediaMetadata metadata, String packageName) {
            return null;
        }
    }

    static final class LegacyManagerSubclass extends LegacyManager {
    }

    /** Mirrors {@code OplusMediaDataManagerEx}: an open suspend stub returning null. */
    static class C17ManagerBase {
        public Object getArtWorkIconByMediaMetaData(
                MediaMetadata metadata,
                String packageName,
                UserHandle user,
                Continuation<?> continuation) {
            return null;
        }
    }

    /** Mirrors C17 {@code OplusMediaDataManagerExImpl}: forwarding method plus $suspendImpl. */
    static class C17ManagerImpl extends C17ManagerBase {
        @Override
        public Object getArtWorkIconByMediaMetaData(
                MediaMetadata metadata,
                String packageName,
                UserHandle user,
                Continuation<?> continuation) {
            return getArtWorkIconByMediaMetaData$suspendImpl(
                    this, metadata, packageName, user, continuation);
        }

        public static Object getArtWorkIconByMediaMetaData$suspendImpl(
                C17ManagerImpl owner,
                MediaMetadata metadata,
                String packageName,
                UserHandle user,
                Continuation<?> continuation) {
            return null;
        }
    }

    /** A non-open suspend member keeps its state machine in the method itself. */
    static final class FinalSuspendManager {
        public final Object getArtWorkIconByMediaMetaData(
                MediaMetadata metadata,
                String packageName,
                UserHandle user,
                Continuation<?> continuation) {
            return null;
        }
    }

    static final class WrongShapes {
        Icon getArtWorkIconByMediaMetaData(String packageName, MediaMetadata metadata) {
            return null;
        }

        Icon getArtWorkIconByMediaMetaData(MediaMetadata metadata) {
            return null;
        }

        static Object getArtWorkIconByMediaMetaData$suspendImpl(
                WrongShapes owner,
                MediaMetadata metadata,
                String packageName,
                Object user,
                Continuation<?> continuation) {
            return null;
        }
    }

    private enum FakeSingleton {
        COROUTINE_SUSPENDED
    }

    private static final class FakeContinuation extends BaseContinuationImpl {
        FakeContinuation(Continuation<Object> completion) {
            super(completion);
        }

        @Override
        public CoroutineContext getContext() {
            return EmptyCoroutineContext.INSTANCE;
        }

        @Override
        protected Object invokeSuspend(Object result) {
            return result;
        }
    }
}
