
package com.avi.client.commandeditor;

import com.avi.client.commandlang.lexer.Lexer;
import com.avi.client.commandlang.lexer.Token;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SyntaxHighlighter {

    private static final Set<String> BLOCK_DIRECTIVES = Set.of(
            "imp",
            "impulse",
            "chain",
            "rep",
            "repeat"
    );

    private static final Set<String> KEYWORDS = Set.of(
            "var",
            "if",
            "while"
    );

    private static final Set<String> SELECTORS = Set.of(
            "a",
            "p",
            "r",
            "s",
            "e",
            "n"
    );

    private static final Set<String> TIME_UNITS = Set.of(
            "ms",
            "m",
            "h",
            "gd"
    );

    private record DirectiveInfo(
            Set<Integer> directiveNames,
            Set<Integer> headerTokens
    ) {
    }

    // PUBLIC API

    public List<HighlightSpan> highlight(String source) {

        String text = source == null ? "" : source;

        if (text.isEmpty()) {
            return List.of();
        }

        List<Token> tokens = new Lexer(text).tokenize();

        DirectiveInfo directives = findDirectives(
                text,
                tokens
        );

        Set<String> variables = findVariables(
                text,
                tokens
        );

        Set<Integer> commandStarts = findCommandStarts(
                tokens,
                directives.headerTokens()
        );

        List<HighlightSpan> spans = new ArrayList<>();

        for (int i = 0; i < tokens.size(); i++) {

            Token token = tokens.get(i);

            if (token.type() == Token.Type.EOF
                    || token.type() == Token.Type.NEWLINE) {
                continue;
            }
            if (directives.directiveNames().contains(i)
                    && token.type() == Token.Type.AT) {

                if (i + 1 < tokens.size()) {

                    Token name = tokens.get(i + 1);

                    addSpan(
                            spans,
                            token.startOffset(),
                            name.endOffset(),
                            HighlightType.DIRECTIVE
                    );

                    i++;
                    continue;
                }
            }

            if (token.type() == Token.Type.AT
                    && i + 1 < tokens.size()
                    && tokens.get(i + 1).type() == Token.Type.IDENTIFIER) {

                Token next = tokens.get(i + 1);

                if (SELECTORS.contains(next.lexeme())) {

                    addSpan(
                            spans,
                            token.startOffset(),
                            next.endOffset(),
                            HighlightType.SELECTOR
                    );

                    i++;
                    continue;
                }
            }

            HighlightType type = classifyToken(
                    i,
                    tokens,
                    directives,
                    variables,
                    commandStarts
            );

            if (type != HighlightType.DEFAULT) {

                addSpan(
                        spans,
                        token.startOffset(),
                        token.endOffset(),
                        type
                );
            }
        }

        return List.copyOf(spans);
    }

    // DIRECTIVE DETECTION

    private DirectiveInfo findDirectives(
            String source,
            List<Token> tokens
    ) {

        Set<Integer> directiveNames = new HashSet<>();
        Set<Integer> headerTokens = new HashSet<>();

        boolean headerOpen = false;

        for (int i = 0; i < tokens.size(); i++) {

            Token token = tokens.get(i);

            if (token.type() == Token.Type.EOF) {
                break;
            }

            if (token.type() == Token.Type.NEWLINE
                    || token.type() == Token.Type.COMMENT) {
                continue;
            }

            if (token.type() != Token.Type.AT
                    || i + 1 >= tokens.size()) {

                headerOpen = false;
                continue;
            }

            Token nameToken = tokens.get(i + 1);

            if (nameToken.type() != Token.Type.IDENTIFIER) {

                headerOpen = false;
                continue;
            }

            String name = nameToken.lexeme()
                    .toLowerCase(Locale.ROOT);

            boolean atLineStart = isAtLineStart(
                    source,
                    token.startOffset()
            );

            boolean startsBlock =
                    atLineStart && BLOCK_DIRECTIVES.contains(name);

            boolean continuesHeader =
                    headerOpen && (
                            atLineStart
                                    || token.line() == tokens.get(i - 1).line()
                    );

            boolean isDirective = startsBlock || continuesHeader;

            if (!isDirective) {

                headerOpen = false;
                continue;
            }

            directiveNames.add(i);
            directiveNames.add(i + 1);

            headerTokens.add(i);
            headerTokens.add(i + 1);

            headerOpen = true;

            i++;
            if (i + 1 < tokens.size()
                    && tokens.get(i + 1).type() == Token.Type.LEFT_PAREN) {

                int depth = 0;

                for (int j = i + 1; j < tokens.size(); j++) {

                    Token argument = tokens.get(j);

                    headerTokens.add(j);

                    if (argument.type() == Token.Type.LEFT_PAREN) {
                        depth++;
                    }

                    if (argument.type() == Token.Type.RIGHT_PAREN) {

                        depth--;

                        if (depth == 0) {

                            i = j;
                            break;
                        }
                    }
                }
            }
        }

        return new DirectiveInfo(
                directiveNames,
                headerTokens
        );
    }

    // VARIABLE DETECTION

    private Set<String> findVariables(
            String source,
            List<Token> tokens
    ) {

        Set<String> variables = new HashSet<>();

        for (int i = 0; i + 1 < tokens.size(); i++) {

            Token token = tokens.get(i);
            Token next = tokens.get(i + 1);

            if (token.isWord("var")
                    && next.type() == Token.Type.IDENTIFIER) {

                variables.add(next.lexeme());
            }

            if (token.type() == Token.Type.COLON
                    && next.type() == Token.Type.IDENTIFIER
                    && isAtLineStart(source, token.startOffset())) {

                variables.add(next.lexeme());
            }
        }

        return variables;
    }

    // COMMAND DETECTION

    private Set<Integer> findCommandStarts(
            List<Token> tokens,
            Set<Integer> directiveHeaderTokens
    ) {

        Set<Integer> commands = new HashSet<>();

        boolean statementStart = true;
        boolean insideCommand = false;

        int curlyDepth = 0;
        int squareDepth = 0;
        int roundDepth = 0;

        for (int i = 0; i < tokens.size(); i++) {

            Token token = tokens.get(i);

            if (directiveHeaderTokens.contains(i)) {
                continue;
            }

            if (token.type() == Token.Type.EOF) {
                break;
            }

            if (token.type() == Token.Type.COMMENT) {
                continue;
            }

            if (token.type() == Token.Type.NEWLINE) {

                if (!insideCommand
                        || (
                        curlyDepth == 0
                                && squareDepth == 0
                                && roundDepth == 0
                )) {

                    statementStart = true;
                    insideCommand = false;

                    curlyDepth = 0;
                    squareDepth = 0;
                    roundDepth = 0;
                }

                continue;
            }

            if (token.type() == Token.Type.SEMICOLON
                    && curlyDepth == 0
                    && squareDepth == 0
                    && roundDepth == 0) {

                statementStart = true;
                insideCommand = false;

                continue;
            }

            if (statementStart) {

                if (token.type() == Token.Type.IDENTIFIER
                        && !isLanguageConstruct(tokens, i)) {

                    commands.add(i);
                    insideCommand = true;
                }

                statementStart = false;
            }

            if (insideCommand) {

                switch (token.type()) {

                    case LEFT_BRACE -> curlyDepth++;

                    case RIGHT_BRACE -> {
                        if (curlyDepth > 0) {
                            curlyDepth--;
                        }
                    }

                    case LEFT_BRACKET -> squareDepth++;

                    case RIGHT_BRACKET -> {
                        if (squareDepth > 0) {
                            squareDepth--;
                        }
                    }

                    case LEFT_PAREN -> roundDepth++;

                    case RIGHT_PAREN -> {
                        if (roundDepth > 0) {
                            roundDepth--;
                        }
                    }

                    default -> {
                    }
                }
            }
        }

        return commands;
    }

    private boolean isLanguageConstruct(
            List<Token> tokens,
            int index
    ) {

        Token token = tokens.get(index);

        if (KEYWORDS.contains(token.lexeme())) {
            return true;
        }

        if (token.isWord("track")
                && index + 1 < tokens.size()
                && tokens.get(index + 1).type() == Token.Type.LEFT_PAREN) {

            return true;
        }

        return false;
    }

    // TOKEN CLASSIFICATION

    private HighlightType classifyToken(
            int index,
            List<Token> tokens,
            DirectiveInfo directives,
            Set<String> variables,
            Set<Integer> commandStarts
    ) {

        Token token = tokens.get(index);

        switch (token.type()) {

            case INVALID:
                return HighlightType.ERROR;

            case COMMENT:
                return HighlightType.COMMENT;

            case STRING:
                return HighlightType.STRING;

            case NUMBER:
                return HighlightType.NUMBER;

            case IDENTIFIER:

                String name = token.lexeme();

                if (name.equals("true") || name.equals("false")) {
                    return HighlightType.BOOLEAN;
                }

                if (KEYWORDS.contains(name)) {
                    return HighlightType.KEYWORD;
                }

                if (name.equals("track")
                        && index + 1 < tokens.size()
                        && tokens.get(index + 1).type() == Token.Type.LEFT_PAREN) {

                    return HighlightType.FUNCTION;
                }

                if (TIME_UNITS.contains(name)
                        && index > 0
                        && tokens.get(index - 1).type() == Token.Type.NUMBER) {

                    return HighlightType.NUMBER;
                }

                if (isNbtKey(index, tokens)) {
                    return HighlightType.NBT_KEY;
                }

                if (variables.contains(name)) {
                    return HighlightType.VARIABLE;
                }

                if (commandStarts.contains(index)) {
                    return HighlightType.COMMAND;
                }

                return HighlightType.IDENTIFIER;

            case AT:
            case HASH:
                return HighlightType.PUNCTUATION;

            case PLUS:
            case MINUS:
            case STAR:
            case SLASH:
            case PERCENT:

            case EQUAL:
            case EQUAL_EQUAL:

            case BANG:
            case BANG_EQUAL:

            case LESS:
            case LESS_EQUAL:

            case GREATER:
            case GREATER_EQUAL:

            case AND_AND:
            case OR_OR:

            case AMPERSAND:
            case PIPE:
            case CARET:
            case TILDE:
            case QUESTION:

                return HighlightType.OPERATOR;

            case LEFT_PAREN:
            case RIGHT_PAREN:

            case LEFT_BRACE:
            case RIGHT_BRACE:

            case LEFT_BRACKET:
            case RIGHT_BRACKET:

            case COMMA:
            case DOT:
            case COLON:
            case SEMICOLON:

            case OTHER:

                return HighlightType.PUNCTUATION;

            default:
                return HighlightType.DEFAULT;
        }
    }

    // NBT DETECTION

    private boolean isNbtKey(
            int index,
            List<Token> tokens
    ) {

        if (index + 1 >= tokens.size()) {
            return false;
        }

        Token next = tokens.get(index + 1);

        if (next.type() != Token.Type.COLON) {
            return false;
        }

        int depth = 0;

        for (int i = 0; i < index; i++) {

            Token token = tokens.get(i);

            if (token.type() == Token.Type.LEFT_BRACE) {
                depth++;
            }

            if (token.type() == Token.Type.RIGHT_BRACE) {
                depth--;
            }
        }

        return depth > 0;
    }

    // POSITION HELPERS

    private boolean isAtLineStart(
            String source,
            int offset
    ) {

        int start = offset;

        while (start > 0) {

            char c = source.charAt(start - 1);

            if (c == '\n' || c == '\r') {
                break;
            }

            start--;
        }

        for (int i = start; i < offset; i++) {

            if (!Character.isWhitespace(source.charAt(i))) {
                return false;
            }
        }

        return true;
    }

    // SPAN CREATION

    private void addSpan(
            List<HighlightSpan> spans,
            int start,
            int end,
            HighlightType type
    ) {

        if (start >= end) {
            return;
        }

        spans.add(
                new HighlightSpan(
                        start,
                        end,
                        type
                )
        );
    }
}
