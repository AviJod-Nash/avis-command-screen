package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

public record CommandStatement(
        String command,
        SourcePosition position
) implements AstNode {}