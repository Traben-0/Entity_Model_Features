package traben.entity_model_features.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.EMF;
import traben.entity_model_features.mod_compat.IrisShadowPassDetection;
import traben.entity_model_features.models.animation.state.EMFEntityRenderState;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_texture_features.ETF;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public abstract class EMFLODHandler {

    private static final Map<String, Integer> lodEntityTimers = new ConcurrentHashMap<>();
    private static volatile LivingLod livingLod = new LivingLod();

    public static void clearLodTimers() {
        // A reload can be requested off-thread. Only the renderer touches the maps.
        livingLod = new LivingLod();
        setNullLodFrameSkipping();
    }

    private static ThreadLocal<Boolean> lodFrameSkipping = ThreadLocal.withInitial(() -> null);
    public static void setNullLodFrameSkipping() {
        lodFrameSkipping.remove();
    }

    @Deprecated // In 26.1+
    public static double lastFOV = 70;


    private static int getLODFactorOfEntity(@NotNull EMFEntityRenderState state) {
        //if (lodFactor != -1) return lodFactor;

        if (EMF.config().getConfig().animationLODDistance == 0) return 0;

        //no factor when using spyglass or player is null
        if (Minecraft.getInstance().player == null || Minecraft.getInstance().player.isScoping()) {
            return 0;
        }

        int distance = distanceOfEntityFrom(Minecraft.getInstance().player.blockPosition(), state);
        if (distance < 1) return 0;

        int factor = distance / EMF.config().getConfig().animationLODDistance;
        //reduce factor when using zoom mods or lower fov
        int factorByFOV = (int) (factor *

                //#if MC >= 26.2
                //$$ Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState.hudFov
                //#elseif MC >= 26.1
                //$$ Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.hudFov
                //#else
                lastFOV
                //#endif
                / 70);

        int lodFactor;
        //factor in low fps detail retention
        if (EMF.config().getConfig().retainDetailOnLowFps && Minecraft.getInstance().getFps() < 59) { // count often drops to 59 while capped at 60 :/
            float fpsPercentageOf60 = Minecraft.getInstance().getFps() / 60f;
            //reduce factor by the percentage of fps below 60 to recover some level of detail
            lodFactor = (int) (factorByFOV * fpsPercentageOf60);
        } else {
            lodFactor = factorByFOV;
        }

        if (EMF.config().getConfig().retainDetailOnLargerMobs && state.emfEntity() instanceof Entity entity) {
            var entitySize = Math.max(entity.getBbWidth(), entity.getBbHeight());
            if (entitySize > 2) {
                lodFactor = (int) (lodFactor / (entitySize / 2));
            }
        }

        return lodFactor;
    }

    public static boolean isLODSkippingThisFrame(String modelId) {
        if (EMFState.isInGui || EMFState.isInShoulderMethod) return false;
        // read the field once, it can be nulled by setNullLodFrameSkipping() from another thread (#615)
        Boolean cached = lodFrameSkipping.get();
        if (cached != null) return cached;

        //skip for shadow pass
        boolean shadowPass = ETF.IRIS_DETECTED && IrisShadowPassDetection.getInstance().inShadowPass();
        if (shadowPass
                && EMF.config().getConfig().animationFrameSkipDuringIrisShadowPass
                //not client player in first person
                && !(emfEntity() instanceof Player player
                && player.isLocalPlayer()
                && Minecraft.getInstance().options.getCameraType().isFirstPerson())) {
            return true;
        }

        var state = emfState();
        if (EMF.config().getConfig().animationLODDistance == 0 || state == null) return false;


        var type = state.entityType();
        if (type == UEntityTypes.VILLAGER || type == UEntityTypes.HORSE) return false;

        // Just putting this here so that fresh animations counter rotation keep working, plus these tend to render from a distance anyway
        if (type == UEntityTypes.BLAZE) return false;

        // The shadow fast path above does not consume an animation tick. If Iris
        // does animate shadows, both passes see the same GameRenderer frame.
        // Keep player/hand and non-living render contexts on their old timers.
        int layers = livingLayers(state);
        if (layers >= 0) {
            boolean skipping = livingLod.skip(state.uuid(), EMFState.getFrameCounter(),
                    layers, () -> getLODFactorOfEntity(state));
            lodFrameSkipping.set(skipping);
            return skipping;
        }

        String lodKey = state.uuid() + modelId;

        int lodTimer = lodEntityTimers.getOrDefault(lodKey, 0);
        int lodResult;
        //check lod
        if (lodTimer < 1) {
            lodResult = getLODFactorOfEntity(state);
        } else {
            lodResult = lodTimer - 1;
        }
        lodEntityTimers.put(lodKey, lodResult);
        boolean skipping = lodResult > 0;
        //intellij requires it for certain versions :/
        //noinspection RedundantCast
        lodFrameSkipping.set((Boolean) skipping);
        return skipping;
    }

    private static int livingLayers(EMFEntityRenderState state) {
        if (state.isPlayer() || state.isBlockEntity() || state.isManualPlayerState()) return -1;
        //#if MC >= 12102
        if (!(state.vanillaState() instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState living))
            return -1;
        int layers = living.isBaby ? 1 : 0;
        if (living instanceof net.minecraft.client.renderer.entity.state.SheepRenderState sheep) {
            if (sheep.isSheared) layers |= 2;
            //#if MC >= 12109
            if (sheep.isJebSheep || sheep.woolColor != net.minecraft.world.item.DyeColor.WHITE) layers |= 4;
            //#elseif MC >= 12105
            //$$ if (sheep.isJebSheep() || sheep.woolColor != net.minecraft.world.item.DyeColor.WHITE) layers |= 4;
            //#endif
        } else if (living instanceof net.minecraft.client.renderer.entity.state.WolfRenderState wolf) {
            if (wolf.collarColor != null) layers |= 2;
            if (wolf.bodyArmorItem != null && !wolf.bodyArmorItem.isEmpty()) layers |= 4;
        } else if (living instanceof net.minecraft.client.renderer.entity.state.CatRenderState cat) {
            if (cat.collarColor != null) layers |= 2;
        } else if (living instanceof net.minecraft.client.renderer.entity.state.PigRenderState pig) {
            //#if MC >= 12105
            if (pig.saddle != null && !pig.saddle.isEmpty()) layers |= 2;
            //#else
            //$$ if (pig.isSaddled) layers |= 2;
            //#endif
        }
        return layers;
        //#else
        //$$ if (!(state.emfEntity() instanceof net.minecraft.world.entity.LivingEntity living)) return -1;
        //$$ int layers = living.isBaby() ? 1 : 0;
        //$$ if (living instanceof net.minecraft.world.entity.animal.Sheep sheep) {
        //$$     if (sheep.isSheared()) layers |= 2;
        //$$ } else if (living instanceof net.minecraft.world.entity.animal.Wolf wolf) {
        //$$     if (wolf.isTame()) layers |= 2;
        //#if MC >= 12100
        //$$     if (wolf.isWearingBodyArmor()) layers |= 4;
        //#endif
        //$$ } else if (living instanceof net.minecraft.world.entity.animal.Cat cat) {
        //$$     if (cat.isTame()) layers |= 2;
        //$$ } else if (living instanceof net.minecraft.world.entity.animal.Pig pig) {
        //$$     if (pig.isSaddled()) layers |= 2;
        //$$ }
        //$$ return layers;
        //#endif
    }

    private static int distanceOfEntityFrom(BlockPos pos, @NotNull EMFEntityRenderState state) {
        var blockPos = state.blockPos();
        float f = (float) (blockPos.getX() - pos.getX());
        float g = (float) (blockPos.getY() - pos.getY());
        float h = (float) (blockPos.getZ() - pos.getZ());
        return (int) Mth.sqrt(f * f + g * g + h * h);
    }

    private static @Nullable EMFEntityRenderState emfState() { return EMFState.state(); }
    private static @Nullable EMFEntity emfEntity() {
        var state = emfState();
        return state == null ? null : state.emfEntity();
    }

}
