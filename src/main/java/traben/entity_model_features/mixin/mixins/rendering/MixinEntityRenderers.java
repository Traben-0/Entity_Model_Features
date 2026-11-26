package traben.entity_model_features.mixin.mixins.rendering;

import com.google.common.collect.ImmutableMap;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import traben.entity_model_features.EMFManager;
import traben.entity_model_features.utils.UEntityTypes;
//#if MC >= 26.4
//$$ import com.llamalad7.mixinextras.sugar.Local;
//$$ import net.minecraft.client.renderer.entity.EntityRenderer;
//$$ import net.minecraft.core.Holder;
//$$ import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//$$ import java.util.Map;
//#endif

@Mixin(EntityRenderers.class)
public class MixinEntityRenderers {

    //#if MC >= 26.4
    //$$ // 26.4 builds renderers from the ENTITY_RENDERER registry in a plain loop, there is no per type lambda anymore
    //$$ @Inject(method = "createEntityRenderers", at = @At(value = "INVOKE",
    //$$         target = "Lnet/minecraft/client/renderer/entity/EntityRendererProvider;create(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Lnet/minecraft/client/renderer/entity/EntityRenderer;"))
    //$$ private static void emf$locateTransient(final EntityRendererProvider.Context context, final CallbackInfoReturnable<Map<EntityType<?>, EntityRenderer<?, ?>>> cir, @Local Holder.Reference<EntityType<?>> holder) {
    //$$     EMFManager.getInstance().currentSpecifiedModelLoading.set("");
    //$$     emf$markLoading(holder.value());
    //$$ }
    //$$
    //$$ @Inject(method = "createEntityRenderers", at = @At(value = "RETURN"))
    //$$ private static void emf$reset(final EntityRendererProvider.Context context, final CallbackInfoReturnable<Map<EntityType<?>, EntityRenderer<?, ?>>> cir) {
    //$$     EMFManager.getInstance().currentSpecifiedModelLoading.set("");
    //$$ }
    //#else

    //#if MC >= 1.21.9 && NEOFORGE || MC >= 26.1
    //$$ private static final String method = "lambda$createEntityRenderers$0";
    //#elseif MC>=12106 && NEOFORGE
    //$$ private static final String method = "lambda$createEntityRenderers$2";
    //#else
    private static final String method = "method_32174";
    //#endif

    //#if MC >=12102
    @Inject(method = method, at = @At(value = "HEAD"))
    private static void emf$locateTransient(final ImmutableMap.Builder<?,?> builder, final EntityRendererProvider.Context context, final EntityType<?> entityType, final EntityRendererProvider<?> entityRendererProvider, final CallbackInfo ci) {
        emf$markLoading(entityType);
    }
    @Inject(method = method, at = @At(value = "TAIL"))
    private static void emf$reset(final ImmutableMap.Builder<?,?> builder, final EntityRendererProvider.Context context, final EntityType<?> entityType, final EntityRendererProvider<?> entityRendererProvider, final CallbackInfo ci) {
        EMFManager.getInstance().currentSpecifiedModelLoading.set("");
    }
    //#endif
    //#endif

    //#if MC >= 12102
    @Unique
    private static void emf$markLoading(final EntityType<?> entityType) {
        //#if MC == 12103
        //$$ if (entityType.equals(EntityType.CREAKING_TRANSIENT)) {
        //$$     EMFManager.getInstance().currentSpecifiedModelLoading.set("creaking_transient");
        //$$ } else
        //#endif
        if(entityType.equals(UEntityTypes.SPECTRAL_ARROW)) {
            EMFManager.getInstance().currentSpecifiedModelLoading.set("spectral_arrow");
        }else if (entityType.equals(UEntityTypes.BREEZE_WIND_CHARGE)) {
            EMFManager.getInstance().currentSpecifiedModelLoading.set("breeze_wind_charge");
        }else if (entityType
                //#if MC >= 26.1
                //$$ .builtInRegistryHolder()
                //#endif
                .is(EntityTypeTags.BOAT)) {
            //entity.minecraft.dark_oak_boat
            EMFManager.getInstance().currentSpecifiedModelLoading.set("emf$boat$" //key to not override
                    + entityType.getDescriptionId()
                        .replaceAll("entity.minecraft.","")
                        .replaceAll("(_boat|_raft|_chest_boat)$",""));
        }
        //#if MC >= 12111
        //$$  else if (entityType.equals(UEntityTypes.CAMEL_HUSK)) {
        //$$           // emf$ key so the saddle layers keep their own vanilla names (camel_husk_saddle, camel_husk_baby_saddle)
        //$$           EMFManager.getInstance().currentSpecifiedModelLoading.set("emf$camel_husk");
        //$$       }
        //#endif
    }
    //#endif
}
