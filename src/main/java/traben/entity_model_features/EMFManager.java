package traben.entity_model_features;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.client.gui.components.toasts.SystemToast;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.apache.commons.lang3.tuple.MutableTriple;
import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.mod_compat.EBEConfigModifier;
import traben.entity_model_features.models.EMFModelMappings;
import traben.entity_model_features.models.EMFModel_ID;
import traben.entity_model_features.models.EMFPartialArmor;
import traben.entity_model_features.models.animation.AnimSetupContext;
import traben.entity_model_features.models.animation.EMFAnimationHandler;
import traben.entity_model_features.models.animation.math.expression_tree.OldEMFAnimationHandler;
import traben.entity_model_features.models.animation.math.expression_tree.MathComponent;
import traben.entity_model_features.models.animation.math.expression_tree.MathExpressionParser;
import traben.entity_model_features.models.animation.math.asm.ASMAnimationHandler;
import traben.entity_model_features.models.animation.math.asm.ASMParser;
import traben.entity_model_features.models.animation.math.asm.ASMVariableHandler;
import traben.entity_model_features.models.animation.math.methods.emf.NBTMethod;
import traben.entity_model_features.models.animation.math.variables.factories.GlobalVariableFactory;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.models.parts.EMFModelPart;
import traben.entity_model_features.models.parts.EMFModelPartRoot;
import traben.entity_model_features.models.IEMFModelNameContainer;
import traben.entity_model_features.models.animation.math.variables.EMFModelOrRenderVariable;
import traben.entity_model_features.models.jem_objects.EMFJemData;
import traben.entity_model_features.models.parts.EMFModelPartVanilla;
import traben.entity_model_features.utils.EMFDirectoryHandler;
import traben.entity_model_features.utils.EMFResourceCaching;
import traben.entity_model_features.utils.EMFUtils;
import traben.entity_model_features.utils.UEntityTypes;
import traben.entity_texture_features.ETF;
import traben.entity_texture_features.utils.ETFLruCache;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.ResourceLocationException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.block.entity.BlockEntityType;

import static traben.entity_model_features.models.animation.math.expression_tree.MathExpressionParser.NULL_EXPRESSION;


public class EMFManager {//singleton for data holding and resetting needs



    private static final Map<BlockEntityType<?>, String> EBETypes = Map.of(
            //#if MC < 26.2
            UEntityTypes.BED, "bed",
            //#endif
            UEntityTypes.CHEST, "chest",
            UEntityTypes.TRAPPED_CHEST, "chest",
            UEntityTypes.ENDER_CHEST, "chest",
            UEntityTypes.SHULKER_BOX, "shulker_box",
            UEntityTypes.BELL, "bell",
            UEntityTypes.SIGN, "sign",
            UEntityTypes.DECORATED_POT, "decorated_pot");

    public static EMFModelPartRoot lastCreatedRootModelPart = null;
    private static EMFManager self = null;
    public final boolean IS_PHYSICS_MOD_INSTALLED;
    public final boolean IS_EBE_INSTALLED;

    public final ETFLruCache.UUIDInteger lastModelRuleOfEntity;
    public final ETFLruCache.UUIDInteger lastModelSuffixOfEntity;
    public final Map<String, Set<EMFModelPartRoot>> rootPartsPerEntityTypeForDebug = new ConcurrentHashMap<>();

    public final Set<EMFModel_ID> modelsAnnounced = new HashSet<>();

    public final Map<String, Set<EMFModelPartRoot>> rootPartsPerEntityTypeForVariation = new ConcurrentHashMap<>();
    public final Map<String, EMFJemData> cache_JemDataByFileName = new HashMap<>();
    public boolean anyJemLoaded = false;
    public final Map<String, Pair<EMFModel_ID, ModelLayerLocation>> cache_LayersByModelName = new ConcurrentHashMap<>();
    public final Set<String> EBE_JEMS_FOUND_LAST = new HashSet<>();
    private final Map<ModelLayerLocation, Integer> amountOfLayerAttempts = new ConcurrentHashMap<>();
    private final Set<String> EBE_JEMS_FOUND = new HashSet<>();
    private final ArrayList<String> KNOWN_RESOURCEPACK_ORDER;
    public UUID entityForDebugPrint = null;
    public long entityRenderCount = 0;
    public boolean isAnimationValidationPhase = false;
    public final ThreadLocal<String> currentSpecifiedModelLoading = ThreadLocal.withInitial(() -> "");
    public BlockEntityType<?> currentBlockEntityTypeLoading = null;
    private boolean traderLlamaHappened = false;

