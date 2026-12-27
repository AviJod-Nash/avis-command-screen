package com.avi.client.commandlang.compiler;

import com.avi.client.commandlang.ScoreRef;
import com.avi.client.commandlang.ast.*;
import com.avi.client.commandlang.diagnostics.SourcePosition;
import com.avi.client.commandlang.diagnostics.SyntaxError;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SemanticAnalyzer {

    private static final Pattern DELAY_PATTERN =
            Pattern.compile("([0-9]+(?:\\.[0-9]+)?)(ms|gd|m|h)?");

    private static final Set<String> RESERVED_NAMES = Set.of(
            "var",
            "if",
            "while",
            "track",
            "true",
            "false"
    );

    private final Map<String, VariableDeclaration> variables =
            new LinkedHashMap<>();

    private final Map<String, Set<String>> dependencies =
            new LinkedHashMap<>();

    private enum ValueType {
        NUMBER,
        STRING,
        BOOLEAN
    }

    // ENTRY POINT

    private Set<String> externalObjectives = Set.of();

    public void analyze(Program program, Set<String> externalObjectives) {
        this.externalObjectives = externalObjectives;

        variables.clear();
        dependencies.clear();

        collectGlobalVariables(program);

        validateVariableInitializers();

        validateInitializationCycles();

        for (AstNode statement : program.statements()) {

            if (statement instanceof VariableDeclaration) {
                continue;
            }

            if (statement instanceof CommandBlockStatement block) {

                validateCommandBlock(block);
                continue;
            }

            throw error(
                    statement.position(),
                    "error.acs.outside_block"
            );
        }
    }

    // GLOBAL VARIABLES

    private void collectGlobalVariables(Program program) {

        for (AstNode statement : program.statements()) {

            if (!(statement instanceof VariableDeclaration declaration)) {
                continue;
            }

            String name = declaration.name();

            if (RESERVED_NAMES.contains(name)) {

                throw error(
                        declaration.position(),
                        "error.acs.reserved_name", name
                );
            }

            if (variables.containsKey(name)) {

                throw error(
                        declaration.position(),
                        "error.acs.already_declared", name
                );
            }

            variables.put(name, declaration);

            dependencies.put(name, new LinkedHashSet<>());
        }
    }

    private void validateVariableInitializers() {

        for (Map.Entry<String, VariableDeclaration> entry
                : variables.entrySet()) {

            String name = entry.getKey();
            VariableDeclaration declaration = entry.getValue();

            Expression initializer = declaration.initializer();

            ValueType type = inferType(
                    initializer,
                    declaration.position()
            );

            requireType(
                    type,
                    ValueType.NUMBER,
                    declaration.position(),
                    "error.acs.initializer_numeric"
            );

            validateIntegerLiterals(
                    initializer,
                    declaration.position()
            );

            collectDependencies(
                    initializer,
                    dependencies.get(name)
            );
        }
    }

    private void validateInitializationCycles() {

        Set<String> visited = new HashSet<>();
        Set<String> visiting = new HashSet<>();

        for (String name : variables.keySet()) {

            visitVariable(
                    name,
                    visited,
                    visiting
            );
        }
    }

    private void visitVariable(
            String name,
            Set<String> visited,
            Set<String> visiting
    ) {

        if (visited.contains(name)) {
            return;
        }

        if (!visiting.add(name)) {

            VariableDeclaration declaration = variables.get(name);

            throw error(
                    declaration.position(),
                    "error.acs.circular", name
            );
        }

        for (String dependency : dependencies.get(name)) {

            visitVariable(
                    dependency,
                    visited,
                    visiting
            );
        }

        visiting.remove(name);
        visited.add(name);
    }

    private void collectDependencies(
            Expression expression,
            Set<String> result
    ) {

        if (expression instanceof Expression.Variable variable) {
            if (!ScoreRef.isEncoded(variable.name())) {
                result.add(variable.name());
            } else if (variables.containsKey(ScoreRef.decode(variable.name()).objective())
                    && ScoreRef.decode(variable.name()).holder().equals(ScoreRef.DEFAULT_HOLDER)) {
                result.add(ScoreRef.decode(variable.name()).objective());
            }

        } else if (expression instanceof Expression.Unary unary) {

            collectDependencies(unary.operand(), result);

        } else if (expression instanceof Expression.Binary binary) {

            collectDependencies(binary.left(), result);
            collectDependencies(binary.right(), result);

        } else if (expression instanceof Expression.Grouping grouping) {

            collectDependencies(grouping.expression(), result);
        }
    }

    // COMMAND BLOCKS

    private void validateCommandBlock(CommandBlockStatement block) {

        validateDirectives(block);

        validateStatements(block.statements());
    }

    private void validateDirectives(CommandBlockStatement block) {

        List<BlockDirective> directives = block.directives();

        if (directives.isEmpty()) {

            throw error(
                    block.position(),
                    "error.acs.no_type"
            );
        }

        boolean conditional = false;
        boolean unconditional = false;

        boolean always = false;
        boolean redstone = false;

        int blockTypeCount = 0;

        Set<String> seen = new HashSet<>();

        for (int i = 0; i < directives.size(); i++) {

            BlockDirective directive = directives.get(i);

            String name = directive.name().toLowerCase(Locale.ROOT);

            String category = getDirectiveCategory(name);

            if (category == null) {

                throw error(
                        directive.position(),
                        "error.acs.unknown_directive", name
                );
            }

            if (category.startsWith("block:")) {

                blockTypeCount++;

                if (i != 0) {

                    throw error(
                            directive.position(),
                            "error.acs.type_first"
                    );
                }
            }

            if (i == 0 && !category.startsWith("block:")) {

                throw error(
                        directive.position(),
                        "error.acs.type_first"
                );
            }

            if (!seen.add(category)) {

                throw error(
                        directive.position(),
                        "error.acs.duplicate_directive", name
                );
            }

            if (category.equals("condition:conditional")) {
                conditional = true;
            }

            if (category.equals("condition:unconditional")) {
                unconditional = true;
            }

            if (category.equals("activation:always")) {
                always = true;
            }

            if (category.equals("activation:redstone")) {
                redstone = true;
            }

            if (category.equals("delay")) {

                validateDelay(directive);

            } else {

                if (!directive.arguments().isEmpty()) {

                    throw error(
                            directive.position(),
                            "error.acs.no_arguments", name
                    );
                }
            }
        }

        if (blockTypeCount != 1) {

            throw error(
                    block.position(),
                    "error.acs.one_type"
            );
        }

        if (conditional && unconditional) {

            throw error(
                    block.position(),
                    "error.acs.cond_conflict"
            );
        }

        if (always && redstone) {

            throw error(
                    block.position(),
                    "error.acs.activation_conflict"
            );
        }
    }

    private String getDirectiveCategory(String name) {

        return switch (name) {

            case "imp", "impulse" ->
                    "block:impulse";

            case "chain" ->
                    "block:chain";

            case "rep", "repeat" ->
                    "block:repeat";

            case "cond", "conditional" ->
                    "condition:conditional";

            case "uncond", "unconditional" ->
                    "condition:unconditional";

            case "always" ->
                    "activation:always";

            case "redstone" ->
                    "activation:redstone";

            case "delay", "dtick" ->
                    "delay";

            default -> null;
        };
    }

    // DELAY VALIDATION

    private void validateDelay(BlockDirective directive) {

        List<String> arguments = directive.arguments();

        if (arguments.size() != 1) {

            throw error(
                    directive.position(),
                    "error.acs.delay_argument"
            );
        }

        String value = arguments.get(0).trim().toLowerCase(Locale.ROOT);

        Matcher matcher = DELAY_PATTERN.matcher(value);

        if (!matcher.matches()) {

            throw error(
                    directive.position(),
                    "error.acs.invalid_delay", value
            );
        }

        BigDecimal amount;

        try {

            amount = new BigDecimal(matcher.group(1));

        } catch (NumberFormatException exception) {

            throw error(
                    directive.position(),
                    "error.acs.bad_delay_number", value
            );
        }

        if (amount.signum() < 0) {

            throw error(
                    directive.position(),
                    "error.acs.delay_negative"
            );
        }
    }

    // STATEMENTS

    private void validateStatements(List<AstNode> statements) {

        for (AstNode statement : statements) {

            if (statement instanceof Assignment assignment) {

                validateAssignment(assignment);

            } else if (statement instanceof TrackStatement track) {

                validateTrack(track);

            } else if (statement instanceof IfStatement ifStatement) {

                validateIf(ifStatement);

            } else if (statement instanceof WhileStatement whileStatement) {

                validateWhile(whileStatement);

            } else if (statement instanceof CommandStatement) {

            } else if (statement instanceof VariableDeclaration declaration) {

                throw error(
                        declaration.position(),
                        "error.acs.global_outside"
                );

            } else if (statement instanceof CommandBlockStatement block) {

                throw error(
                        block.position(),
                        "error.acs.nested_blocks"
                );

            } else {

                throw error(
                        statement.position(),
                        "error.acs.unsupported_statement"
                );
            }
        }
    }

    // ASSIGNMENT

    private void validateAssignment(Assignment assignment) {

        String name = assignment.name();

        if (ScoreRef.isEncoded(name)) {
            requireObjective(ScoreRef.decode(name).objective(), assignment.position());
        } else if (!variables.containsKey(name) && !externalObjectives.contains(name)) {
            throw error(assignment.position(), "error.acs.unknown_variable", name);
        }

        ValueType type = inferType(
                assignment.value(),
                assignment.position()
        );

        requireType(
                type,
                ValueType.NUMBER,
                assignment.position(),
                "error.acs.assignment_numeric"
        );

        validateIntegerLiterals(
                assignment.value(),
                assignment.position()
        );
    }

    // TRACK

    private void requireObjective(String objective, SourcePosition position) {
        if (!externalObjectives.contains(objective)) {
            throw error(position, "error.acs.unknown_objective", objective);
        }
    }

    private void validateTrack(TrackStatement track) {

        for (Expression argument : track.arguments()) {

            inferType(
                    argument,
                    track.position()
            );
        }
    }

    // IF

    private void validateIf(IfStatement statement) {

        ValueType conditionType = inferType(
                statement.condition(),
                statement.position()
        );

        requireType(
                conditionType,
                ValueType.BOOLEAN,
                statement.position(),
                "error.acs.if_boolean"
        );

        validateIntegerLiterals(
                statement.condition(),
                statement.position()
        );

        validateStatements(statement.body());
    }

    // WHILE

    private void validateWhile(WhileStatement statement) {

        ValueType conditionType = inferType(
                statement.condition(),
                statement.position()
        );

        requireType(
                conditionType,
                ValueType.BOOLEAN,
                statement.position(),
                "error.acs.while_boolean"
        );

        validateIntegerLiterals(
                statement.condition(),
                statement.position()
        );

        validateStatements(statement.body());
    }

    // EXPRESSION TYPE INFERENCE

    private ValueType inferType(
            Expression expression,
            SourcePosition position
    ) {

        if (expression instanceof Expression.Literal literal) {

            return switch (literal.kind()) {

                case NUMBER -> ValueType.NUMBER;

                case STRING -> ValueType.STRING;

                case BOOLEAN -> ValueType.BOOLEAN;
            };
        }

        if (expression instanceof Expression.Variable variable) {

            if (ScoreRef.isEncoded(variable.name())) {
                ScoreRef ref = ScoreRef.decode(variable.name());
                if (!variables.containsKey(ref.objective())) {
                    requireObjective(ref.objective(), position);
                }
            } else if (!variables.containsKey(variable.name())) {

                throw error(
                        position,
                        "error.acs.unknown_variable", variable.name()
                );
            }
            return ValueType.NUMBER;
        }

        if (expression instanceof Expression.Grouping grouping) {

            return inferType(
                    grouping.expression(),
                    position
            );
        }

        if (expression instanceof Expression.Unary unary) {

            ValueType operandType = inferType(
                    unary.operand(),
                    position
            );

            return switch (unary.operator()) {

                case "!" -> {

                    requireType(
                            operandType,
                            ValueType.BOOLEAN,
                            position,
                            "error.acs.not_needs_boolean"
                    );

                    yield ValueType.BOOLEAN;
                }

                case "+", "-" -> {

                    requireType(
                            operandType,
                            ValueType.NUMBER,
                            position,
                            "error.acs.unary_number"
                    );

                    yield ValueType.NUMBER;
                }

                default -> throw error(
                        position,
                        "error.acs.unknown_operator", unary.operator()
                );
            };
        }

        if (expression instanceof Expression.Binary binary) {

            return inferBinaryType(
                    binary,
                    position
            );
        }

        throw error(
                position,
                "error.acs.unknown_expression"
        );
    }

    private ValueType inferBinaryType(
            Expression.Binary binary,
            SourcePosition position
    ) {

        ValueType left = inferType(
                binary.left(),
                position
        );

        ValueType right = inferType(
                binary.right(),
                position
        );

        String operator = binary.operator();

        switch (operator) {

            // Arithmetic
            case "+", "-", "*", "/", "%" -> {

                requireType(
                        left,
                        ValueType.NUMBER,
                        position,
                        "error.acs.arithmetic_numbers"
                );

                requireType(
                        right,
                        ValueType.NUMBER,
                        position,
                        "error.acs.arithmetic_numbers"
                );

                if ((operator.equals("/") || operator.equals("%"))
                        && isConstantZero(binary.right())) {

                    throw error(
                            position,
                            "error.acs.division_zero"
                    );
                }

                return ValueType.NUMBER;
            }

            // Numeric comparison
            case ">", ">=", "<", "<=" -> {

                requireType(
                        left,
                        ValueType.NUMBER,
                        position,
                        "error.acs.comparison_numbers"
                );

                requireType(
                        right,
                        ValueType.NUMBER,
                        position,
                        "error.acs.comparison_numbers"
                );

                return ValueType.BOOLEAN;
            }

            // Equality
            case "==", "!=" -> {

                if (left != right) {

                    throw error(
                            position,
                            "error.acs.equality_types"
                    );
                }

                return ValueType.BOOLEAN;
            }

            // Logical operations
            case "&&", "||" -> {

                requireType(
                        left,
                        ValueType.BOOLEAN,
                        position,
                        "error.acs.logical_booleans"
                );

                requireType(
                        right,
                        ValueType.BOOLEAN,
                        position,
                        "error.acs.logical_booleans"
                );

                return ValueType.BOOLEAN;
            }

            default -> throw error(
                    position,
                    "error.acs.unknown_operator", operator
            );
        }
    }

    // SCOREBOARD INTEGER VALIDATION

    private void validateIntegerLiterals(
            Expression expression,
            SourcePosition position
    ) {

        if (expression instanceof Expression.Literal literal) {

            if (literal.kind() == Expression.Kind.NUMBER) {

                try {

                    new BigDecimal(literal.value()).intValueExact();

                } catch (ArithmeticException | NumberFormatException exception) {

                    throw error(
                            position,
                            "error.acs.whole_numbers"
                    );
                }
            }

        } else if (expression instanceof Expression.Grouping grouping) {

            validateIntegerLiterals(
                    grouping.expression(),
                    position
            );

        } else if (expression instanceof Expression.Unary unary) {

            validateIntegerLiterals(
                    unary.operand(),
                    position
            );

        } else if (expression instanceof Expression.Binary binary) {

            validateIntegerLiterals(
                    binary.left(),
                    position
            );

            validateIntegerLiterals(
                    binary.right(),
                    position
            );
        }
    }

    private boolean isConstantZero(Expression expression) {

        if (expression instanceof Expression.Grouping grouping) {

            return isConstantZero(grouping.expression());
        }

        if (expression instanceof Expression.Literal literal
                && literal.kind() == Expression.Kind.NUMBER) {

            try {

                return new BigDecimal(literal.value()).compareTo(BigDecimal.ZERO) == 0;

            } catch (NumberFormatException ignored) {

                return false;
            }
        }

        if (expression instanceof Expression.Unary unary) {

            return isConstantZero(unary.operand());
        }

        return false;
    }

    // TYPE HELPERS

    private void requireType(
            ValueType actual,
            ValueType expected,
            SourcePosition position,
            String message
    ) {

        if (actual != expected) {
            throw error(position, message);
        }
    }

    // ERROR

    private SyntaxError error(SourcePosition position, String key, Object... args) {
        return new SyntaxError(key, position, args);
    }
}