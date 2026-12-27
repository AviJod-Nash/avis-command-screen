package com.avi.client.commandeditor;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

import java.nio.file.Path;
import java.util.function.Consumer;

public final class FileDialogs {

    private static Consumer<Path> pending;

    private static final SDL_DialogFileCallback CALLBACK =
            SDL_DialogFileCallback.create((userdata, fileList, filter) -> {
                long first = fileList == 0L ? 0L : MemoryUtil.memGetAddress(fileList);
                Path path = first == 0L ? null : Path.of(MemoryUtil.memUTF8(first));

                Minecraft.getInstance().execute(() -> {
                    Consumer<Path> action = pending;
                    pending = null;
                    if (action != null && path != null) {
                        action.accept(path);
                    }
                });
            });

    private static final SDL_DialogFileFilter.Buffer IMPORT = filters(
            "ACS / mcfunction", "acs;mcfunction");
    private static final SDL_DialogFileFilter.Buffer ACS = filters("ACS", "acs");
    private static final SDL_DialogFileFilter.Buffer FUNCTION = filters(
            "mcfunction", "mcfunction");

    private FileDialogs() {
    }

    private static SDL_DialogFileFilter.Buffer filters(String name, String pattern) {
        SDL_DialogFileFilter.Buffer buffer = SDL_DialogFileFilter.calloc(1);
        buffer.get(0)
                .name(MemoryUtil.memUTF8(name))
                .pattern(MemoryUtil.memUTF8(pattern));
        return buffer;
    }

    public static void open(Consumer<Path> action) {
        pending = action;
        SDLDialog.SDL_ShowOpenFileDialog(CALLBACK, 0L,
                Minecraft.getInstance().getWindow().handle(),
                IMPORT, (CharSequence) null, false);
    }

    public static void save(String extension, Consumer<Path> action) {
        pending = path -> {
            String name = path.getFileName().toString();
            action.accept(name.toLowerCase().endsWith("." + extension)
                    ? path
                    : path.resolveSibling(name + "." + extension));
        };
        SDLDialog.SDL_ShowSaveFileDialog(CALLBACK, 0L,
                Minecraft.getInstance().getWindow().handle(),
                extension.equals("acs") ? ACS : FUNCTION, (CharSequence) null);
    }
}
