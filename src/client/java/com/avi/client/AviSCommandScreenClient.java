package com.avi.client;

import com.avi.client.commandblocks.CommandBlockManager;
import com.avi.client.commandblocks.CommandBlockReader;
import com.avi.client.commandeditor.CommandEditorScreen;
import com.avi.client.commandeditor.EditorDocumentStore;
import com.avi.client.commandeditor.EditorMode;
import com.avi.client.commandeditor.TextDocument;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.CommandBlockEditScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AviSCommandScreenClient implements ClientModInitializer {

    public static final String MOD_ID = "avis-command-screen";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        EditorDocumentStore.migrate();
        EditorDocumentStore.loadSettings();

        KeyMapping openEditorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key." + MOD_ID + ".open_editor",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_I,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "general"))
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            CommandBlockManager.tick(client);
            while (openEditorKey.consumeClick()) {
                if (client.player != null) {
                    openStandaloneEditor();
                }
            }
        });

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof CommandBlockEditScreen)
                    || !(client.hitResult instanceof BlockHitResult hit)
                    || client.level == null) {
                return;
            }
            EditorDocumentStore.loadSettings();
            if (!EditorDocumentStore.isReplaceVanillaScreen()) {
                return;
            }
            BlockPos pos = hit.getBlockPos().immutable();
            if (!(client.level.getBlockEntity(pos) instanceof CommandBlockEntity entity)) {
                return;
            }
            ScreenEvents.afterTick(screen).register(current -> {
                boolean loaded = Screens.getWidgets(current).stream().anyMatch(widget ->
                        widget.active && widget.getMessage().equals(CommonComponents.GUI_DONE));
                if (loaded) {
                    openBlockEditor(pos, entity);
                }
            });
        });
    }

    private static void openStandaloneEditor() {
        CommandEditorScreen.open(
                new TextDocument(EditorDocumentStore.loadDraft()),
                EditorMode.STANDALONE,
                null);
    }

    private static void openBlockEditor(BlockPos pos, CommandBlockEntity entity) {
        CommandEditorScreen.open(
                new TextDocument(CommandBlockReader.read(pos, entity)),
                EditorMode.COMMAND_BLOCK,
                source -> {
                    CommandBlockManager.apply(pos, source);
                    return true;
                });
    }
}
