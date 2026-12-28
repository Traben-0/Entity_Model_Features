package traben.entity_model_features.models;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.ResourceLocationException;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.MutableTriple;
import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.EMF;
import traben.entity_model_features.EMFException;
import traben.entity_model_features.EMFManager;
import traben.entity_model_features.models.animation.AnimSetupContext;
import traben.entity_model_features.models.animation.EMFAnimationHandler;
import traben.entity_model_features.models.animation.math.asm.ASMParser;
import traben.entity_model_features.models.animation.math.expression_tree.MathComponent;
import traben.entity_model_features.models.animation.math.expression_tree.MathExpressionParser;
import traben.entity_model_features.models.animation.math.expression_tree.OldEMFAnimationHandler;
import traben.entity_model_features.models.animation.math.variables.EMFModelOrRenderVariable;
import traben.entity_model_features.models.jem_objects.EMFJemData;
import traben.entity_model_features.models.parts.EMFModelPart;
import traben.entity_model_features.models.parts.EMFModelPartRoot;
import traben.entity_model_features.models.parts.EMFModelPartVanilla;
import traben.entity_model_features.utils.EMFDirectoryHandler;
import traben.entity_model_features.utils.EMFResourceCaching;
import traben.entity_model_features.utils.EMFUtils;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import static traben.entity_model_features.models.animation.math.expression_tree.MathExpressionParser.NULL_EXPRESSION;

public class EMFModelHandler {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    //#if MC < 26.1
    private static final Pattern BABY_NAME_PATTERN = Pattern.compile(".*_baby($|_\\w*)");
    //#endif
    private static final Pattern COLLAR_NAME_PATTERN = Pattern.compile(".*_collar($|_\\w*)");
    private static final Pattern INVALID_PATH_CHARS = Pattern.compile("[^a-z0-9/._-]");

    private final EMFManager manager;

    private final Map<ModelLayerLocation, Integer> amountOfLayerAttempts = new ConcurrentHashMap<>();
    private boolean traderLlamaHappened = false;
    @Nullable private String lastUndeadHorse = null;

    public EMFModelHandler(final EMFManager manager) {
        this.manager = manager;
    }

    public static EMFModelHandler getInstance() {
        return EMFManager.getInstance().getModelHandler();
    }

    // package-private for unit tests
    boolean isLayerCreationSpammed(final ModelLayerLocation layer) {
        int previousAttempts = amountOfLayerAttempts.merge(layer, 1, Integer::sum);
        if (previousAttempts <= 100) return false;
        if (previousAttempts == 101) {
            EMFUtils.logError("model attempted creation more than 100 times {" + layer.toString() + "]. EMF is now ignoring this model. Please inform the mod maker that this is not how entity models are meant to be utilised. They should ALWAYS be stored and reused.");
        }
        return true;
    }

