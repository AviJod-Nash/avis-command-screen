package com.avi.client.commandlang.lexer;

import java.util.Objects;

public record Token(
        Type type,
        String lexeme,
        int startOffset,
        int endOffset,
        int line,
        int column,
        String errorMessage
) {

    public enum Type {

        EOF,
        NEWLINE,
        COMMENT,

        IDENTIFIER,
        NUMBER,
        STRING,

        AT,
        HASH,

        LEFT_PAREN,
        RIGHT_PAREN,

        LEFT_BRACE,
        RIGHT_BRACE,

        LEFT_BRACKET,
        RIGHT_BRACKET,

        COMMA,
        DOT,
        COLON,
        SEMICOLON,

        PLUS,
        MINUS,
        STAR,
        SLASH,
        PERCENT,

        EQUAL,
        EQUAL_EQUAL,

        BANG,
        BANG_EQUAL,

        LESS,
        LESS_EQUAL,

        GREATER,
        GREATER_EQUAL,

        AND_AND,
        OR_OR,

        TILDE,
        CARET,
        AMPERSAND,
        PIPE,
        QUESTION,

        OTHER,
        INVALID
    }

    public Token {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(lexeme, "lexeme");
    }

    public boolean isWord(String word) {
        return type == Type.IDENTIFIER
                && lexeme.equals(word);
    }
}