    @Nullable private String lastUndeadHorse = null;

    public final List<Exception> loadingExceptions = new ArrayList<>();

    public void receiveException(Exception exception) {
        if (exception == null
                || exception.getMessage() == null
                || exception.getMessage().trim().equals("null")
        ) return;
        loadingExceptions.add(exception);
    }

    private EMFManager() {
        IS_PHYSICS_MOD_INSTALLED = ETF.isThisModLoaded("physicsmod");
        IS_EBE_INSTALLED = ETF.isThisModLoaded("enhancedblockentities");
        lastModelRuleOfEntity = new ETFLruCache.UUIDInteger();
        lastModelRuleOfEntity.defaultReturnValue(0);
        lastModelSuffixOfEntity = new ETFLruCache.UUIDInteger();
        lastModelSuffixOfEntity.defaultReturnValue(0);
        KNOWN_RESOURCEPACK_ORDER = new ArrayList<>();
        managerInstanceHash++;
    }

    private static int managerInstanceHash = 0;
    public static int getManagerInstanceHash() { return managerInstanceHash; }

    public static EMFManager getInstance() {
        if (self == null) self = new EMFManager();
        return self;
    }

    public static void resetInstance() {
        EMFUtils.log("Clearing data for reload.", false);
        EMF.config().loadFromFile();
        EMFModelMappings.UNKNOWN_MODEL_MAP_CACHE.clear();
        EMFResourceCaching.clearCache();
        NBTMethod.CACHE.clear();
        GlobalVariableFactory.clear();
        self = new EMFManager();
        EMFState.clear();
    }

