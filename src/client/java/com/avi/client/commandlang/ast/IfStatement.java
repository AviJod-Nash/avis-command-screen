package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

import java.util.List;

public record IfStatement(
        Expression condition,
        List<AstNode> body,
        SourcePosition position
) implements AstNode {

    public IfStatement {
        body = List.copyOf(body);
    }
}