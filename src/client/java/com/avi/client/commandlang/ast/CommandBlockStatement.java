package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.List;

public record CommandBlockStatement(
        List<BlockDirective> directives,
        List<AstNode> statements,
        SourcePosition position
) implements AstNode {

    public CommandBlockStatement {
        directives = List.copyOf(directives);
        statements = List.copyOf(statements);
    }
}