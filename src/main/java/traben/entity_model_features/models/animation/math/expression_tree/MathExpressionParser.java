package traben.entity_model_features.models.animation.math.expression_tree;


import traben.entity_model_features.EMF;
import traben.entity_model_features.EMFException;
import traben.entity_model_features.models.animation.AnimSetupContext;
import traben.entity_model_features.models.animation.math.EMFMathException;
import traben.entity_model_features.utils.EMFUtils;


import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class MathExpressionParser {

    public static final MathComponent NULL_EXPRESSION = new MathConstant(Float.NaN) {
        @Override
        public float getResult() {
            EMFUtils.logError("ERROR: NULL_EXPRESSION was called, this should not happen.");
            return super.getResult();
        }
    };
    // Order of operations, highest precedence first. Each pass folds its operators left to right into binary components.
    private static final Set<MathOperator> MULTIPLICATION_ACTIONS = EnumSet.of(MathOperator.MULTIPLY, MathOperator.DIVIDE, MathOperator.DIVISION_REMAINDER);
    private static final Set<MathOperator> ADDITION_ACTIONS = EnumSet.of(MathOperator.ADD, MathOperator.SUBTRACT);
    private static final Set<MathOperator> BOOLEAN_COMPARATOR_ACTIONS = EnumSet.of(MathOperator.EQUALS, MathOperator.SMALLER_THAN_OR_EQUALS, MathOperator.SMALLER_THAN, MathOperator.LARGER_THAN_OR_EQUALS, MathOperator.LARGER_THAN, MathOperator.NOT_EQUALS);
    private static final Set<MathOperator> BOOLEAN_LOGICAL_ACTIONS = EnumSet.of(MathOperator.AND, MathOperator.OR);
    private static final List<Set<MathOperator>> PRECEDENCE_PASSES = List.of(MULTIPLICATION_ACTIONS, ADDITION_ACTIONS, BOOLEAN_COMPARATOR_ACTIONS, BOOLEAN_LOGICAL_ACTIONS);

    private final String originalExpression;
    private final boolean wasInvertedBooleanExpression;
    private final boolean isNegative;
    private final AnimSetupContext context;
    private MathComponent optimizedComponent = null;
    private CalculationList components;
    private boolean nextValueIsNegative = false;
    private String caughtExceptionString = null;

    private MathExpressionParser(String expressionString, boolean isNegative, AnimSetupContext context, boolean invertBoolean) {
        this.isNegative = isNegative;
        this.context = context;

        wasInvertedBooleanExpression = invertBoolean;

        final String expr = expressionString.trim();
        originalExpression = expr;

        components = new CalculationList();
        try {
            final StringBuilder rollingReader = new StringBuilder();
            final int length = expr.length();
            int index = 0;

            // 0 when no boolean character is pending
            char firstBooleanChar = 0;
            while (index < length) {
                char currentChar = expr.charAt(index++);

                //ignore whitespace
                if (Character.isWhitespace(currentChar)) continue;

                MathOperator asAction = MathOperator.getAction(currentChar);

                //process the char after a boolean character. i.e.   !, =, &, |, <, > could turn into !=, ==, &&, ||, <=, >=
                if (firstBooleanChar != 0) {
                    char pending = firstBooleanChar;
                    firstBooleanChar = 0;
                    if (asAction == MathOperator.BOOLEAN_CHAR) {
                        // confirmed double boolean character such as ==, !=, &&, ||, <=, >=
                        components.add(readDoubleBooleanAction(pending, currentChar));
                        if (index >= length)
                            throw new EMFMathException("ERROR: boolean operator [" + pending + currentChar + "] at end of expression for [" + this.context.animKey + "] in [" + this.context.modelName + "].");
                        // continue as a regular iteration with the following character
                        continue;
                    }
                    // the last boolean character was a single character boolean such as !, =, &, |, <, >
                    // so process it and continue as normal
                    readLastSingleBooleanAction(pending, rollingReader);
                }

                // this character might be the start of a two character boolean operator such as ==, !=, &&, ||, <=, >=
                // so we store it and continue to the next character
                if (asAction == MathOperator.BOOLEAN_CHAR) {
                    firstBooleanChar = currentChar;
                }
                //critical that no elif here

                // if the character is a minus sign, at the start of the expression, or after another math action,
                // then it is a negative sign for the following value
                if (asAction == MathOperator.SUBTRACT && rollingReader.isEmpty()
                        // the character is a minus sign, at the start of the expression, or after another math action i.e. 2/-4
                        && (components.isEmpty() || components.getLast() instanceof MathOperator)) {
                    nextValueIsNegative = true;
                } else if (asAction == MathOperator.NONE) {
                    //write the character normally
                    rollingReader.append(currentChar);
                } else if (asAction == MathOperator.OPEN_BRACKET) {
                    // if the character is a bracket, then it is a method or a bracketed expression
                    int close = findClosingBracket(expr, index);
                    readMethodOrBrackets(rollingReader, expr.substring(index, close));
                    // skip past the closing bracket
                    index = close + 1;
                } else { // asAction should be only + - * / ^
                    // add last read data as variable if present
                    readVariableOrConstant(rollingReader);
                    // finally add the new math action to the end
                    if (asAction != MathOperator.BOOLEAN_CHAR) { // Handled earlier
                        components.add(asAction);
                    }
                }
            }
            //add last read data as variable if present
            readVariableOrConstant(rollingReader);

            if (components.isEmpty())
                throw new EMFMathException("ERROR: math components found to be empty for [" + this.context.animKey + "] in [" + this.context.modelName + "]");

            //resolve unnecessary addition actions
            CalculationList newComponents = new CalculationList(components.size());
            MathComponent lastComponent = null;
            for (MathComponent component : components) {
                //do not include unneeded addition action as there is no reason to and will mess with parser logic
                boolean redundantAdd = component == MathOperator.ADD && (lastComponent == null || lastComponent instanceof MathOperator);
                if (!redundantAdd) newComponents.add(component);
                lastComponent = component;
            }
            if (newComponents.size() != components.size()) components = newComponents;

            //this NEEDS to run
            validateAndOptimize();

        } catch (EMFMathException e) {
            caughtExceptionString = e.toString();
        } catch (Exception e) {
            caughtExceptionString = "EMF animation ERROR: for [" + this.context.animKey + "] in [" + this.context.modelName + "] cause [" + e + "].";
            //noinspection CallToPrintStackTrace
            e.printStackTrace();
        }
    }

    public static MathComponent getOptimizedExpression(String expressionString, boolean isNegative, AnimSetupContext context) {
        return getOptimizedExpression(expressionString, isNegative, context, false);
    }

    private static MathComponent getOptimizedExpression(String expressionString, boolean isNegative, AnimSetupContext context, boolean invertBoolean) {
        try {
            MathExpressionParser expression = new MathExpressionParser(expressionString, isNegative, context, invertBoolean);

            MathComponent optimized = expression.optimizedComponent;
            if (optimized == null) {
                EMFUtils.logError("EMF animation ERROR: for [" + context.animKey + "] in [" + context.modelName
                        + "] because " + expression.caughtExceptionString);
                return NULL_EXPRESSION;
            }

            //just a boolean inverting wrapper
            if (expression.wasInvertedBooleanExpression) {
                return MathComponent.invertedBooleanDelegate(optimized);
            }

            return optimized;
        } catch (Exception e) {
            EMFUtils.logError("EMF animation ERROR: for [" + context.animKey + "] in [" + context.modelName + "] because [" + e + "].");
            return NULL_EXPRESSION;
        }
    }

    /**
     * @param start index of the first character after the opening bracket
     * @return the index of the matching closing bracket, or the expression length if it is never closed
     */
    private static int findClosingBracket(String expr, int start) {
        int nesting = 0;
        final int length = expr.length();
        for (int i = start; i < length; i++) {
            char ch = expr.charAt(i);
            if (ch == '(') {
                nesting++;
            } else if (ch == ')') {
                if (nesting == 0) return i;
                nesting--;
            }
        }
        return length;
    }

    private void readLastSingleBooleanAction(final char firstBooleanChar, final StringBuilder rollingReader) throws EMFMathException {
        if (firstBooleanChar == '!') {
            //likely a '!' for boolean variables so need to add to read
            rollingReader.append('!');
        } else {
            //add complete single char boolean action
            components.add(switch (firstBooleanChar) {
                case '=' -> MathOperator.EQUALS;
                case '&' -> MathOperator.AND;
                case '|' -> MathOperator.OR;
                case '<' -> MathOperator.SMALLER_THAN;
                case '>' -> MathOperator.LARGER_THAN;
                default ->
                        throw new EMFMathException("ERROR: with boolean processing for operator [" + firstBooleanChar + "] for [" + context.animKey + "] in [" + context.modelName + "].");
            });
        }
    }

    private MathOperator readDoubleBooleanAction(final char firstBooleanChar, final char currentChar) throws EMFMathException {
        MathOperator doubleAction = switch (firstBooleanChar) {
            case '=' -> currentChar == '=' ? MathOperator.EQUALS : null;
            case '!' -> currentChar == '=' ? MathOperator.NOT_EQUALS : null;
            case '>' -> currentChar == '=' ? MathOperator.LARGER_THAN_OR_EQUALS : null;
            case '<' -> currentChar == '=' ? MathOperator.SMALLER_THAN_OR_EQUALS : null;
            case '&' -> currentChar == '&' ? MathOperator.AND : null;
            case '|' -> currentChar == '|' ? MathOperator.OR : null;
            default -> null;
        };
        if (doubleAction == null)
            throw new EMFMathException("ERROR: with boolean processing for operator [" + firstBooleanChar + currentChar + "] for [" + context.animKey + "] in [" + context.modelName + "].");
        return doubleAction;
    }

    private void readMethodOrBrackets(final StringBuilder rollingReader, String bracketContents) throws EMFMathException {
        String functionName = rollingReader.toString();
        rollingReader.setLength(0);
        switch (functionName) {
            case "" ->
                //just nested brackets
                    components.add(MathExpressionParser.getOptimizedExpression(bracketContents, getNegativeNext(), this.context, false));
            case "!" ->
                //just nested brackets
                    components.add(MathExpressionParser.getOptimizedExpression(bracketContents, getNegativeNext(), this.context, true));
            case "-" -> {
                getNegativeNext(); // drain just in case

                //just nested brackets
                components.add(MathExpressionParser.getOptimizedExpression(bracketContents, true, this.context, false));
            }
            default ->
                //method
                    components.add(MathMethod.getOptimizedExpression(functionName, bracketContents, getNegativeNext(), this.context));
        }
    }

    private static boolean isDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    private static boolean mightBeNumber(String read) {
        char first = read.charAt(0);
        return isDigit(first) || first == '.';
    }

    private void readVariableOrConstant(final StringBuilder rollingReader) throws EMFMathException {
        if (rollingReader.isEmpty()) return;

        String read = rollingReader.toString();
        rollingReader.setLength(0);

        if (mightBeNumber(read)) {
            try {
                var number = Float.parseFloat(read);
                //valid number
                if (read.charAt(0) == '.' && EMF.config().getConfig().enforceOptiFineAnimSyntaxLimits) {
                    //if it starts with a dot, reject this as incorrect formatting
                    throw new EMFMathException("ERROR: number [" + read + "] in expression [" + originalExpression + "] for [" + context.animKey + "] in [" + context.modelName + "] is not valid in OptiFine. It must not start with '.' please add a zero");
                }
                components.add(new MathConstant(number, getNegativeNext()));
                return;
            } catch (NumberFormatException ignored) {
                // not a number, fall through to variable
            }
        }

        char first = read.charAt(0);
        if ((isDigit(first) || first == '_') && EMF.config().getConfig().enforceOptiFineAnimSyntaxLimits) {
            //if it starts with a digit or underscore, reject this as incorrect formatting
            throw new EMFMathException("ERROR: variable [" + read + "] in expression [" + originalExpression + "] for [" + context.animKey + "] in [" + context.modelName + "] is not valid in OptiFine. Variable names must not start with a digit or '_'");
        }
        //otherwise it must be a text variable
        components.add(MathVariable.getOptimizedVariable(read, getNegativeNext(), this.context));
    }

    protected void validateAndOptimize() {
        if (caughtExceptionString != null) {
            EMFUtils.logWarn(caughtExceptionString);
            //noinspection ThrowableNotThrown
            new EMFMathException(caughtExceptionString).record();
            return;
        }

        // if the expression is not valid, then return NaN
        if (Float.isNaN(this.validateCalculationAndOptimize())) {
            EMFUtils.logWarn("result was NaN, expression not valid: " + originalExpression);
            //noinspection ThrowableNotThrown
            new EMFMathException("result was NaN, expression not valid: " + originalExpression).record();
        }
    }

    private boolean getNegativeNext() {
        boolean neg = nextValueIsNegative;
        nextValueIsNegative = false;
        return neg;
    }

    private float validateCalculationAndOptimize() {

        //if only one component then it is a simple optimization
        if (components.size() == 1) {
            MathComponent comp = isNegative
                    ? MathComponent.negativeDelegate(components.getLast())
                    : components.getLast();
            optimizedComponent = comp;
            return comp.getResult();
        }

        try {

            // optimize the expression into binary expression tree components, following the order of operations
            CalculationList optimised = components;
            for (Set<MathOperator> pass : PRECEDENCE_PASSES) {
                optimised = optimiseTheseActionsIntoBinaryComponents(pass, optimised);
            }

            if (optimised.size() == 1) {
                float result = optimised.getLast().getResult();
                if (Float.isNaN(result)) {
                    EMFUtils.logError(" result was NaN in [" + context.modelName + "] for expression: " + originalExpression + " as " + components);
                } else {
                    //save optimized version of valid expression
                    optimizedComponent = isNegative
                            ? MathComponent.negativeDelegate(optimised.getLast())
                            : optimised.getLast();

                }
                return result;
            } else {
                EMFUtils.logError("ERROR: calculation did not result in 1 component, found: " + optimised + " in [" + context.animKey + "] in [" + context.modelName + "].");
                EMFUtils.logError("\texpression was [" + originalExpression + "].");
            }
        } catch (Exception e) {
            String message = "EMF animation ERROR: expression error in [" + context.animKey + "] in [" + context.modelName + "] caused by [" + e + "].";
            EMFUtils.logError(message);
            //noinspection ThrowableNotThrown
            new EMFException(message).record();
        }

        //if the expression is not valid, then return NaN
        return Float.NaN;
    }

    /**
     * Returns a new list with every operator from {@code actionsForThisPass} folded, left to right, into a binary component
     * with its neighbours. The input list is never modified, and is returned as is if it holds none of those operators.
     */
    private static CalculationList optimiseTheseActionsIntoBinaryComponents(Set<MathOperator> actionsForThisPass, CalculationList componentsOptimized) {
        CalculationList newComponents = null;
        final int size = componentsOptimized.size();
        for (int i = 0; i < size; i++) {
            MathComponent component = componentsOptimized.get(i);
            if (component instanceof MathOperator action && actionsForThisPass.contains(action)) {
                if (newComponents == null) {
                    // first matching operator, copy everything before it
                    newComponents = new CalculationList(size);
                    newComponents.addAll(componentsOptimized.subList(0, i));
                }
                if (newComponents.isEmpty() || i + 1 >= size)
                    throw new IllegalStateException("operator [" + action + "] is missing a value on one side");
                MathComponent last = newComponents.removeLast();
                MathComponent next = componentsOptimized.get(++i);
                newComponents.add(MathBinaryExpressionComponent.getOptimizedExpression(last, action, next));
            } else if (newComponents != null) {
                newComponents.add(component);
            }
        }
        return newComponents == null ? componentsOptimized : newComponents;
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();
        builder.append("{");
        for (MathComponent comp :
                components) {
            builder.append(comp.toString()).append(" ");
        }
        builder.append("}");
        return builder.toString();

    }

    private static class CalculationList extends ArrayList<MathComponent> {
        public CalculationList(int initialCapacity) {
            super(initialCapacity);
        }

        public CalculationList() {
        }

        public MathComponent getLast() {
            return super.get(size() - 1);
        }

        public MathComponent removeLast() {
            return super.remove(size() - 1);
        }

    }
}
