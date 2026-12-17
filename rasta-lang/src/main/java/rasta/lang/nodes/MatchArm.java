package rasta.lang.nodes;

import com.oracle.truffle.api.nodes.Node;
import rasta.lang.patterns.RastaPattern;

/** One match arm: pattern, optional guard expression, body expression. */
public final class MatchArm extends Node {

    private final RastaPattern pattern;
    private final ExprNode guard;
    private final ExprNode body;

    public MatchArm(RastaPattern pattern, ExprNode guard, ExprNode body) {
        this.pattern = pattern;
        this.guard = guard;
        this.body = body;
    }

    public RastaPattern pattern() {
        return pattern;
    }

    public ExprNode guard() {
        return guard;
    }

    public ExprNode body() {
        return body;
    }
}
