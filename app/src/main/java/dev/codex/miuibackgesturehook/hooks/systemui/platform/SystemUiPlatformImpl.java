package dev.codex.miuibackgesturehook.hooks.systemui.platform;

import android.animation.Animator;
import android.annotation.SuppressLint;
import android.content.Context;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

@SuppressLint("PrivateApi")
public abstract class SystemUiPlatformImpl {
    public abstract String name();

    public abstract Class<?> backAnimationParameterClass(ClassLoader classLoader) throws Exception;

    public abstract boolean isNavigationOverlayExcluded(Object edgeBackGestureHandler,
                                                 int x, int y) throws Exception;

    public abstract Object findNativeEdgeBackPlugin(Object edgeBackGestureHandler) throws Exception;

    public abstract Object ensureNativeEdgeBackPlugin(Object edgeBackGestureHandler,
                                               Context context) throws Exception;

    public abstract void prepareNativeBackPanel(Object edgeBackGestureHandler,
                                         Object plugin) throws Exception;

    public abstract void updateDisplaySize(Object edgeBackGestureHandler,
                                    Object plugin) throws Exception;

    public abstract boolean canCreateNavBarOrTaskBar(Object controller, int displayId)
            throws Exception;

    public boolean requiresStableGestureInsetsOverrideTypes() {
        return false;
    }

    public int backAnimationBackgroundEnsureParameterCount() {
        return 6;
    }

    public String defaultTransitionAnimatorsFieldName() {
        return "mAnimations";
    }

    public String defaultTransitionOpenCaptureHookId() {
        return "systemui_default_transition_start";
    }

    public boolean captureOpenFromTransitionsOwner() {
        return false;
    }

    public Animator unwrapDefaultTransitionAnimator(Object entry) throws Exception {
        return entry instanceof Animator ? (Animator) entry : null;
    }

    public Method brokenBackAnimationStatusBarResetMethod(ClassLoader classLoader)
            throws Exception {
        return null;
    }

    public Method backEventGuardMethod(ClassLoader classLoader) throws Exception {
        Class<?> controllerClass = Class.forName(
                "com.android.wm.shell.back.BackAnimationController",
                false, classLoader);
        Method method = controllerClass.getDeclaredMethod(
                "sendBackEvent", int.class);
        method.setAccessible(true);
        return method;
    }

    public void injectLegacyBackKey(Object controller, int displayId) throws Exception {
        invokeCompatible(controller, "sendBackEvent", Integer.valueOf(0));
        invokeCompatible(controller, "sendBackEvent", Integer.valueOf(1));
    }

    public String systemUiInputArbiterStateAction(String defaultAction) {
        return defaultAction;
    }

    public boolean nativeLauncherOwnsContextualSearchLongPress() {
        return false;
    }

    public void destroy() {
    }

    static Object readField(Object target, String name) throws Exception {
        Field field = findField(target.getClass(), name);
        return field.get(target);
    }

    static void writeField(Object target, String name, Object value) throws Exception {
        Field field = findField(target.getClass(), name);
        field.set(target, value);
    }

    static Field findField(Class<?> type, String name) throws Exception {
        Class<?> current = type;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    static Object invokeCompatible(Object target, String name, Object... args) throws Exception {
        return resolveCompatible(target.getClass(), name, args).invoke(target, args);
    }

    /** One entry per call site. Keep the original overload search on every type change. */
    static final class SingleArgumentCall {
        private final String name;
        private volatile Binding last;

        private static final class Binding {
            final Class<?> receiver;
            final Class<?> argument;
            final Method method;

            Binding(Class<?> receiver, Class<?> argument, Method method) {
                this.receiver = receiver;
                this.argument = argument;
                this.method = method;
            }
        }

        SingleArgumentCall(String name) {
            this.name = name;
        }

        Object invoke(Object target, Object argument) throws Exception {
            Class<?> receiver = target.getClass();
            Class<?> type = argument == null ? null : argument.getClass();
            Binding entry = last;
            if (entry == null || entry.receiver != receiver || entry.argument != type) {
                entry = new Binding(receiver, type, resolveCompatible(receiver, name, new Object[]{argument}));
                last = entry;
            }
            return entry.method.invoke(target, argument);
        }
    }

    private static Method resolveCompatible(Class<?> receiver, String name, Object[] args) throws Exception {
        Class<?> current = receiver;
        while (current != null) {
            for (Method method : current.getDeclaredMethods()) {
                if (!method.getName().equals(name)
                        || method.getParameterTypes().length != args.length) {
                    continue;
                }
                Class<?>[] parameters = method.getParameterTypes();
                boolean compatible = true;
                for (int i = 0; i < parameters.length; i++) {
                    if (args[i] != null && !box(parameters[i]).isInstance(args[i])) {
                        compatible = false;
                        break;
                    }
                }
                if (!compatible) {
                    continue;
                }
                method.setAccessible(true);
                return method;
            }
            current = current.getSuperclass();
        }
        throw new NoSuchMethodException(receiver.getName() + "." + name);
    }

    private static Class<?> box(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == boolean.class) return Boolean.class;
        if (type == byte.class) return Byte.class;
        if (type == char.class) return Character.class;
        if (type == short.class) return Short.class;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        return Void.class;
    }
}
