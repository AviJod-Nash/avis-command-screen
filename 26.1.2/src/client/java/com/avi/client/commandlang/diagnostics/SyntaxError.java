package com.avi.client.commandlang.diagnostics;

public class SyntaxError extends LocalizedException {
    private final SourcePosition position;

    public SyntaxError(String key, SourcePosition position, Object... args) {
        super(key, args);
        this.position = position;
    }

    public SourcePosition getPosition() {
        return position;
    }
}