    public ModelPart injectIntoModelRootGetter(final ModelLayerLocation layer, final ModelPart root) {
        final var config = EMF.config().getConfig();

        final var allowedCEM = config.allowedCEM;
        if (!allowedCEM.isOn()) return root;

        if (!EMF.isLoadingPhase && isLayerCreationSpammed(layer)) return root;

        final String currentSpecifiedModelLoading = manager.currentSpecifiedModelLoading.get();
        final boolean hasSpecifiedModel = !currentSpecifiedModelLoading.isBlank()
                && !currentSpecifiedModelLoading.startsWith("emf$");

        final var layerModel = layer.
                //#if MC >= 12102
                model();
                //#else
                //$$ getModel();
                //#endif
        final String layerName = layer.
                //#if MC >= 12102
                layer();
                //#else
                //$$ getLayer();
                //#endif
        final boolean isMainLayer = "main".equals(layerName);

        final String layerPath = layerModel.getPath();
        final String originalLayerBase = layerPath.endsWith("_baby") ? layerPath.substring(0, layerPath.length() - "_baby".length()) : layerPath;
        final String originalLayerName = isMainLayer ? layerPath : layerPath + "_" + layerName;

        EMFModel_ID mobNameForFileAndMap = new EMFModel_ID(hasSpecifiedModel ? currentSpecifiedModelLoading : layerPath);

        try {
            EMFManager.lastCreatedRootModelPart = null;
            final boolean printing = config.logModelCreationData;

            if (!isMainLayer) {
                mobNameForFileAndMap.setBoth(mobNameForFileAndMap.getfileName() + "_" + layerName);
            }

            final boolean modded = !"minecraft".equals(layerModel.getNamespace());
            if (modded) {
                if (!allowedCEM.allowsUnknowns()) return root;
                mobNameForFileAndMap.setBoth(INVALID_PATH_CHARS.matcher(originalLayerName.toLowerCase()).replaceAll("_"));
                mobNameForFileAndMap.namespace = layerModel.getNamespace();
            } else {
                if (!allowedCEM.allowsKnown()) return root;
                remapVanillaModelId(mobNameForFileAndMap, originalLayerName, isMainLayer, currentSpecifiedModelLoading, hasSpecifiedModel, root, printing);
            }

            if (config.automaticModelExporting && currentSpecifiedModelLoading.contains(":")) {
                EMFUtils.log("EMF modifiable modded block entity model identified during loading: " + mobNameForFileAndMap.getfileName() + ".jem");
            }

            //if file name isn't valid for identifiers
            //uses the static Identifier method to be influenced by other mods affecting resource name validity
            if (!ResourceLocation.isValidPath(mobNameForFileAndMap.getfileName() + ".jem")) {
                String newValidPath = INVALID_PATH_CHARS.matcher(mobNameForFileAndMap.getfileName()).replaceAll("_");
                mobNameForFileAndMap.setFileName(newValidPath);
            }

            ///jem name is final and correct from here
            mobNameForFileAndMap.finishAndPrepAutomatedFallbacks();

            ///jem name and fallbacks are final and correct from here and there are no blank fallbacks
            if (mobNameForFileAndMap.getfileName().isBlank()) {
                if (mobNameForFileAndMap.hasFallbackModels()){
                    mobNameForFileAndMap = Objects.requireNonNull(mobNameForFileAndMap.getNextFallbackModel(0));
                } else if (!originalLayerName.isBlank()){
                    mobNameForFileAndMap.setFileName(originalLayerName);
                } else {
                    throw new EMFException("Model name is blank, for input layer: "+ layer);
                }
            }

            if (!allowedCEM.allowsAll()) {
                boolean known = EMFModelMappings.isKnownMapping(mobNameForFileAndMap);
                boolean allowed = known ? allowedCEM.allowsKnown() : allowedCEM.allowsUnknowns();
                if (!allowed) return root;
            }

            //cache the layers for the model
            manager.cache_LayersByModelName.put(mobNameForFileAndMap.getCacheID(), Pair.of(mobNameForFileAndMap, layer));

            if (printing) EMFUtils.log(" > checking if: [" + mobNameForFileAndMap + "], is allowed as a model name.");
            if (config.isModelDisabled(mobNameForFileAndMap.getMapId())) {
                if (printing)
                    EMFUtils.logWarn(" > Vanilla model used for: [" + mobNameForFileAndMap + "], because it is disabled in EMF's settings or via the API.");//original name
                insertKnownMappings(root, mobNameForFileAndMap);
                return root;
            }

            // construct simple map for modded or unknown entities
            final Map<String, String> optifinePartNameMap = EMFModelMappings.getMapOf(mobNameForFileAndMap, root);

            if (printing)
                EMFUtils.log(" >> EMF trying to find model: " + mobNameForFileAndMap.getNamespace() + ":optifine/cem/" + mobNameForFileAndMap + ".jem");

            final var best = getJemAndContext(printing, mobNameForFileAndMap, originalLayerBase);

            //try with fallback models, in order
            mobNameForFileAndMap.forEachFallback((fallbackModelId) -> {
                if (printing)
                    EMFUtils.log(" >> EMF trying to find fallback model: " + fallbackModelId.getNamespace() + ":optifine/cem/" + fallbackModelId + ".jem");

                var fallback = getJemAndContext(printing, fallbackModelId, originalLayerBase);

                EMFJemData bestJem = best.getLeft();
                EMFJemData fallbackJem = fallback.getLeft();

                boolean bestIsInvalid = bestJem == null && best.getMiddle().getRight() == null;
                boolean fallbackIsInHigherPack = bestJem != null && fallbackJem != null
                        && fallbackJem.directoryContext.packIndex() > bestJem.directoryContext.packIndex();

                if (bestIsInvalid || fallbackIsInHigherPack) {
                    best.setLeft(fallbackJem);
                    best.setMiddle(fallback.getMiddle());
                    best.setRight(fallbackModelId);
                }
            });

            final EMFJemData jemData = best.getLeft();
            final var directoryContextBaseAndVariant = best.getMiddle();
            final EMFModel_ID finalMapData = best.getRight();

            final boolean hasVariants = directoryContextBaseAndVariant.getRight() != null;

            if (jemData != null || hasVariants) {
                //we do have custom models

                //abort with message if we have variant models and no base model and the setting to require this like OptiFine is set
                if (jemData == null && config.enforceOptifineVariationRequiresDefaultModel_v2) {
                    EMFUtils.logWarn("The model [" + finalMapData.getfileName() + "] has variation but does not have a default 'base' model, this is not allowed in the OptiFine format.\nYou may disable this requirement in EMF in the 'model > options' settings. Though it is usually best to preserve OptiFine compatibility.\nYou can get a default model by exporting it in the EMF settings via 'models > allmodels > *model* > export'");
                } else {
                    EMFModelPartRoot emfRoot = createEmfRoot(root, jemData, hasVariants, directoryContextBaseAndVariant,
                            finalMapData, optifinePartNameMap, originalLayerBase, modded);

                    if (emfRoot.containsCustomModel) {
                        EMFManager.lastCreatedRootModelPart = emfRoot;

                        // set EBE config if required
                        manager.markEBEJemFoundIfRequired();

                        if ("armor_stand".equals(mobNameForFileAndMap.getMapId())) {
                            hideArmorStandHat(emfRoot);
                        }

                        // finished
                        if (printing) EMFUtils.logWarn(" > EMF model used for: " + mobNameForFileAndMap);
                        return emfRoot; // tada :)
                    }
                }
            }

            if (printing) EMFUtils.logWarn(" > Vanilla model used for: " + mobNameForFileAndMap);
            insertKnownMappings(root, mobNameForFileAndMap);
            return root;
        } catch (Exception e) {
            EMFUtils.logWarn("default model returned for " + layer + " due to exception: " + e);
            e.printStackTrace();
            insertKnownMappings(root, mobNameForFileAndMap);
            EMFException.recordException(e);
            return root;
        }
    }

