package com.avi.client.commandlang.compiler;

import com.avi.client.commandlang.ast.AstNode;
import com.avi.client.commandlang.ast.IfStatement;
import com.avi.client.commandlang.ast.TrackStatement;
import com.avi.client.commandlang.ast.WhileStatement;

import java.util.ArrayList;
import java.util.List;

/**
 * Conservative AST optimizations performed before command generation.
 * Consecutive track() statements are combined because they always target
 * all players and are compiled by ACS to the same tellraw command format.
 * Arbitrary say/tellraw commands are deliberately left untouched.
 */
public final class CommandOptimizer {

    public List<AstNode> optimize(List<AstNode> statements) {
        List<AstNode> result = new ArrayList<>();

        for (int i = 0; i < statements.size();) {
            AstNode statement = statements.get(i);

            if (statement instanceof TrackStatement first) {
                List<com.avi.client.commandlang.ast.Expression> arguments =
                        new ArrayList<>(first.arguments());

                int next = i + 1;
                while (next < statements.size()
                        && statements.get(next) instanceof TrackStatement track) {
                    arguments.addAll(track.arguments());
                    next++;
                }

                result.add(new TrackStatement(arguments, first.position()));
                i = next;
                continue;
            }

            if (statement instanceof IfStatement ifStatement) {
                result.add(new IfStatement(
                        ifStatement.condition(),
                        optimize(ifStatement.body()),
                        ifStatement.position()
                ));
            } else if (statement instanceof WhileStatement whileStatement) {
                result.add(new WhileStatement(
                        whileStatement.condition(),
                        optimize(whileStatement.body()),
                        whileStatement.position()
                ));
            } else {
                result.add(statement);
            }

            i++;
        }

        return List.copyOf(result);
    }
}
