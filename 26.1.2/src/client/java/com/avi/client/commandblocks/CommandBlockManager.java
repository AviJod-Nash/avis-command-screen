package com.avi.client.commandblocks;

import com.avi.client.commandeditor.ScoreboardObjectives;
import com.avi.client.commandlang.diagnostics.LocalizedException;
import static com.avi.client.AviSCommandScreenClient.LOGGER;
import com.avi.client.commandeditor.EditorDocumentStore;
import com.avi.client.commandlang.compiler.CommandBlockPlan;
import com.avi.client.commandlang.compiler.Compiler;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSetCommandBlockPacket;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds command-block chains from ACS programs.
 *
 * Normal programs use their original command-block layout.
 * Programs containing delays use a vanilla repeating command block
 * as a tick clock and vanilla scoreboard/execute commands.
 *
 * No custom Minecraft commands are registered.
 */
public final class CommandBlockManager {

    private static final int TIMEOUT_TICKS = 100;

    private static final String CLOCK_HOLDER = "#acs_clock";
    private static final String SUCCESS_PREFIX = "#acs_s";
    private static final String INITIAL_SUCCESS_HOLDER = "#acs_s_init";

    private static Job job;
    private static int waited;

    private record RuntimeBlock(
            String command,
            CommandBlockEntity.Mode mode,
            boolean conditional,
            boolean automatic
    ) {}

    private record Job(
            ClientLevel level,
            BlockPos origin,
            Direction facing,
            List<RuntimeBlock> blocks,
            boolean delayed,
            String objective,
            int physicalLength,
            String timerCommand,
            boolean timerConditional,
            boolean timerAutomatic
    ) {
        private Job {
            blocks = List.copyOf(blocks);
        }
    }

    private record DelayedBuild(
            List<RuntimeBlock> blocks,
            String timerCommand,
            boolean timerConditional,
            boolean timerAutomatic,
            int physicalLength
    ) {
        private DelayedBuild {
            blocks = List.copyOf(blocks);
        }
    }

    private CommandBlockManager() {
    }

    // APPLY

    /**
     * Compiles the ACS source and starts constructing its command-block chain.
     */
    public static void apply(BlockPos origin, String source) {

        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null || mc.level == null) {
            throw new LocalizedException("error.avis-command-screen.no_world");
        }

        if (!mc.player.canUseGameMasterBlocks()) {
            throw new LocalizedException("error.avis-command-screen.no_permission");
        }

        if (job != null) {
            throw new LocalizedException("error.avis-command-screen.busy");
        }

        CommandBlockPlan plan = new Compiler().withObjectives(ScoreboardObjectives.get()).compile(
                source,
                "block:" + origin.getX() + "," + origin.getY() + "," + origin.getZ()
        );

        List<CommandBlockPlan.PlannedBlock> plannedBlocks = plan.blocks();

        if (plannedBlocks.isEmpty()) {
            throw new LocalizedException("error.avis-command-screen.no_blocks");
        }

        boolean hasDelays = plannedBlocks.stream()
                .anyMatch(block -> block.delayTicks() > 0);

        String objective = plan.scoreboardObjective();

        List<RuntimeBlock> runtimeBlocks;
        String timerCommand = null;

        boolean timerConditional = false;
        boolean timerAutomatic = true;

        int physicalLength;

        if (hasDelays) {

            DelayedBuild build = buildDelayedBlocks(
                    plannedBlocks,
                    objective,
                    origin
            );

            runtimeBlocks = build.blocks();
            timerCommand = build.timerCommand();

            timerConditional = build.timerConditional();
            timerAutomatic = build.timerAutomatic();

            physicalLength = build.physicalLength();

        } else {

            runtimeBlocks = buildNormalBlocks(plannedBlocks);

            physicalLength = runtimeBlocks.size();
        }

        ClientLevel level = mc.level;

        BlockState originState = level.getBlockState(origin);

