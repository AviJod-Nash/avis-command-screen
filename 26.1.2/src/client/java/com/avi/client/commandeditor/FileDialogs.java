package com.avi.client.commandeditor;

import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class FileDialogs {

    private static boolean open;

    private FileDialogs() {
    }

    public static void open(Consumer<Path> action) {
        show(action, () -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer patterns = stack.pointers(
                        stack.UTF8("*.acs"), stack.UTF8("*.mcfunction"));
                return TinyFileDialogs.tinyfd_openFileDialog(
                        "Import", "", patterns, "ACS / mcfunction", false);
            }
        });
    }

    public static void save(String extension, Consumer<Path> action) {
        Consumer<Path> withExtension = path -> {
            String name = path.getFileName().toString();
            action.accept(name.toLowerCase().endsWith("." + extension)
                    ? path
                    : path.resolveSibling(name + "." + extension));
        };

        show(withExtension, () -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer patterns = stack.pointers(stack.UTF8("*." + extension));
                return TinyFileDialogs.tinyfd_saveFileDialog(
                        "Export", "script." + extension, patterns, extension);
            }
        });
    }

    // TinyFileDialogs blocks, so it runs outside the render thread.
    private static void show(Consumer<Path> action, Supplier<String> dialog) {
        if (open) {
            return;
        }
        open = true;

        Thread thread = new Thread(() -> {
            String result = null;
            try {
                result = dialog.get();
            } finally {
                String selected = result;
                Minecraft.getInstance().execute(() -> {
                    open = false;
                    if (selected != null) {
                        action.accept(Path.of(selected));
                    }
                });
            }
        }, "acs-file-dialog");
        thread.setDaemon(true);
        thread.start();
    }
}
