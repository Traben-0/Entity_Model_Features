package traben.entity_model_features.models.animation;

import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.models.animation.math.expression_tree.OldEMFAnimationHandler;
import traben.entity_model_features.models.parts.EMFModelPart;

import java.util.HashMap;
import java.util.Map;

public class AnimSetupContext implements AutoCloseable {

    public OldEMFAnimationHandler oldAnimationHandler;
    public HashMap<String, EMFModelPart> allPartsBySingleAndFullHeirachicalId;
    // Vanilla part name aliases of parts keyed by their OptiFine names, only used if a part id is not found at all in
    // allPartsBySingleAndFullHeirachicalId, so they never take priority over e.g. a custom part using a vanilla name
    private Map<String, EMFModelPart> vanillaPartNameAliases;
    // Remembers the getModelFromHierarchicalId() results of this setup, misses included, as the part map no longer changes
    private final HashMap<String, EMFModelPart> hierarchicalIdResults = new HashMap<>();

    public @Nullable String animKey = null;
    public final String modelName;

    public AnimSetupContext(
            String modelName,
            OldEMFAnimationHandler oldAnimationHandler,
            HashMap<String, EMFModelPart> allPartsBySingleAndFullHeirachicalId
    ) {
        this(modelName, oldAnimationHandler, allPartsBySingleAndFullHeirachicalId, Map.of());
    }

    public AnimSetupContext(
            String modelName,
            OldEMFAnimationHandler oldAnimationHandler,
            HashMap<String, EMFModelPart> allPartsBySingleAndFullHeirachicalId,
            Map<String, EMFModelPart> vanillaPartNameAliases
    ) {
        this.modelName = modelName;
        this.oldAnimationHandler = oldAnimationHandler;
        this.allPartsBySingleAndFullHeirachicalId = allPartsBySingleAndFullHeirachicalId;
        this.vanillaPartNameAliases = vanillaPartNameAliases == null ? Map.of() : vanillaPartNameAliases;
    }

    public @Nullable EMFModelPart getModelFromHierarchicalId(String hierarchId) {
        if (hierarchicalIdResults.containsKey(hierarchId)) {
            return hierarchicalIdResults.get(hierarchId);
        }
        EMFModelPart part = getModelFromHierarchicalId(hierarchId, allPartsBySingleAndFullHeirachicalId);
        if (part == null && !vanillaPartNameAliases.isEmpty()) {
            part = getModelFromHierarchicalId(hierarchId, vanillaPartNameAliases);
        }
        hierarchicalIdResults.put(hierarchId, part);
        return part;
    }

    @Override
    public void close() {
        oldAnimationHandler = null;
        allPartsBySingleAndFullHeirachicalId = null;
        vanillaPartNameAliases = Map.of();
        hierarchicalIdResults.clear();
    }

    private static EMFModelPart getModelFromHierarchicalId(String hierarchId, Map<String, EMFModelPart> map) {
        if (hierarchId == null || hierarchId.isBlank()) return null;

        EMFModelPart part = map.get(hierarchId);
        if (part == null) part = map.get("EMF_" + hierarchId);
        if (part != null) return part;

        //must search for hierarchical declaration
        final String idSuffix = ":" + hierarchId;
        final String emfIdSuffix = ":EMF_" + hierarchId;
        final String[] parts = hierarchId.split(":");
        final String last = parts[parts.length - 1];
        final String lastSuffix = ":" + last;
        final String emfLastSuffix = ":EMF_" + last;
        for (Map.Entry<String, EMFModelPart> entry : map.entrySet()) {
            String key = entry.getKey();
            if (key.endsWith(idSuffix) || key.endsWith(emfIdSuffix)) {
                return entry.getValue();
            }
            if ((key.equals(last) || key.endsWith(lastSuffix) || key.endsWith(emfLastSuffix))
                    && allPartsContainedIn(key, parts)) {
                return entry.getValue();
            }
        }
        //all possible occurances should be accounted for above must be null
        //EMFUtils.logWarn("NULL animation hierachy id result of: " + hierarchId + "\n in " + map);
        return null;
    }

    private static boolean allPartsContainedIn(final String key, final String[] parts) {
        for (String part : parts) {
            if (!key.contains(part) && !key.contains("EMF_" + part)) return false;
        }
        return true;
    }
}
