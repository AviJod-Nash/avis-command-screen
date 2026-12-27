package com.avi.client.commandblocks;

import com.avi.client.commandeditor.EditorDocumentStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.nio.file.Path;

public final class BlockSources {

    private BlockSources() {
    }

    public static Path source(BlockPos pos) {
        return file(pos, ".acs");
    }

    public static Path length(BlockPos pos) {
        return file(pos, ".len");
    }

    public static Path expected(BlockPos pos) {
        return file(pos, ".cmd");
    }

    private static Path file(BlockPos pos, String extension) {
        Minecraft mc = Minecraft.getInstance();
        String world = "unknown";
        if (mc.getSingleplayerServer() != null) {
            world = mc.getSingleplayerServer().getWorldData().getLevelName();
        } else if (mc.getCurrentServer() != null) {
            world = mc.getCurrentServer().ip;
        }
        String key = world + "_" + mc.level.dimension() + "_"
                + pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
        return EditorDocumentStore.directory().resolve("blocks")
                .resolve(key.replaceAll("[^\\p{L}\\p{N}._-]+", "_") + extension);
    }
}
