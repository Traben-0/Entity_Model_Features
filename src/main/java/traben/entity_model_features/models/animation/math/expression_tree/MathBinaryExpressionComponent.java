package traben.entity_model_features.models.animation.math.expression_tree;

import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import traben.entity_model_features.models.animation.math.EMFMathException;
import traben.entity_model_features.models.animation.math.asm.ASMVariableHandler;

import static org.objectweb.asm.Opcodes.*;

public class MathBinaryExpressionComponent extends MathValue implements MathComponent {


    private final MathComponent first;
    private final MathOperator action;
    private final MathComponent second;


    private MathBinaryExpressionComponent(MathComponent first, MathOperator action, MathComponent second) {
        this.first = first;
        this.action = action;
        this.second = second;
    }

    public static MathComponent getOptimizedExpression(MathComponent first, MathOperator action, MathComponent second) {
        MathBinaryExpressionComponent component = new MathBinaryExpressionComponent(first, action, second);
        if (first.isConstant() && second.isConstant()) {

            if (second.getResult() == 0
                    && (action == MathOperator.DIVIDE || action == MathOperator.DIVISION_REMAINDER)) {
                // Don't optimize a constant from division result in setup phase
                return new MathBinaryExpressionComponent(first.toConstant(), action, second);
            }

            //result is always constant so return a constant instead
            return component.toConstant();
        }
        return component;
    }

    @Override
    public void asmVisit(MethodVisitor mv, ASMVariableHandler vars) throws EMFMathException {

        boolean overrideScopeToBool;
        if (action.isEqualsType()) {
            // Little tricky here...
            // These could accept either float or bool comparisons but bytecode isn't that simple
            // Just gonna parse the current MathComponent values and take a guess //TODO

            var b = MathValue.isBoolean(first.getResult());
            var bb = MathValue.isBoolean(second.getResult());

            if (b && bb) {
                overrideScopeToBool = true; // Confident
            } else overrideScopeToBool = b || bb; // Less confident
        } else {
            overrideScopeToBool = false;
        }

        vars.scope(overrideScopeToBool || action.isScopeBool());

        first.asmVisit(mv, vars);
        if (action == MathOperator.AND || action == MathOperator.OR) {
            boolean and = action == MathOperator.AND;
            var skip = new Label();
            var end = new Label();
            mv.visitJumpInsn(and ? IFEQ : IFNE, skip);
            second.asmVisit(mv, vars);
            mv.visitJumpInsn(GOTO, end);
            mv.visitLabel(skip);
            mv.visitInsn(and ? ICONST_0 : ICONST_1);
            mv.visitLabel(end);
        } else {
            second.asmVisit(mv, vars);
            action.asmVisit(mv, vars);
        }
        vars.scopePop();
        // keep in step with getResult()
        if (isNegative) vars.asmNegateFloat(mv);
    }

    @Override
    ResultSupplier getResultSupplier() {
        return null;
    }

    @Override
    public float getResult() {
        float value = action.execute(first, second);
        return isNegative ? -value : value;
    }

    @Override
    public String toString() {
        return "[oExp:{" + first + ", " + action + ", " + second + "}=" + getResult() + "]";
    }


}
