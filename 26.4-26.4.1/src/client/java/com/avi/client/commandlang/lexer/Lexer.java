package com.avi.client.commandlang.lexer;

import java.util.ArrayList;
import java.util.List;

public final class Lexer {

    private final String source;
    private final List<Token> tokens = new ArrayList<>();

    private int current;
    private int line;
    private int column;
    private int lineStartOffset;

    public Lexer(String source) {
        this.source = source == null ? "" : source;
    }

    public List<Token> tokenize() {

        tokens.clear();

        current = 0;
        line = 1;
        column = 1;
        lineStartOffset = 0;

        while (!isAtEnd()) {
            scanToken();
        }

        tokens.add(new Token(
                Token.Type.EOF,
                "",
                current,
                current,
                line,
                column,
                null
        ));

        return List.copyOf(tokens);
    }

    // TOKEN SCANNING

    private void scanToken() {

        char c = peek();

        if (c == '\n' || c == '\r') {
            scanNewline();
            return;
        }

        if (c == ' ' || c == '\t' || c == '\f') {
            advance();
            return;
        }

        if (c == '/' && peekNext() == '/' && isCommentStart()) {
            scanComment();
            return;
        }

        int start = current;
        int startLine = line;
        int startColumn = column;

        c = advance();

        if (isDigit(c)) {
            scanNumber(start, startLine, startColumn);
            return;
        }

        if (isIdentifierStart(c)) {
            scanIdentifier(start, startLine, startColumn);
            return;
        }

        switch (c) {

            case '"', '\'' ->
                    scanString(c, start, startLine, startColumn);

            case '@' ->
                    addToken(Token.Type.AT, start, startLine, startColumn);

            case '#' ->
                    addToken(Token.Type.HASH, start, startLine, startColumn);

            case '(' ->
                    addToken(Token.Type.LEFT_PAREN, start, startLine, startColumn);

            case ')' ->
                    addToken(Token.Type.RIGHT_PAREN, start, startLine, startColumn);

            case '{' ->
                    addToken(Token.Type.LEFT_BRACE, start, startLine, startColumn);

            case '}' ->
                    addToken(Token.Type.RIGHT_BRACE, start, startLine, startColumn);

            case '[' ->
                    addToken(Token.Type.LEFT_BRACKET, start, startLine, startColumn);

            case ']' ->
                    addToken(Token.Type.RIGHT_BRACKET, start, startLine, startColumn);

            case ',' ->
                    addToken(Token.Type.COMMA, start, startLine, startColumn);

            case '.' ->
                    addToken(Token.Type.DOT, start, startLine, startColumn);

            case ':' ->
                    addToken(Token.Type.COLON, start, startLine, startColumn);

            case ';' ->
                    addToken(Token.Type.SEMICOLON, start, startLine, startColumn);

            case '+' ->
                    addToken(Token.Type.PLUS, start, startLine, startColumn);

            case '-' ->
                    addToken(Token.Type.MINUS, start, startLine, startColumn);

            case '*' ->
                    addToken(Token.Type.STAR, start, startLine, startColumn);

            case '/' ->
                    addToken(Token.Type.SLASH, start, startLine, startColumn);

            case '%' ->
                    addToken(Token.Type.PERCENT, start, startLine, startColumn);

            case '=' ->
                    addToken(
                            match('=') ? Token.Type.EQUAL_EQUAL : Token.Type.EQUAL,
                            start, startLine, startColumn
                    );

            case '!' ->
                    addToken(
                            match('=') ? Token.Type.BANG_EQUAL : Token.Type.BANG,
                            start, startLine, startColumn
                    );

            case '<' ->
                    addToken(
                            match('=') ? Token.Type.LESS_EQUAL : Token.Type.LESS,
                            start, startLine, startColumn
                    );

            case '>' ->
                    addToken(
                            match('=') ? Token.Type.GREATER_EQUAL : Token.Type.GREATER,
                            start, startLine, startColumn
                    );

            case '&' ->
                    addToken(
                            match('&') ? Token.Type.AND_AND : Token.Type.AMPERSAND,
                            start, startLine, startColumn
                    );

            case '|' ->
                    addToken(
                            match('|') ? Token.Type.OR_OR : Token.Type.PIPE,
                            start, startLine, startColumn
                    );

            case '~' ->
                    addToken(Token.Type.TILDE, start, startLine, startColumn);

            case '^' ->
                    addToken(Token.Type.CARET, start, startLine, startColumn);

            case '?' ->
                    addToken(Token.Type.QUESTION, start, startLine, startColumn);

            default -> {

                if (Character.isISOControl(c)) {

                    addInvalidToken(
                            start,
                            startLine,
                            startColumn,
                            "error.acs.control_character"
                    );

                } else {

                    addToken(
                            Token.Type.OTHER,
                            start,
                            startLine,
                            startColumn
                    );
                }
            }
        }
    }