    @Nullable
    public static EMFJemData getJemDataWithDirectory(EMFDirectoryHandler jemDirectory, EMFModel_ID mobModelIDInfo) {
        String pathOfJem = jemDirectory.getFinalFileLocation();
        if (EMFManager.getInstance().cache_JemDataByFileName.containsKey(pathOfJem)) {
            return EMFManager.getInstance().cache_JemDataByFileName.get(pathOfJem);
        }
        final boolean print = EMF.config().getConfig().logModelCreationData;
        try {
            var jemLoc = EMFUtils.res(pathOfJem);
            var resourceManager = Minecraft.getInstance().getResourceManager();
            if (!EMFResourceCaching.resourceExists(resourceManager, jemLoc)) {
                if (print) EMFUtils.log(pathOfJem + ", .jem read failed " + pathOfJem + " does not exist", false);
                return null;
            }
            if (print) EMFUtils.log(pathOfJem + ", .jem read success " + pathOfJem + " exists", false);
            Optional<Resource> res = resourceManager.getResource(jemLoc);
            if (res.isEmpty()) return null;
            Resource jemResource = res.get();
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            BufferedReader reader = new BufferedReader(new InputStreamReader(jemResource.open()));

            EMFJemData jem = gson.fromJson(reader, EMFJemData.class);
            reader.close();
            jem.prepare(jemDirectory, mobModelIDInfo);
            EMFManager.getInstance().anyJemLoaded = true;
            if (mobModelIDInfo.areBothSame())
                EMFManager.getInstance().cache_JemDataByFileName.put(pathOfJem, jem);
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

    public static EMFModelPart getModelFromHierarchicalId(String hierarchId, Map<String, EMFModelPart> map) {
        if (hierarchId == null || hierarchId.isBlank()) return null;

        EMFModelPart part = map.get(hierarchId);
        if (part == null) part = map.get("EMF_" + hierarchId);
        if (part != null) return part;

        //must search for hierarchical declaration
        for (Map.Entry<String, EMFModelPart> entry : map.entrySet()) {
            String key = entry.getKey();
            if (key.endsWith(":" + hierarchId) || key.endsWith(":EMF_" + hierarchId)) {
                return entry.getValue();
            }
            String[] parts = hierarchId.split(":");
            boolean allPartsMatch = Arrays.stream(parts)
                    .allMatch(partStr -> key.contains(partStr) || key.contains("EMF_" + partStr));

            String last = parts[parts.length - 1];
            if (allPartsMatch
                    && (key.equals(last) || key.endsWith(":" + last) || key.endsWith(":EMF_" + last))) {
                return entry.getValue();
            }
        }
        //all possible occurances should be accounted for above must be null
        //EMFUtils.logWarn("NULL animation hierachy id result of: " + hierarchId + "\n in " + map);
        return null;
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

    public boolean wasEBEModified() {
        return !EBE_JEMS_FOUND_LAST.isEmpty();
    }

    public ArrayList<String> getResourcePackList() {
        if (KNOWN_RESOURCEPACK_ORDER.isEmpty()) {
            var list = Minecraft.getInstance().getResourceManager().listPacks().toList();
            for (final PackResources pack : list) {
                this.KNOWN_RESOURCEPACK_ORDER.add(pack.packId());
            }
        }
        return KNOWN_RESOURCEPACK_ORDER;
    }

    public void modifyEBEIfRequired() {
        if (IS_EBE_INSTALLED && !EBE_JEMS_FOUND.isEmpty() && EMF.config().getConfig().allowEBEModConfigModify) {
            try {
                EBEConfigModifier.modifyEBEConfig(EBE_JEMS_FOUND);
            } catch (Exception | Error e) {
                EMFUtils.logWarn("EBE config modification issue: " + e);
                if (e instanceof Exception f) EMFException.recordException(f);
            }
        }
        EBE_JEMS_FOUND_LAST.clear();
        EBE_JEMS_FOUND_LAST.addAll(EBE_JEMS_FOUND);
        EBE_JEMS_FOUND.clear();
    }

    public ModelPart injectIntoModelRootGetter(final ModelLayerLocation layer, final ModelPart root) {
        final String currentSpecifiedModelLoading = this.currentSpecifiedModelLoading.get();

        var allowedCEM = EMF.config().getConfig().allowedCEM;
        if (!allowedCEM.isOn()) return root;

        if (!EMF.isLoadingPhase) {
            Integer creationsOfLayer = amountOfLayerAttempts.put(layer, amountOfLayerAttempts.getOrDefault(layer, 0) + 1);
            if (creationsOfLayer != null && creationsOfLayer > 64) {
                if (creationsOfLayer == 65) {
                    EMFUtils.logError("model attempted creation more than 64 times {" + layer.toString() + "]. EMF is now ignoring this model. Please inform the mod maker that this is not how entity models are meant to be utilised. They should ALWAYS be stored and reused.");
                }
                return root;
            }
        }


        String originalLayerName = layer.
        //#if MC >= 12102
        model()
        //#else
        //$$ getModel()
        //#endif
                .getPath();

        String originalLayerBase =  originalLayerName.replaceFirst("_baby$","");

        EMFModel_ID mobNameForFileAndMap = new EMFModel_ID(
                currentSpecifiedModelLoading.isBlank()
                        || currentSpecifiedModelLoading.startsWith("emf$") //key to not override
                        ? originalLayerName : currentSpecifiedModelLoading);

        try {
            EMFManager.lastCreatedRootModelPart = null;
            boolean printing = (EMF.config().getConfig().logModelCreationData);

            if (!"main".equals(layer.
                    //#if MC >= 12102
                    layer()
                    //#else
                    //$$ getLayer()
                    //#endif
            )) {
                mobNameForFileAndMap.setBoth(mobNameForFileAndMap.getfileName() + "_" + layer.
                        //#if MC >= 12102
                        layer()
                        //#else
                        //$$ getLayer()
                        //#endif
                );
                originalLayerName = originalLayerName + "_" + layer.
                        //#if MC >= 12102
                        layer()
                        //#else
                        //$$ getLayer()
                        //#endif
                ;
            }

            boolean modded;
            boolean isBaby = false;

            //add simple modded layer checks
            if (!"minecraft".equals(layer.
                    //#if MC >= 12102
                            model()
                    //#else
                    //$$ getModel()
                    //#endif
                    .getNamespace())) {
                modded = true;
                if (!allowedCEM.allowsUnknowns()) return root;

                //mobNameForFileAndMap.setBoth(("modded/" + layer.getId().getNamespace() + "/" + originalLayerName).toLowerCase().replaceAll("[^a-z0-9/._-]", "_"));
                mobNameForFileAndMap.setBoth(originalLayerName.toLowerCase().replaceAll("[^a-z0-9/._-]", "_"));
                mobNameForFileAndMap.namespace = layer.
                        //#if MC >= 12102
                                model()
                        //#else
                        //$$ getModel()
                        //#endif
                .getNamespace();
            } else {
                modded = false;
                if (!allowedCEM.allowsKnown()) return root;

                boolean skipSwitch = false;

                //wolf_baby_collar

                //#if MC >= 12102

                // OptiFine uses reversed naming order
                if (mobNameForFileAndMap.getfileName().endsWith("_armor_baby")) {
                    mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback(
                            mobNameForFileAndMap.getfileName().replace("_armor_baby", "_baby_armor"));
                }

                //#if MC < 26.1
                if (mobNameForFileAndMap.getfileName().matches(".*_baby($|_\\w*)")
                        // Exclude these baby variants from falling back
                        && !mobNameForFileAndMap.getfileName().startsWith("horse_baby")
                        && !mobNameForFileAndMap.getfileName().startsWith("skeleton_horse_baby")
                        && !mobNameForFileAndMap.getfileName().startsWith("zombie_horse_baby")
                        && !mobNameForFileAndMap.getfileName().startsWith("mule_baby")
                        && !mobNameForFileAndMap.getfileName().startsWith("donkey_baby")
                ) {
                    String adultName = mobNameForFileAndMap.getfileName().replaceFirst("_baby", "");
                    mobNameForFileAndMap.addFallbackModel(adultName);
                    isBaby = true;
                }
                //#endif

                //wolf_baby_collar, wolf_collar
                //#endif
                if (mobNameForFileAndMap.getfileName().matches(".*_collar($|_\\w*)")) {
                    String baseName = mobNameForFileAndMap.getfileName().replaceFirst("_collar", "");
                    mobNameForFileAndMap.addFallbackModel(baseName);
                    //wolf_baby_collar, wolf_collar, wolf_baby
                    if (isBaby) {
                        mobNameForFileAndMap.addFallbackModel(baseName.replaceFirst("_baby", ""));
                    }
                    //wolf_baby_collar, wolf_collar, wolf_baby, wolf
                }

                //#if MC >= 12109
                if (originalLayerName.endsWith("_helmet")) {
                    mobNameForFileAndMap.setMapIdAndAddFallbackModel("helmet"); skipSwitch = true;
                } else if (originalLayerName.endsWith("_chestplate")) {
                    mobNameForFileAndMap.setMapIdAndAddFallbackModel("chestplate"); skipSwitch = true;
                } else if (originalLayerName.endsWith("_leggings")) {
                    mobNameForFileAndMap.setMapIdAndAddFallbackModel("leggings"); skipSwitch = true;
                } else if (originalLayerName.endsWith("_boots")) {
                    mobNameForFileAndMap.setMapIdAndAddFallbackModel("boots"); skipSwitch = true;
                }
                //#endif

                var filename = mobNameForFileAndMap.getfileName();
                if (filename.startsWith("zombie_horse") || filename.startsWith("skeleton_horse")) {
                    lastUndeadHorse = filename;
                }

                mobNameForFileAndMap.resetCacheID();

                if (!skipSwitch) {
                    //vanilla model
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
                        //$$ case "camel" -> {
                        //$$     if (currentSpecifiedModelLoading.equals("camel_husk"))
                        //$$         mobNameForFileAndMap.pushNewMainModelAddingOldAsFallback("camel_husk").resetCacheID();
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
                        case "chest" -> mobNameForFileAndMap.setBoth(
                                currentSpecifiedModelLoading != null && !currentSpecifiedModelLoading.isBlank()
                                        ? currentSpecifiedModelLoading : "chest", "chest")
                                    .resetCacheID();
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
                        case "double_chest_left" -> getDoubleChest(root, mobNameForFileAndMap, false, printing);
                        case "double_chest_right" -> getDoubleChest(root, mobNameForFileAndMap, true, printing);
                        case "dragon_skull" -> mobNameForFileAndMap.setBoth("head_dragon");
                        case "ender_dragon" -> mobNameForFileAndMap.setBoth("dragon");
                        case "leash_knot" -> mobNameForFileAndMap.setBoth("lead_knot");
                        case "llama", "llama_baby" -> traderLlamaHappened = false;
                        case "llama_decor" ->
                                mobNameForFileAndMap.setBoth(traderLlamaHappened ? "trader_llama_decor" : "llama_decor").resetCacheID();
                        case "llama_baby_decor" ->
                                mobNameForFileAndMap.setBoth(traderLlamaHappened ? "trader_llama_baby_decor" : "llama_baby_decor").resetCacheID();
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
                                this.currentSpecifiedModelLoading.set("");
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
                                        lastUndeadHorse.replaceAll("_baby", "") + "_armor").resetCacheID();
                            }
                        }
                        case "undead_horse_baby_armor" -> {
                            if (lastUndeadHorse != null) {
                                mobNameForFileAndMap.pushNewMainModelAndMapIdAddingOldAsFallback(
                                        lastUndeadHorse.replaceAll("_baby", "") + "_baby_armor").resetCacheID();
                            }
                        }
                        default -> {
                            if (!currentSpecifiedModelLoading.isBlank() && !currentSpecifiedModelLoading.startsWith("emf$")) { //key to not override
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
                            } else if (originalLayerName.contains("/") && layer.
                                    //#if MC >= 12102
                                            layer()
                                    //#else
                                    //$$ getLayer()
                                    //#endif
                                    .equals("main")) {
                                handleBoats(originalLayerName, mobNameForFileAndMap);
                            }
                        }
                    }
                }
            }

            if (EMF.config().getConfig().automaticModelExporting
                    && !currentSpecifiedModelLoading.isBlank() && currentSpecifiedModelLoading.contains(":")) {
                EMFUtils.log("EMF modifiable modded block entity model identified during loading: " + mobNameForFileAndMap.getfileName() + ".jem");
            }

            //if file name isn't valid for identifiers
            //uses the static Identifier method to be influenced by other mods affecting resource name validity
            if (!ResourceLocation.isValidPath(mobNameForFileAndMap.getfileName() + ".jem")) {
                String newValidPath = mobNameForFileAndMap.getfileName().replaceAll("[^a-z0-9/_.-]", "_");
                mobNameForFileAndMap.setBoth(newValidPath, mobNameForFileAndMap.getMapId());
            }

            ///jem name is final and correct from here
            mobNameForFileAndMap.finishAndPrepAutomatedFallbacks();

            ///jem name and fallbacks are final and correct from here and there are no blank fallbacks
            if (mobNameForFileAndMap.getfileName().isBlank()){
                if(mobNameForFileAndMap.hasFallbackModels()){
                    mobNameForFileAndMap = mobNameForFileAndMap.getNextFallbackModel(0);
                } else if(!originalLayerName.isBlank()){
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

            if (mobNameForFileAndMap == null) return root;

            cache_LayersByModelName.put(mobNameForFileAndMap.getCacheID(), Pair.of(mobNameForFileAndMap, layer));
            //todo broke af mobNameForFileAndMap.forEachFallback((fallBack) -> cache_LayersByModelName.putIfAbsent(fallBack.getCacheID(), Pair.of(fallBack, layer)));



            if (printing) EMFUtils.log(" > checking if: [" + mobNameForFileAndMap + "], is allowed as a model name.");
            if (EMF.config().getConfig().isModelDisabled(mobNameForFileAndMap.getMapId())) {
                if (printing)
                    EMFUtils.logWarn(" > Vanilla model used for: [" + mobNameForFileAndMap + "], because it is disabled in EMF's settings or via the API.");//original name
                ((IEMFModelNameContainer) root).emf$insertKnownMappings(mobNameForFileAndMap);
                return root;
            }

            //construct simple map for modded or unknown entities
            Map<String, String> optifinePartNameMap = EMFModelMappings.getMapOf(mobNameForFileAndMap, root);

            if (printing)
                EMFUtils.log(" >> EMF trying to find model: " + mobNameForFileAndMap.getNamespace() + ":optifine/cem/" + mobNameForFileAndMap + ".jem");

            var modelDataAndContext = getJemAndContext(printing, mobNameForFileAndMap, originalLayerBase);

            //try with secondary model

//
            mobNameForFileAndMap.forEachFallback((fallbackModelId) -> {
                if (printing)
                    EMFUtils.log(" >> EMF trying to find fallback model: " + fallbackModelId.getNamespace() + ":optifine/cem/" + fallbackModelId + ".jem");

                var fallbackModelDataAndContext = getJemAndContext(printing, fallbackModelId, originalLayerBase);

                EMFJemData currentBestOrFirstModel = modelDataAndContext.getLeft();
                EMFJemData fallBackModel = fallbackModelDataAndContext.getLeft();

                boolean isFirstModelInValid = currentBestOrFirstModel == null && modelDataAndContext.getMiddle().getRight() == null;
                if (isFirstModelInValid ||
                        (currentBestOrFirstModel != null && fallBackModel != null && fallBackModel.directoryContext.packIndex() > currentBestOrFirstModel.directoryContext.packIndex())) {
                    //just use fallback if first is invalid or if the fallback model is in a higher resource pack
                    modelDataAndContext.setLeft(fallBackModel);
                    modelDataAndContext.setMiddle(fallbackModelDataAndContext.getMiddle());
                    modelDataAndContext.setRight(fallbackModelId);
                }
            });

            EMFJemData jemData = modelDataAndContext.getLeft();
            var directoryContextBaseAndVariant = modelDataAndContext.getMiddle();
            EMFModel_ID finalMapData = modelDataAndContext.getRight();

            boolean hasVariants = directoryContextBaseAndVariant.getRight() != null;

            if (jemData != null || hasVariants) {
                //we do have custom models

                //abort with message if we have variant models and no base model and the setting to require this like OptiFine is set
                if (jemData == null && EMF.config().getConfig().enforceOptifineVariationRequiresDefaultModel_v2) {
                    EMFUtils.logWarn("The model [" + finalMapData.getfileName() + "] has variation but does not have a default 'base' model, this is not allowed in the OptiFine format.\nYou may disable this requirement in EMF in the 'model > options' settings. Though it is usually best to preserve OptiFine compatibility.\nYou can get a default model by exporting it in the EMF settings via 'models > allmodels > *model* > export'");
                } else {
                    //specification for the optifine map
                    // only used for tadpole head parts currently as optifine actually uses the root as the body
                    Set<String> optifinePartNames = new HashSet<>();
                    optifinePartNameMap.forEach((optifine, vanilla) -> {
                        if (!optifine.equals("EMPTY")) {
                            optifinePartNames.add(vanilla);
                        }
                    });

                    EMFModelPartRoot emfRoot = new EMFModelPartRoot(finalMapData, Objects.requireNonNullElseGet(directoryContextBaseAndVariant.getLeft(), directoryContextBaseAndVariant::getRight), root, optifinePartNames, new HashMap<>());
                    if (jemData != null) {
                        emfRoot.addAndSetVariantOfJem(jemData, 1);
                        setupAnimationsFromJemToModel(jemData, emfRoot, 1);
                        emfRoot.containsCustomModel = true;
                        if (hasVariants) {
                            emfRoot.discoverAndInitVariants(originalLayerBase);
                        } else if (!modded && jemData.directoryContext.isSubFolder && EMF.config().getConfig().enforceOptifineSubFoldersVariantOnly) {
                            EMFUtils.logError("Error loading [" + jemData.directoryContext.getFinalFileLocation() + "] as it is in a subfolder but does not have any variants. This is not allowed in the OptiFine format. You may disable this requirement in EMF's settings at 'model > OptiFine settings'. Though it is usually best to preserve OptiFine compatibility.");
                            throw new Exception("Subfolder without variants, OptiFine compat enabled");
                        }
                    } else {
                        emfRoot.setVariant1ToVanilla0();
                        emfRoot.discoverAndInitVariants(originalLayerBase);
                    }
                    //reset any variant state weirdness
                    emfRoot.setVariantStateTo(1);

                    if (emfRoot.containsCustomModel) {
                        lastCreatedRootModelPart = emfRoot;

                        // set EBE config if required
                        if (IS_EBE_INSTALLED) {
                            if (currentBlockEntityTypeLoading != null && EBETypes.containsKey(currentBlockEntityTypeLoading)) {
                                EBE_JEMS_FOUND.add(EBETypes.get(currentBlockEntityTypeLoading));
                            }
                        }

                        try {
                            // armor stands do this once only in the constructor so EMF doesn't know about it
                            if (mobNameForFileAndMap.getMapId().equals("armor_stand")) {
                                //#if MC >= 1.21.2
                                var toHide = (EMFModelPartVanilla) emfRoot.getChild("head").getChild("hat");
                                //#else
                                //$$ var toHide = (EMFModelPartVanilla) emfRoot.getChild("hat");
                                //#endif

                                toHide.allKnownStateVariants.entrySet().forEach(entry ->
                                        entry.setValue(entry.getValue().copy(false))
                                );
                                toHide.visible = false;
                            }
                        } catch (Exception ignored) {}


                        //finished
                        if (printing) EMFUtils.logWarn(" > EMF model used for: " + mobNameForFileAndMap);
                        return emfRoot;//tada
                    }
                }
            }

            if (printing) EMFUtils.logWarn(" > Vanilla model used for: " + mobNameForFileAndMap);//original name
            ((IEMFModelNameContainer) root).emf$insertKnownMappings(mobNameForFileAndMap);
            return root;
        } catch (Exception e) {
            EMFUtils.logWarn("default model returned for " + layer + " due to exception: " + e);
            e.printStackTrace();
            ((IEMFModelNameContainer) root).emf$insertKnownMappings(mobNameForFileAndMap);
            EMFException.recordException(e);
            return root;
        }
    }

    public void reloadEnd(){
        if (EMF.config().getConfig().showReloadErrorToast && !loadingExceptions.isEmpty()){
            try {
                var toastManager = Minecraft.getInstance()
                    //#if MC >= 26.2
                    //$$ .gui.toastManager();
                    //#elseif MC >= 12102
                    .getToastManager();
                    //#else
                    //$$.getToasts();
                    //#endif
                SystemToast.add(toastManager,
                        //#if MC > 12002
                        SystemToast.SystemToastId.PERIODIC_NOTIFICATION
                        //#else
                        //$$ SystemToast.SystemToastIds.PERIODIC_NOTIFICATION
                        //#endif
                        ,
                        Component.translatable("entity_model_features.config.load_warn.1"),
                        Component.translatable("entity_model_features.config.load_warn.3"));
            }catch (Exception ignored){}
        }
    }

    private EMFPartialArmor armorParts = null;

    public @Nullable EMFPartialArmor getArmorParts(){
        //inits with first armor layer
        if (armorParts == null){
            armorParts = new EMFPartialArmor();
        }

        return armorParts;
    }

    private MutableTriple<EMFJemData, ImmutablePair<EMFDirectoryHandler, EMFDirectoryHandler>, EMFModel_ID> getJemAndContext(boolean printing, EMFModel_ID mobNameForFileAndMap, String possibleBasePropertiesName) {
        EMFDirectoryHandler baseModelDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing,
                mobNameForFileAndMap.getNamespace(), mobNameForFileAndMap.getfileName(), ".jem");
        EMFDirectoryHandler propertiesOrSecondDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing,
                mobNameForFileAndMap.getNamespace(), mobNameForFileAndMap.getfileName(), ".properties");

