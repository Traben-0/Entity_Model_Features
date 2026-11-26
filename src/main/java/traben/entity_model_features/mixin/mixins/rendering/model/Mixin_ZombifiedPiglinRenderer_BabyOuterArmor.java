package traben.entity_model_features.mixin.mixins.rendering.model;

//#if MC >= 1.21.2 && MC < 1.21.5
//$$ import com.llamalad7.mixinextras.sugar.Local;
//$$ import net.minecraft.client.model.geom.ModelLayerLocation;
//$$ import net.minecraft.client.renderer.entity.ZombifiedPiglinRenderer;
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import org.spongepowered.asm.mixin.injection.At;
//$$ import org.spongepowered.asm.mixin.injection.ModifyArg;
//$$
//$$ // Vanilla 1.21.2 - 1.21.4 issue the baby inner armor layer is baked twice and the baby outer armor layer is never baked,
//$$ // meaning zombified_piglin_baby_outer_armor models can never apply, fixed in 1.21.5.
//$$
//$$ @Mixin(ZombifiedPiglinRenderer.class)
//$$ public class Mixin_ZombifiedPiglinRenderer_BabyOuterArmor {
//$$
//$$     @ModifyArg(method = "<init>", at = @At(value = "INVOKE", ordinal = 5,
//$$             target = "Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;bakeLayer(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"))
//$$     private static ModelLayerLocation emf$fixBabyOuterArmorLayer(final ModelLayerLocation original, @Local(argsOnly = true, ordinal = 5) ModelLayerLocation babyOuterArmor) {
//$$         return babyOuterArmor;
//$$     }
//$$ }
//#else
import org.spongepowered.asm.mixin.Mixin;
import traben.entity_texture_features.mixin.CancelTarget;

@Mixin(CancelTarget.class)
public class Mixin_ZombifiedPiglinRenderer_BabyOuterArmor { }
//#endif
