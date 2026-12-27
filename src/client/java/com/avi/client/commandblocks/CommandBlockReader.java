package com.avi.client.commandblocks;

import com.avi.client.commandeditor.EditorDocumentStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.CommandBlockEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CommandBlockReader {

    private CommandBlockReader() {
    }

    public static String read(BlockPos pos, CommandBlockEntity entity) {
        Path saved = BlockSources.source(pos);
        if (Files.exists(saved) && isUnchanged(pos, entity)) {
            try {
                return EditorDocumentStore.read(saved);
            } catch (IOException ignored) {
            }
        }

        String header = switch (entity.getMode()) {
            case REDSTONE -> "@imp";
            case SEQUENCE -> "@chain";
            case AUTO -> "@rep";
        };
        if (entity.isConditional()) {
            header += " @cond";
        }
        if (entity.isAutomatic()) {
            header += " @always";
        }
        return header + "\n" + entity.getCommandBlock().getCommand();
    }

    private static boolean isUnchanged(BlockPos pos, CommandBlockEntity entity) {
        Path expected = BlockSources.expected(pos);
        if (!Files.exists(expected)) {
            return true;
        }
        try {
            return EditorDocumentStore.read(expected).equals(entity.getCommandBlock().getCommand());
        } catch (IOException exception) {
            return false;
        }
    }
}
