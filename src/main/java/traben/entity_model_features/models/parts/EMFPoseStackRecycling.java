package traben.entity_model_features.models.parts;

//#if MC < 12002
//$$ import com.mojang.blaze3d.vertex.PoseStack;
//$$ import traben.entity_model_features.EMF;
//$$ import traben.entity_model_features.utils.EMFUtils;
//$$
//$$ import java.lang.invoke.MethodHandle;
//$$ import java.lang.invoke.MethodHandles;
//$$ import java.lang.invoke.MethodType;
//$$
//$$ final class EMFPoseStackRecycling {
//$$     private static final MethodHandle SET_CACHING = find();
//$$
//$$     private static boolean disabled = false;
//$$
//$$     private EMFPoseStackRecycling() {
//$$     }
//$$
//$$     // Recycled poses are overwritten by the next pushPose(), nothing may keep the result of last() past popPose()
//$$     static boolean begin(final PoseStack stack) {
//$$         if (SET_CACHING == null || disabled || EMF.isLoadingPhase) {
//$$             return false;
//$$         }
//$$         try {
//$$             SET_CACHING.invokeExact(stack, true);
//$$             return true;
//$$         } catch (Throwable t) {
//$$             disable(t);
//$$             return false;
//$$         }
//$$     }
//$$
//$$     static void end(final PoseStack stack) {
//$$         try {
//$$             SET_CACHING.invokeExact(stack, false);
//$$         } catch (Throwable t) {
//$$             disable(t);
//$$         }
//$$     }
//$$
//$$     private static void disable(final Throwable t) {
//$$         disabled = true;
//$$         EMFUtils.logWarn("EMF pose stack recycling failed and was disabled: " + t);
//$$     }
//$$
//$$     private static MethodHandle find() {
//$$         if ("false".equalsIgnoreCase(System.getProperty("emf.poseStackRecycling"))) {
//$$             EMFUtils.log("EMF pose stack recycling disabled manually via system property");
//$$             return null;
//$$         }
//$$         try {
//$$             final MethodHandle handle = MethodHandles.publicLookup().findVirtual(PoseStack.class, "embeddium$setCachingEnabled",
//$$                     MethodType.methodType(void.class, boolean.class));
//$$             EMFUtils.log("EMF pose stack recycling enabled");
//$$             return handle;
//$$         } catch (NoSuchMethodException | IllegalAccessException e) {
//$$             EMFUtils.log("EMF pose stack recycling unavailable: " + e);
//$$             return null;
//$$         }
//$$     }
//$$ }
//#endif
