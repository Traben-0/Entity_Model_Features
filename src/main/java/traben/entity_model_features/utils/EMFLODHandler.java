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
import traben.entity_texture_features.utils.ETFLruCache;

import java.util.UUID;

public abstract class EMFLODHandler {

    /** Frames on which an entity must fully re-animate because one of its models had a stale pose. */
    private static final ETFLruCache<UUID, Float> forcedUpdates = new ETFLruCache<>();

    /** Pass to {@link #canReuseCache(float)} when a model has no cached pose for the entity yet. */
    public static final float NO_CACHE = Float.NaN;

    public static void clear() {
        forcedUpdates.clear();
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

    public static float cacheFrame() {
        return EMFState.getFrameCounter();
    }

    /**
     * Whether a model may re-apply the pose it cached at {@code cachedFrame} instead of animating.
     * <p>
     * The update schedule is a pure function of the entity's UUID, the frame counter and its LOD factor, and is
     * computed at most once per render state. Every layer, submit and render pass of an entity in a frame therefore
     * agrees on it, without per-model timers or hardcoded layer lists.
     * <p>
     * A pose that is missing ({@link #NO_CACHE}, a layer's first appearance) or older than the entity's last update
     * (a layer or entity coming back into view, or a changed LOD factor moving the schedule) is stale. That model
     * animates now and the whole entity refreshes next frame, so its layers line up again.
     */
    public static boolean canReuseCache(float cachedFrame) {
        if (EMFState.isInGui || EMFState.isInShoulderMethod) return false;

        //skip for shadow pass, unless there is no pose to re-apply
        if(!Float.isNaN(cachedFrame)
                && ETF.IRIS_DETECTED
                && IrisShadowPassDetection.getInstance().inShadowPass()
                && EMF.config().getConfig().animationFrameSkipDuringIrisShadowPass
                //not client player in first person
                && !(emfEntity() instanceof Player player
                && player.isLocalPlayer()
                && Minecraft.getInstance().options.getCameraType().isFirstPerson())) {
            return true;
        }

        var state = emfState();
        if (EMF.config().getConfig().animationLODDistance == 0 || state == null) return false;

        // Just putting this here so that fresh animations counter rotations keep working, plus these tend to render from a distance anyway
        if (state.entityType() == UEntityTypes.BLAZE) return false;

        float now = EMFState.getFrameCounter();
        float lastUpdate = lastUpdateFrame(state, now);
        if (lastUpdate >= now) return false; // this is an update frame for the entity

        if (cachedFrame >= lastUpdate && cachedFrame <= now) return true;

        // Missing (NaN fails the check above) or stale pose: refresh every model of this entity next frame so its layers line up again.
        UUID id = state.uuid();
        if (id != null) forcedUpdates.put(id, now + 1);
        return false;
    }

    private static float lastUpdateFrame(@NotNull EMFEntityRenderState state, float now) {
        if (state.lodFrame() == now) return state.lodUpdateFrame();

        UUID id = state.uuid();
        float lastUpdate;
        if (id == null) {
            lastUpdate = now;
        } else {
            lastUpdate = scheduledUpdateFrame((int) now, getLODFactorOfEntity(state), id.hashCode());
            Float forced = forcedUpdates.get(id);
            if (forced != null && forced <= now && forced > lastUpdate) lastUpdate = forced;
        }
        state.setLod(now, lastUpdate);
        return lastUpdate;
    }

    /**
     * The most recent frame, at or before {@code now}, on which an entity animates: one frame in every
     * {@code factor + 1}. The phase spreads entities across frames so they don't all animate on the same one.
     */
    static int scheduledUpdateFrame(int now, int factor, int phaseSeed) {
        if (factor <= 0) return now;
        int period = factor + 1;
        int phase = Math.floorMod(phaseSeed, period);
        return now - Math.floorMod(now + phase, period);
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
