package traben.entity_model_features;

import it.unimi.dsi.fastutil.Pair;
import net.minecraft.client.gui.components.toasts.SystemToast;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.mod_compat.EBEConfigModifier;
import traben.entity_model_features.models.EMFModelMappings;
import traben.entity_model_features.models.EMFModelHandler;
import traben.entity_model_features.models.EMFModel_ID;
import traben.entity_model_features.models.EMFPartialArmor;
import traben.entity_model_features.models.animation.math.methods.emf.NBTMethod;
import traben.entity_model_features.models.animation.math.variables.factories.GlobalVariableFactory;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.models.parts.EMFModelPartRoot;
import traben.entity_model_features.models.jem_objects.EMFJemData;
import traben.entity_model_features.utils.EMFResourceCaching;
import traben.entity_model_features.utils.EMFUtils;
import traben.entity_model_features.utils.UEntityTypes;
import traben.entity_texture_features.ETF;
import traben.entity_texture_features.utils.ETFLruCache;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;


public class EMFManager {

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
    private final Set<String> EBE_JEMS_FOUND = new HashSet<>();
    private final ArrayList<String> KNOWN_RESOURCEPACK_ORDER;
    public UUID entityForDebugPrint = null;
    public long entityRenderCount = 0;
    public boolean isAnimationValidationPhase = false;
    public final ThreadLocal<String> currentSpecifiedModelLoading = ThreadLocal.withInitial(() -> "");
    public BlockEntityType<?> currentBlockEntityTypeLoading = null;
    public final List<Exception> loadingExceptions = new ArrayList<>();

    private final EMFModelHandler modelHandler = new EMFModelHandler(this);

    public EMFModelHandler getModelHandler() {
        return modelHandler;
    }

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

    public void markEBEJemFoundIfRequired() {
        if (IS_EBE_INSTALLED && currentBlockEntityTypeLoading != null) {
            String ebeType = EBETypes.get(currentBlockEntityTypeLoading);
            if (ebeType != null) EBE_JEMS_FOUND.add(ebeType);
        }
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
}
