package traben.entity_model_features.models.animation.state;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import traben.entity_model_features.EMFAnimationApi;
import traben.entity_model_features.models.IEMFModel;
import traben.entity_model_features.models.parts.EMFModelPartRoot;

//#if MC >= 26.1
//$$ import org.joml.Quaternionf;
//$$ import org.joml.Vector3f;
//#endif

public class EMFBipedPose {

    private final PosePart head;
    private final PosePart body;
    private final PosePart leftArm;
    private final PosePart rightArm;
    private final PosePart leftLeg;
    private final PosePart rightLeg;
    private final PosePart root;

    public boolean applyToSubmit = false;

    public EMFBipedPose(HumanoidModel<?> model) {
        this.head = new PosePart(model.head, vanillaInitialPose(model, model.head, "head"));
        this.body = new PosePart(model.body, vanillaInitialPose(model, model.body, "body"));
        this.leftArm = new PosePart(model.leftArm, vanillaInitialPose(model, model.leftArm, "left_arm"));
        this.rightArm = new PosePart(model.rightArm, vanillaInitialPose(model, model.rightArm, "right_arm"));
        this.leftLeg = new PosePart(model.leftLeg, vanillaInitialPose(model, model.leftLeg, "left_leg"));
        this.rightLeg = new PosePart(model.rightLeg, vanillaInitialPose(model, model.rightLeg, "right_leg"));
        //#if MC >= 1.21.2
        this.root = new PosePart(model.root(), null);
        //#else
        //$$ this.root = null;
        //#endif
    }

    public void applyTo(HumanoidModel<?> model) {
        boolean cancel = false;
        for (EMFAnimationApi.EMFAnimationHook animationHook : EMFState.animationHooks) {
            boolean wantsToCancel = !animationHook.onBipedPoseCopyStart(this, model, cancel);
            if (wantsToCancel) cancel = true;
        }

        if (!cancel) {
            head.applyTo(model.head, vanillaInitialPose(model, model.head, "head"));
            body.applyTo(model.body, vanillaInitialPose(model, model.body, "body"));
            //#if MC >= 26.1
            //$$ if (model.root().hasChild("waist")) {
            //$$     moveWaistWithBody(model, model.root().getChild("waist"));
            //$$ }
            //#endif
            leftArm.applyTo(model.leftArm, vanillaInitialPose(model, model.leftArm, "left_arm"));
            rightArm.applyTo(model.rightArm, vanillaInitialPose(model, model.rightArm, "right_arm"));
            leftLeg.applyTo(model.leftLeg, vanillaInitialPose(model, model.leftLeg, "left_leg"));
            rightLeg.applyTo(model.rightLeg, vanillaInitialPose(model, model.rightLeg, "right_leg"));
            //#if MC >= 1.21.2
            root.applyTo(model.root(), null);
            //#endif
        }

        boolean finalCancel = cancel;
        EMFState.animationHooks.forEach(hook -> hook.onBipedPoseCopyEnd(this, model, finalCancel));
    }

    //#if MC >= 26.1
    //$$ /**
    //$$  * The body cube of baby leggings is in a "waist" part next to their empty "body" part, and vanilla never poses it.
    //$$  * Moves it as though it was a child of the body, which must have already been posed.
    //$$  */
    //$$ private static void moveWaistWithBody(HumanoidModel<?> model, ModelPart waist) {
    //$$     ModelPart body = model.body;
    //$$     PartPose bodyPose = vanillaInitialPose(model, body, "body");
    //$$     PartPose waistPose = vanillaInitialPose(model, waist, "waist");
    //$$     Vector3f offset = new Vector3f(waistPose.x() - bodyPose.x(), waistPose.y() - bodyPose.y(), waistPose.z() - bodyPose.z())
    //$$             .mul(body.xScale, body.yScale, body.zScale)
    //$$             .rotate(new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot));
    //$$
    //$$     waist.x = body.x + offset.x;
    //$$     waist.y = body.y + offset.y;
    //$$     waist.z = body.z + offset.z;
    //$$     waist.xRot = body.xRot;
    //$$     waist.yRot = body.yRot;
    //$$     waist.zRot = body.zRot;
    //$$     waist.xScale = body.xScale;
    //$$     waist.yScale = body.yScale;
    //$$     waist.zScale = body.zScale;
    //$$ }
    //#endif

    /**
     * The vanilla default pose of a part, ignoring any jem changes.
     * <p>
     * The source model and the target model (e.g. an armor model) do not always share the same vanilla pivots,
     * e.g. in 26.1+ the baby zombie body mesh and the baby armor mesh are entirely different meshes.
     * Used to carry the vanilla pivot difference between the two models over when copying positions.
     */
    private static PartPose vanillaInitialPose(HumanoidModel<?> model, ModelPart part, String name) {
        if (model instanceof IEMFModel emfModel && emfModel.emf$isEMFModel()) {
            EMFModelPartRoot root = emfModel.emf$getEMFRootModel();
            if (root != null && root.vanillaRoot != null && root.vanillaRoot.hasChild(name)) {
                return root.vanillaRoot.getChild(name).getInitialPose();
            }
        }
        return part.getInitialPose();
    }

    private static float poseX(PartPose pose) {
        //#if MC >= 1.21.2
        return pose.x();
        //#else
        //$$ return pose.x;
        //#endif
    }

    private static float poseY(PartPose pose) {
        //#if MC >= 1.21.2
        return pose.y();
        //#else
        //$$ return pose.y;
        //#endif
    }

    private static float poseZ(PartPose pose) {
        //#if MC >= 1.21.2
        return pose.z();
        //#else
        //$$ return pose.z;
        //#endif
    }

    private static class PosePart {
        private final float xRot;
        private final float yRot;
        private final float zRot;

        private final float x;
        private final float y;
        private final float z;

        private final float xScale;
        private final float yScale;
        private final float zScale;

        // vanilla default pose of the source part, null to copy the position as is
        private final PartPose sourceVanillaPose;

        PosePart(ModelPart modelPart, PartPose sourceVanillaPose) {
            this.sourceVanillaPose = sourceVanillaPose;

            this.xRot = modelPart.xRot;
            this.yRot = modelPart.yRot;
            this.zRot = modelPart.zRot;

            this.x = modelPart.x;
            this.y = modelPart.y;
            this.z = modelPart.z;

            this.xScale = modelPart.xScale;
            this.yScale = modelPart.yScale;
            this.zScale = modelPart.zScale;
        }

        private void applyTo(ModelPart modelPart, PartPose targetVanillaPose) {
            modelPart.xRot = this.xRot;
            modelPart.yRot = this.yRot;
            modelPart.zRot = this.zRot;

            if (sourceVanillaPose != null && targetVanillaPose != null) {
                // Offset by the difference in vanilla pivots between the source and target models,
                // e.g. the 26.1+ baby zombie armor mesh has different pivots to the baby zombie body mesh
                modelPart.x = this.x + poseX(targetVanillaPose) - poseX(sourceVanillaPose);
                modelPart.y = this.y + poseY(targetVanillaPose) - poseY(sourceVanillaPose);
                modelPart.z = this.z + poseZ(targetVanillaPose) - poseZ(sourceVanillaPose);
            } else {
                modelPart.x = this.x;
                modelPart.y = this.y;
                modelPart.z = this.z;
            }

            modelPart.xScale = this.xScale;
            modelPart.yScale = this.yScale;
            modelPart.zScale = this.zScale;
        }
    }
}
