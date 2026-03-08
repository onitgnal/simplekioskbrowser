package com.example.kioskvandroid14;

import android.os.Build;
import android.webkit.WebView;

import java.lang.reflect.Method;

final class Compat {
    private Compat() {
    }

    static void callBoolean(Object target, String methodName, boolean value) {
        invoke(target, methodName, new Class[]{Boolean.TYPE}, new Object[]{Boolean.valueOf(value)});
    }

    static void callString(Object target, String methodName, String value) {
        invoke(target, methodName, new Class[]{String.class}, new Object[]{value});
    }

    static void callInt(Object target, String methodName, int value) {
        invoke(target, methodName, new Class[]{Integer.TYPE}, new Object[]{Integer.valueOf(value)});
    }

    static void callNoArgs(Object target, String methodName) {
        invoke(target, methodName, new Class[0], new Object[0]);
    }

    static String getString(Object target, String methodName) {
        Object result = invoke(target, methodName, new Class[0], new Object[0]);
        if (result == null) {
            return null;
        }
        return String.valueOf(result);
    }

    static int getSdkInt() {
        try {
            return Integer.parseInt(Build.VERSION.SDK);
        } catch (Exception ignored) {
            return 1;
        }
    }

    static void setDefaultLayerIfSupported(Object target) {
        invokeWithClasses(target, "setLayerType", new String[]{"int", "android.graphics.Paint"}, new Object[]{Integer.valueOf(0), null});
    }

    static void enableWebContentsDebuggingIfSupported(boolean enabled) {
        try {
            Method method = WebView.class.getMethod("setWebContentsDebuggingEnabled", Boolean.TYPE);
            method.invoke(null, Boolean.valueOf(enabled));
        } catch (Exception ignored) {
        }
    }

    private static Object invoke(Object target, String methodName, Class[] signature, Object[] args) {
        if (target == null) {
            return null;
        }

        try {
            Method method = target.getClass().getMethod(methodName, signature);
            return method.invoke(target, args);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Object invokeWithClasses(Object target, String methodName, String[] signatureNames, Object[] args) {
        if (target == null) {
            return null;
        }

        try {
            Class[] signature = new Class[signatureNames.length];
            for (int i = 0; i < signatureNames.length; i++) {
                if ("int".equals(signatureNames[i])) {
                    signature[i] = Integer.TYPE;
                } else if ("boolean".equals(signatureNames[i])) {
                    signature[i] = Boolean.TYPE;
                } else {
                    signature[i] = Class.forName(signatureNames[i]);
                }
            }

            Method method = target.getClass().getMethod(methodName, signature);
            return method.invoke(target, args);
        } catch (Exception ignored) {
            return null;
        }
    }
}
