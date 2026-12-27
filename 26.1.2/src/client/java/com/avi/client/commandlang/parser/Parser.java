package com.avi.client.commandlang.parser;

import com.avi.client.commandlang.ScoreRef;
import com.avi.client.commandlang.ast.*;
import com.avi.client.commandlang.diagnostics.SourcePosition;
import com.avi.client.commandlang.diagnostics.SyntaxError;
import com.avi.client.commandlang.lexer.Lexer;
import com.avi.client.commandlang.lexer.Token;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Parser {

    private final String source;
    private final List<Token> tokens;

    private int current;

    public Parser(String source) {

        this.source = source == null ? "" : source;

        this.tokens = new Lexer(this.source).tokenize();

        this.current = 0;
    }

    // PROGRAM

    public Program parse() {

        List<AstNode> statements = new ArrayList<>();

        skipSeparators();

        while (!isAtEnd()) {

            if (check(Token.Type.INVALID)) {
                throw error(peek(), peek().errorMessage());
            }

            if (check(Token.Type.AT)) {

                if (!isBlockStartAtCurrent()) {

                    throw error(
                            peek(),
                            "error.acs.expected_block_directive"
                    );
                }

                statements.add(parseCommandBlock());

            } else {

                statements.add(parseStatement());
            }

            skipSeparators();
        }

        return new Program(
                statements,
                new SourcePosition(0, 1, 1)
        );
    }

    // STATEMENTS

    private AstNode parseStatement() {

        if (check(Token.Type.INVALID)) {
            throw error(peek(), peek().errorMessage());
        }

        if (check(Token.Type.AT)) {

            throw error(
                    peek(),
                    "error.acs.directive_not_allowed"
            );
        }

        if (check(Token.Type.COLON)) {
            return parseAssignment();
        }

        if (checkWord("var")) {
            return parseVariableDeclaration();
        }

        if (checkWord("if")) {
            return parseIf();
        }

        if (checkWord("while")) {
            return parseWhile();
        }

        if (isTrackCall()) {
            return parseTrack();
        }

        return parseCommand();
    }

    // VARIABLES

    private VariableDeclaration parseVariableDeclaration() {

        Token start = advance();

        Token name = consume(
                Token.Type.IDENTIFIER,
                "error.acs.expected_var_name"
        );

        consume(
                Token.Type.EQUAL,
                "error.acs.expected_equals"
        );

        Expression initializer = parseExpression();

        return new VariableDeclaration(
                name.lexeme(),
                initializer,
                position(start)
        );
    }

    private Assignment parseAssignment() {

        Token start = advance();

        Token name = consume(
                Token.Type.IDENTIFIER,
                "error.acs.expected_name_after_colon"
        );

        String target = name.lexeme();
        if (match(Token.Type.LEFT_PAREN)) {
            target = ScoreRef.encode(target, readHolder());
        }
        consume(
                Token.Type.EQUAL,
                "error.acs.expected_equals"
        );
        Expression value = parseExpression();
        return new Assignment(
                target,
                value,
                position(start)
        );
    }

    // TRACK

    private boolean isTrackCall() {

        return checkWord("track")
                && checkNext(Token.Type.LEFT_PAREN);
    }

    private TrackStatement parseTrack() {

        Token start = advance();

        consume(
                Token.Type.LEFT_PAREN,
                "error.acs.expected_paren_track"
        );

        List<Expression> arguments = new ArrayList<>();

        skipExpressionTrivia();

        if (!check(Token.Type.RIGHT_PAREN)) {

            do {

                arguments.add(parseExpression());

                skipExpressionTrivia();

            } while (match(Token.Type.COMMA));
        }

        consume(
                Token.Type.RIGHT_PAREN,
                "error.acs.expected_close_track"
        );

        return new TrackStatement(
                arguments,
                position(start)
        );
    }

    // IF

    private IfStatement parseIf() {

        Token start = advance();

        consume(
                Token.Type.LEFT_PAREN,
                "error.acs.expected_paren_if"
        );

        Expression condition = parseExpression();

        skipExpressionTrivia();

        consume(
                Token.Type.RIGHT_PAREN,
                "error.acs.expected_close_if"
        );

        skipExpressionTrivia();

        List<AstNode> body = parseControlBody();

        return new IfStatement(
                condition,
                body,
                position(start)
        );
    }

    // WHILE

    private WhileStatement parseWhile() {

        Token start = advance();

        consume(
                Token.Type.LEFT_PAREN,
                "error.acs.expected_paren_while"
        );

        Expression condition = parseExpression();

        skipExpressionTrivia();

        consume(
                Token.Type.RIGHT_PAREN,
                "error.acs.expected_close_while"
        );

        skipExpressionTrivia();

        List<AstNode> body = parseControlBody();

        return new WhileStatement(
                condition,
                body,
                position(start)
        );
    }

    // CONTROL BODY

    private List<AstNode> parseControlBody() {

        consume(
                Token.Type.LEFT_BRACE,
                "error.acs.expected_brace"
        );

        List<AstNode> statements = new ArrayList<>();

        while (!isAtEnd()) {

            skipSeparators();

            if (match(Token.Type.RIGHT_BRACE)) {
                return statements;
            }

            if (check(Token.Type.AT)) {

                throw error(
                        peek(),
                        "error.acs.directive_nested"
                );
            }

            statements.add(parseStatement());
        }

        throw error(
                peek(),
                "error.acs.unclosed_body"
        );
    }

    // COMMAND BLOCK

    private CommandBlockStatement parseCommandBlock() {

        Token start = peek();

        if (!isAtLineStart(start)) {

            throw error(
                    start,
                    "error.acs.directive_new_line"
            );
        }

        List<BlockDirective> directives = parseDirectiveHeader();

        List<AstNode> statements = new ArrayList<>();

        while (!isAtEnd()) {

            skipSeparators();

            if (isAtEnd()) {
                break;
            }

            if (isBlockStartAtCurrent()) {
                break;
            }

            if (check(Token.Type.AT)) {

                throw error(
                        peek(),
                        "error.acs.unexpected_directive"
                );
            }

            statements.add(parseStatement());
        }

        return new CommandBlockStatement(
                directives,
                statements,
                position(start)
        );
    }

    // DIRECTIVE HEADER

    private List<BlockDirective> parseDirectiveHeader() {

        List<BlockDirective> directives = new ArrayList<>();

        BlockDirective first = parseDirective();

        if (!isBlockType(first.name())) {

            throw new SyntaxError(
                    "error.acs.expected_block_start",
                    first.position()
            );
        }

        directives.add(first);

        while (!isAtEnd()) {

            if (match(Token.Type.COMMENT)) {
                continue;
            }

            if (check(Token.Type.AT)) {

                String nextName = directiveNameAtCurrent();

                if (isBlockType(nextName)) {

                    if (peek().line() == directives
                            .get(directives.size() - 1)
                            .position()
                            .line()) {

                        throw error(
                                peek(),
                                "error.acs.block_new_line"
                        );
                    }

                    break;
                }

                directives.add(parseDirective());

                continue;
            }

            if (check(Token.Type.NEWLINE)) {

                while (match(
                        Token.Type.NEWLINE,
                        Token.Type.COMMENT
                )) {
                }

                if (check(Token.Type.AT)) {

                    String nextName = directiveNameAtCurrent();

                    if (isBlockType(nextName)) {
                        break;
                    }

                    directives.add(parseDirective());

                    continue;
                }
            }

            break;
        }

        return directives;
    }

    private BlockDirective parseDirective() {

        Token at = consume(
                Token.Type.AT,
                "error.acs.expected_at"
        );

        Token name = consume(
                Token.Type.IDENTIFIER,
                "error.acs.expected_directive_name"
        );

        List<String> arguments = new ArrayList<>();

        if (match(Token.Type.LEFT_PAREN)) {

            String argument = readParenthesizedArguments();

            if (!argument.isBlank()) {
                arguments.add(argument);
            }
        }

        return new BlockDirective(
                name.lexeme().toLowerCase(Locale.ROOT),
                arguments,
                position(at)
        );
    }

    private String readHolder() {
        String holder = readParenthesizedArguments();
        if (holder.isEmpty() || holder.chars().anyMatch(Character::isWhitespace)) {
            throw error(previous(), "error.acs.bad_holder");
        }
        return holder;
    }

    private String readParenthesizedArguments() {

        Token opening = previous();

        int depth = 1;

        while (!isAtEnd()) {

            Token token = advance();

            if (token.type() == Token.Type.INVALID) {
                throw error(token, token.errorMessage());
            }

            if (token.type() == Token.Type.LEFT_PAREN) {
                depth++;
            }

            if (token.type() == Token.Type.RIGHT_PAREN) {

                depth--;

                if (depth == 0) {

                    return sourceWithoutComments(
                            opening.endOffset(),
                            token.startOffset()
                    ).trim();
                }
            }
        }

        throw error(
                previous(),
                "error.acs.unclosed_arguments"
        );
    }

    // VANILLA COMMANDS

    private CommandStatement parseCommand() {

        Token start = peek();

        int curlyDepth = 0;
        int squareDepth = 0;
        int roundDepth = 0;

        Token last = null;

        while (!isAtEnd()) {

            Token token = peek();

            if (token.type() == Token.Type.INVALID) {
                throw error(token, token.errorMessage());
            }

            if (token.type() == Token.Type.COMMENT) {

                advance();
                continue;
            }

            if (curlyDepth == 0
                    && squareDepth == 0
                    && roundDepth == 0) {

                if (token.type() == Token.Type.NEWLINE
                        || token.type() == Token.Type.SEMICOLON
                        || token.type() == Token.Type.RIGHT_BRACE) {

                    break;
                }
            }

            token = advance();

            last = token;

            switch (token.type()) {

                case LEFT_BRACE -> curlyDepth++;

                case RIGHT_BRACE -> {
                    if (curlyDepth > 0) {
                        curlyDepth--;
                    }
                }

                case LEFT_BRACKET -> squareDepth++;

                case RIGHT_BRACKET -> {
                    if (squareDepth > 0) {
                        squareDepth--;
                    }
                }

                case LEFT_PAREN -> roundDepth++;

                case RIGHT_PAREN -> {
                    if (roundDepth > 0) {
                        roundDepth--;
                    }
                }

                default -> {
                }
            }
        }

        if (last == null) {

            throw error(
                    peek(),
                    "error.acs.expected_command"
            );
        }

        String command = sourceWithoutComments(
                start.startOffset(),
                last.endOffset()
        ).trim();

        return new CommandStatement(
                command,
                position(start)
        );
    }

    // EXPRESSIONS

    private Expression parseExpression() {
        return parseOr();
    }

    private Expression parseOr() {

        Expression expression = parseAnd();

        while (true) {

            skipExpressionTrivia();

            if (!match(Token.Type.OR_OR)) {
                break;
            }

            Token operator = previous();

            skipExpressionTrivia();

            Expression right = parseAnd();

            expression = new Expression.Binary(
                    expression,
                    operator.lexeme(),
                    right
            );
        }

        return expression;
    }

    private Expression parseAnd() {

        Expression expression = parseEquality();

        while (true) {

            skipExpressionTrivia();

            if (!match(Token.Type.AND_AND)) {
                break;
            }

            Token operator = previous();

            skipExpressionTrivia();

            Expression right = parseEquality();

            expression = new Expression.Binary(
                    expression,
                    operator.lexeme(),
                    right
            );
        }

        return expression;
    }

    private Expression parseEquality() {

        Expression expression = parseComparison();

        while (true) {

            skipExpressionTrivia();

            if (!match(
                    Token.Type.EQUAL_EQUAL,
                    Token.Type.BANG_EQUAL
            )) {
                break;
            }

            Token operator = previous();

            skipExpressionTrivia();

            Expression right = parseComparison();

            expression = new Expression.Binary(
                    expression,
                    operator.lexeme(),
                    right
            );
        }

        return expression;
    }

    private Expression parseComparison() {

        Expression expression = parseTerm();

        while (true) {

            skipExpressionTrivia();

            if (!match(
                    Token.Type.GREATER,
                    Token.Type.GREATER_EQUAL,
                    Token.Type.LESS,
                    Token.Type.LESS_EQUAL
            )) {
                break;
            }

            Token operator = previous();

            skipExpressionTrivia();

            Expression right = parseTerm();

            expression = new Expression.Binary(
                    expression,
                    operator.lexeme(),
                    right
            );
        }

        return expression;
    }

    private Expression parseTerm() {

        Expression expression = parseFactor();

        while (true) {

            skipExpressionTrivia();

            if (!match(
                    Token.Type.PLUS,
                    Token.Type.MINUS
            )) {
                break;
            }

            Token operator = previous();

            skipExpressionTrivia();

            Expression right = parseFactor();

            expression = new Expression.Binary(
                    expression,
                    operator.lexeme(),
                    right
            );
        }

        return expression;
    }

    private Expression parseFactor() {

        Expression expression = parseUnary();

        while (true) {

            skipExpressionTrivia();

            if (!match(
                    Token.Type.STAR,
                    Token.Type.SLASH,
                    Token.Type.PERCENT
            )) {
                break;
            }

            Token operator = previous();

            skipExpressionTrivia();

            Expression right = parseUnary();

            expression = new Expression.Binary(
                    expression,
                    operator.lexeme(),
                    right
            );
        }

        return expression;
    }

    private Expression parseUnary() {

        skipExpressionTrivia();

        if (match(
                Token.Type.BANG,
                Token.Type.MINUS,
                Token.Type.PLUS
        )) {

            Token operator = previous();

            return new Expression.Unary(
                    operator.lexeme(),
                    parseUnary()
            );
        }

        return parsePrimary();
    }

    private Expression parsePrimary() {

        skipExpressionTrivia();

        if (match(Token.Type.NUMBER)) {

            return new Expression.Literal(
                    previous().lexeme(),
                    Expression.Kind.NUMBER
            );
        }

        if (match(Token.Type.STRING)) {

            return new Expression.Literal(
                    previous().lexeme(),
                    Expression.Kind.STRING
            );
        }

        if (match(Token.Type.IDENTIFIER)) {

            String name = previous().lexeme();

            if (name.equals("true") || name.equals("false")) {

                return new Expression.Literal(
                        name,
                        Expression.Kind.BOOLEAN
                );
            }

            return new Expression.Variable(name);
        }

        if (match(Token.Type.COLON)) {
            String objective = consume(Token.Type.IDENTIFIER, "error.acs.expected_name_after_colon").lexeme();
            String holder = match(Token.Type.LEFT_PAREN) ? readHolder() : ScoreRef.DEFAULT_HOLDER;
            return new Expression.Variable(ScoreRef.encode(objective, holder));
        }

        if (match(Token.Type.LEFT_PAREN)) {
            Expression expression = parseExpression();

            skipExpressionTrivia();

            consume(
                    Token.Type.RIGHT_PAREN,
                    "error.acs.expected_close_expression"
            );

            return new Expression.Grouping(expression);
        }

        throw error(
                peek(),
                "error.acs.expected_expression"
        );
    }

    // SOURCE HELPERS

    private String sourceWithoutComments(int start, int end) {

        StringBuilder result = new StringBuilder();

        int cursor = start;

        for (Token token : tokens) {

            if (token.type() != Token.Type.COMMENT) {
                continue;
            }

            if (token.startOffset() < start
                    || token.endOffset() > end) {
                continue;
            }

            result.append(
                    source,
                    cursor,
                    token.startOffset()
            );

            cursor = token.endOffset();
        }

        result.append(
                source,
                cursor,
                end
        );

        return result.toString();
    }

    private void skipSeparators() {

        while (match(
                Token.Type.NEWLINE,
                Token.Type.SEMICOLON,
                Token.Type.COMMENT
        )) {
        }
    }

    private void skipExpressionTrivia() {

        while (match(
                Token.Type.NEWLINE,
                Token.Type.COMMENT
        )) {
        }
    }

    // DIRECTIVE HELPERS

    private boolean isBlockStartAtCurrent() {

        if (!check(Token.Type.AT) || !isAtLineStart(peek())) {
            return false;
        }

        return isBlockType(directiveNameAtCurrent());
    }

    private String directiveNameAtCurrent() {

        if (!check(Token.Type.AT)) {
            return "";
        }

        if (current + 1 >= tokens.size()) {
            return "";
        }

        Token name = tokens.get(current + 1);

        if (name.type() != Token.Type.IDENTIFIER) {
            return "";
        }

        return name.lexeme().toLowerCase(Locale.ROOT);
    }

    private boolean isBlockType(String name) {

        return switch (name) {

            case "imp", "impulse",
                 "chain",
                 "rep", "repeat" -> true;

            default -> false;
        };
    }

    // POSITION HELPERS

    private boolean isAtLineStart(Token token) {

        int offset = token.startOffset();

        while (offset > 0) {

            char c = source.charAt(offset - 1);

            if (c == '\n' || c == '\r') {
                break;
            }

            offset--;
        }

        for (int i = offset; i < token.startOffset(); i++) {

            if (!Character.isWhitespace(source.charAt(i))) {
                return false;
            }
        }

        return true;
    }

    private SourcePosition position(Token token) {

        return new SourcePosition(
                token.startOffset(),
                token.line(),
                token.column()
        );
    }

    // TOKEN HELPERS

    private SyntaxError error(Token token, String message) {

        return new SyntaxError(
                message,
                position(token)
        );
    }

    private boolean checkWord(String word) {

        return peek().isWord(word);
    }

    private boolean checkNext(Token.Type type) {

        return current + 1 < tokens.size()
                && tokens.get(current + 1).type() == type;
    }

    private boolean check(Token.Type type) {

        return peek().type() == type;
    }

    private boolean match(Token.Type... types) {

        for (Token.Type type : types) {

            if (check(type)) {

                advance();

                return true;
            }
        }

        return false;
    }

    private Token consume(Token.Type type, String message) {

        if (check(type)) {
            return advance();
        }

        throw error(peek(), message);
    }

    private Token advance() {

        if (!isAtEnd()) {
            current++;
        }

        return previous();
    }

    private boolean isAtEnd() {

        return peek().type() == Token.Type.EOF;
    }

    private Token peek() {

        return tokens.get(current);
    }

    private Token previous() {

        return tokens.get(current - 1);
    }
}