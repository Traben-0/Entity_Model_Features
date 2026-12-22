package traben.entity_model_features;


import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.apache.logging.log4j.LogManager;
import traben.entity_model_features.config.EMFConfig;
import traben.entity_model_features.mod_compat.PALCompat;
import traben.entity_model_features.mod_compat.RealCameraCompat;
import traben.entity_model_features.models.animation.state.EMFEntityRenderState;
import traben.entity_model_features.models.animation.state.EMFEntityRenderStateViaReference;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.models.IEMFModel;
import traben.entity_model_features.models.parts.EMFModelPartRoot;
import traben.entity_model_features.models.parts.EMFModelPartVanilla;
import traben.entity_model_features.propeties.*;
import traben.entity_model_features.utils.EMFEntity;
import traben.entity_model_features.utils.EMFUtils;
import traben.entity_texture_features.ETF;
import traben.entity_texture_features.ETFApi;
import traben.entity_texture_features.config.ETFConfigWarning;
import traben.entity_texture_features.config.ETFConfigWarnings;
import traben.entity_texture_features.features.property_reading.properties.RandomProperties;
import traben.entity_texture_features.features.state.ETFEntityRenderState;
import traben.entity_texture_features.features.state.ETFState;
import traben.entity_texture_features.features.state.ETFSubmitData;
import traben.entity_texture_features.utils.ETFEntity;
import traben.entity_texture_features.utils.ETFUtils2;
import traben.tconfig.TConfigHandler;

import java.util.Random;

public class EMF {


    public static final String MOD_ID = "entity_model_features";
    public static boolean forgeHadLoadingError = false;
    public static boolean testedForge = !ETF.isForge();
    public static boolean tempDisableModelModifications = false;
    public static boolean isLoadingPhase = true;

    @Deprecated
    /// debug for the ISMAH dev
    public static boolean enableStuckArrowMixin = true;

    private static TConfigHandler<EMFConfig> configHandler = null;

    public static TConfigHandler<EMFConfig> config() {
        if (configHandler == null) {
            configHandler = new TConfigHandler<>(EMFConfig::new, MOD_ID, "EMF_load");
            ETF.registerConfigHandler(configHandler);
        }
        return configHandler;
    }

    public static void init() {

        configHandler = new TConfigHandler<>(EMFConfig::new, MOD_ID, "EMF");
        ETF.registerConfigHandler(configHandler);

        ETFEntityRenderState.setEtfRenderStateConstructor("for EMF",
                etf -> new EMFEntityRenderStateViaReference((EMFEntity) etf));

        LogManager.getLogger().info("Loading Entity Model Features, " + randomQuip());
        //init data manager
        EMFManager.getInstance();

        //register EMF random properties to ETF
        ETFApi.registerCustomRandomPropertyFactory(MOD_ID,
                RandomProperties.RandomPropertyFactory.of("modelRule",
                        "entity_model_features.rule_property",
                        ModelRuleIndexProperty::getPropertyOrNull),
                RandomProperties.RandomPropertyFactory.of("modelSuffix",
                        "entity_model_features.suffix_property",
                        ModelSuffixProperty::getPropertyOrNull),
                RandomProperties.RandomPropertyFactory.of("var",
                        "entity_model_features.var_property",
                        EntityVariableFloatProperty::getPropertyOrNull),
                RandomProperties.RandomPropertyFactory.of("varb",
                        "entity_model_features.varb_property",
                        EntityVariableBooleanProperty::getPropertyOrNull),
                RandomProperties.RandomPropertyFactory.of("global_var",
                        "entity_model_features.global_var_property",
                        GlobalVariableFloatProperty::getPropertyOrNull),
                RandomProperties.RandomPropertyFactory.of("global_varb",
                        "entity_model_features.global_varb_property",
                        GlobalVariableBooleanProperty::getPropertyOrNull));

        ETFConfigWarnings.registerConfigWarning(new ETFConfigWarning.Simple(
                "ebe_emf",
                () -> EMFManager.getInstance().wasEBEModified(),
                "entity_model_features.config.ebe_warn.1",
                "entity_model_features.config.ebe_warn.2", null){
            @Override
            public String getSubTitle() {
                var ebe = EMFManager.getInstance().EBE_JEMS_FOUND_LAST;
                var timer = System.currentTimeMillis() % 9000D;
                if (ebe.isEmpty() || timer < 3000) return super.getSubTitle();

                if (timer < 6000) return Component.translatable("entity_model_features.config.ebe_warn.3").getString() + ebe;

                return Component.translatable("entity_model_features.config.ebe_warn.4").getString();
            }
        });
        ETFConfigWarnings.registerConfigWarning(new ETFConfigWarning.Simple(
                "emf_load",
                () -> !EMFManager.getInstance().loadingExceptions.isEmpty(),
                "entity_model_features.config.load_warn.1",
                "entity_model_features.config.load_warn.2", null));


        //register EMF physics mod hook
//todo        RagdollMapper.addHook(new EMFCustomRagDollHookTest());

        //#if !FORGE && MC >= 12101
        if (ETF.isThisModLoaded("player_animation_library")) {
            try {
                EMFAnimationApi.registerPauseCondition(PALCompat::shouldPauseEntityAnim);
                if (ETF.isThisModLoaded("bendable_cuboids")) {
                    EMFAnimationApi.registerVanillaModelCondition(PALCompat::shouldPauseEntityAnim);
                }
            } catch (Exception ignored) {}
        }
        //#endif

        RealCameraCompat.init();

        //#if MC >= 1.21.9
        ETFSubmitData.DATA_IN.add((data, vanilla)->{

            var state = EMFState.state();
            if (state != null) {
                var pose = state.getBipedPose();
                if (pose != null && pose.applyToSubmit) {
                    data.data.put("bipedPose", state.getBipedPose());
                }
            }

            if (vanilla.model() instanceof IEMFModel emfModel && emfModel.emf$isEMFModel()) { // phases are only read for EMF models
                if (EMFState.isMainPhase) data.data.put("isMainModelPhase", true);
                if (EMFState.isLayerPhase) data.data.put("isLayerModelPhase", true);
            }

            var statics = EMFState.captureStatics();
            if (!statics.isDefault()) data.data.put("statics", statics);

            EMFModelPartRoot emfRoot = vanilla.model().root() instanceof EMFModelPartRoot ? (EMFModelPartRoot) vanilla.model().root() : null;
            if (emfRoot != null) {
                data.data.put("modelVariant", state != null && state.isLevellessBlockEntity() ? 1 : emfRoot.currentModelVariant);
            }
        });

        //#if MC >= 26.2
        ETFSubmitData.DATA_OUT.add((data, vanilla)->{
            // Replaces logic for model part submits that now wrap in simple models
            if (vanilla.model().root() instanceof EMFModelPartVanilla partVanilla && partVanilla.getRoot() != partVanilla) {
                EMFManager.getInstance().entityRenderCount++; // TODO still needed?
            }
        });
        //#endif

        //#endif
    }

