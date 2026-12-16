package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.*;

public class ArtworkCardEffectAccessTest {
    /** ColorOS 17.0.2 RotatableImageView holds the spring next to other obfuscated helpers. */
    @Test public void springIsTheFieldThatExtendsTheRunningFlagOwner() throws Exception {
        Field running = SpringBase.class.getDeclaredField("running");
        assertEquals(Image.class.getDeclaredField("p"), ArtworkCardEffectAccess.c17Spring(Image.class, running));
    }

    @Test public void twoSpringsOrNoBoundFlagLeaveTheCapabilityOff() throws Exception {
        Field running = SpringBase.class.getDeclaredField("running");
        assertThrows(NoSuchFieldException.class, () -> ArtworkCardEffectAccess.c17Spring(TwinSprings.class, running));
        assertThrows(NoSuchFieldException.class, () -> ArtworkCardEffectAccess.c17Spring(Image.class, null));
    }

    static class SpringBase { boolean running; }
    static final class Spring extends SpringBase { }
    interface Listener { }
    static final class Other { }
    static final class Image {
        static Spring shared;
        Spring p;
        Listener u;
        Other v;
    }
    static final class TwinSprings { Spring p; Spring q; }
}
