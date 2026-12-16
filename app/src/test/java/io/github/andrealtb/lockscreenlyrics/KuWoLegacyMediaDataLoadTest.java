package io.github.andrealtb.lockscreenlyrics;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.app.Notification;
import android.media.MediaMetadata;
import android.os.Process;
import android.service.notification.StatusBarNotification;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import io.github.andrealtb.lockscreenlyrics.players.kuwo.KuWoMediaIdentityPolicy;
import io.github.libxposed.api.XposedInterface;

/**
 * KuWo notifications can reach the C17 legacy media loader without an
 * {@code android.mediaSession.metadata} extra. The hook used to read title/artist from that null
 * metadata before checking it, so every such load threw inside SystemUI's media pipeline.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public final class KuWoLegacyMediaDataLoadTest {

    @Test
    public void kuWoNotificationWithoutSessionMetadataProceedsUnchanged() throws Throwable {
        Notification notification = new Notification();
        StatusBarNotification sbn = new StatusBarNotification(
                KuWoMediaIdentityPolicy.PLAYER_PACKAGE,
                KuWoMediaIdentityPolicy.PLAYER_PACKAGE,
                1,
                null,
                10123,
                0,
                0,
                notification,
                Process.myUserHandle(),
                0L);
        RecordingChain chain = new RecordingChain(new Object[] {"key", sbn});

        Object result = invokeLegacyMediaDataLoad(new LockscreenLyricsModule(), chain);

        assertSame(chain.result, result);
        assertEquals(1, chain.calls);
        assertSame(
                "the original notification must reach the vendor loader",
                sbn,
                chain.proceededArgs.get(1));
    }

    @Test
    public void textOfMissingMetadataIsEmpty() {
        assertEquals("", LockscreenLyricsModule.getText(null, MediaMetadata.METADATA_KEY_TITLE));
    }

    private static Object invokeLegacyMediaDataLoad(
            LockscreenLyricsModule module,
            XposedInterface.Chain chain) throws Throwable {
        Method method = LockscreenLyricsModule.class.getDeclaredMethod(
                "onLegacyMediaDataLoad", XposedInterface.Chain.class);
        method.setAccessible(true);
        try {
            return method.invoke(module, chain);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static final class RecordingChain implements XposedInterface.Chain {
        final Object result = new Object();
        final Object[] args;
        int calls;
        List<Object> proceededArgs;

        RecordingChain(Object[] args) {
            this.args = args;
        }

        @Override public Executable getExecutable() { return null; }
        @Override public Object getThisObject() { return null; }
        @Override public List<Object> getArgs() { return Arrays.asList(args); }
        @Override public Object getArg(int index) { return args[index]; }
        @Override public Object proceed() { return proceed(args); }
        @Override public Object proceed(Object[] proceedArgs) {
            calls++;
            proceededArgs = Arrays.asList(proceedArgs);
            return result;
        }
        @Override public Object proceedWith(Object thisObject) { return proceed(); }
        @Override public Object proceedWith(Object thisObject, Object[] proceedArgs) {
            return proceed(proceedArgs);
        }
    }
}
