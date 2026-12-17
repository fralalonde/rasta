package rasta.lang.nodes;

/** {@code expr?} — catches unchecked Java RuntimeExceptions as Err values. */
public final class QuestionNode extends ExprNode {

    private final ExprNode inner;

    public QuestionNode(ExprNode inner) {
        this.inner = inner;
    }

    public ExprNode inner() {
        return inner;
    }
}
