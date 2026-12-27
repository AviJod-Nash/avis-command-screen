package com.avi.client.commandeditor;

import com.avi.client.commandlang.lexer.Lexer;
import com.avi.client.commandlang.lexer.Token;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionContext;
import com.avi.client.mixin.CommandBoxAccessor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class AutoCompleter {

    private static final List<String> DIRECTIVES = List.of(
            "@imp",
            "@impulse",
            "@chain",
            "@rep",
            "@repeat",
            "@cond",
            "@conditional",
            "@uncond",
            "@unconditional",
            "@always",
            "@redstone",
            "@delay()",
            "@dtick()"
    );

    private static final List<String> KEYWORDS = List.of(
            "var",
            "if",
            "while",
            "track()",
            "true",
            "false"
    );

    public record CompletionResult(
            int replaceStart,
            int replaceEnd,
            List<String> suggestions
    ) {
        public static final CompletionResult EMPTY =
                new CompletionResult(0, 0, List.of());

        public boolean isEmpty() {
            return suggestions.isEmpty();
        }
    }

    public CompletionResult complete(
            String source,
            int cursorOffset,
            boolean force
    ) {
        String text = source == null ? "" : source;

        int cursor = Math.max(0, Math.min(cursorOffset, text.length()));
        int tokenStart = findTokenStart(text, cursor);

        String prefix = text.substring(tokenStart, cursor);
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);

        boolean directivePosition = isDirectivePosition(text, tokenStart);

        Set<String> candidates = new LinkedHashSet<>();

        if (prefix.startsWith("@")) {
            if (directivePosition) {
                addMatching(candidates, DIRECTIVES, lowerPrefix);
            }

            return candidates.isEmpty()
                    ? CompletionResult.EMPTY
                    : new CompletionResult(
                    tokenStart,
                    cursor,
                    List.copyOf(candidates)
            );
        }

        if (isScoreReference(text, tokenStart)) {
            Set<String> scores = new LinkedHashSet<>(extractVariables(text));
            ScoreboardObjectives.get().stream().sorted().forEach(scores::add);
            addMatching(candidates, scores, lowerPrefix);
            return candidates.isEmpty()
                    ? CompletionResult.EMPTY
                    : new CompletionResult(tokenStart, cursor, List.copyOf(candidates));
        }

        if (!isLinePrefixBlank(text, tokenStart) && !directivePosition) {
            return CompletionResult.EMPTY;
        }

        addMatching(candidates, KEYWORDS, lowerPrefix);
        addMatching(candidates, extractVariables(text), lowerPrefix);

        if (force && prefix.isEmpty() && isLinePrefixBlank(text, cursor)) {
            candidates.addAll(DIRECTIVES);
        }

        if (candidates.isEmpty()) {
            return CompletionResult.EMPTY;
        }

        return new CompletionResult(
                tokenStart,
                cursor,
                List.copyOf(candidates)
        );
    }
    public CompletableFuture<CompletionResult> completeMinecraftAsync(
            String source,
            int cursorOffset
    ) {
        String text = source == null ? "" : source;

        int cursor = Math.max(0, Math.min(cursorOffset, text.length()));
        int tokenStart = findTokenStart(text, cursor);

        String prefix = text.substring(tokenStart, cursor);

        if (prefix.startsWith("@")
                && isDirectivePosition(text, tokenStart)
                && matchesDirectivePrefix(prefix)) {
            return CompletableFuture.completedFuture(CompletionResult.EMPTY);
        }

        CompletionResult nbt = NbtCompleter.complete(text, cursor);

        if (nbt != null) {
            return CompletableFuture.completedFuture(nbt);
        }

        Minecraft minecraft = Minecraft.getInstance();
        ClientPacketListener connection = minecraft.getConnection();

        if (connection == null) {
            return CompletableFuture.completedFuture(CompletionResult.EMPTY);
        }

        ClientSuggestionContext provider =
                (ClientSuggestionContext) connection.getSuggestionsProvider();

        if (provider == null) {
            return CompletableFuture.completedFuture(CompletionResult.EMPTY);
        }

        int lineStart = findLineStart(text, cursor);
        int lineEnd = findLineEnd(text, cursor);

        String line = text.substring(lineStart, lineEnd);

        int leadingWhitespace = 0;

        while (leadingWhitespace < line.length()
                && Character.isWhitespace(line.charAt(leadingWhitespace))) {
            leadingWhitespace++;
        }

        String command = line.substring(leadingWhitespace);

        int commandDocumentStart = lineStart + leadingWhitespace;

        int slashAdjustment = 0;

        if (command.startsWith("/")) {
            command = command.substring(1);
            slashAdjustment = 1;
        }

        int brigadierCursor = cursor
                - commandDocumentStart
                - slashAdjustment;

        brigadierCursor = Math.max(
                0,
                Math.min(brigadierCursor, command.length())
        );

        final int absoluteOffset =
                commandDocumentStart + slashAdjustment;

        final String parsedCommand = command;

        var dispatcher = ((CommandBoxAccessor) (Object) connection.commandSuggestions())
                .acs$getDispatcher();

        ParseResults<ClientSuggestionContext> parseResults =
                CommandBoxAccessor.acs$runWithParseContext(
                        () -> dispatcher.parse(parsedCommand, provider), provider);

        final int suggestionCursor = brigadierCursor;

        return CommandBoxAccessor.acs$runWithParseContext(
                        () -> dispatcher.getCompletionSuggestions(parseResults, suggestionCursor),
                        provider)
                .thenApply(suggestions ->
                        convertSuggestions(suggestions, absoluteOffset)
                );
    }

    private static CompletionResult convertSuggestions(
            Suggestions suggestions,
            int absoluteOffset
    ) {
        if (suggestions == null || suggestions.isEmpty()) {
            return CompletionResult.EMPTY;
        }

        Set<String> result = new LinkedHashSet<>();

        suggestions.getList().forEach(suggestion ->
                result.add(suggestion.getText())
        );

        if (result.isEmpty()) {
            return CompletionResult.EMPTY;
        }

        int start = absoluteOffset + suggestions.getRange().getStart();
        int end = absoluteOffset + suggestions.getRange().getEnd();

        return new CompletionResult(
                start,
                end,
                List.copyOf(result)
        );
    }

    private static boolean matchesDirectivePrefix(String prefix) {
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);

        for (String directive : DIRECTIVES) {
            if (directive.toLowerCase(Locale.ROOT).startsWith(lowerPrefix)) {
                return true;
            }
        }

        return false;
    }

    private static void addMatching(
            Set<String> target,
            Iterable<String> source,
            String lowerPrefix
    ) {
        for (String item : source) {
            String lowerItem = item.toLowerCase(Locale.ROOT);

            if (lowerPrefix.isEmpty()
                    || (lowerItem.startsWith(lowerPrefix)
                    && !lowerItem.equals(lowerPrefix))) {
                target.add(item);
            }
        }
    }

    private static List<String> extractVariables(String text) {
        List<String> result = new ArrayList<>();
        List<Token> tokens = new Lexer(text).tokenize();

        for (int i = 0; i + 1 < tokens.size(); i++) {
            Token token = tokens.get(i);
            Token next = tokens.get(i + 1);

            if (token.isWord("var")
                    && next.type() == Token.Type.IDENTIFIER) {
                result.add(next.lexeme());
            }
        }

        return result;
    }

    private static int findTokenStart(String text, int cursor) {
        int index = cursor;

        while (index > 0) {
            char c = text.charAt(index - 1);

            if (Character.isLetterOrDigit(c)
                    || c == '_'
                    || c == '@') {
                index--;

                if (c == '@') {
                    break;
                }
            } else {
                break;
            }
        }

        return index;
    }

    private static boolean isScoreReference(String text, int tokenStart) {
        if (tokenStart == 0 || text.charAt(tokenStart - 1) != ':') {
            return false;
        }
        String before = text.substring(findLineStart(text, tokenStart), tokenStart - 1).strip();
        return before.isEmpty()
                || before.matches("(var\\s|:|if\\s*\\(|while\\s*\\(|track\\s*\\().*");
    }

    private static boolean isLinePrefixBlank(
            String text,
            int offset
    ) {
        int lineStart = findLineStart(text, offset);

        for (int i = lineStart; i < offset; i++) {
            if (!Character.isWhitespace(text.charAt(i))) {
                return false;
            }
        }

        return true;
    }

    private static boolean isDirectivePosition(
            String text,
            int tokenStart
    ) {
        int lineStart = findLineStart(text, tokenStart);

        String beforeToken = text
                .substring(lineStart, tokenStart)
                .strip();

        if (beforeToken.isEmpty()) {
            return true;
        }

        String[] parts = beforeToken.split("\\s+");

        for (String part : parts) {
            if (!isCompleteDirective(part)) {
                return false;
            }
        }

        return true;
    }

    private static boolean isCompleteDirective(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);

        for (String directive : DIRECTIVES) {
            if (normalized.equals(directive.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }

        return false;
    }

    private static int findLineStart(String text, int offset) {
        int lineStart = offset;

        while (lineStart > 0) {
            char c = text.charAt(lineStart - 1);

            if (c == '\n' || c == '\r') {
                break;
            }

            lineStart--;
        }

        return lineStart;
    }

    private static int findLineEnd(String text, int offset) {
        int lineEnd = offset;

        while (lineEnd < text.length()) {
            char c = text.charAt(lineEnd);

            if (c == '\n' || c == '\r') {
                break;
            }

            lineEnd++;
        }

        return lineEnd;
    }
}