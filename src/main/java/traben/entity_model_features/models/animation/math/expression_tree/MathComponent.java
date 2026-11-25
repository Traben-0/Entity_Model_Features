package traben.entity_model_features.models.animation.math.expression_tree;

import org.objectweb.asm.MethodVisitor;

import traben.entity_model_features.models.animation.math.EMFMathException;
import traben.entity_model_features.models.animation.math.asm.ASMVariableHandler;
import traben.entity_model_features.models.animation.math.asm.ASMVisitable;


public interface MathComponent extends ASMVisitable {

    float getResult();

    default boolean isConstant() {
        return false;
    }

    @Override
    void asmVisit(MethodVisitor mv, ASMVariableHandler vars) throws EMFMathException;

    default MathConstant toConstant() {
        return new MathConstant(getResult());
    }

    /**
     * @return a component giving the negated result of {@code delegate}. Constants are folded and double negations cancel out.
     */
    static MathComponent negativeDelegate(MathComponent delegate) {
        if (delegate instanceof MathConstant constant) return new MathConstant(-constant.getResult());
        if (delegate instanceof Negated negated) return negated.delegate;
        return new Negated(delegate);
    }

    /**
     * @return a component giving the inverted boolean result of {@code delegate}. Boolean constants are folded and double inversions cancel out.
     */
    static MathComponent invertedBooleanDelegate(MathComponent delegate) {
        if (delegate instanceof MathConstant constant && MathValue.isBoolean(constant.getResult()))
            return new MathConstant(MathValue.invertBoolean(constant.getResult()));
        if (delegate instanceof InvertedBoolean inverted) return inverted.delegate;
        return new InvertedBoolean(delegate);
    }

    final class Negated implements MathComponent {
        private final MathComponent delegate;

        private Negated(MathComponent delegate) {
            this.delegate = delegate;
        }

        @Override
        public float getResult() {
            return -delegate.getResult();
        }

        @Override
        public void asmVisit(MethodVisitor mv, ASMVariableHandler vars) throws EMFMathException {
            delegate.asmVisit(mv, vars);
            vars.asmNegateFloat(mv);
        }

        @Override
        public boolean isConstant() {
            return delegate.isConstant();
        }

        @Override
        public String toString() {
            return "-(" + delegate + ")";
        }
    }

    final class InvertedBoolean implements MathComponent {
        private final MathComponent delegate;

        private InvertedBoolean(MathComponent delegate) {
            this.delegate = delegate;
        }

        @Override
        public float getResult() {
            return MathValue.invertBoolean(delegate.getResult());
        }

        @Override
        public void asmVisit(MethodVisitor mv, ASMVariableHandler vars) throws EMFMathException {
            delegate.asmVisit(mv, vars);
            vars.asmInvertBoolean(mv);
        }

        @Override
        public boolean isConstant() {
            return delegate.isConstant();
        }

        @Override
        public String toString() {
            return "!(" + delegate + ")";
        }
    }

    static MathComponent validateBooleanDelegate(MathComponent delegate) {
        return new MathComponent() {
            @Override
            public float getResult() {
                return MathValue.validateBoolean(delegate.getResult());
            }

            @Override
            public void asmVisit(MethodVisitor mv, ASMVariableHandler varNames) throws EMFMathException {
                delegate.asmVisit(mv, varNames); // will be boolean anyway
            }

            @Override
            public boolean isConstant() {
                return delegate.isConstant();
            }
        };
    }
}
