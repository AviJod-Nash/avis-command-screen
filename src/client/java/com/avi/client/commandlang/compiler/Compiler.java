package com.avi.client.commandlang.compiler;

import com.avi.client.commandlang.ScoreRef;
import com.avi.client.commandlang.ast.*;
import com.avi.client.commandlang.diagnostics.SourcePosition;
import com.avi.client.commandlang.diagnostics.SyntaxError;
import com.avi.client.commandlang.parser.Parser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles the ACS AST to a Minecraft-independent command-block plan.
 * This class does not place blocks in the world or execute commands.
 */
public final class Compiler {

    private static final String OBJECTIVE = "acs_vars";

    private static final Pattern DELAY_PATTERN =
            Pattern.compile("([0-9]+(?:\\.[0-9]+)?)(ms|gd|m|h)?");

    private final Map<String, VariableDeclaration> declarations =
            new LinkedHashMap<>();

    private final CommandOptimizer optimizer = new CommandOptimizer();

    private GlobalVariableTable globalVariables;
    private TemporaryVariableAllocator temporaryVariables;

    private record Settings(
            CommandBlockPlan.BlockType type,
            boolean conditional,
            CommandBlockPlan.Activation activation,
            int delayTicks
    ) {}

    // PUBLIC API

    /**
     * Uses a deterministic ID derived from the source text.
     * Independent programs with identical source should use compile(source, programId).
     */
    private Set<String> externalObjectives = Set.of();

    /** Scoreboard, созданные вне программы. / Scoreboards created outside the program. */
    public Compiler withObjectives(Set<String> objectives) {
        externalObjectives = Set.copyOf(objectives);
        return this;
    }

    public CommandBlockPlan compile(String source) {
        String safeSource = source == null ? "" : source;
        return compile(safeSource, "source:" + safeSource);
    }

    public CommandBlockPlan compile(String source, String programId) {
        Program program = new Parser(source).parse();
        return compile(program, programId);
    }

    public CommandBlockPlan compile(Program program, String programId) {
        if (program == null) {
            throw new IllegalArgumentException("program cannot be null");
        }
        if (programId == null || programId.isBlank()) {
            throw new IllegalArgumentException("programId cannot be blank");
        }

        reset(programId);

        // Validate semantics before generating any commands.
        new SemanticAnalyzer().analyze(program, externalObjectives);

        collectVariables(program);

        List<String> initializationCommands = compileInitializers();
        List<CommandBlockPlan.PlannedBlock> blocks = new ArrayList<>();

        for (AstNode statement : program.statements()) {
            if (statement instanceof CommandBlockStatement block) {
                compileCommandBlock(block, blocks);
            } else if (!(statement instanceof VariableDeclaration)) {
                throw error(
                        statement.position(),
                        "error.acs.outside_block"
                );
            }
        }

        return new CommandBlockPlan(
                OBJECTIVE,
                initializationCommands,
                blocks,
                globalVariables.snapshot()
        );
    }

    private void reset(String programId) {
        declarations.clear();
        globalVariables = new GlobalVariableTable();
        temporaryVariables = new TemporaryVariableAllocator(programId);
    }

    // GLOBAL VARIABLES

    private void collectVariables(Program program) {
        for (AstNode statement : program.statements()) {
            if (statement instanceof VariableDeclaration declaration) {
                declarations.put(declaration.name(), declaration);
                globalVariables.register(
                        declaration.name(),
                        declaration.position()
                );
            }
        }
    }

    private List<String> compileInitializers() {
        List<String> result = new ArrayList<>();

        // The world integration layer should run this objective-creation
        // command once and handle the "already exists" result explicitly.
        result.add("scoreboard objectives add " + OBJECTIVE + " dummy");

        for (VariableDeclaration declaration : getInitializationOrder()) {
            String holder = globalVariables.getHolder(
                    declaration.name(),
                    declaration.position()
            );
            String temporary = newTemporary();

            emitNumber(
                    declaration.initializer(),
                    temporary,
                    result,
                    declaration.position()
            );

            // Initialize the global variable only if it has no score yet.
            result.add(
                    "execute unless score " + holder + " " + OBJECTIVE
                            + " matches .. run scoreboard players operation "
                            + holder + " " + OBJECTIVE
                            + " = " + temporary + " " + OBJECTIVE
            );
        }

        return result;
    }

