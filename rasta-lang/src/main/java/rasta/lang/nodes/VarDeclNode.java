package rasta.lang.nodes;

/** {@code let x = e;} (fixed) or {@code mut x = e;} (movable). */
public final class VarDeclNode extends ExprNode {

    private final String name;
    private final boolean mutable;
    private final ExprNode init;

    public VarDeclNode(String name, boolean mutable, ExprNode init) {
        this.name = name;
        this.mutable = mutable;
        this.init = init;
    }

    public String name() {
        return name;
    }

    public boolean mutable() {
        return mutable;
    }

    public ExprNode init() {
        return init;
    }
}
