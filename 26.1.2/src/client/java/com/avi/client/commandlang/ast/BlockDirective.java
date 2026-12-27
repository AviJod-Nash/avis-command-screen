package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.List;

public record BlockDirective(
        String name,
        List<String> arguments,
        SourcePosition position
) {

    public BlockDirective {
        arguments = List.copyOf(arguments);
    }
}