package com.avi.client.commandlang.ast;

public sealed interface Expression {

    record Literal(
            String value,
            Kind kind
    ) implements Expression {}

    record Variable(
            String name
    ) implements Expression {}

    record Unary(
            String operator,
            Expression operand
    ) implements Expression {}

    record Binary(
            Expression left,
            String operator,
            Expression right
    ) implements Expression {}

    record Grouping(
            Expression expression
    ) implements Expression {}

    enum Kind {
        NUMBER,
        STRING,
        BOOLEAN
    }
}