    private List<VariableDeclaration> getInitializationOrder() {
        List<VariableDeclaration> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();

        for (String name : declarations.keySet()) {
            visitInitializer(name, visited, result);
        }

        return result;
    }

    private void visitInitializer(
            String name,
            Set<String> visited,
            List<VariableDeclaration> result
    ) {
        if (!visited.add(name)) {
            return;
        }

        VariableDeclaration declaration = declarations.get(name);
        if (declaration == null) {
            return;
        }

        Set<String> dependencies = new LinkedHashSet<>();
        collectDependencies(declaration.initializer(), dependencies);

        for (String dependency : dependencies) {
            visitInitializer(dependency, visited, result);
        }

        result.add(declaration);
    }

    private void collectDependencies(Expression expression, Set<String> result) {
        if (expression instanceof Expression.Variable variable) {
            result.add(variable.name());
        } else if (expression instanceof Expression.Grouping grouping) {
            collectDependencies(grouping.expression(), result);
        } else if (expression instanceof Expression.Unary unary) {
            collectDependencies(unary.operand(), result);
        } else if (expression instanceof Expression.Binary binary) {
            collectDependencies(binary.left(), result);
            collectDependencies(binary.right(), result);
        }
    }

    // COMMAND BLOCKS

    private void compileCommandBlock(
            CommandBlockStatement sourceBlock,
            List<CommandBlockPlan.PlannedBlock> result
    ) {
        Settings settings = readSettings(sourceBlock);
        List<AstNode> optimizedStatements = optimizer.optimize(sourceBlock.statements());
        List<String> commands = new ArrayList<>();

        for (AstNode statement : optimizedStatements) {
            compileStatement(statement, new ArrayList<>(), settings, commands);
        }

        if (commands.isEmpty()) {
            throw error(
                    sourceBlock.position(),
                    "error.acs.empty_block"
            );
        }

        for (int i = 0; i < commands.size(); i++) {
            CommandBlockPlan.BlockType type = i == 0
                    ? settings.type()
                    : CommandBlockPlan.BlockType.CHAIN;

            // Delay belongs to the source block as a whole. It is applied
            // to the first physical block only, not every generated chain block.
            int delayTicks = i == 0 ? settings.delayTicks() : 0;

            result.add(new CommandBlockPlan.PlannedBlock(
                    type,
                    settings.conditional(),
                    i == 0
                            ? settings.activation()
                            : CommandBlockPlan.Activation.ALWAYS_ACTIVE,
                    delayTicks,
                    commands.get(i),
                    sourceBlock.position()
            ));
        }
    }

    private Settings readSettings(CommandBlockStatement block) {
        CommandBlockPlan.BlockType type = null;
        boolean conditional = false;
        CommandBlockPlan.Activation activation =
                CommandBlockPlan.Activation.NEEDS_REDSTONE;
        int delayTicks = 0;

        for (BlockDirective directive : block.directives()) {
            String name = directive.name().toLowerCase(Locale.ROOT);

            switch (name) {
                case "imp", "impulse" -> type = CommandBlockPlan.BlockType.IMPULSE;
                case "chain" -> type = CommandBlockPlan.BlockType.CHAIN;
                case "rep", "repeat" -> type = CommandBlockPlan.BlockType.REPEAT;
                case "cond", "conditional" -> conditional = true;
                case "uncond", "unconditional" -> conditional = false;
                case "always" -> activation =
                        CommandBlockPlan.Activation.ALWAYS_ACTIVE;
                case "redstone" -> activation =
                        CommandBlockPlan.Activation.NEEDS_REDSTONE;
                case "delay", "dtick" -> delayTicks = convertDelay(directive);
                default -> throw error(
                        directive.position(),
                        "error.acs.unknown_directive", name
                );
            }
        }

        if (type == null) {
            throw error(block.position(), "error.acs.missing_type");
        }

        return new Settings(type, conditional, activation, delayTicks);
    }

    // DELAY

