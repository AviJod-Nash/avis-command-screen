package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

public record Assignment(
        String name,
        Expression value,
        SourcePosition position
) implements AstNode {}