package com.bluup.manifestation.client.render;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Method;

public final class IrisCompat {
    private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded("iris");

    private static Object api;
    private static Method shaderPackInUse;
    private static Method renderingShadowPass;
    private static boolean lookupDone;
    private static boolean finalPassHookSeen;

    private IrisCompat() {
    }

    public static boolean isShaderPackActive() {
        return INSTALLED && call(shaderPackInUse());
    }

    public static boolean isRenderingShadowPass() {
        return INSTALLED && call(renderingShadowPass());
    }

    public static boolean finalPassHookActive() {
        return finalPassHookSeen;
    }

    public static void onFinalPassComplete() {
        finalPassHookSeen = true;
        CorridorPortalShader.flushDeferred();
        com.bluup.manifestation.client.menu.projection.ProjectionCanvas.flushDeferred();
    }

    private static Method shaderPackInUse() {
        lookup();
        return shaderPackInUse;
    }

    private static Method renderingShadowPass() {
        lookup();
        return renderingShadowPass;
    }

    private static void lookup() {
        if (lookupDone) {
            return;
        }
        lookupDone = true;
        try {
            Class<?> type = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            api = type.getMethod("getInstance").invoke(null);
            shaderPackInUse = type.getMethod("isShaderPackInUse");
            renderingShadowPass = type.getMethod("isRenderingShadowPass");
        } catch (Throwable ignored) {
            api = null;
            shaderPackInUse = null;
            renderingShadowPass = null;
        }
    }

    private static boolean call(Method method) {
        if (api == null || method == null) {
            return false;
        }
        try {
            return (Boolean) method.invoke(api);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
