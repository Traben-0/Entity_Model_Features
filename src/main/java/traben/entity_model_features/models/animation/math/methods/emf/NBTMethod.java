package traben.entity_model_features.models.animation.math.methods.emf;

import org.objectweb.asm.MethodVisitor;
import traben.entity_model_features.models.animation.AnimSetupContext;
import traben.entity_model_features.models.animation.math.*;
import traben.entity_model_features.models.animation.math.asm.ASMHelper;
import traben.entity_model_features.models.animation.math.asm.ASMVariableHandler;
import traben.entity_model_features.models.animation.math.expression_tree.MathMethod;
import traben.entity_model_features.models.animation.math.expression_tree.MathValue;
import traben.entity_model_features.models.animation.state.EMFState;
import traben.entity_model_features.utils.EMFUtils;
import traben.entity_texture_features.features.property_reading.properties.optifine_properties.NBTProperty;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class NBTMethod extends MathMethod {


    public NBTMethod(final List<String> args, final boolean isNegative, AnimSetupContext context) throws EMFMathException {
        super(isNegative, context, args);

        String nbtKey = args.get(0);
        String nbtQuery = args.get(1);

        //use ETF property reading
        Properties properties = new Properties();
        properties.setProperty("nbt.1."+nbtKey, nbtQuery);
        NBTProperty propertyTester = NBTProperty.getPropertyOrNull(properties, 1);

        if (propertyTester == null){
            EMFUtils.logError("nbt() animation function did not parse: nbt("+nbtKey+" "+nbtQuery+"), please check your syntax.");
            throw new EMFMathException("nbt() animation function did not parse: nbt("+nbtKey+" "+nbtQuery+"), please check your syntax.");
        }
        setSupplierAndOptimize(() -> {
                    if (EMFState.state() == null) return MathValue.FALSE;
                    return MathValue.fromBoolean(propertyTester.testEntity(EMFState.state(), false));
                }
        );
    }

    public static Map<String, NBTProperty> CACHE = new HashMap<>();

    private static NBTProperty nullz() {
        Properties properties = new Properties();
        properties.setProperty("nbt.1.null" , "null");
        return NBTProperty.getPropertyOrNull(properties, 1);
    }

    private static final NBTProperty NULL = nullz();

    @SuppressWarnings("unused")
    public static boolean nbtMethodStatic(String nbtKey, String nbtQuery) throws EMFMathException {
        // not very efficient :(
        var state = EMFState.state();
        if (state == null) return false;

        var key = nbtKey + "_" + nbtQuery;

        NBTProperty propertyTester  = CACHE.get(key);
        if (propertyTester == null) {
            // ETF needs this context
            Properties properties = new Properties();
            properties.setProperty("nbt.1." + nbtKey, nbtQuery);

            propertyTester = NBTProperty.getPropertyOrNull(properties, 1);
            if (propertyTester == null){
                EMFUtils.logError("nbt() animation function did not parse: nbt(" + nbtKey + " " + nbtQuery + "), please check your syntax.");
                propertyTester = NULL;
            }
            CACHE.put(key, propertyTester);
        }

        if (propertyTester == NULL) return false;

        return propertyTester.testEntity(state, false);

    }

    @Override
    public void asmVisitInner(MethodVisitor mv, ASMVariableHandler vars) throws EMFMathException {
        mv.visitLdcInsn(rawArgs.get(0)); // String
        mv.visitLdcInsn(rawArgs.get(1)); // String
        ASMHelper.visitStaticFunctionASM(mv, Arrays.stream(NBTMethod.class.getMethods())
                .filter(it->it.getName().equals("nbtMethodStatic"))
                .findFirst()
                .get()
        );
    }

    @Override
    protected boolean canOptimizeForConstantArgs() {
        return false;
    }

    @Override
    protected boolean hasCorrectArgCount(final int argCount) {
        return argCount == 2;
    }

    @Override
    protected boolean isRawStringArg(int index) {
        return true;
    }
}
