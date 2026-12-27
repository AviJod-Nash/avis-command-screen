package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.List;

public record Program(
        List<AstNode> statements,
        SourcePosition position
) implements AstNode {

    public Program {
        statements = List.copyOf(statements);
    }
}