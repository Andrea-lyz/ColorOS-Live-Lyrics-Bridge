package io.github.andrealtb.lockscreenlyrics.systemui.artwork;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * The container a section was built in, for sections that no longer receive it as a
 * constructor argument (SystemUIPlugin 17.000.002 on ColorOS 17.0.2 builds the immersive section
 * in a factory and assigns its fields). The root is the one view held by the section that
 * contains every other view the section holds; obfuscated field names are never consulted.
 */
final class ArtworkSectionRoot {
    private static final int FIELD_BUDGET = 96;

    private ArtworkSectionRoot() {}

    /** The unique ancestor-or-self of all held views, or null when there is none or several. */
    static ViewGroup find(Object section) {
        if (section == null) return null;
        Field[] fields = section.getClass().getDeclaredFields();
        if (fields.length > FIELD_BUDGET) return null;
        List<View> views = new ArrayList<>();
        try {
            for (Field field : fields) {
                if (Modifier.isStatic(field.getModifiers()) || !View.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                Object value = field.get(section);
                if (value instanceof View view && !containsIdentity(views, view)) views.add(view);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
        ViewGroup root = null;
        for (View candidate : views) {
            if (!(candidate instanceof ViewGroup group)) continue;
            boolean containsAll = true;
            for (View view : views) {
                if (!isAncestorOrSelf(group, view)) {
                    containsAll = false;
                    break;
                }
            }
            if (!containsAll) continue;
            if (root != null) return null;
            root = group;
        }
        return root;
    }

    private static boolean isAncestorOrSelf(ViewGroup ancestor, View view) {
        if (view == ancestor) return true;
        ViewParent parent = view.getParent();
        for (int depth = 0; parent != null && depth < 64; depth++) {
            if (parent == ancestor) return true;
            parent = parent.getParent();
        }
        return false;
    }

    private static boolean containsIdentity(List<View> views, View target) {
        for (View view : views) if (view == target) return true;
        return false;
    }
}
