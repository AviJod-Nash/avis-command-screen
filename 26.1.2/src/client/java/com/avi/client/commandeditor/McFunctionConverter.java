package com.avi.client.commandeditor;

import com.avi.client.commandlang.diagnostics.LocalizedException;
import java.util.function.BiFunction;
import com.avi.client.commandlang.compiler.CommandBlockPlan;
import com.avi.client.commandlang.compiler.Compiler;
import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.HashSet;
import java.util.Set;

public final class McFunctionConverter {

    private McFunctionConverter() {
    }

    public static String toAcs(String mcfunction) {
        if (mcfunction == null || mcfunction.isBlank()) {
            return "@imp\n";
        }

        StringBuilder result = new StringBuilder("@imp\n");
        String joined = mcfunction.replaceAll("\\\\[ \\t]*\\r?\\n[ \\t]*", "");

        for (String raw : joined.split("\\r?\\n")) {
            String line = raw.strip();

            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("#")) {
                result.append("//").append(line.substring(1)).append('\n');
                continue;
            }
            if (line.startsWith("$")) {
                throw new LocalizedException("error.avis-command-screen.macros");
            }
            if (line.startsWith("/")) {
                line = line.substring(1).stripLeading();
            }
            if (!line.isEmpty()) {
                result.append(line).append('\n');
            }
        }
        return result.toString();
    }

    public static String fromAcs(String source, Set<String> objectives,
                                  BiFunction<String, Object[], String> translator) {
        CommandBlockPlan plan = new Compiler().withObjectives(objectives).compile(source);
        StringBuilder result = new StringBuilder("# " + translator.apply("mcfunction.avis-command-screen.header", new Object[0]) + "\n");

        boolean usesScores = plan.blocks().stream()
                .anyMatch(block -> block.command().contains(plan.scoreboardObjective()));

        if (usesScores || !plan.variables().isEmpty()) {
            plan.initializationCommands()
                    .forEach(command -> result.append(normalizeCommand(command)).append('\n'));
        }

        Set<SourcePosition> warnedPositions = new HashSet<>();

        for (CommandBlockPlan.PlannedBlock block : plan.blocks()) {
            if (warnedPositions.add(block.position())) {
                if (block.type() == CommandBlockPlan.BlockType.REPEAT) {
                    warn(result, translator, "repeat");
                }
                if (block.conditional()) {
                    warn(result, translator, "conditional");
                }
                if (block.delayTicks() > 0) {
                    warn(result, translator, "delay", block.delayTicks());
                }
            }

            String command = normalizeCommand(block.command());
            if (!command.isEmpty()) {
                result.append(command).append('\n');
            }
        }
        return result.toString();
    }

    private static void warn(StringBuilder result, BiFunction<String, Object[], String> translator,
                             String key, Object... args) {
        result.append("# ")
                .append(translator.apply("mcfunction.avis-command-screen." + key, args))
                .append('\n');
    }

    private static String normalizeCommand(String command) {
        String trimmed = command == null ? "" : command.strip();
        if (trimmed.startsWith("/")) {
            return trimmed.substring(1).stripLeading();
        }
        return trimmed;
    }
}