package traben.entity_model_features.mixin.mixins.rendering;

//#if MC >= 1.21.9
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.special.ChestSpecialRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import traben.entity_model_features.EMF;
import traben.entity_model_features.EMFManager;

/**
 * Marks copper chest item / special renderers as {@code copper_chest} while baking, to match the copper chest
 * block entity models from {@link MixinChestRenderer}.
 */
@Mixin(ChestSpecialRenderer.Unbaked.class)
public class MixinChestSpecialRenderer {

    @Shadow @Final private ResourceLocation texture;

    @WrapMethod(method =
            //#if MC >= 26.1
            //$$ "bake(Lnet/minecraft/client/renderer/special/SpecialModelRenderer$BakingContext;)Lnet/minecraft/client/renderer/special/ChestSpecialRenderer;"
            //#else
            "bake(Lnet/minecraft/client/renderer/special/SpecialModelRenderer$BakingContext;)Lnet/minecraft/client/renderer/special/SpecialModelRenderer;"
            //#endif
    )
    //#if MC >= 26.1
    //$$ private ChestSpecialRenderer emf$markCopper(final SpecialModelRenderer.BakingContext context, final Operation<ChestSpecialRenderer> original) {
    //#else
    private SpecialModelRenderer<?> emf$markCopper(final SpecialModelRenderer.BakingContext context, final Operation<SpecialModelRenderer<?>> original) {
    //#endif
        if (EMF.testForForgeLoadingError() || texture == null || !texture.getPath().contains("copper")) {
            return original.call(context);
        }
        var specified = EMFManager.getInstance().currentSpecifiedModelLoading;
        String previous = specified.get();
        try {
            specified.set("copper_chest");
            return original.call(context);
        } finally {
            specified.set(previous);
        }
    }
}
//#else
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import traben.entity_texture_features.mixin.CancelTarget;
//$$
//$$ @Mixin(CancelTarget.class)
//$$ public class MixinChestSpecialRenderer { }
//#endif
