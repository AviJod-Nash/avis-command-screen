package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.List;

public record WhileStatement(
        Expression condition,
        List<AstNode> body,
        SourcePosition position
) implements AstNode {

    public WhileStatement {
        body = List.copyOf(body);
    }
}