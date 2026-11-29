package traben.entity_model_features.mixin.mixins.rendering;

//#if MC >= 1.21.9
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import traben.entity_model_features.utils.IEMFCopperChestState;

@Mixin(ChestRenderState.class)
public class MixinChestRenderState implements IEMFCopperChestState {

    @Unique
    private boolean emf$isCopperChest = false;

    @Override
    public boolean emf$isCopperChest() {
        return emf$isCopperChest;
    }

    @Override
    public void emf$setCopperChest(final boolean isCopper) {
        emf$isCopperChest = isCopper;
    }
}
//#else
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import traben.entity_texture_features.mixin.CancelTarget;
//$$
//$$ @Mixin(CancelTarget.class)
//$$ public class MixinChestRenderState { }
//#endif