    private EMFModelPartRoot createEmfRoot(
            final ModelPart root,
            final @Nullable EMFJemData jemData,
            final boolean hasVariants,
            final ImmutablePair<EMFDirectoryHandler, EMFDirectoryHandler> directoryContextBaseAndVariant,
            final EMFModel_ID finalMapData,
            final Map<String, String> optifinePartNameMap,
            final String originalLayerBase,
            final boolean modded
    ) throws Exception {
        // specification for the optifine map
        // only used for tadpole head parts currently as optifine actually uses the root as the body
        final Set<String> optifinePartNames = new HashSet<>();
        optifinePartNameMap.forEach((optifine, vanilla) -> {
            if (!optifine.equals("EMPTY")) {
                optifinePartNames.add(vanilla);
            }
        });

        final EMFModelPartRoot emfRoot = new EMFModelPartRoot(finalMapData, Objects.requireNonNullElseGet(directoryContextBaseAndVariant.getLeft(), directoryContextBaseAndVariant::getRight), root, optifinePartNames, new HashMap<>());
        if (jemData != null) {
            emfRoot.addAndSetVariantOfJem(jemData, 1);
            setupAnimationsFromJemToModel(jemData, emfRoot, 1);
            emfRoot.containsCustomModel = true;
            if (hasVariants) {
                emfRoot.discoverAndInitVariants(originalLayerBase, directoryContextBaseAndVariant.getRight());
            } else if (!modded && jemData.directoryContext.isSubFolder && EMF.config().getConfig().enforceOptifineSubFoldersVariantOnly) {
                EMFUtils.logError("Error loading [" + jemData.directoryContext.getFinalFileLocation() + "] as it is in a subfolder but does not have any variants. This is not allowed in the OptiFine format. You may disable this requirement in EMF's settings at 'model > OptiFine settings'. Though it is usually best to preserve OptiFine compatibility.");
                throw new Exception("Subfolder without variants, OptiFine compat enabled");
            }
        } else {
            emfRoot.setVariant1ToVanilla0();
            emfRoot.discoverAndInitVariants(originalLayerBase, directoryContextBaseAndVariant.getRight());
        }

        //reset any variant state weirdness
        emfRoot.setVariantStateTo(1);
        return emfRoot;
    }

    private static void insertKnownMappings(final ModelPart root, final EMFModel_ID modelId) {
        // always true in game thanks to MixinModelPart, but not in unit tests where mixins are not applied
        if (root instanceof IEMFModelNameContainer container) container.emf$insertKnownMappings(modelId);
    }

    private static void hideArmorStandHat(final EMFModelPartRoot emfRoot) {
        try {
            //#if MC >= 1.21.2
            var toHide = (EMFModelPartVanilla) emfRoot.getChild("head").getChild("hat");
            //#else
            //$$ var toHide = (EMFModelPartVanilla) emfRoot.getChild("hat");
            //#endif

            toHide.allKnownStateVariants.entrySet().forEach(entry ->
                    entry.setValue(entry.getValue().copy(false))
            );
            toHide.visible = false;
        } catch (Exception ignored) {}
    }

