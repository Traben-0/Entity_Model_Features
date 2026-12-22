package traben.entity_model_features.models.animation.math.expression_tree;

import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import traben.entity_model_features.models.animation.EMFAnimationHandler;
import traben.entity_model_features.models.animation.math.EMFMath;
import traben.entity_model_features.models.animation.math.variables.factories.GlobalVariableFactory;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.utils.EMFLODHandler;
import traben.entity_model_features.utils.EMFUtils;
import traben.entity_texture_features.utils.ETFLruCache;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static traben.entity_model_features.models.animation.math.expression_tree.MathValue.FALSE;

public class OldEMFAnimationHandler extends EMFAnimationHandler {

    public final LinkedHashMap<AnimLineData, MathComponent> oldAnimLines = new LinkedHashMap<>();
    public final HashMap<String, Float> defaults = new HashMap<>();
    public final HashMap<String, Consumer<Float>> resultConsumers = new HashMap<>();

    public final ETFLruCache<UUID, ConcurrentHashMap<String, Float>> lastResultsPerEntity = new ETFLruCache<>();
    /** Frame each entity's cached results were last computed on, so a stale pose is never re-applied. */
    private final ETFLruCache<UUID, Float> lastAnimatedFrame = new ETFLruCache<>();

    public OldEMFAnimationHandler(String modelName) {
        super(modelName, new ArrayList<>());
    }

    public void addParsedLine(AnimLineData line, MathComponent emfCalculator) {
        oldAnimLines.put(line, emfCalculator);
        defaults.put(line.animKey, line.isBoolean ? FALSE : 0);
    }

    public MathValue.ResultSupplier getLastResultGetter(String variableKey) {
        return ()-> lastResult(variableKey);
    }

    private Map<String, Float> prevResultsOfEntity() {
        //noinspection deprecation
        var state = EMFState.state();
        if (state == null) return null;

        return lastResultsPerEntity.computeIfAbsent(state.uuid(), u -> new ConcurrentHashMap<>());
    }

    private Float lastResult(String variableKey) {
        var map = prevResultsOfEntity();
        if (map == null) return defaults.get(variableKey);
        var last = map.get(variableKey);
        return last != null ? last : defaults.get(variableKey);
    }

    @Override
    public boolean finishAndValidate() {
        if (oldAnimLines.isEmpty()) {
            EMFUtils.logError("OldEMFAnimationHandler was empty for " + modelName);
            return false;
        }
        if (oldAnimLines.size() != lines().size()) {
            EMFUtils.logError("OldEMFAnimationHandler was not correctly sized " + modelName);
            return false;
        }

        for (var line : lines()) {
            Consumer<Float> consumer = (f)->{};
            final String key = line.animKey;
            if (line.isVar) {
                if (line.isVarGlobal) {
                    if (line.isBoolean) {
                        consumer = value -> GlobalVariableFactory.setGlobalVariable(key, MathValue.isBoolean(value) ? value : FALSE);
                    } else {
                        consumer = value -> GlobalVariableFactory.setGlobalVariable(key, MathValue.isBoolean(value) ? 0 : value);
                    }
                } else {
                    if (line.isBoolean) {
                        //noinspection deprecation
                        consumer = value -> EMFMath.setEntityVariable(key, MathValue.isBoolean(value) ? value : FALSE);
                    } else {
                        //noinspection deprecation
                        consumer = value -> EMFMath.setEntityVariable(key, MathValue.isBoolean(value) ? 0 : value);
                    }
                }
            } else if (line.applier != null) {
                var finApply = line.applier;
                @Nullable var finPart = line.partToApplyTo;
                consumer = (f)-> finApply.setValue(finPart, f);
            }
            resultConsumers.put(key, consumer);
        }
        return true;
    }

    @Override
    protected void animateInner(ModelPart[] pausedParts){
        var state = EMFState.state();
        Map<String, Float> prevVals = prevResultsOfEntity();
        Float frame = state == null ? null : lastAnimatedFrame.get(state.uuid());
        boolean skip = prevVals != null && EMFLODHandler.canReuseCache(frame == null ? EMFLODHandler.NO_CACHE : frame);
        if (!skip && state != null) lastAnimatedFrame.put(state.uuid(), EMFLODHandler.cacheFrame());

        for (var line : lines()) {
            if (pausedParts != null) {
                boolean needsPause = false;
                for (ModelPart part : pausedParts) {
                    if (line.partToApplyTo == part) {
                        needsPause = true;
                        break;
                    }
                }
                if (needsPause) continue;
            }

            if (skip) {
                if (!line.isVar) {
                    var prev = prevVals.get(line.animKey);
                    if (prev != null) {
                        resultConsumers.get(line.animKey).accept(prev);
                    }
                }
            } else {
                float result = oldAnimLines.get(line).getResult();
                if (!Float.isNaN(result)) {
                    if (prevVals != null) {
                        prevVals.put(line.animKey, result);
                    }
                    resultConsumers.get(line.animKey).accept(result);
                }
            }
        }
    }
}