        // try fallback properties
//        if(!possibleBasePropertiesName.equals(mobNameForFileAndMap.getfileName())){
//            if (propertiesOrSecondDir == null && EMF.config().getConfig().allowOptifineFallbackProperties){
//                if(printing) EMFUtils.log(" > trying fallback / base .properties file: [" + possibleBasePropertiesName + ".properties]");
//                propertiesOrSecondDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing, mobNameForFileAndMap.getNamespace(),
//                        possibleBasePropertiesName, ".properties");
//            } else {
//                if(printing) EMFUtils.logWarn("The .properties file ["+mobNameForFileAndMap.getfileName()+
//                        ".properties] is different from the possible base properties file name that OptiFine might require ["
//                        +possibleBasePropertiesName+".properties]. Be aware this might not work with OptiFine. (Ignore this if it's an EMF only model)");
//            }
//        }

        //try detect non properties variant
        if (propertiesOrSecondDir == null)
            propertiesOrSecondDir = EMFDirectoryHandler.getDirectoryManagerOrNull(printing, mobNameForFileAndMap.getNamespace(),
                    mobNameForFileAndMap.getfileName(), "2.jem");

        //discard the variation context if they are in a lower pack to the base model and not in matching sub folder locations
        if (baseModelDir != null && !baseModelDir.validForThisBase(propertiesOrSecondDir)) propertiesOrSecondDir = null;