    private int convertDelay(BlockDirective directive) {
        if (directive.arguments().size() != 1) {
            throw error(directive.position(), "error.acs.delay_argument");
        }

        String value = directive.arguments().get(0)
                .trim()
                .toLowerCase(Locale.ROOT);
        Matcher matcher = DELAY_PATTERN.matcher(value);

        if (!matcher.matches()) {
            throw error(directive.position(), "error.acs.invalid_delay", value);
        }

        try {
            BigDecimal amount = new BigDecimal(matcher.group(1));
            String unit = matcher.group(2);

            BigDecimal ticksPerUnit = switch (unit == null ? "" : unit) {
                case "" -> BigDecimal.valueOf(20);
                case "ms" -> new BigDecimal("0.02");
                case "m" -> BigDecimal.valueOf(1200);
                case "h" -> BigDecimal.valueOf(72000);
                case "gd" -> BigDecimal.valueOf(24000);
                default -> throw error(
                        directive.position(),
                        "error.acs.time_unit", unit
                );
            };

            return amount.multiply(ticksPerUnit)
                    .setScale(0, RoundingMode.CEILING)
                    .intValueExact();

        } catch (ArithmeticException | NumberFormatException exception) {
            throw error(
                    directive.position(),
                    "error.acs.delay_range"
            );
        }
    }

    // STATEMENTS

    private void compileStatement(
            AstNode statement,
            List<String> guards,
            Settings settings,
            List<String> output
    ) {
        if (statement instanceof CommandStatement command) {
            String text = command.command();
            emit(text.startsWith("/") ? text.substring(1).stripLeading() : text, guards, output);
            return;
        }

        if (statement instanceof TrackStatement track) {
            compileTrack(track, guards, output);
            return;
        }

        if (statement instanceof Assignment assignment) {
            ScoreRef external = externalRef(assignment.name());
            List<String> commands = new ArrayList<>();
            if (external != null) {
                String temporary = newTemporary();
                emitNumber(assignment.value(), temporary, commands, assignment.position());
                commands.add("scoreboard players operation " + external.holder() + " " + external.objective()
                        + " = " + temporary + " " + OBJECTIVE);
                emitAll(commands, guards, output);
                return;
            }
            String holder = getVariableHolder(assignment.name(), assignment.position());

            Set<String> used = new HashSet<>();
            collectDependencies(assignment.value(), used);
            boolean direct = !used.contains(assignment.name())
                    || isSafeInPlace(assignment.value(), assignment.name());
            String target = direct ? holder : newTemporary();
            emitNumber(assignment.value(), target, commands, assignment.position());
            if (!direct) {
                commands.add("scoreboard players operation " + holder + " " + OBJECTIVE
                        + " = " + target + " " + OBJECTIVE);
            }
            emitAll(commands, guards, output);
            return;
        }

        if (statement instanceof IfStatement ifStatement) {
            compileIf(ifStatement, guards, settings, output);
            return;
        }

        if (statement instanceof WhileStatement whileStatement) {
            compileWhile(whileStatement, guards, settings, output);
            return;
        }

        throw error(statement.position(), "error.acs.unsupported_statement");
    }

    // IF / WHILE

    /** x = x + y: безопасно менять x сразу / safe to update x directly. */
    private boolean isSafeInPlace(Expression expression, String name) {
        if (expression instanceof Expression.Binary binary
                && binary.left() instanceof Expression.Variable left
                && left.name().equals(name)) {
            Set<String> right = new HashSet<>();
            collectDependencies(binary.right(), right);
            return !right.contains(name);
        }
        return false;
    }

    private void compileIf(
            IfStatement statement,
            List<String> parentGuards,
            Settings settings,
            List<String> output
    ) {
        String conditionHolder = newTemporary();
        List<String> conditionCommands = new ArrayList<>();

        emitBoolean(
                statement.condition(),
                conditionHolder,
                conditionCommands,
                statement.position()
        );

        emitAll(conditionCommands, parentGuards, output);

        List<String> bodyGuards = new ArrayList<>(parentGuards);
        bodyGuards.add(conditionHolder);

        for (AstNode child : optimizer.optimize(statement.body())) {
            compileStatement(child, bodyGuards, settings, output);
        }
    }

    private void compileWhile(
            WhileStatement statement,
            List<String> parentGuards,
            Settings settings,
            List<String> output
    ) {
        if (settings.type() != CommandBlockPlan.BlockType.REPEAT) {
            throw error(
                    statement.position(),
                    "error.acs.while_needs_repeat"
            );
        }

        String conditionHolder = newTemporary();
        List<String> conditionCommands = new ArrayList<>();

        emitBoolean(
                statement.condition(),
                conditionHolder,
                conditionCommands,
                statement.position()
        );

        emitAll(conditionCommands, parentGuards, output);

        List<String> bodyGuards = new ArrayList<>(parentGuards);
        bodyGuards.add(conditionHolder);

        for (AstNode child : optimizer.optimize(statement.body())) {
            compileStatement(child, bodyGuards, settings, output);
        }
    }

