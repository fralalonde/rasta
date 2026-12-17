package rasta.lang.nodes;

/** {@code match subject { pattern [if guard] => body, ... }} as an expression. */
public final class MatchNode extends ExprNode {

    private final ExprNode subject;
    private final MatchArm[] arms;

    public MatchNode(ExprNode subject, MatchArm[] arms) {
        this.subject = subject;
        this.arms = arms;
    }

    public ExprNode subject() {
        return subject;
    }

    public MatchArm[] arms() {
        return arms;
    }
}
