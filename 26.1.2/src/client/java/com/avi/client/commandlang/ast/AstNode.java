package com.avi.client.commandlang.ast;

import com.avi.client.commandlang.diagnostics.SourcePosition;

public interface AstNode {

    SourcePosition position();
}