    // TRACK

    private void compileTrack(
            TrackStatement statement,
            List<String> guards,
            List<String> output
    ) {
        List<String> preparation = new ArrayList<>();
        List<String> components = new ArrayList<>();

        for (Expression argument : statement.arguments()) {
            components.add(compileTextComponent(
                    argument,
                    preparation,
                    statement.position()
            ));
        }

        emitAll(preparation, guards, output);

        String json = components.isEmpty()
                ? "{\"text\":\"\"}"
                : "[" + String.join(",", components) + "]";

        emit("tellraw @a " + json, guards, output);
    }

    private String compileTextComponent(
            Expression expression,
            List<String> preparation,
            SourcePosition position
    ) {
        if (expression instanceof Expression.Literal literal) {
            String text = switch (literal.kind()) {
                case STRING -> decodeString(literal.value());
                case NUMBER, BOOLEAN -> literal.value();
            };

            return "{\"text\":\"" + jsonEscape(text) + "\"}";
        }

        if (expression instanceof Expression.Variable variable) {
            ScoreRef external = externalRef(variable.name());
            if (external != null) {
                return scoreComponent(external.holder(), external.objective());
            }
            return scoreComponent(getVariableHolder(variable.name(), position));
        }

        if (expression instanceof Expression.Grouping grouping) {
            return compileTextComponent(
                    grouping.expression(),
                    preparation,
                    position
            );
        }

        String temporary = newTemporary();

        if (isBooleanExpression(expression)) {
            emitBoolean(expression, temporary, preparation, position);
        } else {
            emitNumber(expression, temporary, preparation, position);
        }

        return scoreComponent(temporary);
    }

    private String scoreComponent(String holder) {
        return scoreComponent(holder, OBJECTIVE);
    }

    private String scoreComponent(String holder, String objective) {
        return "{\"score\":{\"name\":\"" + jsonEscape(holder)
                + "\",\"objective\":\"" + objective + "\"}}";
    }

    // BOOLEAN EXPRESSIONS

    private void emitBoolean(
            Expression expression,
            String target,
            List<String> output,
            SourcePosition position
    ) {
        output.add(setScore(target, 0));

        if (expression instanceof Expression.Literal literal
                && literal.kind() == Expression.Kind.BOOLEAN) {
            if (Boolean.parseBoolean(literal.value())) {
                output.add(setScore(target, 1));
            }
            return;
        }

        if (expression instanceof Expression.Grouping grouping) {
            emitBoolean(grouping.expression(), target, output, position);
            return;
        }

        if (expression instanceof Expression.Unary unary
                && unary.operator().equals("!")) {
            String operand = newTemporary();
            emitBoolean(unary.operand(), operand, output, position);

            output.add(
                    "execute unless score " + operand + " " + OBJECTIVE
                            + " matches 1 run " + setScore(target, 1)
            );
            return;
        }

        if (expression instanceof Expression.Binary binary) {
            String operator = binary.operator();

            if (operator.equals("&&") || operator.equals("||")) {
                emitLogical(binary, target, output, position);
                return;
            }

            if (isComparisonOperator(operator)) {
                emitComparison(binary, target, output, position);
                return;
            }
        }

        throw error(position, "error.acs.not_boolean");
    }

    private void emitLogical(
            Expression.Binary binary,
            String target,
            List<String> output,
            SourcePosition position
    ) {
        String left = newTemporary();
        String right = newTemporary();

        emitBoolean(binary.left(), left, output, position);
        emitBoolean(binary.right(), right, output, position);

        if (binary.operator().equals("&&")) {
            output.add(
                    "execute if score " + left + " " + OBJECTIVE
                            + " matches 1 if score " + right + " " + OBJECTIVE
                            + " matches 1 run " + setScore(target, 1)
            );
        } else {
            output.add(
                    "execute if score " + left + " " + OBJECTIVE
                            + " matches 1 run " + setScore(target, 1)
            );
            output.add(
                    "execute if score " + right + " " + OBJECTIVE
                            + " matches 1 run " + setScore(target, 1)
            );
        }
    }