    // package-private for unit tests
    void remapVanillaModelId(
            final EMFModel_ID mobNameForFileAndMap,
            final String originalLayerName,
            final boolean isMainLayer,
            final String currentSpecifiedModelLoading,
            final boolean hasSpecifiedModel,
            final ModelPart root,
            final boolean printing
    ) throws EMFException {
        boolean isBaby = false;

        //wolf_baby_collar

        //#if MC >= 12102

        // OptiFine uses reversed naming order
        if (mobNameForFileAndMap.getfileName().endsWith("_armor_baby")) {
            mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback(
                    mobNameForFileAndMap.getfileName().replace("_armor_baby", "_baby_armor"));
        }

        //#if MC < 26.1
        final String nameForBabyCheck = mobNameForFileAndMap.getfileName();
        if (BABY_NAME_PATTERN.matcher(nameForBabyCheck).matches()
                // Exclude these baby variants from falling back
                && !nameForBabyCheck.startsWith("horse_baby")
                && !nameForBabyCheck.startsWith("skeleton_horse_baby")
                && !nameForBabyCheck.startsWith("zombie_horse_baby")
                && !nameForBabyCheck.startsWith("mule_baby")
                && !nameForBabyCheck.startsWith("donkey_baby")
        ) {
            mobNameForFileAndMap.addFallbackModel(removeFirst(nameForBabyCheck, "_baby"));
            isBaby = true;
        }
        //#endif

        //wolf_baby_collar, wolf_collar
        //#endif

        final String filename = mobNameForFileAndMap.getfileName();
        if (COLLAR_NAME_PATTERN.matcher(filename).matches()) {
            String baseName = removeFirst(filename, "_collar");
            mobNameForFileAndMap.addFallbackModel(baseName);
            //wolf_baby_collar, wolf_collar, wolf_baby
            if (isBaby) {
                mobNameForFileAndMap.addFallbackModel(removeFirst(baseName, "_baby"));
            }
            //wolf_baby_collar, wolf_collar, wolf_baby, wolf
        }

        if (filename.startsWith("zombie_horse") || filename.startsWith("skeleton_horse")) {
            lastUndeadHorse = filename;
        }

        mobNameForFileAndMap.resetCacheID();

        //#if MC >= 12109
        if (originalLayerName.endsWith("_helmet")) {
            mobNameForFileAndMap.setMapIdAndAddFallbackModel("helmet");
            return;
        } else if (originalLayerName.endsWith("_chestplate")) {
            mobNameForFileAndMap.setMapIdAndAddFallbackModel("chestplate");
            return;
        } else if (originalLayerName.endsWith("_leggings")) {
            // 26.1+ baby armor meshes have their leggings body cube in a separate "waist" part
            mobNameForFileAndMap.setMapIdAndAddFallbackModel(root.hasChild("waist") ? "leggings_baby" : "leggings", "leggings");
            return;
        } else if (originalLayerName.endsWith("_boots")) {
            mobNameForFileAndMap.setMapIdAndAddFallbackModel("boots");
            return;
        }
        //#endif

        switch (originalLayerName) {
            //#if MC >= 26.1
            //$$ case "cold_pig_baby" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("pig_baby");
            //$$ case "warm_pig_baby" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("pig_baby");
            //$$ case "cold_cow_baby" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("cow_baby");
            //$$ case "warm_cow_baby" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("cow_baby");
            //$$ case "cold_chicken_baby" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("chicken_baby");
            //$$ case "warm_chicken_baby" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("chicken_baby");
            //#endif

            case "parrot_shoulder" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("parrot");
            //#if MC >= 1.21.11
            //$$ // camel husks reuse the camel main layers, but have their own saddle layers
            //$$ case "camel" -> {
            //$$     if (currentSpecifiedModelLoading.equals("emf$camel_husk"))
            //$$         mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("camel_husk").resetCacheID();
            //$$ }
            //$$ case "camel_baby" -> {
            //$$     if (currentSpecifiedModelLoading.equals("emf$camel_husk"))
            //$$         mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("camel_husk_baby").resetCacheID();
            //$$ }
            //#endif
            //#if MC > 26.1
            //$$ // No more adult fallback
            //$$ case "villager_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("villager").resetCacheID();
            //$$ case "villager_baby_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("villager_baby").resetCacheID();
            //$$ case "zombie_villager_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("zombie_villager").resetCacheID();
            //$$ case "zombie_villager_baby_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("zombie_villager_baby").resetCacheID();
            //#elseif MC >= 1.21.9
            case "villager_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("villager").resetCacheID();
            case "villager_baby_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("villager_baby").addFallbackModel("villager").resetCacheID();
            case "zombie_villager_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("zombie_villager").resetCacheID();
            case "zombie_villager_baby_no_hat" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("zombie_villager_baby").addFallbackModel("zombie_villager").resetCacheID();
            //#endif
            //#if MC >= 1.21.5
            case "cow" -> mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("temperate_cow");
            case "chicken" -> mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("temperate_chicken");
            case "pig" -> mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("temperate_pig");
            case "cow_baby" ->
                    mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("temperate_cow_baby");
            case "chicken_baby" ->
                    mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("temperate_chicken_baby");
            case "pig_baby" ->
                    mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("temperate_pig_baby");
            //#endif
            case "evoker" -> mobNameForFileAndMap.addFallbackModel("evocation_illager");
            case "evoker_fangs" -> mobNameForFileAndMap.addFallbackModel("evocation_fangs");
            case "vindicator" -> mobNameForFileAndMap.addFallbackModel("vindication_illager");
            case "bed_foot" -> mobNameForFileAndMap.setBoth("bed_foot").addFallbackModel("bed").resetCacheID();
            case "bed_head" -> mobNameForFileAndMap.setBoth("bed_head").addFallbackModel("bed").resetCacheID();
            case "book" -> {
                if (currentSpecifiedModelLoading.equals("enchanting_book")) {
                    mobNameForFileAndMap.setBoth("enchanting_book", "book")
                            .addFallbackModel("book")
                            .resetCacheID();
                } else {/* if(currentSpecifiedModelLoading.equals("lectern_book"))*/
                    mobNameForFileAndMap.setBoth("lectern_book", "book")
                            .addFallbackModel("book")
                            .resetCacheID();
                }
            }
            case "salmon_small", "salmon_large" -> mobNameForFileAndMap.addFallbackModel("salmon");
            case "breeze_wind_charge" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("wind_charge");
            case "creaking_transient" -> mobNameForFileAndMap.setMapIdAndAddFallbackModel("creaking");
            case "chest" -> {
                mobNameForFileAndMap.setBoth(
                        currentSpecifiedModelLoading.isBlank() ? "chest" : currentSpecifiedModelLoading, "chest");
                // copper chests share the regular chest renderer, so fall back to the regular chest model
                if (currentSpecifiedModelLoading.equals("copper_chest")) {
                    mobNameForFileAndMap.setMapIdAndAddFallbackModel("chest");
                }
                mobNameForFileAndMap.resetCacheID();
            }
            case "conduit_cage" -> mobNameForFileAndMap.setBoth("conduit_cage").addFallbackModel("conduit");
            case "conduit_eye" -> mobNameForFileAndMap.setBoth("conduit_eye").addFallbackModel("conduit");
            case "conduit_shell" ->
                    mobNameForFileAndMap.setBoth("conduit_shell").addFallbackModel("conduit");
            case "conduit_wind" -> mobNameForFileAndMap.setBoth("conduit_wind").addFallbackModel("conduit");
            case "creeper_armor" -> mobNameForFileAndMap.setBoth("creeper_charge");
            case "creeper_head" -> mobNameForFileAndMap.setBoth("head_creeper");
            case "decorated_pot_base" ->
                    mobNameForFileAndMap.setBoth("decorated_pot_base").addFallbackModel("decorated_pot");
            case "decorated_pot_sides" ->
                    mobNameForFileAndMap.setBoth("decorated_pot_sides").addFallbackModel("decorated_pot");
            case "double_chest_left" -> getDoubleChest(root, mobNameForFileAndMap, currentSpecifiedModelLoading, false, printing);
            case "double_chest_right" -> getDoubleChest(root, mobNameForFileAndMap, currentSpecifiedModelLoading, true, printing);
            case "dragon_skull" -> mobNameForFileAndMap.setBoth("head_dragon");
            case "ender_dragon" -> mobNameForFileAndMap.setBoth("dragon");
            case "leash_knot" -> mobNameForFileAndMap.setBoth("lead_knot");
            case "llama", "llama_baby" -> traderLlamaHappened = false;
            case "llama_decor" ->
                    mobNameForFileAndMap.setBoth(traderLlamaHappened ? "trader_llama_decor" : "llama_decor").resetCacheID();
            case "llama_baby_decor" -> {
                if (traderLlamaHappened) {
                    // replace the regular llama baby fallbacks, trader llamas should fall back to trader llama models
                    mobNameForFileAndMap.setBoth("trader_llama_baby_decor").clearFallbackModels();
                    //#if MC < 26.1
                    mobNameForFileAndMap.addFallbackModel("trader_llama_decor");
                    //#endif
                } else {
                    mobNameForFileAndMap.setBoth("llama_baby_decor");
                }
                mobNameForFileAndMap.resetCacheID();
            }
            case "chest_minecart", "command_block_minecart", "spawner_minecart", "tnt_minecart",
                 "furnace_minecart", "hopper_minecart" ->
                    mobNameForFileAndMap.setMapIdAndAddFallbackModel("minecart");
            case "piglin_head" -> mobNameForFileAndMap.setBoth("head_piglin");
            case "player_head" -> mobNameForFileAndMap.setBoth("head_player");
            case "player_slim" -> mobNameForFileAndMap.addFallbackModel("player");
            case "arrow" -> {
                if (currentSpecifiedModelLoading.equals("spectral_arrow")) {
                    mobNameForFileAndMap.setBoth("spectral_arrow")
                            .resetCacheID()
                            .addFallbackModel("arrow");
                }

            }
            case "boat_water_patch" -> {
                if (currentSpecifiedModelLoading.startsWith("emf$boat$")) {
                    String type = currentSpecifiedModelLoading.substring(9);
                    mobNameForFileAndMap.setBoth(type + "_boat_patch", "boat_patch").addFallbackModel("boat_patch").resetCacheID();
                    manager.currentSpecifiedModelLoading.set("");
                } else {
                    mobNameForFileAndMap.setBoth("boat_patch");
                }
            }
            case "pufferfish_big" -> mobNameForFileAndMap.setBoth("puffer_fish_big");
            case "pufferfish_medium" -> mobNameForFileAndMap.setBoth("puffer_fish_medium");
            case "pufferfish_small" -> mobNameForFileAndMap.setBoth("puffer_fish_small");
            case "shulker" -> {
                if (currentSpecifiedModelLoading.equals("shulker_box")) {
                    mobNameForFileAndMap.setBoth("shulker_box").resetCacheID();
                }
            }
            case "skeleton_skull" -> mobNameForFileAndMap.setBoth("head_skeleton");
            case "sheep_fur" -> mobNameForFileAndMap.setBoth("sheep_wool");//old vanilla name
            case "sheep_wool_undercoat", "sheep_baby_wool_undercoat" -> {
                mobNameForFileAndMap.addFallbackModel(originalLayerName.replace("_wool_undercoat", ""));
                //#if MC < 26.1
                if (originalLayerName.equals("sheep_baby_wool_undercoat")) {
                    mobNameForFileAndMap.addFallbackModel("sheep_wool_undercoat");
                    mobNameForFileAndMap.addFallbackModel("sheep");
                }
                //#endif
            }
            case "trader_llama", "trader_llama_baby" -> traderLlamaHappened = true;
            case "tropical_fish_large" -> mobNameForFileAndMap.setBoth("tropical_fish_b");
            case "tropical_fish_large_pattern" -> mobNameForFileAndMap.setBoth("tropical_fish_pattern_b");
            case "tropical_fish_small" -> mobNameForFileAndMap.setBoth("tropical_fish_a");
            case "tropical_fish_small_pattern" -> mobNameForFileAndMap.setBoth("tropical_fish_pattern_a");
            case "wither_skeleton_skull" -> mobNameForFileAndMap.setBoth("head_wither_skeleton");
            case "zombie_head" -> mobNameForFileAndMap.setBoth("head_zombie");
            case "undead_horse_armor" -> {
                if (lastUndeadHorse != null) {
                    mobNameForFileAndMap.pushNewMainModelAndMapIdAddingOldAsFallback(
                            lastUndeadHorse.replace("_baby", "") + "_armor").resetCacheID();
                }
            }
            case "undead_horse_baby_armor" -> {
                if (lastUndeadHorse != null) {
                    mobNameForFileAndMap.pushNewMainModelAndMapIdAddingOldAsFallback(
                            lastUndeadHorse.replace("_baby", "") + "_baby_armor").resetCacheID();
                }
            }
            default -> {
                if (hasSpecifiedModel) {
                    handleSpecified(mobNameForFileAndMap, originalLayerName, currentSpecifiedModelLoading);
                } else if (isMainLayer && originalLayerName.contains("/")) {
                    handleBoats(originalLayerName, mobNameForFileAndMap);
                }
            }
        }
    }

