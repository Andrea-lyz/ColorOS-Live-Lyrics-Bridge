package io.github.andrealtb.lockscreenlyrics;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The SystemUI plugin's media card (its log tag is {@code MediaPlayerSection}): the title and
 * content text switchers it writes, and the view model it reads them from.
 *
 * <p>The card class and the UI config class are found by their log / toString text; everything
 * else is matched by shape, because names and field order differ in every build. Checked on the
 * ColorOS 16 and realme UI 7 plugin (16.001.002) and on the ColorOS 17.0.0, 17.0.1 and 17.0.2
 * plugin (17.000.002).</p>
 */
final class MediaCardTitleTargets {
    static final String[] SECTION_ANCHORS = {"dispose() isNotificationCard="};
    static final String[] UI_CONFIG_ANCHORS = {
            "UIConfig(needDisplayStroke=", ", isNotificationCard="};
    /** Song, artist and UI config: the view model has about fifty such properties. */
    private static final int MIN_VIEW_MODEL_VALUES = 3;

    /** A view-model property read through the {@code getValue()} of its flow type. */
    static final class Value {
        final Field field;
        private final Method getter;

        Value(Field field, Method getter) {
            this.field = field;
            this.getter = getter;
        }

        Object read(Object viewModel) throws ReflectiveOperationException {
            Object flow = field.get(viewModel);
            return flow == null ? null : getter.invoke(flow);
        }
    }

    final Constructor<?> cardConstructor;
    /** Index of the view model in {@link #cardConstructor}'s parameters. */
    final int viewModelParameter;
    /** The card's two switchers, in no particular order; {@link #switcherTag} tells them apart. */
    final List<Field> switcherFields;
    /** {@code title} or {@code content}, with a suffix on ColorOS 17. */
    final Field switcherTag;
    /** {@code void (String)} on ColorOS 16, {@code void (String, boolean immediate)} on 17. */
    final Method setText;
    final List<Value> viewModelValues;
    final Class<?> uiConfigClass;

    private MediaCardTitleTargets(
            Constructor<?> cardConstructor,
            int viewModelParameter,
            List<Field> switcherFields,
            Field switcherTag,
            Method setText,
            List<Value> viewModelValues,
            Class<?> uiConfigClass) {
        this.cardConstructor = cardConstructor;
        this.viewModelParameter = viewModelParameter;
        this.switcherFields = switcherFields;
        this.switcherTag = switcherTag;
        this.setText = setText;
        this.viewModelValues = viewModelValues;
        this.uiConfigClass = uiConfigClass;
    }

    static MediaCardTitleTargets bind(Class<?> cardClass, Class<?> uiConfigClass) {
        Constructor<?>[] constructors = cardClass.getDeclaredConstructors();
        if (constructors.length != 1) {
            throw new IllegalStateException(
                    "Expected one media card constructor, found " + constructors.length);
        }
        Constructor<?> constructor = constructors[0];
        constructor.setAccessible(true);

        List<Field> switcherFields = new ArrayList<>();
        for (Field field : cardClass.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && isTextSwitcher(field.getType(), cardClass)) {
                field.setAccessible(true);
                switcherFields.add(field);
            }
        }
        if (switcherFields.size() != 2
                || switcherFields.get(0).getType() != switcherFields.get(1).getType()) {
            throw new IllegalStateException(
                    "Expected two media card text switchers, found " + switcherFields.size());
        }
        Class<?> switcherClass = switcherFields.get(0).getType();

        int viewModelParameter = -1;
        List<Value> viewModelValues = Collections.emptyList();
        Class<?>[] parameters = constructor.getParameterTypes();
        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].getClassLoader() != cardClass.getClassLoader()) continue;
            List<Value> values = values(parameters[i]);
            if (values.size() > viewModelValues.size()) {
                viewModelParameter = i;
                viewModelValues = values;
            }
        }
        if (viewModelValues.size() < MIN_VIEW_MODEL_VALUES) {
            throw new IllegalStateException(
                    "Missing media card view model, best values=" + viewModelValues.size());
        }
        return new MediaCardTitleTargets(
                constructor,
                viewModelParameter,
                switcherFields,
                requireTag(switcherClass),
                requireSetText(switcherClass),
                viewModelValues,
                uiConfigClass);
    }

    /** Two LiveAlertTextViews that trade places plus a tag, in either parameter order. */
    private static boolean isTextSwitcher(Class<?> type, Class<?> cardClass) {
        if (type.isPrimitive() || type.getClassLoader() != cardClass.getClassLoader()) return false;
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            int textViews = 0;
            int tags = 0;
            for (Class<?> parameter : constructor.getParameterTypes()) {
                if ("LiveAlertTextView".equals(parameter.getSimpleName())) textViews++;
                if (parameter == String.class) tags++;
            }
            if (constructor.getParameterCount() == 3 && textViews == 2 && tags == 1) return true;
        }
        return false;
    }

    /** The only final String; the switcher's other String is its pending text. */
    private static Field requireTag(Class<?> switcherClass) {
        Field match = null;
        for (Field field : switcherClass.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) || !Modifier.isFinal(modifiers)
                    || field.getType() != String.class) {
                continue;
            }
            if (match != null) throw new IllegalStateException("Ambiguous text switcher tag");
            match = field;
        }
        if (match == null) throw new IllegalStateException("Missing text switcher tag");
        match.setAccessible(true);
        return match;
    }

    private static Method requireSetText(Class<?> switcherClass) {
        Method match = null;
        for (Method method : switcherClass.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers())
                    || method.getReturnType() != void.class
                    || types.length < 1 || types.length > 2
                    || types[0] != String.class
                    || types.length == 2 && types[1] != boolean.class) {
                continue;
            }
            if (match != null) throw new IllegalStateException("Ambiguous text switcher setter");
            match = method;
        }
        if (match == null) throw new IllegalStateException("Missing text switcher setter");
        match.setAccessible(true);
        return match;
    }

    private static List<Value> values(Class<?> owner) {
        List<Value> values = new ArrayList<>();
        Map<Class<?>, Method> getters = new HashMap<>();
        for (Field field : owner.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            Method getter = getters.computeIfAbsent(field.getType(), MediaCardTitleTargets::getter);
            if (getter == null) continue;
            field.setAccessible(true);
            values.add(new Value(field, getter));
        }
        return values;
    }

    private static Method getter(Class<?> flowType) {
        try {
            Method getter = flowType.getMethod("getValue");
            if (getter.getReturnType() != Object.class) return null;
            getter.setAccessible(true);
            return getter;
        } catch (NoSuchMethodException notAFlow) {
            return null;
        }
    }
}
