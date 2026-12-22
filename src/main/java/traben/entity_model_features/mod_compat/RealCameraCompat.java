package traben.entity_model_features.mod_compat;

import traben.entity_model_features.EMFManager;
import traben.entity_model_features.models.animation.state.EMFEntityRenderState;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_texture_features.ETF;
import traben.entity_texture_features.features.state.ETFState;

import java.lang.reflect.Method;
import java.util.function.Consumer;

public class RealCameraCompat {
    // RealCamera builds its own vertex catcher, skips the normal entity render flow, and manually
    // submits the player via EntityRenderDispatcher.submit()
    private static final Consumer<Boolean> RENDER_STAGE_HOOK = rendering -> {
        if (rendering) {
            EMFManager.getInstance().entityRenderCount++;
            var state = EMFEntityRenderState.manualPlayerState();
            if (state != null) ETFState.mount(state);
        } else {
            var state = EMFState.state();
            if (state != null && state.isManualPlayerState()) ETFState.unMount();
        }
    };

    public static void init() {
        if (!ETF.isThisModLoaded("realcamera")) return;
        try {
            Class<?> api = Class.forName("com.xtracr.realcamera.api.RealCameraAPI");
            register(api, "registerRenderInComputeHook");
            register(api, "registerRenderInCameraEntityHook");
        } catch (Throwable ignored) {
            // RealCamera is present but does not expose these hooks yet
        }
    }

    private static void register(Class<?> api, String name) {
        try {
            Method method = api.getMethod(name, Consumer.class);
            method.invoke(null, RENDER_STAGE_HOOK);
        } catch (Throwable ignored) {
        }
    }
}
