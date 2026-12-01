package traben.entity_model_features.models.animation.math.methods.emf;

import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import traben.entity_model_features.models.animation.AnimSetupContext;
import traben.entity_model_features.models.animation.math.EMFMathException;
import traben.entity_model_features.models.animation.math.expression_tree.MathComponent;
import traben.entity_model_features.models.animation.math.expression_tree.MathMethod;
import traben.entity_model_features.models.animation.math.asm.ASMVariableHandler;
import traben.entity_model_features.utils.EMFUtils;

import java.util.List;

import static org.objectweb.asm.Opcodes.*;

public class CatchMethod extends MathMethod {

    public CatchMethod(final List<String> args, final boolean isNegative, AnimSetupContext context) throws EMFMathException {
        super(isNegative, context, args);

        MathComponent x = parsedArgs.get(0);
        MathComponent c = parsedArgs.get(1);

        final String print;
        if (args.size() == 3 && !args.get(2).isBlank()) {
            print = args.get(2);
        } else {
            print = null;
        }

        setSupplierAndOptimize(() -> {
            try {
                float result = x.getResult();
                if (Float.isNaN(result)) {
                    if (print != null) {
                        EMFUtils.log("print: catch(" + print + ") found NaN in x.");
                    }
                    return c.getResult();
                }
                return result;
            } catch (Exception e) {
                //EMFUtils.log("Caught exception: " + e.getMessage());
                if (print != null) {
                    EMFUtils.log("print: catch(" + print + ") found Exception in x: " + e.getMessage());
                }
                return c.getResult();
            }
        }, List.of(x, c));

    }

    @Override
    protected boolean canOptimizeForConstantArgs() {
        return false;
    }

    @Override
    public void asmVisitInner(MethodVisitor mv, ASMVariableHandler vars) throws EMFMathException {
        // The JVM empties the operand stack when entering a catch block, and this expression's stack usually isn't empty
        // (at least the array and index the line is stored to), so evaluate x and c in a helper method with its own stack:
        //
        // static float helper(float[] floats, boolean[] bools) {
        //     try {
        //         float result = x;
        //         if (!isNaN(result)) return result;
        //     } catch (Throwable ignored) {}
        //     return c;
        // }
        var helper = vars.newHelperMethod("F");

        Label tryStart = new Label();
        Label tryEnd = new Label();
        Label catchBlock = new Label();
        Label isNaN = new Label();
        Label fallback = new Label();

        vars.scopeFloat();

        helper.visitTryCatchBlock(tryStart, tryEnd, catchBlock, "java/lang/Throwable");

        helper.visitLabel(tryStart);
        parsedArgs.get(0).asmVisit(helper, vars); // [x]
        helper.visitLabel(tryEnd);

        helper.visitInsn(DUP);
        helper.visitInsn(DUP);
        helper.visitInsn(FCMPL); // NaN is the only value not equal to itself
        helper.visitJumpInsn(IFNE, isNaN);
        helper.visitInsn(FRETURN);

        helper.visitLabel(catchBlock); // [throwable]
        helper.visitInsn(POP);
        helper.visitJumpInsn(GOTO, fallback);

        helper.visitLabel(isNaN); // [x]
        helper.visitInsn(POP);

        helper.visitLabel(fallback); // []
        parsedArgs.get(1).asmVisit(helper, vars); // [c]
        helper.visitInsn(FRETURN);

        vars.scopePop();

        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 1);
        mv.visitMethodInsn(INVOKESTATIC, vars.getOwnerInternalName(), helper.name, helper.desc, false);
    }

    @Override
    protected boolean hasCorrectArgCount(final int argCount) {
        return argCount == 2 || argCount == 3;
    }

}