    private static void handleSpecified(EMFModel_ID mobNameForFileAndMap, String originalLayerName, String currentSpecifiedModelLoading) throws EMFException {
        switch (currentSpecifiedModelLoading) {
            case "sign", "hanging_sign" -> {
                //   sign/standing/oak.jem
                //   sign/wall/oak.jem
                //   hanging_sign/oak.jem
                // to oak_sign oak_wall_sign oak_hanging_sign

                String sign = originalLayerName.replace("sign/standing/", "")
                        .replace("sign/wall/", "")
                        .replace("hanging_sign/", "");

                if (originalLayerName.startsWith("sign/standing/")) {
                    sign += "_sign";
                    mobNameForFileAndMap.setFileName(sign)
                            .setMapIdAndAddFallbackModel("sign")
                            .resetCacheID();
                } else if (originalLayerName.startsWith("sign/wall/")) {
                    sign += "_wall_sign";
                    mobNameForFileAndMap.setFileName(sign)
                            .setMapIdAndAddFallbackModel("wall_sign")
                            .setMapIdAndAddFallbackModel("sign")
                            .resetCacheID();
                } else {
                    sign += "_hanging_sign";
                    mobNameForFileAndMap.setFileName(sign)
                            .setMapIdAndAddFallbackModel("hanging_sign")
                            .resetCacheID();
                }
            }
            default -> {

                if (EMF.config().getConfig().automaticModelExporting)
                    EMFUtils.log("EMF unknown modifiable block entity model identified during loading: " + currentSpecifiedModelLoading + ".jem");
                mobNameForFileAndMap.setFileName(currentSpecifiedModelLoading)
                        .setMapIdAndAddFallbackModel(currentSpecifiedModelLoading, originalLayerName)
                        .resetCacheID();
            }
        }
    }

