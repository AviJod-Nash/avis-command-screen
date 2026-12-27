
package com.avi.client.commandeditor;

public enum HighlightType {

    DEFAULT,

    // ACS
    DIRECTIVE,
    KEYWORD,
    FUNCTION,
    VARIABLE,

    // Values
    STRING,
    NUMBER,
    BOOLEAN,

    // Minecraft
    COMMAND,
    SELECTOR,
    NBT_KEY,

    // Syntax
    OPERATOR,
    PUNCTUATION,

    // Comments and errors
    COMMENT,
    ERROR,

    // Other identifiers
    IDENTIFIER
}
