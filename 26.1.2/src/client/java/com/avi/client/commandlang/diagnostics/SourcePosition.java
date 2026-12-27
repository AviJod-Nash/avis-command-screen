package com.avi.client.commandlang.diagnostics;

public record SourcePosition(
        int offset,
        int line,
        int column
) {
}