    private void emitComparison(
            Expression.Binary binary,
            String target,
            List<String> output,
            SourcePosition position
    ) {
        if (isStaticallyComparable(binary)) {
            if (evaluateConstantComparison(binary)) {
                output.add(setScore(target, 1));
            }
            return;
        }

        String left = newTemporary();
        String right = newTemporary();
        if (isBooleanExpression(binary.left())) {
            emitBoolean(binary.left(), left, output, position);
            emitBoolean(binary.right(), right, output, position);
        } else {
            emitNumber(binary.left(), left, output, position);
            emitNumber(binary.right(), right, output, position);
        }

        boolean notEqual = binary.operator().equals("!=");
        String operator = notEqual || binary.operator().equals("==") ? "=" : binary.operator();
        output.add(
                "execute " + (notEqual ? "unless" : "if") + " score " + left + " " + OBJECTIVE
                        + " " + operator + " " + right + " " + OBJECTIVE
                        + " run " + setScore(target, 1)
        );
    }

    private boolean isComparisonOperator(String operator) {
        return switch (operator) {
            case "==", "!=", ">", ">=", "<", "<=" -> true;
            default -> false;
        };
    }

    private boolean isStaticallyComparable(Expression.Binary binary) {
        if (!(ungroup(binary.left()) instanceof Expression.Literal left)
                || !(ungroup(binary.right()) instanceof Expression.Literal right)) {
            return false;
        }

        return left.kind() == right.kind()
                && left.kind() != Expression.Kind.NUMBER
                && (binary.operator().equals("==")
                    || binary.operator().equals("!="));
    }

    private Expression ungroup(Expression expression) {
        return expression instanceof Expression.Grouping grouping
                ? ungroup(grouping.expression())
                : expression;
    }

    private boolean evaluateConstantComparison(Expression.Binary binary) {
        Expression.Literal left = (Expression.Literal) ungroup(binary.left());
        Expression.Literal right = (Expression.Literal) ungroup(binary.right());

        String leftValue = left.kind() == Expression.Kind.STRING
                ? decodeString(left.value())
                : left.value();
        String rightValue = right.kind() == Expression.Kind.STRING
                ? decodeString(right.value())
                : right.value();

        boolean equal = leftValue.equals(rightValue);
        return binary.operator().equals("==") ? equal : !equal;
    }

    // NUMERIC EXPRESSIONS

    private void emitNumber(
            Expression expression,
            String target,
            List<String> output,
            SourcePosition position
    ) {
        if (expression instanceof Expression.Literal literal) {
            if (literal.kind() != Expression.Kind.NUMBER) {
                throw error(position, "error.acs.not_numeric");
            }

            output.add(setScore(target, parseInteger(literal.value(), position)));
            return;
        }

        if (expression instanceof Expression.Variable variable) {
            ScoreRef external = externalRef(variable.name());
            if (external != null) {
                output.add("scoreboard players operation " + target + " " + OBJECTIVE
                        + " = " + external.holder() + " " + external.objective());
                return;
            }
            String holder = getVariableHolder(variable.name(), position);
            if (!target.equals(holder)) {
                output.add(
                        "scoreboard players operation "
                                + target + " " + OBJECTIVE
                                + " = " + holder + " " + OBJECTIVE
                );
            }
            return;
        }

        if (expression instanceof Expression.Grouping grouping) {
            emitNumber(grouping.expression(), target, output, position);
            return;
        }

        if (expression instanceof Expression.Unary unary) {
            emitNumber(unary.operand(), target, output, position);

            if (unary.operator().equals("-")) {
                String minusOne = newTemporary();
                output.add(setScore(minusOne, -1));
                output.add(
                        "scoreboard players operation "
                                + target + " " + OBJECTIVE
                                + " *= " + minusOne + " " + OBJECTIVE
                );
            }
            return;
        }

        if (expression instanceof Expression.Binary binary) {
            String operation = switch (binary.operator()) {
                case "+" -> "+=";
                case "-" -> "-=";
                case "*" -> "*=";
                case "/" -> "/=";
                case "%" -> "%=";
                default -> throw error(position, "error.acs.not_operator");
            };

            if (!isSameVariable(binary.left(), target, position)) {
                emitNumber(binary.left(), target, output, position);
            }

            String right = newTemporary();
            emitNumber(binary.right(), right, output, position);

            output.add(
                    "scoreboard players operation "
                            + target + " " + OBJECTIVE
                            + " " + operation
                            + " " + right + " " + OBJECTIVE
            );
            return;
        }

        throw error(position, "error.acs.unsupported_numeric");
    }

