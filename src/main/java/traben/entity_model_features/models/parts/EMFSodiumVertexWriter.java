package traben.entity_model_features.models.parts;

//#if MC < 12002
//$$ import com.mojang.blaze3d.vertex.PoseStack;
//$$ import com.mojang.blaze3d.vertex.VertexConsumer;
//$$ import net.minecraft.client.model.geom.ModelPart;
//$$ import org.joml.Matrix3f;
//$$ import org.joml.Matrix4f;
//$$ import org.lwjgl.system.MemoryStack;
//$$ import org.lwjgl.system.MemoryUtil;
//$$ import traben.entity_model_features.utils.EMFUtils;
//$$
//$$ import java.lang.invoke.MethodHandle;
//$$ import java.lang.invoke.MethodHandles;
//$$ import java.lang.invoke.MethodType;
//$$
//$$ final class EMFSodiumVertexWriter {
//$$     private static final int STRIDE = 36;
//$$     private static final int OFFSET_COLOR = 12;
//$$     private static final int OFFSET_UV = 16;
//$$     private static final int OFFSET_OVERLAY = 24;
//$$     private static final int OFFSET_LIGHT = 28;
//$$     private static final int OFFSET_NORMAL = 32;
//$$
//$$     private static boolean disabled = false;
//$$
//$$     private EMFSodiumVertexWriter() {
//$$     }
//$$
//$$     static boolean write(final ModelPart.Polygon[] polygons, final PoseStack.Pose pose, final VertexConsumer consumer,
//$$                          final int light, final int overlay,
//$$                          final float red, final float green, final float blue, final float alpha) {
//$$         if (disabled || !Bridge.AVAILABLE) {
//$$             return false;
//$$         }
//$$         boolean pushed = false;
//$$         try {
//$$             final Object writer = (Object) Bridge.TRY_OF.invokeExact(consumer);
//$$             if (writer == null) {
//$$                 return false;
//$$             }
//$$             int vertexCount = 0;
//$$             for (ModelPart.Polygon polygon : polygons) {
//$$                 vertexCount += polygon.vertices.length;
//$$             }
//$$             if (vertexCount == 0) {
//$$                 return true;
//$$             }
//$$             try (MemoryStack stack = MemoryStack.stackPush()) {
//$$                 final long buffer = stack.nmalloc(16, vertexCount * STRIDE);
//$$                 fill(buffer, polygons, pose, light, overlay, red, green, blue, alpha);
//$$                 pushed = true;
//$$                 Bridge.PUSH.invokeExact(writer, stack, buffer, vertexCount, Bridge.FORMAT);
//$$             }
//$$             return true;
//$$         } catch (Throwable t) {
//$$             disabled = true;
//$$             EMFUtils.logWarn("EMF fast vertex writing failed and was disabled: " + t);
//$$             return pushed;
//$$         }
//$$     }
//$$
//$$     private static void fill(long ptr, final ModelPart.Polygon[] polygons, final PoseStack.Pose pose,
//$$                              final int light, final int overlay,
//$$                              final float red, final float green, final float blue, final float alpha) {
//$$         final Matrix4f m = pose.pose();
//$$         final Matrix3f n = pose.normal();
//$$         final float m00 = m.m00(), m01 = m.m01(), m02 = m.m02();
//$$         final float m10 = m.m10(), m11 = m.m11(), m12 = m.m12();
//$$         final float m20 = m.m20(), m21 = m.m21(), m22 = m.m22();
//$$         final float m30 = m.m30(), m31 = m.m31(), m32 = m.m32();
//$$         final float n00 = n.m00(), n01 = n.m01(), n02 = n.m02();
//$$         final float n10 = n.m10(), n11 = n.m11(), n12 = n.m12();
//$$         final float n20 = n.m20(), n21 = n.m21(), n22 = n.m22();
//$$         final int color = packByte(red) | packByte(green) << 8 | packByte(blue) << 16 | packByte(alpha) << 24;
//$$
//$$         for (ModelPart.Polygon polygon : polygons) {
//$$             final float px = polygon.normal.x();
//$$             final float py = polygon.normal.y();
//$$             final float pz = polygon.normal.z();
//$$             final int normal = packNormal(n00 * px + n10 * py + n20 * pz)
//$$                     | packNormal(n01 * px + n11 * py + n21 * pz) << 8
//$$                     | packNormal(n02 * px + n12 * py + n22 * pz) << 16;
//$$
//$$             for (ModelPart.Vertex vertex : polygon.vertices) {
//$$                 final float x = vertex.pos.x() / 16.0F;
//$$                 final float y = vertex.pos.y() / 16.0F;
//$$                 final float z = vertex.pos.z() / 16.0F;
//$$                 MemoryUtil.memPutFloat(ptr, m00 * x + m10 * y + m20 * z + m30);
//$$                 MemoryUtil.memPutFloat(ptr + 4, m01 * x + m11 * y + m21 * z + m31);
//$$                 MemoryUtil.memPutFloat(ptr + 8, m02 * x + m12 * y + m22 * z + m32);
//$$                 MemoryUtil.memPutInt(ptr + OFFSET_COLOR, color);
//$$                 MemoryUtil.memPutFloat(ptr + OFFSET_UV, vertex.u);
//$$                 MemoryUtil.memPutFloat(ptr + OFFSET_UV + 4, vertex.v);
//$$                 MemoryUtil.memPutInt(ptr + OFFSET_OVERLAY, overlay);
//$$                 MemoryUtil.memPutInt(ptr + OFFSET_LIGHT, light);
//$$                 MemoryUtil.memPutInt(ptr + OFFSET_NORMAL, normal);
//$$                 ptr += STRIDE;
//$$             }
//$$         }
//$$     }
//$$
//$$     private static int packByte(final float component) {
//$$         return (int) (Math.max(0.0F, Math.min(1.0F, component)) * 255.0F) & 255;
//$$     }
//$$
//$$     private static int packNormal(final float component) {
//$$         return (int) (Math.max(-1.0F, Math.min(1.0F, component)) * 127.0F) & 255;
//$$     }
//$$
//$$     private static final class Bridge {
//$$         static final boolean AVAILABLE;
//$$         static final MethodHandle TRY_OF;
//$$         static final MethodHandle PUSH;
//$$         static final Object FORMAT;
//$$
//$$         static {
//$$             boolean available = false;
//$$             MethodHandle tryOf = null;
//$$             MethodHandle push = null;
//$$             Object format = null;
//$$             try {
//$$                 if (!"false".equalsIgnoreCase(System.getProperty("emf.sodiumVertexWriter"))) {
//$$                     final ClassLoader loader = EMFSodiumVertexWriter.class.getClassLoader();
//$$                     final Class<?> writerClass = Class.forName("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter", false, loader);
//$$                     final Class<?> descriptionClass = Class.forName("net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription", false, loader);
//$$                     final Class<?> modelVertexClass = Class.forName("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex", true, loader);
//$$                     final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
//$$                     tryOf = lookup.findStatic(writerClass, "tryOf", MethodType.methodType(writerClass, VertexConsumer.class))
//$$                             .asType(MethodType.methodType(Object.class, VertexConsumer.class));
//$$                     push = lookup.findVirtual(writerClass, "push", MethodType.methodType(void.class, MemoryStack.class, long.class, int.class, descriptionClass))
//$$                             .asType(MethodType.methodType(void.class, Object.class, MemoryStack.class, long.class, int.class, Object.class));
//$$                     format = modelVertexClass.getField("FORMAT").get(null);
//$$                     available = format != null && modelVertexClass.getField("STRIDE").getInt(null) == STRIDE;
//$$                 } else {
//$$                    EMFUtils.log("EMF fast vertex writing disabled manually via system property");
//$$                 }
//$$             } catch (Throwable t) {
//$$                 available = false;
//$$                 EMFUtils.logWarn("EMF fast vertex writing unavailable: " + t);
//$$             }
//$$             if (available) {
//$$                 EMFUtils.log("EMF fast vertex writing enabled");
//$$             }
//$$             AVAILABLE = available;
//$$             TRY_OF = tryOf;
//$$             PUSH = push;
//$$             FORMAT = format;
//$$         }
//$$     }
//$$ }
//#endif