        if (!(originState.getBlock() instanceof CommandBlock)) {
            throw new LocalizedException("error.avis-command-screen.origin_missing");
        }

        Direction facing = originState.getValue(CommandBlock.FACING);

        // VALIDATE THE ENTIRE LINE

        for (int i = 1; i < physicalLength; i++) {

            BlockPos pos = origin.relative(facing, i);

            BlockState state = level.getBlockState(pos);

            if (level.isOutsideBuildHeight(pos) || !level.isLoaded(pos)) {
                throw new LocalizedException("error.avis-command-screen.out_of_world");
            }

            if (!state.isAir() && !(state.getBlock() instanceof CommandBlock)) {
                throw new LocalizedException("error.avis-command-screen.obstructed", pos.toShortString());
            }
        }

        // INITIALIZATION

        if (hasDelays) {

            /*
             * Disable the previous command block before resetting the clock.
             * The timer will be activated only after the entire new chain
             * has been configured.
             */
            mc.player.connection.send(new ServerboundSetCommandBlockPacket(
                    origin,
                    "",
                    CommandBlockEntity.Mode.AUTO,
                    true,
                    false,
                    false
            ));

            // Create the objective and initialize ACS variables.
            plan.initializationCommands().forEach(
                    mc.player.connection::sendCommand
            );

            // Reset the global program clock.
            mc.player.connection.sendCommand(
                    "scoreboard players set "
                            + CLOCK_HOLDER + " "
                            + objective + " 0"
            );

            // The first conditional block is controlled by the timer block.
            mc.player.connection.sendCommand(
                    "scoreboard players set "
                            + INITIAL_SUCCESS_HOLDER + " "
                            + objective + " 1"
            );

            // Prevent success values from previous program executions
            // from affecting this execution.
            for (int i = 0; i < plannedBlocks.size(); i++) {

                mc.player.connection.sendCommand(
                        "scoreboard players set "
                                + SUCCESS_PREFIX + i + " "
                                + objective + " 0"
                );
            }

        } else {

            boolean usesScores = !plan.variables().isEmpty()
                    || plannedBlocks.stream()
                    .anyMatch(block ->
                            block.command().contains(objective)
                    );

            if (usesScores) {
                plan.initializationCommands().forEach(
                        mc.player.connection::sendCommand
                );
            }
        }

        // CREATE MISSING COMMAND BLOCKS

        for (int i = 1; i < physicalLength; i++) {

            BlockPos pos = origin.relative(facing, i);

            if (!isReady(level, pos, facing)) {

                mc.player.connection.sendCommand(
                        setBlock(
                                pos,
                                "minecraft:chain_command_block[facing="
                                        + facing.getSerializedName() + "]"
                        )
                );
            }
        }

        // REMOVE OLD CHAIN TAIL

        for (int i = physicalLength; i < loadLength(origin); i++) {

            BlockPos pos = origin.relative(facing, i);

            if (isReady(level, pos, facing)) {
                mc.player.connection.sendCommand(
                        setBlock(pos, "minecraft:air")
                );
            }
        }

        // SAVE SOURCE

        try {

            EditorDocumentStore.write(
                    BlockSources.source(origin),
                    source
            );

            EditorDocumentStore.write(
                    BlockSources.expected(origin),
                    hasDelays ? timerCommand : runtimeBlocks.get(0).command()
            );
            EditorDocumentStore.write(
                    BlockSources.length(origin),
                    Integer.toString(physicalLength)
            );

        } catch (IOException exception) {

            throw new LocalizedException("error.avis-command-screen.save_source", exception.getMessage());
        }

        // START BUILD JOB

        job = new Job(
                level,
                origin,
                facing,
                runtimeBlocks,
                hasDelays,
                objective,
                physicalLength,
                timerCommand,
                timerConditional,
                timerAutomatic
        );

