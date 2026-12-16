package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import static org.junit.Assert.*;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.robolectric.RuntimeEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk = 34, manifest = Config.NONE)
public class ArtworkSectionRootTest {
    private final Context context = RuntimeEnvironment.getApplication();

    /** Factory-built 17.0.2 immersive section: root plus nested containers and album slots. */
    @Test public void picksTheContainerThatHoldsEveryOtherViewOfTheSection() {
        FrameLayout root = new FrameLayout(context);
        FrameLayout lyrics = new FrameLayout(context);
        FrameLayout album = new FrameLayout(context);
        ImageView current = new ImageView(context);
        ImageView next = new ImageView(context);
        root.addView(lyrics);
        root.addView(album);
        album.addView(current);
        album.addView(next);
        FactorySection section = new FactorySection();
        section.f = root;
        section.m = lyrics;
        section.o = album;
        section.k = current;
        section.l = next;
        assertSame(root, ArtworkSectionRoot.find(section));

        section.m = null; // the vendor's optional container may be absent
        assertSame(root, ArtworkSectionRoot.find(section));
    }

    @Test public void viewsOutsideOneTreeLeaveNoRoot() {
        FactorySection section = new FactorySection();
        section.f = new FrameLayout(context);
        section.k = new ImageView(context);
        assertNull(ArtworkSectionRoot.find(section));
        assertNull(ArtworkSectionRoot.find(new FactorySection()));
        assertNull(ArtworkSectionRoot.find(null));
    }

    @SuppressWarnings("unused")
    private static final class FactorySection {
        ViewGroup f;
        ViewGroup m;
        FrameLayout o;
        ImageView k;
        ImageView l;
        View unrelatedButNull;
        static ViewGroup shared;
        int notAView = 3;
    }
}