    private boolean isSameVariable(
            Expression expression,
            String target,
            SourcePosition position
    ) {
        if (expression instanceof Expression.Variable variable) {
            return externalRef(variable.name()) == null
                    && target.equals(getVariableHolder(variable.name(), position));
        }

        if (expression instanceof Expression.Grouping grouping) {
            return isSameVariable(grouping.expression(), target, position);
        }

        return false;
    }

    // EXPRESSION HELPERS

    private boolean isBooleanExpression(Expression expression) {
        if (expression instanceof Expression.Literal literal) {
            return literal.kind() == Expression.Kind.BOOLEAN;
        }

        if (expression instanceof Expression.Grouping grouping) {
            return isBooleanExpression(grouping.expression());
        }

        if (expression instanceof Expression.Unary unary) {
            return unary.operator().equals("!");
        }

        if (expression instanceof Expression.Binary binary) {
            return switch (binary.operator()) {
                case "==", "!=", ">", ">=", "<", "<=", "&&", "||" -> true;
                default -> false;
            };
        }

        return false;
    }

    private int parseInteger(String value, SourcePosition position) {
        try {
            return new BigDecimal(value).intValueExact();
        } catch (ArithmeticException | NumberFormatException exception) {
            throw error(position, "error.acs.number_range");
        }
    }

    // SCOREBOARD HELPERS

    private String setScore(String holder, int value) {
        return "scoreboard players set " + holder + " " + OBJECTIVE + " " + value;
    }

    /** null, если это переменная var. / null for a var variable. */
    private ScoreRef externalRef(String name) {
        if (ScoreRef.isEncoded(name)) {
            ScoreRef ref = ScoreRef.decode(name);
            boolean isVar = globalVariables.contains(ref.objective())
                    && ref.holder().equals(ScoreRef.DEFAULT_HOLDER);
            return isVar ? null : ref;
        }
        return globalVariables.contains(name) ? null : new ScoreRef(name, ScoreRef.DEFAULT_HOLDER);
    }

    private String getVariableHolder(String name, SourcePosition position) {
        String plain = ScoreRef.isEncoded(name) ? ScoreRef.decode(name).objective() : name;
        return globalVariables.getHolder(plain, position);
    }

    private String newTemporary() {
        return temporaryVariables.next();
    }

    // COMMAND EMISSION

    private void emit(String command, List<String> guards, List<String> output) {
        output.add(applyGuards(command, guards));
    }

    private void emitAll(
            List<String> commands,
            List<String> guards,
            List<String> output
    ) {
        for (String command : commands) {
            emit(command, guards, output);
        }
    }

    private String applyGuards(String command, List<String> guards) {
        if (guards.isEmpty()) {
            return command;
        }

        StringBuilder result = new StringBuilder("execute");

        for (String guard : guards) {
            result.append(" if score ")
                    .append(guard)
                    .append(" ")
                    .append(OBJECTIVE)
                    .append(" matches 1");
        }

        return result.append(" run ").append(command).toString();
    }

    // STRING HELPERS

    private String decodeString(String raw) {
        if (raw.length() < 2) {
            return raw;
        }

        String value = raw.substring(1, raw.length() - 1);
        StringBuilder result = new StringBuilder();

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            if (c != '\\' || i + 1 >= value.length()) {
                result.append(c);
                continue;
            }

            char escaped = value.charAt(++i);
            switch (escaped) {
                case 'n' -> result.append('\n');
                case 'r' -> result.append('\r');
                case 't' -> result.append('\t');
                case '\\' -> result.append('\\');
                case '"' -> result.append('"');
                case '\'' -> result.append('\'');
                default -> result.append('\\').append(escaped);
            }
        }

        return result.toString();
    }

    private String jsonEscape(String value) {
        StringBuilder result = new StringBuilder();

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            switch (c) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (c < 0x20) {
                        result.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        result.append(c);
                    }
                }
            }
        }

        return result.toString();
    }

    // ERRORS

    private SyntaxError error(SourcePosition position, String key, Object... args) {
        return new SyntaxError(key, position, args);
    }
}
