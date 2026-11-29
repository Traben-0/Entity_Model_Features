package traben.entity_model_features.mixin.mixins.accessor;

import org.spongepowered.asm.mixin.Mixin;
//#if MC < 26.3
import net.minecraft.client.renderer.SpriteCoordinateExpander;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.gen.Accessor;

/// Used to re-wrap a replacement vertex consumer with the same sprite, see EMFModelPart.testForBuildingException()
@Mixin(SpriteCoordinateExpander.class)
public interface SpriteCoordinateExpanderAccessor {
    @Accessor("sprite")
    TextureAtlasSprite emf$getSprite();
}
//#else
//$$ // SpriteCoordinateExpander is a record in 26.3+ with a public mapping() accessor
//$$ @Mixin(traben.entity_texture_features.mixin.CancelTarget.class)
//$$ public interface SpriteCoordinateExpanderAccessor { }
//#endif
