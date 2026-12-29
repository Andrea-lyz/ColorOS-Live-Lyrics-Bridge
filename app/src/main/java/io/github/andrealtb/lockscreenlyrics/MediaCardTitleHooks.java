package io.github.andrealtb.lockscreenlyrics;

import android.os.Handler;
import android.os.Looper;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.andrealtb.lockscreenlyrics.diagnostics.BridgeDebugArea;
import io.github.andrealtb.lockscreenlyrics.diagnostics.BridgeEvents;
import io.github.libxposed.api.XposedInterface;

/**
 * Lets the user keep lyrics out of the media card titles: Fluid Cloud, and lock screen together
 * with the notification shade. Hooks the SystemUI plugin's media card and its text switchers; {@link MediaCardTitles} decides the text. The hooks stay installed
 * with lyrics on, so changing the setting also updates the cards that are already open.
 */
final class MediaCardTitleHooks {
    private static final String HOOK_ID_MEDIA_CARD_TITLE = "oplus-media-card-title";

    private final KuWoSystemUiCompat.Host host;
    private final PluginHookGenerationManager pluginGeneration;
    private final AtomicBoolean failureLogged = new AtomicBoolean();
    private boolean fluidCloudLyric = true;
    private boolean notificationCardLyric = true;
    /** Cards of the current plugin generation; null while its targets are unresolved. */
    private volatile MediaCardTitles titles;

    MediaCardTitleHooks(KuWoSystemUiCompat.Host host, PluginHookGenerationManager pluginGeneration) {
        this.host = host;
        this.pluginGeneration = pluginGeneration;
    }

    void resetForPluginGeneration() {
        titles = null;
    }

    synchronized void install(
            ClassLoader pluginLoader, MediaCardTitleTargets targets, Throwable resolutionFailure) {
        if (titles != null) {
            return;
        }
        if (targets == null) {
            host.infoAlways(BridgeDebugArea.BOOTSTRAP, BridgeEvents.DETAIL,
                    "Media card title unresolved; it keeps the vendor text: " + resolutionFailure);
            return;
        }
        try {
            titles = new MediaCardTitles(targets, fluidCloudLyric, notificationCardLyric);
            pluginGeneration.rememberPluginHookHandle(pluginLoader, host.hook(targets.cardConstructor)
                    .setId(HOOK_ID_MEDIA_CARD_TITLE + "-card")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(this::onMediaCardCreated));
            pluginGeneration.rememberPluginHookHandle(pluginLoader, host.hook(targets.setText)
                    .setId(HOOK_ID_MEDIA_CARD_TITLE + "-text")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(this::onMediaCardText));
            host.infoAlways(BridgeDebugArea.BOOTSTRAP, BridgeEvents.HOOK_INSTALLED,
                    "Hooked media card title, card=" + targets.cardConstructor.getDeclaringClass().getName()
                            + ", text=" + targets.setText.getDeclaringClass().getName()
                            + "#" + targets.setText.getName()
                            + ", modelValues=" + targets.viewModelValues.size());
        } catch (Throwable t) {
            host.warn(LyricLogFormatter.Area.SYSTEM_UI, "media-card-title",
                    "Failed to hook media card title: " + t);
        }
    }

    /** Settings can be reloaded while a view draws, so open cards are updated from the main queue. */
    synchronized void setLyricEnabled(boolean fluidCloud, boolean notificationCard) {
        fluidCloudLyric = fluidCloud;
        notificationCardLyric = notificationCard;
        MediaCardTitles current = titles;
        if (current != null && current.setLyricEnabled(fluidCloud, notificationCard)) {
            postRewrite(current);
        }
    }

    private Object onMediaCardCreated(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        MediaCardTitles current = titles;
        if (current != null) {
            try {
                current.onCardCreated(
                        chain.getThisObject(), chain.getArg(current.targets.viewModelParameter));
                // The constructor may already have written texts, before the card was known.
                if (!current.staleTexts().isEmpty()) postRewrite(current);
            } catch (Throwable t) {
                logFailure("card", t);
            }
        }
        return result;
    }

    private Object onMediaCardText(XposedInterface.Chain chain) throws Throwable {
        MediaCardTitles current = titles;
        if (current == null) {
            return chain.proceed();
        }
        Object switcher = chain.getThisObject();
        Object[] rewrittenArgs = null;
        try {
            String vendorText = (String) chain.getArg(0);
            String shown = current.onVendorText(switcher, vendorText);
            if (shown != null && !shown.equals(vendorText)) {
                rewrittenArgs = chain.getArgs().toArray(new Object[0]);
                rewrittenArgs[0] = shown;
            }
        } catch (Throwable t) {
            logFailure("text", t);
        }
        Object result = HookProceed.once(chain, rewrittenArgs);
        try {
            MediaCardTitles.Rewrite title = current.staleTitleAfter(switcher);
            if (title != null) rewrite(current, title);
        } catch (Throwable t) {
            logFailure("title", t);
        }
        return result;
    }

    private void postRewrite(MediaCardTitles current) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (titles != current) return;
            try {
                for (MediaCardTitles.Rewrite text : current.staleTexts()) rewrite(current, text);
            } catch (Throwable t) {
                logFailure("rewrite", t);
            }
        });
    }

    /** Writes the vendor text again through the hooked setter, as the vendor's own update would. */
    private static void rewrite(MediaCardTitles current, MediaCardTitles.Rewrite text)
            throws ReflectiveOperationException {
        Method setText = current.targets.setText;
        if (setText.getParameterCount() == 1) {
            setText.invoke(text.switcher, text.vendorText);
        } else {
            setText.invoke(text.switcher, text.vendorText, false);
        }
    }

    private void logFailure(String stage, Throwable failure) {
        if (failureLogged.compareAndSet(false, true)) {
            host.warn(LyricLogFormatter.Area.SYSTEM_UI, "media-card-title",
                    "Media card title keeps the vendor text, stage=" + stage + ": " + failure);
        }
    }
}
