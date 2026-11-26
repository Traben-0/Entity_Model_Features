package traben.entity_model_features.mixin.mixins.exporting;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import traben.entity_model_features.EMF;

//#if MC >= 1.21.2
import net.minecraft.client.model.geom.builders.MeshDefinition;

//#if MC >= 26.4
//$$ // 26.4 removed BabyModelTransform, the small armor stand layers that used it now use ArmorStandModelTransformer
//$$ @Mixin(value = net.minecraft.client.model.ArmorStandModelTransformer.class, priority = 1001)
//#else
@Mixin(value = net.minecraft.client.model.BabyModelTransform.class, priority = 1001)
//#endif
public class MixinBabyModelTransform {

    @Inject(method = "apply",
            at = @At(value = "HEAD"),cancellable = true)
    private void emf$cancel(final MeshDefinition meshDefinition, final CallbackInfoReturnable<MeshDefinition> cir) {
        if (EMF.tempDisableModelModifications){
            cir.setReturnValue(meshDefinition);
        }
    }
}
//#else
//$$ @Mixin(value = traben.entity_texture_features.mixin.CancelTarget.class)
//$$ public class MixinBabyModelTransform {}
//#endif