    // NEWLINES

    private void scanNewline() {

        int start = current;
        int startLine = line;
        int startColumn = column;

        if (peek() == '\r') {

            current++;

            if (!isAtEnd() && peek() == '\n') {
                current++;
            }

        } else {

            current++;
        }

        tokens.add(new Token(
                Token.Type.NEWLINE,
                source.substring(start, current),
                start,
                current,
                startLine,
                startColumn,
                null
        ));

        line++;
        column = 1;
        lineStartOffset = current;
    }

    // COMMENTS

    private void scanComment() {

        int start = current;
        int startLine = line;
        int startColumn = column;

        while (!isAtEnd()
                && peek() != '\n'
                && peek() != '\r') {

            advance();
        }

        tokens.add(new Token(
                Token.Type.COMMENT,
                source.substring(start, current),
                start,
                current,
                startLine,
                startColumn,
                null
        ));
    }

    private boolean isCommentStart() {

        boolean atLineStart =
                source.substring(lineStartOffset, current).isBlank();

        boolean precededByWhitespace =
                current == 0
                        || Character.isWhitespace(source.charAt(current - 1));

        return atLineStart || precededByWhitespace;
    }

    // NUMBERS

    private void scanNumber(
            int start,
            int startLine,
            int startColumn
    ) {

        while (isDigit(peek())) {
            advance();
        }

        if (peek() == '.' && isDigit(peekNext())) {

            advance();

            while (isDigit(peek())) {
                advance();
            }
        }

        addToken(
                Token.Type.NUMBER,
                start,
                startLine,
                startColumn
        );
    }

    // IDENTIFIERS

    private void scanIdentifier(
            int start,
            int startLine,
            int startColumn
    ) {

        while (isIdentifierPart(peek())) {
            advance();
        }

        addToken(
                Token.Type.IDENTIFIER,
                start,
                startLine,
                startColumn
        );
    }

    // STRINGS

    private void scanString(
            char quote,
            int start,
            int startLine,
            int startColumn
    ) {

        boolean closed = false;

        while (!isAtEnd()) {

            char c = peek();

            if (c == '\n' || c == '\r') {
                break;
            }

            if (c == '\\') {

                advance();

                if (!isAtEnd()
                        && peek() != '\n'
                        && peek() != '\r') {

                    advance();
                }

                continue;
            }

            if (c == quote) {

                advance();
                closed = true;
                break;
            }

            advance();
        }

        if (closed) {

            addToken(
                    Token.Type.STRING,
                    start,
                    startLine,
                    startColumn
            );

        } else if (quote == '\'') {

            column -= current - (start + 1);
            current = start + 1;

            addToken(
                    Token.Type.OTHER,
                    start,
                    startLine,
                    startColumn
            );

        } else {

            addInvalidToken(
                    start,
                    startLine,
                    startColumn,
                    "error.acs.unterminated_string"
            );
        }
    }

    // TOKEN CREATION

    private void addToken(
            Token.Type type,
            int start,
            int startLine,
            int startColumn
    ) {

        tokens.add(new Token(
                type,
                source.substring(start, current),
                start,
                current,
                startLine,
                startColumn,
                null
        ));
    }

    private void addInvalidToken(
            int start,
            int startLine,
            int startColumn,
            String message
    ) {

        tokens.add(new Token(
                Token.Type.INVALID,
                source.substring(start, current),
                start,
                current,
                startLine,
                startColumn,
                message
        ));
    }

    // HELPERS

    private boolean match(char expected) {

        if (isAtEnd() || peek() != expected) {
            return false;
        }

        advance();
        return true;
    }

    private char advance() {

        char c = source.charAt(current++);

        column++;

        return c;
    }

    private char peek() {

        return isAtEnd()
                ? '\0'
                : source.charAt(current);
    }

    private char peekNext() {

        return current + 1 >= source.length()
                ? '\0'
                : source.charAt(current + 1);
    }

    private boolean isAtEnd() {
        return current >= source.length();
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isIdentifierStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }
}