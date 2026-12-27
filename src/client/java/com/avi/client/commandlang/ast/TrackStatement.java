package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.List;

public record TrackStatement(
        List<Expression> arguments,
        SourcePosition position
) implements AstNode {

    public TrackStatement {
        arguments = List.copyOf(arguments);
    }
}