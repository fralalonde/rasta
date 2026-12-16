package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.patterns.RastaPattern;

/** One match arm: pattern, optional guard expression, body expression. */
public final class MatchArm extends Node {

    final RastaPattern pattern;

    @Child
    ExprNode guard;

    @Child
    ExprNode body;

    public MatchArm(RastaPattern pattern, ExprNode guard, ExprNode body) {
        this.pattern = pattern;
        this.guard = guard;
        this.body = body;
    }
}
