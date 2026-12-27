package com.avi.client.commandeditor;

import static com.avi.client.AviSCommandScreenClient.LOGGER;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class EditorDocumentStore {

    private EditorDocumentStore() {
    }

    public static Path directory() {
        return FabricLoader.getInstance().getConfigDir().resolve("acs");
    }

    private static boolean replaceVanillaScreen = true;

    public static boolean isReplaceVanillaScreen() {
        return replaceVanillaScreen;
    }

    public static void setReplaceVanillaScreen(boolean value) {
        replaceVanillaScreen = value;
    }

    public static String loadDraft() {
        Path draft = directory().resolve("draft.acs");
        if (Files.exists(draft)) {
            try {
                return read(draft);
            } catch (IOException ignored) {
                // Пустой редактор / start with an empty editor.
            }
        }
        return "";
    }

    public static void save(String text, EditorMode mode) throws IOException {
        String name = mode == EditorMode.STANDALONE ? "draft.acs" : "last_block.acs";
        write(directory().resolve(name), text);
    }

    public static void migrate() {
        Path old = FabricLoader.getInstance().getConfigDir().resolve("adt");
        if (!Files.isDirectory(old) || Files.exists(directory())) {
            return;
        }
        try {
            Files.move(old, directory());
            List<Path> files;
            try (var walk = Files.walk(directory())) {
                files = walk.filter(path -> path.toString().endsWith(".adt")).toList();
            }
            for (Path file : files) {
                String name = file.getFileName().toString();
                Files.move(file, file.resolveSibling(name.substring(0, name.length() - 4) + ".acs"));
            }
        } catch (IOException exception) {
            LOGGER.warn("Migration failed / Не удалось перенести старые файлы", exception);
        }
    }

    public static void loadSettings() {
        Path file = directory().resolve("settings.properties");

        if (!Files.exists(file)) {

            try {
                saveSettings();
            } catch (IOException ignored) {

            }
            return;
        }

        Properties settings = new Properties();

        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            settings.load(reader);
        } catch (IOException | IllegalArgumentException exception) {
            return;
        }

        replaceVanillaScreen = !"false".equalsIgnoreCase(
                settings.getProperty("replaceVanillaScreen", "true").strip());
        EditorTheme.setMode(
                "LIGHT".equals(settings.getProperty("theme"))
                        ? EditorTheme.Mode.LIGHT
                        : EditorTheme.Mode.DARK
        );

        for (EditorTheme.Mode mode : EditorTheme.Mode.values()) {
            for (HighlightType type : HighlightType.values()) {
                String value = settings.getProperty(
                        "color." + mode.name() + "." + type.name()
                );

                Integer color = null;

                if (value != null) {
                    try {
                        color = Integer.parseInt(value, 16);
                    } catch (NumberFormatException ignored) {
                    }
                }

                EditorTheme.setCustomColor(mode, type, color);
            }
        }
    }

    public static void saveSettings() throws IOException {
        Properties settings = new Properties();
        settings.setProperty("theme", EditorTheme.getMode().name());
        settings.setProperty("replaceVanillaScreen", Boolean.toString(replaceVanillaScreen));

        for (EditorTheme.Mode mode : EditorTheme.Mode.values()) {
            for (HighlightType type : HighlightType.values()) {
                Integer color = EditorTheme.customColor(mode, type);

                if (color != null) {
                    settings.setProperty(
                            "color." + mode.name() + "." + type.name(),
                            String.format("%06X", color & 0xFFFFFF)
                    );
                }
            }
        }

        Files.createDirectories(directory());

        try (Writer writer = Files.newBufferedWriter(
                directory().resolve("settings.properties"), StandardCharsets.UTF_8)) {
            settings.store(writer,
                    "replaceVanillaScreen=true|false: заменять окно командного блока / replace the command block screen");
        }
    }

    public static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    public static String read(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }
}
