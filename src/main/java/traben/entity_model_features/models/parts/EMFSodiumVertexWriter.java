package traben.entity_model_features.models.parts;

//#if MC < 12002 || MC >= 12100
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import traben.entity_model_features.EMF;
import traben.entity_model_features.utils.EMFUtils;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/// Writes EMF cube geometry straight into Sodium/Embeddium vertex buffers via their public API, as Sodium itself does
/// for vanilla cubes (which EMF custom cubes bypass by overriding compile()).
/// Sodium 0.6+ renamed ModelVertex to EntityVertex and push() takes a vanilla VertexFormat, the memory layout is unchanged.
final class EMFSodiumVertexWriter {
    private static final int STRIDE = 36;
    private static final int OFFSET_COLOR = 12;
    private static final int OFFSET_UV = 16;
    private static final int OFFSET_OVERLAY = 24;
    private static final int OFFSET_LIGHT = 28;
    private static final int OFFSET_NORMAL = 32;

    private static boolean disabled = false;

    /// the 'emf.sodiumVertexWriter' system property, if set, overrides the config setting
    private static final Boolean PROPERTY_OVERRIDE = parseProperty();

    private static Boolean parseProperty() {
        final String value = System.getProperty("emf.sodiumVertexWriter");
        if (value == null || value.isBlank()) return null;
        final boolean enabled = !"false".equalsIgnoreCase(value.trim());
        EMFUtils.log("EMF fast vertex writing " + (enabled ? "enabled" : "disabled") + " via system property, ignoring config");
        return enabled;
    }

    private static boolean isEnabled() {
        // skipped while loading, other mods (e.g. Better Block Entities) pre-bake models into their own buffers then
        if (EMF.isLoadingPhase) return false;
        return PROPERTY_OVERRIDE != null ? PROPERTY_OVERRIDE : EMF.config().getConfig().sodiumFastVertexWriting;
    }

    private EMFSodiumVertexWriter() {
    }

    /// @return true if the polygons were written, false if the caller must fall back to the vanilla path
    static boolean write(final ModelPart.Polygon[] polygons, final PoseStack.Pose pose, final VertexConsumer consumer,
                         final int light, final int overlay,
                         //#if MC >= 12100
                         final int argb
                         //#else
                         //$$ final float red, final float green, final float blue, final float alpha
                         //#endif
    ) {
        if (disabled || !isEnabled() || !Bridge.AVAILABLE) {
            return false;
        }
        boolean pushed = false;
        try {
            final Object writer = (Object) Bridge.TRY_OF.invokeExact(consumer);
            if (writer == null) {
                return false;
            }
            int vertexCount = 0;
            for (ModelPart.Polygon polygon : polygons) {
                vertexCount += polygon
                        //#if MC > 12100
                        .vertices()
                        //#else
                        //$$ .vertices
                        //#endif
                        .length;
            }
            if (vertexCount == 0) {
                return true;
            }
            // Sodium stores colors as ABGR (RGBA byte order in memory)
            //#if MC >= 12100
            final int color = (argb & 0xFF00FF00) | ((argb >>> 16) & 0xFF) | ((argb & 0xFF) << 16);
            //#else
            //$$ final int color = packByte(red) | packByte(green) << 8 | packByte(blue) << 16 | packByte(alpha) << 24;
            //#endif
            try (MemoryStack stack = MemoryStack.stackPush()) {
                final long buffer = stack.nmalloc(16, vertexCount * STRIDE);
                fill(buffer, polygons, pose, light, overlay, color);
                pushed = true;
                Bridge.PUSH.invokeExact(writer, stack, buffer, vertexCount, Bridge.FORMAT);
            }
            return true;
        } catch (IllegalStateException e) {
            // stale BufferBuilder ("Not building!"), expected since 1.21 and handled by the caller, not an API failure
            if (String.valueOf(e.getMessage()).contains("uilding")) throw e;
            disable(e);
            return pushed;
        } catch (Throwable t) {
            disable(t);
            return pushed;
        }
    }

    private static void disable(final Throwable t) {
        disabled = true;
        EMFUtils.logWarn("Custom model support for Sodium vertex writing failed and was disabled: " + t);
    }

