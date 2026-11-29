package traben.entity_model_features.mixin.mixins.rendering;

//#if MC >= 12109
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.CopperChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import traben.entity_model_features.EMF;
import traben.entity_model_features.EMFManager;
import traben.entity_model_features.utils.EMFUtils;
import traben.entity_model_features.utils.IEMFCopperChestState;

//#if MC >= 26.1
//$$ import net.minecraft.client.renderer.MultiblockChestResources;
//#else
import net.minecraft.client.model.geom.ModelLayers;
//#endif

//#if MC >= 1.21.11
//$$ import net.minecraft.client.model.object.chest.ChestModel;
//#else
import net.minecraft.client.model.ChestModel;
//#endif

/**
 * Copper chests share both the {@code chest} block entity type and the regular {@link ChestRenderer} instance,
 * so EMF can't tell them apart when the renderer bakes its models.
 * <p>
 * This bakes an extra set of chest models while marked as {@code copper_chest} and swaps them in when submitting a
 * copper chest, allowing {@code copper_chest.jem}, {@code copper_chest_left.jem}, etc. which fall back to the
 * regular chest models when absent.
 */
@Mixin(ChestRenderer.class)
public class MixinChestRenderer {

    //#if MC >= 26.1
    //$$ @Unique private MultiblockChestResources<ChestModel> emf$copperModels = null;
    //#else
    @Unique private ChestModel emf$copperSingle = null;
    @Unique private ChestModel emf$copperLeft = null;
    @Unique private ChestModel emf$copperRight = null;
    //#endif

    @Inject(method = "<init>", at = @At(value = "TAIL"))
    private void emf$bakeCopperModels(final BlockEntityRendererProvider.Context context, final CallbackInfo ci) {
        if (EMF.testForForgeLoadingError()) return;

        // only the regular chest block entity renderer can render copper chests
        var specified = EMFManager.getInstance().currentSpecifiedModelLoading;
        if (!"chest".equals(specified.get())) return;

        try {
            specified.set("copper_chest");
            //#if MC >= 26.1
            //$$ emf$copperModels = ChestRenderer.LAYERS.map(layer -> new ChestModel(context.bakeLayer(layer)));
            //#else
            emf$copperSingle = new ChestModel(context.bakeLayer(ModelLayers.CHEST));
            emf$copperLeft = new ChestModel(context.bakeLayer(ModelLayers.DOUBLE_CHEST_LEFT));
            emf$copperRight = new ChestModel(context.bakeLayer(ModelLayers.DOUBLE_CHEST_RIGHT));
            //#endif
        } catch (Exception e) {
            EMFUtils.logWarn("Failed to create copper chest models, copper chests will use the regular chest models: " + e);
            //#if MC >= 26.1
            //$$ emf$copperModels = null;
            //#else
            emf$copperSingle = null;
            emf$copperLeft = null;
            emf$copperRight = null;
            //#endif
        } finally {
            specified.set("chest");
        }
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/renderer/blockentity/state/ChestRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
            at = @At(value = "TAIL"))
    private void emf$markCopper(final BlockEntity blockEntity, final ChestRenderState state, final float f, final Vec3 vec3, final ModelFeatureRenderer.CrumblingOverlay crumblingOverlay, final CallbackInfo ci) {
        ((IEMFCopperChestState) state).emf$setCopperChest(blockEntity.getLevel() != null && blockEntity.getBlockState().getBlock() instanceof CopperChestBlock);
    }

    @Unique
    private static boolean emf$isCopper(final ChestRenderState state) {
        return state instanceof IEMFCopperChestState copper && copper.emf$isCopperChest();
    }

    //#if MC >= 26.1
    //$$ @Unique private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/blockentity/state/ChestRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";
    //#else
    @Unique private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/blockentity/state/ChestRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V";
    //#endif

    //#if MC >= 26.1
    //$$ @ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
    //$$         target = "Lnet/minecraft/client/renderer/blockentity/ChestRenderer;models:Lnet/minecraft/client/renderer/MultiblockChestResources;"))
    //$$ private MultiblockChestResources<ChestModel> emf$swapCopperModels(final MultiblockChestResources<ChestModel> original, @Local(argsOnly = true) final ChestRenderState state) {
    //$$     if (emf$copperModels != null && emf$isCopper(state)) return emf$copperModels;
    //$$     return original;
    //$$ }
    //#else

    //#if MC >= 1.21.11
    //$$ @Unique private static final String CHEST_MODEL = "Lnet/minecraft/client/model/object/chest/ChestModel;";
    //#else
    @Unique private static final String CHEST_MODEL = "Lnet/minecraft/client/model/ChestModel;";
    //#endif

    @ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/renderer/blockentity/ChestRenderer;singleModel:" + CHEST_MODEL))
    private ChestModel emf$swapCopperSingle(final ChestModel original, @Local(argsOnly = true) final ChestRenderState state) {
        if (emf$copperSingle != null && emf$isCopper(state)) return emf$copperSingle;
        return original;
    }

    @ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/renderer/blockentity/ChestRenderer;doubleLeftModel:" + CHEST_MODEL))
    private ChestModel emf$swapCopperLeft(final ChestModel original, @Local(argsOnly = true) final ChestRenderState state) {
        if (emf$copperLeft != null && emf$isCopper(state)) return emf$copperLeft;
        return original;
    }

    @ModifyExpressionValue(method = SUBMIT, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/renderer/blockentity/ChestRenderer;doubleRightModel:" + CHEST_MODEL))
    private ChestModel emf$swapCopperRight(final ChestModel original, @Local(argsOnly = true) final ChestRenderState state) {
        if (emf$copperRight != null && emf$isCopper(state)) return emf$copperRight;
        return original;
    }
    //#endif
}
//#else
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import traben.entity_texture_features.mixin.CancelTarget;
//$$
//$$ @Mixin(CancelTarget.class)
//$$ public class MixinChestRenderer { }
//#endif
