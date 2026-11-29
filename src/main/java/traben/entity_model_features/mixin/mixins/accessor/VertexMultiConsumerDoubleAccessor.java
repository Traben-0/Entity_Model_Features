package traben.entity_model_features.mixin.mixins.accessor;

import org.spongepowered.asm.mixin.Mixin;
//#if MC < 26.2
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import org.spongepowered.asm.mixin.gen.Accessor;

/// Used to re-wrap a replacement vertex consumer with the same first consumer (usually glint), see EMFModelPart.testForBuildingException()
@Mixin(VertexMultiConsumer.Double.class)
public interface VertexMultiConsumerDoubleAccessor {
    @Accessor("first")
    VertexConsumer emf$getFirst();
}
//#else
//$$ // VertexMultiConsumer.Double no longer exists in 26.2+
//$$ @Mixin(traben.entity_texture_features.mixin.CancelTarget.class)
//$$ public interface VertexMultiConsumerDoubleAccessor { }
//#endif
