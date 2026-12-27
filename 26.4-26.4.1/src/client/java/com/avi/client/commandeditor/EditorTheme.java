package com.avi.client.commandeditor;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class EditorTheme {

    public enum Mode {
        DARK,
        LIGHT
    }

    public record Palette(
            int background,
            int panel,
            int header,
            int border,
            int text,
            int mutedText,
            int accent,
            int editorText,
            int cursor
    ) {}

    private static volatile Mode currentMode = Mode.DARK;

    private static final Map<String, Integer> CUSTOM_COLORS =
            new ConcurrentHashMap<>();

    private static final Palette DARK = new Palette(
            0xFF0D1117,
            0xFF111820,
            0xFF151D27,
            0xFF263241,
            0xFFE6EDF3,
            0xFF8293A5,
            0xFF67C8A5,
            0xFFE6EDF3,
            0xFF67C8A5
    );

    private static final Palette LIGHT = new Palette(
            0xFFF2F4F7,
            0xFFFFFFFF,
            0xFFE8EDF2,
            0xFFD2DAE3,
            0xFF202B36,
            0xFF718096,
            0xFF16856B,
            0xFF202B36,
            0xFF16856B
    );

    private EditorTheme() {}

    public static Mode getMode() {
        return currentMode;
    }

    public static void setMode(Mode mode) {
        currentMode = Objects.requireNonNull(mode);
    }

    public static Palette current() {
        return currentMode == Mode.DARK ? DARK : LIGHT;
    }

    public static boolean isDark() {
        return currentMode == Mode.DARK;
    }

    private static String key(Mode mode, HighlightType type) {
        return mode.name() + "." + type.name();
    }

    public static Integer customColor(Mode mode, HighlightType type) {
        return CUSTOM_COLORS.get(key(mode, type));
    }

    public static void setCustomColor(Mode mode, HighlightType type, Integer color) {
        if (color == null) {
            CUSTOM_COLORS.remove(key(mode, type));
        } else {
            CUSTOM_COLORS.put(key(mode, type), 0xFF000000 | color);
        }
    }

    public static int syntaxColor(HighlightType type) {

        HighlightType target =
                type == null || type == HighlightType.IDENTIFIER
                        ? HighlightType.DEFAULT
                        : type;

        Integer custom = customColor(currentMode, target);

        return custom != null ? custom : defaultColor(target);
    }

    private static int defaultColor(HighlightType type) {

        boolean dark = isDark();

        return switch (type) {

            case DEFAULT, IDENTIFIER ->
                    current().editorText();

            // ACS
            case DIRECTIVE ->
                    dark ? 0xFFFFB86C : 0xFFB45309;

            case KEYWORD ->
                    dark ? 0xFFC792EA : 0xFF7C3AED;

            case FUNCTION ->
                    dark ? 0xFFFFD580 : 0xFF9A6700;

            case VARIABLE ->
                    dark ? 0xFF82AAFF : 0xFF0969DA;

            // Values
            case STRING ->
                    dark ? 0xFFA5D6A7 : 0xFF1A7F37;

            case NUMBER ->
                    dark ? 0xFFF78C6C : 0xFFCF5B2E;

            case BOOLEAN ->
                    dark ? 0xFFC792EA : 0xFF8250DF;

            // Minecraft
            case COMMAND ->
                    dark ? 0xFF89DDFF : 0xFF0550AE;

            case SELECTOR ->
                    dark ? 0xFF80CBC4 : 0xFF0F766E;

            case NBT_KEY ->
                    dark ? 0xFFFFCB6B : 0xFF9A6700;

            // Syntax
            case OPERATOR ->
                    dark ? 0xFFB3C7D8 : 0xFF57606A;

            case PUNCTUATION ->
                    dark ? 0xFF8293A5 : 0xFF718096;

            // Comments and errors
            case COMMENT ->
                    dark ? 0xFF6A9955 : 0xFF71896B;

            case ERROR ->
                    dark ? 0xFFFF5370 : 0xFFCF222E;
        };
    }
}