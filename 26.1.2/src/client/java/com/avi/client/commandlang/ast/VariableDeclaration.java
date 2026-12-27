package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

public record VariableDeclaration(
        String name,
        Expression initializer,
        SourcePosition position
) implements AstNode {}