    private static void fill(long ptr, final ModelPart.Polygon[] polygons, final PoseStack.Pose pose,
                             final int light, final int overlay, final int color) {
        final Matrix4f m = pose.pose();
        final float m00 = m.m00(), m01 = m.m01(), m02 = m.m02();
        final float m10 = m.m10(), m11 = m.m11(), m12 = m.m12();
        final float m20 = m.m20(), m21 = m.m21(), m22 = m.m22();
        final float m30 = m.m30(), m31 = m.m31(), m32 = m.m32();
        final Vector3f normalVec = new Vector3f();

        for (ModelPart.Polygon polygon : polygons) {
            //#if MC > 12100
            pose.transformNormal(polygon.normal(), normalVec);
            //#elseif MC >= 12100
            //$$ pose.transformNormal(polygon.normal, normalVec);
            //#else
            //$$ pose.normal().transform(polygon.normal, normalVec);
            //#endif
            final int normal = packNormal(normalVec.x())
                    | packNormal(normalVec.y()) << 8
                    | packNormal(normalVec.z()) << 16;

            for (ModelPart.Vertex vertex : polygon
                    //#if MC > 12100
                    .vertices()
                    //#else
                    //$$ .vertices
                    //#endif
            ) {
                //#if MC >= 12109
                final float x = vertex.x() / 16.0F, y = vertex.y() / 16.0F, z = vertex.z() / 16.0F;
                final float u = vertex.u(), v = vertex.v();
                //#elseif MC > 12100
                //$$ final float x = vertex.pos().x() / 16.0F, y = vertex.pos().y() / 16.0F, z = vertex.pos().z() / 16.0F;
                //$$ final float u = vertex.u(), v = vertex.v();
                //#else
                //$$ final float x = vertex.pos.x() / 16.0F, y = vertex.pos.y() / 16.0F, z = vertex.pos.z() / 16.0F;
                //$$ final float u = vertex.u, v = vertex.v;
                //#endif
                MemoryUtil.memPutFloat(ptr, m00 * x + m10 * y + m20 * z + m30);
                MemoryUtil.memPutFloat(ptr + 4, m01 * x + m11 * y + m21 * z + m31);
                MemoryUtil.memPutFloat(ptr + 8, m02 * x + m12 * y + m22 * z + m32);
                MemoryUtil.memPutInt(ptr + OFFSET_COLOR, color);
                MemoryUtil.memPutFloat(ptr + OFFSET_UV, u);
                MemoryUtil.memPutFloat(ptr + OFFSET_UV + 4, v);
                MemoryUtil.memPutInt(ptr + OFFSET_OVERLAY, overlay);
                MemoryUtil.memPutInt(ptr + OFFSET_LIGHT, light);
                MemoryUtil.memPutInt(ptr + OFFSET_NORMAL, normal);
                ptr += STRIDE;
            }
        }
    }

    //#if MC < 12100
    //$$ private static int packByte(final float component) {
    //$$     return (int) (Math.max(0.0F, Math.min(1.0F, component)) * 255.0F) & 255;
    //$$ }
    //#endif

    private static int packNormal(final float component) {
        return (int) (Math.max(-1.0F, Math.min(1.0F, component)) * 127.0F) & 255;
    }

    private static final class Bridge {
        static final boolean AVAILABLE;
        static final MethodHandle TRY_OF;
        static final MethodHandle PUSH;
        static final Object FORMAT;

        static {
            boolean available;
            MethodHandle tryOf = null;
            MethodHandle push = null;
            Object format = null;
            try {
                final ClassLoader loader = EMFSodiumVertexWriter.class.getClassLoader();
                final Class<?> writerClass = Class.forName("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter", false, loader);
                final Class<?> vertexClass = Class.forName("net.caffeinemc.mods.sodium.api.vertex.format.common."
                        //#if MC >= 12100
                        + "EntityVertex"
                        //#else
                        //$$ + "ModelVertex"
                        //#endif
                        , true, loader);
                // the format type differs across versions (VertexFormatDescription, VertexFormat in different packages), take it from the field
                final Field formatField = vertexClass.getField("FORMAT");
                final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                // newer sodium prefixes these api methods with "sodium$", older versions do not
                // they must be looked up independently, some versions only prefix push
                final MethodType tryOfType = MethodType.methodType(writerClass, VertexConsumer.class);
                final MethodType pushType = MethodType.methodType(void.class, MemoryStack.class, long.class, int.class, formatField.getType());
                MethodHandle tryOfRaw;
                try {
                    tryOfRaw = lookup.findStatic(writerClass, "sodium$tryOf", tryOfType);
                } catch (NoSuchMethodException e) {
                    tryOfRaw = lookup.findStatic(writerClass, "tryOf", tryOfType);
                }
                MethodHandle pushRaw;
                try {
                    pushRaw = lookup.findVirtual(writerClass, "sodium$push", pushType);
                } catch (NoSuchMethodException e) {
                    pushRaw = lookup.findVirtual(writerClass, "push", pushType);
                }
                tryOf = tryOfRaw.asType(MethodType.methodType(Object.class, VertexConsumer.class));
                push = pushRaw.asType(MethodType.methodType(void.class, Object.class, MemoryStack.class, long.class, int.class, Object.class));
                format = formatField.get(null);
                available = format != null && vertexClass.getField("STRIDE").getInt(null) == STRIDE;
            } catch (Throwable t) {
                available = false;
                EMFUtils.log("Custom model support for Sodium vertex writing unavailable (Likely just an incompatible or missing Sodium): " + t);
            }
            if (available) {
                EMFUtils.log("Custom model support for Sodium vertex writing enabled");
            }
            AVAILABLE = available;
            TRY_OF = tryOf;
            PUSH = push;
            FORMAT = format;
        }
    }
}
//#endif