    private static void handleBoats(final String originalLayerName, final EMFModel_ID mobNameForFileAndMap) throws EMFException {
        String jem;
        if (originalLayerName.startsWith("chest_boat/")) {
            jem = originalLayerName.startsWith("chest_boat/bamboo") ? "chest_raft" : "chest_boat";
        } else if (originalLayerName.startsWith("boat/")) {
            jem = originalLayerName.startsWith("boat/bamboo") ? "raft" : "boat";
        } else {
            return;
        }

        mobNameForFileAndMap.setMapIdAndAddFallbackModel(jem);
        String type = mobNameForFileAndMap.getfileName().split("/")[1];
        mobNameForFileAndMap.setFileName(type + "_" + jem)
                .resetCacheID();
    }

    private static MutableTriple<EMFJemData, ImmutablePair<EMFDirectoryHandler, EMFDirectoryHandler>, EMFModel_ID> getJemAndContext(boolean printing, EMFModel_ID mobNameForFileAndMap, String possibleBasePropertiesName) {
        EMFDirectoryHandler baseModelDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing,
                mobNameForFileAndMap.getNamespace(), mobNameForFileAndMap.getfileName(), ".jem");
        EMFDirectoryHandler propertiesOrSecondDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing,
                mobNameForFileAndMap.getNamespace(), mobNameForFileAndMap.getfileName(), ".properties");

        //try detect non properties variant
        if (propertiesOrSecondDir == null)
            propertiesOrSecondDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing, mobNameForFileAndMap.getNamespace(),
                    mobNameForFileAndMap.getfileName(), "2.jem");

        //discard the variation context if they are in a lower pack to the base model and not in matching sub folder locations
        //(variants in a sub folder of a non sub folder base model are allowed, like OptiFine)
        if (baseModelDir != null && !baseModelDir.validForThisBaseOrSubFolderVariants(propertiesOrSecondDir)) propertiesOrSecondDir = null;

        EMFJemData jemDataFirst = baseModelDir == null ? null : getJemDataWithDirectory(baseModelDir, mobNameForFileAndMap);

        //pack result
        return MutableTriple.of(jemDataFirst, ImmutablePair.of(baseModelDir, propertiesOrSecondDir), mobNameForFileAndMap);
    }

    private static void getDoubleChest(ModelPart root, EMFModel_ID mobNameForFileAndMap, String currentSpecifiedModelLoading, boolean isRight, boolean printing) throws EMFException {
        String thisSide = isRight ? "right" : "left";
        String otherSide = isRight ? "left" : "right";

        mobNameForFileAndMap.setBoth(currentSpecifiedModelLoading + "_large", "double_chest_" + thisSide);
        if (EMF.config().getConfig().doubleChestAnimFix) {
            if (printing)
                EMFUtils.log("injecting empty " + otherSide + " side parts into 'double chest' for animation purposes");
            Map<String, ModelPart> newChildren = new HashMap<>(root.children);
            newChildren.putIfAbsent("lid_" + otherSide, new ModelPart(List.of(), Map.of()));
            newChildren.putIfAbsent("base_" + otherSide, new ModelPart(List.of(), Map.of()));
            newChildren.putIfAbsent("knob_" + otherSide, new ModelPart(List.of(), Map.of()));
            root.children = newChildren; // mutable
        }
        mobNameForFileAndMap.addFallbackModel(mobNameForFileAndMap.namespace, mobNameForFileAndMap.getfileName());
        // copper chests share the regular chest renderer, so fall back to the regular chest models
        if (currentSpecifiedModelLoading.equals("copper_chest")) {
            mobNameForFileAndMap.addFallbackModel("chest_" + thisSide);
            mobNameForFileAndMap.addFallbackModel("chest_large");
        }
        mobNameForFileAndMap.setFileName(currentSpecifiedModelLoading + "_" + thisSide)
                .resetCacheID();
    }

    @Nullable
    public static EMFJemData getJemDataWithDirectory(EMFDirectoryHandler jemDirectory, EMFModel_ID mobModelIDInfo) {
        final EMFManager manager = EMFManager.getInstance();
        String pathOfJem = jemDirectory.getFinalFileLocation();
        EMFJemData cached = manager.cache_JemDataByFileName.get(pathOfJem);
        if (cached != null) return cached;

        final boolean print = EMF.config().getConfig().logModelCreationData;
        try {
            var jemLoc = EMFUtils.res(pathOfJem);
            var resourceManager = EMFResourceCaching.getResourceManager();
            if (!EMFResourceCaching.resourceExists(resourceManager, jemLoc)) {
                if (print) EMFUtils.log(pathOfJem + ", .jem read failed " + pathOfJem + " does not exist", false);
                return null;
            }
            if (print) EMFUtils.log(pathOfJem + ", .jem read success " + pathOfJem + " exists", false);
            Optional<Resource> res = resourceManager.getResource(jemLoc);
            if (res.isEmpty()) return null;
            EMFJemData jem;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.get().open()))) {
                jem = GSON.fromJson(reader, EMFJemData.class);
            }
            jem.prepare(jemDirectory, mobModelIDInfo);
            manager.anyJemLoaded = true;
            if (mobModelIDInfo.areBothSame())
                manager.cache_JemDataByFileName.put(pathOfJem, jem);
            return jem;
        } catch (ResourceLocationException | FileNotFoundException e) {
            if (print) EMFUtils.log(pathOfJem + ", .jem failed to load: " + e, false);
        } catch (Exception e) {
            EMFUtils.log(pathOfJem + ", .jem failed to load: " + e, false);
            //noinspection CallToPrintStackTrace
            e.printStackTrace();
            EMFException.recordException(e);
        }
        return null;
    }

    /**
     * Parts of models with known OptiFine part names are keyed by their OptiFine name in the animation part map
     * (e.g. {@code leg1} instead of {@code right_hind_leg}), these aliases also allow the vanilla names to be used in
     * animations.<p>
     * They must be kept apart from the part map, and only be used when a part id cannot be found in it at all.
     * Custom part ids are keyed as {@code EMF_<id>} and only found by the fallback lookups, so a vanilla name alias in
     * the part map would take priority over a custom part using that name, e.g. Fresh Animations' custom witch
     * {@code hat} part would be replaced by the vanilla witch hat ({@code headwear}).
     */
    static Map<String, EMFModelPart> getVanillaPartNameAliases(final Map<String, EMFModelPart> partsByHierarchicalId, final Map<String, String> optifinePartNameMap) {
        if (optifinePartNameMap.isEmpty()) return Map.of();
        Map<String, EMFModelPart> aliases = new HashMap<>();
        for (Map.Entry<String, EMFModelPart> entry : partsByHierarchicalId.entrySet()) {
            String[] segments = entry.getKey().split(":");
            boolean changed = false;
            for (int i = 0; i < segments.length; i++) {
                String vanilla = optifinePartNameMap.get(segments[i]);
                if (vanilla != null && !vanilla.isBlank() && !"EMPTY".equals(segments[i]) && !vanilla.equals(segments[i])) {
                    segments[i] = vanilla;
                    changed = true;
                }
            }
            if (changed) {
                aliases.putIfAbsent(String.join(":", segments), entry.getValue());
            }
        }
        aliases.keySet().removeAll(partsByHierarchicalId.keySet());
        return aliases;
    }

    public void setupAnimationsFromJemToModel(EMFJemData jemData, EMFModelPartRoot emfRootPart, int variantNum) {
        boolean printing = EMF.config().getConfig().logModelCreationData;

        HashMap<String, EMFModelPart> allPartsBySingleAndFullHeirachicalId = new HashMap<>();
        allPartsBySingleAndFullHeirachicalId.put("root", emfRootPart.getPartAnimatedAsRoot());
        Map<String, String> optifinePartNameMap = EMFModelMappings.getMapOf(emfRootPart.modelName, null);
        allPartsBySingleAndFullHeirachicalId.putAll(emfRootPart.getAllChildPartsAsAnimationMap("", variantNum, optifinePartNameMap));
        var vanillaPartNameAliases = getVanillaPartNameAliases(allPartsBySingleAndFullHeirachicalId, optifinePartNameMap);

        OldEMFAnimationHandler oldAnimationHandler = new OldEMFAnimationHandler(jemData.directoryContext.getFileNameWithType());
        var context = new AnimSetupContext(jemData.directoryContext.getFileNameWithType(), oldAnimationHandler, allPartsBySingleAndFullHeirachicalId, vanillaPartNameAliases);

        if (printing) {
            EMFUtils.log(" > finalAnimationsForModel =");
            for (List<LinkedHashMap<String, String>> animList : jemData.getAllTopLevelAnimationsByVanillaPartName().values()) {
                for (LinkedHashMap<String, String> animMap : animList) {
                    for (Map.Entry<String, String> entry : animMap.entrySet()) {
                        EMFUtils.log(" >> " + entry.getKey() + " = " + entry.getValue());
                    }
                }

            }
        }

        for (List<LinkedHashMap<String, String>> animList : jemData.getAllTopLevelAnimationsByVanillaPartName().values()) {
            for (LinkedHashMap<String, String> animMap : animList) {
                for (Map.Entry<String, String> animationLine : animMap.entrySet()) {
                    String animKey = animationLine.getKey();

                    if (printing)
                        EMFUtils.log("parsing animation value: [" + animKey + "]");

                    String[] animKeyParts = animKey.split("\\.");
                    String modelId = animKeyParts[0];
                    String modelVariable = animKeyParts[1];

                    EMFModelOrRenderVariable thisVariable = EMFModelOrRenderVariable.get(modelVariable);
                    if (thisVariable == null) thisVariable = EMFModelOrRenderVariable.getRenderVariable(animKey);

                    EMFModelPart thisPart = "render".equals(modelId) ? null : context.getModelFromHierarchicalId(modelId);

                    oldAnimationHandler.addAnimLineData(new EMFAnimationHandler.AnimLineData(
                            animKey,
                            animationLine.getValue(),
                            thisPart,
                            thisVariable
                    ));
                }
            }
        }

        if (oldAnimationHandler.lines().isEmpty()) return;

        EMFAnimationHandler asmHandler = null;
        manager.isAnimationValidationPhase = true;
        try {
            for (var line : oldAnimationHandler.lines()) {
                context.animKey = line.animKey;
                MathComponent emfCalculator = MathExpressionParser.getOptimizedExpression(line.expression, false, context);
                context.animKey = null;

                if (emfCalculator == NULL_EXPRESSION) {
                    EMFUtils.logError("animation was invalid: [" + line.animKey + "] = [" + line.expression + "] in model [" + oldAnimationHandler.modelName + "]");
                    return;
                } else {
                    oldAnimationHandler.addParsedLine(line, emfCalculator);
                }
            }
            // All animations have passed through the binary expression tree system and been validated, now ready for asm if we are using it

            if (EMF.config().getConfig().asmMaths) {
                asmHandler = ASMParser.getOrNull(oldAnimationHandler, context);
                if (asmHandler == null) {
                    EMFUtils.logError("ASM animation was invalid: for model [" + oldAnimationHandler.modelName + "]");
                    return;
                }
            }
        } finally {
            manager.isAnimationValidationPhase = false;
        }

        var handler = asmHandler == null ? oldAnimationHandler : asmHandler;

        if (handler.finishAndValidate())
            emfRootPart.receiveAnimationHandler(variantNum, handler);
    }

    // Faster than regex checks
    private static String removeFirst(final String value, final String target) {
        int index = value.indexOf(target);
        return index < 0 ? value : value.substring(0, index) + value.substring(index + target.length());
    }
}
