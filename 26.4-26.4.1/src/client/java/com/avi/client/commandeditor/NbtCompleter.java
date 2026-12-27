package com.avi.client.commandeditor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class NbtCompleter {

    private static final List<String> ENTITY_KEYS = List.of(
            "SelectedItem", "Inventory", "equipment", "Health", "foodLevel",
            "OnGround", "Dimension", "Pos", "Motion", "Rotation", "Tags",
            "SelectedItemSlot", "XpLevel", "XpTotal", "playerGameType",
            "abilities", "EnderItems", "Air", "Fire", "Invulnerable",
            "NoGravity", "Silent", "NoAI", "CustomName"
    );

    private static final Map<String, List<String>> NESTED_KEYS = Map.of(
            "SelectedItem", List.of("id", "count", "components"),
            "Inventory", List.of("Slot", "id", "count", "components"),
            "EnderItems", List.of("Slot", "id", "count", "components"),
            "equipment", List.of("head", "chest", "legs", "feet", "offhand", "mainhand"),
            "abilities", List.of("flying", "mayfly", "instabuild", "invulnerable", "mayBuild"),
            "head", List.of("id", "count", "components"),
            "chest", List.of("id", "count", "components"),
            "legs", List.of("id", "count", "components"),
            "feet", List.of("id", "count", "components"),
            "offhand", List.of("id", "count", "components")
    );

    private static final List<String> BOOLEANS = List.of("1b", "0b");

    private static final Map<String, List<String>> VALUES = Map.ofEntries(
            Map.entry("SelectedItem", List.of("{")),
            Map.entry("equipment", List.of("{")),
            Map.entry("abilities", List.of("{")),
            Map.entry("components", List.of("{")),
            Map.entry("head", List.of("{")),
            Map.entry("chest", List.of("{")),
            Map.entry("legs", List.of("{")),
            Map.entry("feet", List.of("{")),
            Map.entry("offhand", List.of("{")),
            Map.entry("mainhand", List.of("{")),
            Map.entry("Inventory", List.of("[{")),
            Map.entry("EnderItems", List.of("[{")),
            Map.entry("id", List.of("\"minecraft:")),
            Map.entry("Dimension", List.of(
                    "\"minecraft:overworld\"", "\"minecraft:the_nether\"", "\"minecraft:the_end\"")),
            Map.entry("Tags", List.of("[\"")),
            Map.entry("OnGround", BOOLEANS),
            Map.entry("flying", BOOLEANS),
            Map.entry("mayfly", BOOLEANS),
            Map.entry("instabuild", BOOLEANS),
            Map.entry("invulnerable", BOOLEANS),
            Map.entry("mayBuild", BOOLEANS),
            Map.entry("Invulnerable", BOOLEANS),
            Map.entry("NoGravity", BOOLEANS),
            Map.entry("Silent", BOOLEANS),
            Map.entry("NoAI", BOOLEANS)
    );

    private static final class Level {
        final char bracket;
        final String owner;
        String key = "";
        boolean value;

        Level(char bracket, String owner) {
            this.bracket = bracket;
            this.owner = owner;
        }
    }

    private NbtCompleter() {
    }

    static AutoCompleter.CompletionResult complete(String text, int cursor) {
        int lineStart = text.lastIndexOf('\n', cursor - 1) + 1;
        if (cursor == 0) {
            return null;
        }

        for (int at = text.lastIndexOf("nbt=", cursor - 1);
             at >= lineStart;
             at = at == 0 ? -1 : text.lastIndexOf("nbt=", at - 1)) {

            int brace = at + 4;
            if (brace < cursor && text.charAt(brace) == '!') {
                brace++;
            }
            if (brace >= cursor || text.charAt(brace) != '{') {
                continue;
            }

            AutoCompleter.CompletionResult result = scan(text, brace, cursor);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    private static AutoCompleter.CompletionResult scan(String text, int brace, int cursor) {
        Deque<Level> stack = new ArrayDeque<>();
        StringBuilder word = new StringBuilder();
        char quote = 0;

        for (int i = brace; i < cursor; i++) {
            char c = text.charAt(i);

            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }

            Level level = stack.peek();

            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '{' || c == '[') {
                String owner = level == null ? ""
                        : level.bracket == '[' ? level.owner : level.key;
                stack.push(new Level(c, owner));
                word.setLength(0);
            } else if (c == '}' || c == ']') {
                stack.pop();
                word.setLength(0);
                if (stack.isEmpty()) {
                    return null;
                }
            } else if (c == ':' && !level.value) {
                level.key = word.toString();
                level.value = true;
                word.setLength(0);
            } else if (c == ',') {
                level.value = false;
                word.setLength(0);
            } else if (Character.isLetterOrDigit(c) || c == '_') {
                word.append(c);
            }
        }

        if (quote != 0 || stack.isEmpty()) {
            return AutoCompleter.CompletionResult.EMPTY;
        }

        int start = cursor;
        while (start > brace + 1
                && (Character.isLetterOrDigit(text.charAt(start - 1))
                || text.charAt(start - 1) == '_')) {
            start--;
        }
        String prefix = text.substring(start, cursor).toLowerCase(Locale.ROOT);

        Level level = stack.peek();
        List<String> candidates = new ArrayList<>();

        if (level.bracket == '{' && !level.value) {
            List<String> keys = level.owner.isEmpty()
                    ? ENTITY_KEYS
                    : NESTED_KEYS.getOrDefault(level.owner, List.of());
            for (String key : keys) {
                if (key.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    candidates.add(key + ":");
                }
            }
            if (prefix.isEmpty()) {
                candidates.add("}");
            }
        } else if (level.bracket == '{') {
            for (String value : VALUES.getOrDefault(level.key, List.of())) {
                if (value.startsWith(prefix) && !value.equals(prefix)) {
                    candidates.add(value);
                }
            }
        }

        return candidates.isEmpty()
                ? AutoCompleter.CompletionResult.EMPTY
                : new AutoCompleter.CompletionResult(start, cursor, List.copyOf(candidates));
    }
}