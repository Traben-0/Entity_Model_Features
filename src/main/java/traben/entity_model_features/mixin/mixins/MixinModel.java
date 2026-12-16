package traben.entity_model_features.mixin.mixins;


import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import traben.entity_model_features.EMF;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.models.parts.EMFModelPart;
import traben.entity_model_features.models.parts.EMFModelPartRoot;
import traben.entity_model_features.models.parts.EMFModelPartVanilla;
import traben.entity_model_features.models.IEMFModel;
import traben.entity_model_features.EMFManager;

import java.util.function.Function;


@Mixin(Model.class)
public class MixinModel implements IEMFModel {
    @Unique
    private EMFModelPartRoot emf$thisEMFModelRoot = null;


    //#if MC >= 12102
    @Inject(method = "<init>",
            at = @At(value = "TAIL"))
    private void emf$discoverEMFModel(final ModelPart modelPart, final Function<?,?> function, final CallbackInfo ci) {
        if (EMF.testForForgeLoadingError()) return;
        if (modelPart instanceof EMFModelPartRoot root) {
            emf$thisEMFModelRoot = root;
        } else if (modelPart instanceof EMFModelPart nonRoot) {
            emf$thisEMFModelRoot = nonRoot.getRoot(); // See vex model having a non-root root part
            // The EMF root part itself will never be rendered or transformed by this model, so let the part used in
            // its place apply the root's transforms, so `root` animations still work e.g. vex & allay
            if (emf$thisEMFModelRoot != null
                    && nonRoot instanceof EMFModelPartVanilla vanilla
                    && emf$thisEMFModelRoot.children.containsValue(vanilla)) {
                vanilla.appliesEMFRootTransform = true;
            }
        }
        EMFManager.lastCreatedRootModelPart = null;
    }
    //#else
    //$$ @Inject(method = "<init>",
    //$$         at = @At(value = "TAIL"))
    //$$ private void emf$discoverEMFModel(CallbackInfo ci) {
    //$$     if (EMF.testForForgeLoadingError()) return;
    //$$     emf$thisEMFModelRoot = EMFManager.lastCreatedRootModelPart;
    //$$     EMFManager.lastCreatedRootModelPart = null;
    //$$ }
    //#endif


    @Override
    public boolean emf$isEMFModel() {
        return emf$thisEMFModelRoot != null;
    }

    @Override
    public EMFModelPartRoot emf$getEMFRootModel() {
        return emf$thisEMFModelRoot;
    }


    @Inject(method = "renderType",
            at = @At(value = "HEAD"))
    private void emf$discoverEMFModel(CallbackInfoReturnable<RenderType> cir) {
        var state = EMFState.state();
        if (state == null) return;
        state.setLayerFactory(((Model) ((Object) this)).renderType);
    }
}
