package traben.entity_model_features.models.parts;


import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.EMF;
import traben.entity_model_features.models.animation.EMFAttachment;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.utils.EMFUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import java.util.function.Consumer;


public class EMFModelPartVanilla extends EMFModelPartWithState {

    final String name;
    final boolean isOptiFinePartSpecified;
    final Set<Integer> hideInTheseStates = new HashSet<>();
    private int hideCache = -1;

    public boolean isPlayerArm = false;

    /**
     * Set when a vanilla Model uses this part (a direct child of the EMF root) as its root part instead of the EMF
     * root itself, e.g. the vex and allay models use their "root" child part.
     * In that case vanilla never renders or transforms the EMF root part, so this part applies the EMF root's
     * transform itself, allowing animations of the `root` part to take effect.
     */
    public boolean appliesEMFRootTransform = false;

    public EMFModelPartVanilla(String name,
                               ModelPart vanillaPart,
                               Collection<String> optifinePartNames,
                               Map<String, EMFModelPartVanilla> allVanillaParts,
                               EMFModelPartRoot root
    ) {
        //create vanilla root model object
        super(new ArrayList<>(), new HashMap<>(), root);
        this.name = name;

        if (EMF.config().getConfig().logModelCreationData) EMFUtils.log(" > EMF vanilla part made: " + name);

        isOptiFinePartSpecified = optifinePartNames.contains(name);

        setFromState(getStateOf(vanillaPart));

        for (Map.Entry<String, ModelPart> child :
                vanillaPart.children.entrySet()) {

            EMFModelPartVanilla vanilla = new EMFModelPartVanilla(child.getKey(), child.getValue(), optifinePartNames, allVanillaParts, getRoot());
            children.put(child.getKey(), vanilla);
            allVanillaParts.put(child.getKey(), vanilla);
        }
        vanillaChildren = this.children;
        this.cubes = vanillaPart.cubes;
        allKnownStateVariants.put(0, getCurrentState());

    }

    public ModelPart[] getAllEMFCustomChildren() {
        return children.values().stream()
                .filter(part -> part instanceof EMFModelPartCustom)
                .toArray(ModelPart[]::new);
    }

    @Override
    public void translateAndRotate(PoseStack poseStack) {
        if (EMFState.isInHandItemLayerTransform && EMFState.isInLeftHand != null) {
            // Held item rendering runs this to translate for hand positioning, but we might have attachment points set in any arbitrary part at any depth
            // To account for this on the first call to this method during that layer call we will run that stack through
            // the root's positioner
            // Then prevent subsequent calls to (now) irrelevant vanilla parts

            // Already done the once only transform
            if (EMFState.hasDoneArmOverride == Boolean.TRUE) return;
            // Already failed the once only transform
            if (EMFState.hasDoneArmOverride == Boolean.FALSE) {
                translateAndRotateNormally(poseStack);
                return;
            }

            var root = getRoot();
            boolean leftArm = EMFState.isInLeftHand == Boolean.TRUE;
            @Nullable Consumer<PoseStack> positioner = leftArm
                    ? root.leftArmPositioners.get(currentModelVariant)
                    : root.rightArmPositioners.get(currentModelVariant);
            if (positioner != null) {
                try {
                    EMFState.isInHandItemLayerTransform = false; // Very likely to recurse into this method
                    positioner.accept(poseStack);
                    EMFState.isInHandItemLayerTransform = true;
                    EMFState.hasDoneArmOverride = Boolean.TRUE;
                } catch (Exception e) {
                    EMFState.hasDoneArmOverride = Boolean.FALSE;
                }
                return;
            } else {
                EMFState.hasDoneArmOverride = Boolean.FALSE;
            }
        }

        // Normal or aborted call
        translateAndRotateNormally(poseStack);
    }

    private void translateAndRotateNormally(PoseStack poseStack) {
        if (appliesEMFRootTransform) {
            // The EMF root is this part's parent but is skipped by the vanilla model, apply its transform here instead
            var root = getRoot();
            if (root != null && root != this) root.translateAndRotate(poseStack);
        }
        super.translateAndRotate(poseStack);
    }

    @Override
    protected float[] debugBoxColor() {
        return new float[]{0, 1f, 0};
    }

    @Override
    public void render(PoseStack matrices, VertexConsumer vertices, int light, int overlay,
                       //#if MC >= 12100
                       final int k
                       //#else
                       //$$ float red, float green, float blue, float alpha
                       //#endif
    ) {
        final int variant = currentModelVariant;
        int cache = hideCache;
        if (cache >> 1 != variant) {
            cache = variant << 1 | (hideInTheseStates.contains(variant) ? 1 : 0);
            hideCache = cache;
        }
        //ignore non optifine specified parts when not vanilla variant
        if ((cache & 1) == 0) {
            super.render(matrices, vertices, light, overlay,
                    //#if MC >= 12100
                    k
                    //#else
                    //$$ red, green, blue, alpha
                    //#endif
            );
        }
    }

    public void setHideInTheseStates(int variant) {
        hideInTheseStates.add(variant);
        hideCache = -1;
        children.values().forEach((part) -> {
            if (part instanceof EMFModelPartVanilla vanilla && !vanilla.isOptiFinePartSpecified)
                vanilla.setHideInTheseStates(variant);
        });
        allKnownStateVariants.put(variant, allKnownStateVariants.getOrDefault(variant, allKnownStateVariants.get(0).copyEmpty()));
    }

    public boolean isHiddenInState(int variant) {
        return hideInTheseStates.contains(variant);
    }

    @Override
    public String toString() {
        return "[vanilla part " + name + "], cubes =" + cubes.size() + ", children = " + children.size();
    }

    @Override
    public String toStringShort() {
        return "[vanilla part " + name + "]";
    }
}
