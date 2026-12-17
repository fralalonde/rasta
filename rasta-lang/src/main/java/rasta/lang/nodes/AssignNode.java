package rasta.lang.nodes;

/** {@code x = e;} — only for bindings made with {@code mut}. */
public final class AssignNode extends ExprNode {

    private final String name;
    private final ExprNode value;

    public AssignNode(String name, ExprNode value) {
        this.name = name;
        this.value = value;
    }

    public String name() {
        return name;
    }

    public ExprNode value() {
        return value;
    }
}
