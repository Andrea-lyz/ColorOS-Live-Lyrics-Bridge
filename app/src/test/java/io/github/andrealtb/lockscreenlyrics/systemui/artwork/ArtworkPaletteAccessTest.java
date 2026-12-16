package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkPaletteAccessTest {
    @Test public void readsPrimary80FromTheSameSnapshotAndNeverKeepsOldAlbumColor() throws Exception {
        var access = new ArtworkPaletteAccess(Info.class);
        assertEquals(Integer.valueOf(0xFF123456), access.read(info(0xFF123456)));
        assertEquals(Integer.valueOf(0xFFABCDEF), access.read(info(0xFFABCDEF)));
        assertNull(access.read(new Info(null)));
        assertNull(access.read(null));
        assertNull(access.read(info(0)));
    }

    @Test public void changedMediaInfoShapeDisablesOnlyThisCapability() {
        assertThrows(NoSuchFieldException.class, () -> new ArtworkPaletteAccess(Object.class));
    }

    /** ColorOS 17.0.2 (SystemUIPlugin 17.000.002) turned the processed color slot into a var. */
    @Test public void acceptsAMutableColorSlotOnlyWhenItIsTheOneFieldOfItsType() throws Exception {
        var access = new ArtworkPaletteAccess(VarInfo.class);
        Colors colors = new Colors(0xFF102030, 2, 3, 4, 5, 6, 7);
        assertEquals(Integer.valueOf(0xFF102030),
                access.read(new VarInfo(new VarArt(new VarIcon(new VarProcessed(colors))))));
        assertThrows(NoSuchFieldException.class, () -> new ArtworkPaletteAccess(TwinInfo.class));
    }

    private static Info info(int color) { return new Info(new Art(new Icon(new Processed(new Colors(color, 2, 3, 4, 5, 6, 7))))); }
    public static final class Info { final Art d; Info(Art value) { d = value; } }
    public static final class Art { final Icon a; Art(Icon value) { a = value; } }
    public static final class Icon { final Processed e; Icon(Processed value) { e = value; } }
    public static final class Processed { final Colors b; Processed(Colors value) { b = value; } }
    public static final class VarInfo { final VarArt d; VarInfo(VarArt value) { d = value; } }
    public static final class VarArt { final VarIcon a; VarArt(VarIcon value) { a = value; } }
    public static final class VarIcon { final VarProcessed e; VarIcon(VarProcessed value) { e = value; } }
    public static final class VarProcessed { Colors b; VarProcessed(Colors value) { b = value; } }
    public static final class TwinInfo { final TwinArt d; TwinInfo(TwinArt value) { d = value; } }
    public static final class TwinArt { final TwinIcon a; TwinArt(TwinIcon value) { a = value; } }
    public static final class TwinIcon { final TwinProcessed e; TwinIcon(TwinProcessed value) { e = value; } }
    public static final class TwinProcessed { Colors b; Colors c; }
    public static final class Colors {
        final int a;
        final int b;
        public Colors(int primary80, int primary60, int c, int d, int e, int f, int g) { a = primary80; b = primary60; }
        @Override public String toString() { return "ArtColors(primary80=" + a + ", primary60=" + b + ", rest=...)"; }
    }
}
