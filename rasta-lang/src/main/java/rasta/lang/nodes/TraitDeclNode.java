package rasta.lang.nodes;

import java.util.List;

/** {@code trait Show { fn show(self) -> Text; }} contract declaration. */
public final class TraitDeclNode extends ExprNode {

    private final String name;
    private final List<MethodDeclNode> methods;
    private final boolean interfaceDecl;

    public TraitDeclNode(String name, List<MethodDeclNode> methods) {
        this(name, methods, false);
    }

    public TraitDeclNode(String name, List<MethodDeclNode> methods, boolean interfaceDecl) {
        this.name = name;
        this.methods = List.copyOf(methods);
        this.interfaceDecl = interfaceDecl;
    }

    public String name() {
        return name;
    }

    public List<MethodDeclNode> methods() {
        return methods;
    }

    public boolean interfaceDecl() {
        return interfaceDecl;
    }
}