        waited = 0;
    }

    // NORMAL BLOCK GENERATION

    private static List<RuntimeBlock> buildNormalBlocks(
            List<CommandBlockPlan.PlannedBlock> source
    ) {

        List<RuntimeBlock> result = new ArrayList<>();

        for (CommandBlockPlan.PlannedBlock block : source) {

            CommandBlockEntity.Mode mode = switch (block.type()) {
                case IMPULSE -> CommandBlockEntity.Mode.REDSTONE;
                case CHAIN -> CommandBlockEntity.Mode.SEQUENCE;
                case REPEAT -> CommandBlockEntity.Mode.AUTO;
            };

            result.add(new RuntimeBlock(
                    block.command(),
                    mode,
                    block.conditional(),
                    block.activation()
                            == CommandBlockPlan.Activation.ALWAYS_ACTIVE
            ));
        }

        return result;
    }

    // DELAY GENERATION

    private static DelayedBuild buildDelayedBlocks(
            List<CommandBlockPlan.PlannedBlock> source,
            String objective,
            BlockPos origin
    ) {

        List<RuntimeBlock> result = new ArrayList<>();

        long elapsedTicks = 0;

        boolean repeating = false;
        boolean hasRepeatingBlock = false;

        int lastDueTick = 1;

        for (int i = 0; i < source.size(); i++) {

            CommandBlockPlan.PlannedBlock block = source.get(i);

            // -------------------------------------------------
            // BLOCK TYPE
            // -------------------------------------------------

            if (block.type() == CommandBlockPlan.BlockType.REPEAT) {

                repeating = true;
                hasRepeatingBlock = true;

            } else if (block.type() == CommandBlockPlan.BlockType.IMPULSE) {

                repeating = false;
            }

            // CHAIN inherits the current execution mode.

            // -------------------------------------------------
            // TIME
            // -------------------------------------------------

            if (block.delayTicks() > 0) {
                elapsedTicks += block.delayTicks();
            }

            long dueLong = elapsedTicks + 1L;

            if (dueLong > Integer.MAX_VALUE) {
                throw new LocalizedException("error.avis-command-screen.delay_total");
            }

            int dueTick = (int) dueLong;
            lastDueTick = dueTick;

            String timeCondition = repeating
                    ? "matches " + dueTick + ".."
                    : "matches " + dueTick;

            // -------------------------------------------------
            // SUCCESS TRACKING
            // -------------------------------------------------

            String currentHolder = SUCCESS_PREFIX + i;

            String commandBody = block.command();

            if (block.conditional()) {

                String previousHolder = i == 0
                        ? INITIAL_SUCCESS_HOLDER
                        : SUCCESS_PREFIX + (i - 1);

                commandBody =
                        "execute if score "
                                + previousHolder + " "
                                + objective
                                + " matches 1 run "
                                + commandBody;
            }

            /*
             * The outer execute checks the scheduled tick.
             *
             * execute store success remembers whether the actual command
             * succeeded. The score remains unchanged between scheduled ticks.
             *
             * This allows conditional commands to depend on a command
             * that successfully executed several ticks earlier.
             */
            String scheduledCommand =
                    "execute if score "
                            + CLOCK_HOLDER + " "
                            + objective + " "
                            + timeCondition
                            + " run execute store success score "
                            + currentHolder + " "
                            + objective
                            + " run "
                            + commandBody;

            // -------------------------------------------------
            // PHYSICAL COMMAND BLOCK
            // -------------------------------------------------

            /*
             * In delayed mode all program blocks become chain blocks.
             * The timer root starts the chain every tick.
             *
             * Original conditional behavior is handled by the scoreboard
             * success values above.
             */
            // Chain blocks are always active; the timer controls execution.
            result.add(new RuntimeBlock(
                    scheduledCommand,
                    CommandBlockEntity.Mode.SEQUENCE,
                    false,
                    true
            ));
        }

        // TIMER CLEANUP
        if (!hasRepeatingBlock) {

            String cleanupCommand =
                    "execute if score " + CLOCK_HOLDER + " " + objective
                            + " matches " + lastDueTick
                            + " run data merge block "
                            + origin.getX() + " " + origin.getY() + " " + origin.getZ()
                            + " {auto:0b}";

            result.add(new RuntimeBlock(
                    cleanupCommand,
                    CommandBlockEntity.Mode.SEQUENCE,
                    false,
                    true
            ));
        }

        // TIMER ROOT

        String timerCommand =
                "scoreboard players add "
                        + CLOCK_HOLDER + " "
                        + objective + " 1";

        CommandBlockPlan.PlannedBlock first = source.get(0);

        boolean timerConditional = first.conditional();

        boolean timerAutomatic =
                first.activation()
                        == CommandBlockPlan.Activation.ALWAYS_ACTIVE;

        /*
         * Physical layout:
         *
         * origin                  -> repeating timer
         * origin + facing         -> first program command
         * origin + facing * 2     -> second program command
         * ...
         */
        int physicalLength = result.size() + 1;

        return new DelayedBuild(
                result,
                timerCommand,
                timerConditional,
                timerAutomatic,
                physicalLength
        );
    }

    // CLIENT TICK

    /**
     * Waits for the server to place the blocks and configures them.
     *
     * This method should continue to be called from the existing
     * client tick integration.
     */
    public static void tick(Minecraft mc) {

        if (job == null) {
            return;
        }

        if (mc.player == null
                || mc.level != job.level()) {
            job = null;
            return;
        }

        if (++waited > TIMEOUT_TICKS) {
            LOGGER.warn("Command block chain at {} timed out / Время построения цепочки истекло",
                    job.origin().toShortString());
            job = null;
            return;
        }

        // The root block must still exist.
        if (!isReady(job.level(), job.origin(), job.facing())) {
            return;
        }

        int offset = job.delayed() ? 1 : 0;

        // Wait until every physical block has appeared on the server.
        for (int i = 0; i < job.blocks().size(); i++) {

            BlockPos pos = job.origin().relative(
                    job.facing(),
                    i + offset
            );

            if (!isReady(job.level(), pos, job.facing())) {
                return;
            }
        }

        // CONFIGURE COMMAND BLOCKS

        /*
         * Configure from the end to the beginning.
         * The timer root is configured last so it cannot start
         * before the entire program is ready.
         */
        for (int i = job.blocks().size() - 1; i >= 0; i--) {

            RuntimeBlock block = job.blocks().get(i);

            BlockPos pos = job.origin().relative(
                    job.facing(),
                    i + offset
            );

            mc.player.connection.send(
                    new ServerboundSetCommandBlockPacket(
                            pos,
                            block.command(),
                            block.mode(),
                            true,
                            block.conditional(),
                            block.automatic()
                    )
            );
        }

        // ACTIVATE TIMER

        if (job.delayed()) {

            mc.player.connection.send(
                    new ServerboundSetCommandBlockPacket(
                            job.origin(),
                            job.timerCommand(),
                            CommandBlockEntity.Mode.AUTO,
                            true,
                            job.timerConditional(),
                            job.timerAutomatic()
                    )
            );
        }

        job = null;
    }

    // HELPERS

    private static boolean isReady(
            ClientLevel level,
            BlockPos pos,
            Direction facing
    ) {

        BlockState state = level.getBlockState(pos);

        return state.getBlock() instanceof CommandBlock
                && state.getValue(CommandBlock.FACING) == facing;
    }

    private static String setBlock(
            BlockPos pos,
            String block
    ) {

        return "setblock "
                + pos.getX() + " "
                + pos.getY() + " "
                + pos.getZ() + " "
                + block;
    }

    private static int loadLength(BlockPos origin) {

        try {

            return Integer.parseInt(
                    EditorDocumentStore.read(
                            BlockSources.length(origin)
                    ).strip()
            );

        } catch (IOException | NumberFormatException exception) {

            return 0;
        }
    }
}