        EMFJemData jemDataFirst = baseModelDir == null ? null : getJemDataWithDirectory(baseModelDir, mobNameForFileAndMap);

        //pack result
        return MutableTriple.of(jemDataFirst, ImmutablePair.of(baseModelDir, propertiesOrSecondDir), mobNameForFileAndMap);
    }

    private void getDoubleChest(ModelPart root, EMFModel_ID mobNameForFileAndMap, boolean isRight, boolean printing) throws EMFException {
        String thisSide = isRight ? "right" : "left";
        String otherSide = isRight ? "left" : "right";

        mobNameForFileAndMap.setBoth(currentSpecifiedModelLoading.get() + "_large", "double_chest_" + thisSide);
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
        mobNameForFileAndMap.setFileName(currentSpecifiedModelLoading.get() + "_" + thisSide)
                .resetCacheID();
    }

    public void setupAnimationsFromJemToModel(EMFJemData jemData, EMFModelPartRoot emfRootPart, int variantNum) {

        boolean printing = EMF.config().getConfig().logModelCreationData;

        HashMap<String, EMFModelPart> allPartsBySingleAndFullHeirachicalId = new HashMap<>();
        allPartsBySingleAndFullHeirachicalId.put("root", emfRootPart);
        allPartsBySingleAndFullHeirachicalId.putAll(emfRootPart.getAllChildPartsAsAnimationMap("", variantNum, EMFModelMappings.getMapOf(emfRootPart.modelName, null)));

        OldEMFAnimationHandler oldAnimationHandler = new OldEMFAnimationHandler(jemData.directoryContext.getFileNameWithType());
        var context = new AnimSetupContext(jemData.directoryContext.getFileNameWithType(), oldAnimationHandler, allPartsBySingleAndFullHeirachicalId);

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

                    if (EMF.config().getConfig().logModelCreationData)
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
        isAnimationValidationPhase = true;
        try {
            Iterator<EMFAnimationHandler.AnimLineData> animMapIterate = oldAnimationHandler.lines().iterator();

            while (animMapIterate.hasNext()) {
                var line = animMapIterate.next();
                context.animKey = line.animKey;
                MathComponent emfCalculator = MathExpressionParser.getOptimizedExpression(line.expression, false, context);
                context.animKey = null;

                if (emfCalculator == NULL_EXPRESSION) {
                    EMFUtils.logError("animation was invalid: [" + line.animKey + "] = [" + line.expression + "] in model [" + oldAnimationHandler.modelName + "]");
                    isAnimationValidationPhase = false;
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
                    isAnimationValidationPhase = false;
                    return;
                }
            }
        } finally {
            isAnimationValidationPhase = false;
        }

        var handler = asmHandler == null ? oldAnimationHandler : asmHandler;

        if (handler.finishAndValidate())
            emfRootPart.receiveAnimationHandler(variantNum, handler);
    }
}