    //mod menu config screen factory
    public static Screen getConfigScreen(Screen parent) {
        return getConfigScreen(null, parent);
    }

    //forge config screen factory
    public static Screen getConfigScreen(Minecraft ignored, Screen parent) {
        return ETF.getConfigScreen(parent);
    }

    public static boolean testForForgeLoadingError() {
        if (!testedForge) {
            testedForge = true;
            // this is required for forge
            // if forge detects a missing dependency it decides that access wideners are dumb and won't load them...
            // this would be all fine and dandy usually as forge shows a warning about the missing mods right after it finishes loading the game
            // however EMF mixins to the game loading before this...
            // EMF relies on access widening...
            // EMF crashes...
            // users think its EMF's fault when really it's an entirely unrelated mod missing a dependency...
            // thanks Forge.
            // this method gets called to cancel out of every game loading stage mixin in the case of this forge issue
            // so that forge can at the very least survive long enough to tell users the real reason the game won't work
            try {
                EMFManager.getInstance();
            } catch (IncompatibleClassChangeError error) {
                if (error.getMessage().contains("cannot inherit from final class")) {
                    EMF.forgeHadLoadingError = true;
                    EMFUtils.logError(
                            "EMF has crashed due to a (probably) unrelated forge dependency error,\n EMF has been disabled so the true culprit will be sent to users after game load:\n"
                                    + error.getMessage());
                } else {
                    //throw the error if it's something we were not expecting
                    throw error;
                }
            }
        }

        return forgeHadLoadingError;
    }

    private static String randomQuip() {
        String[] quips = {
                "special thanks to Cody, top donator!",
                "your third cousin's, dog's, previous owner's, uncle's, old boss's, fifth favourite mod!",
                "breaking your resource packs since April 1st 2023.",
                "not fit for consumption in Portugal.",
                "one of the mods ever made!",
                ",serutaeF ledoM ytitnE gnidoaL",
                "did you know if you turn off the lights and whisper 'OptiFine' 3 times you will lose 20fps.",
                "now compatible with Minecraft Legends!",
                "now available for Terraria!",
                "OptiFine's weirder younger half-brother that runs around making train models.",
                "(:",
                "0% Opti, 70% Fine.",
                "yes EMF breaks your resource pack, on purpose >:). There are 300 lines of code dedicated just for detecting if it is you specifically and if your favourite resource pack is installed, then EMF breaks it >:)\n/s",
                "we get there when we get there.",
                "the ETA is a lie.",
                "allegedly compatible with the OptiFine format.",
                "now compatible with every mod, except all the ones that aren't...",
                "100% of the time it works 90% of the time!",
                "now moving all models 0.00001 blocks to the left every 4 seconds.",
                "PI = " + ((float) Math.PI) + " and you can't convince me otherwise.",
                "90 =" + ((float) Math.toRadians(90)) + "!",
                "making those animations fresh since 1862!",
                "Trabee got the flu!",
                "is this 'EPF' in the room with us now?"
        };
        return quips[new Random().nextInt(quips.length)];
    }


}
