package rasta.lang.nodes;

import java.util.List;
import rasta.lang.types.TypeSyntax;

/** {@code give Show for Point { fn show(self) -> Text { ... } }} implementation block. */
public final class GiveDeclNode extends ExprNode {

    private final String traitName;
    private final TypeSyntax targetType;
    private final List<MethodDeclNode> methods;

    public GiveDeclNode(String traitName, TypeSyntax targetType, List<MethodDeclNode> methods) {
        this.traitName = traitName;
        this.targetType = targetType;
        this.methods = List.copyOf(methods);
    }

    public String traitName() {
        return traitName;
    }

    public TypeSyntax targetType() {
        return targetType;
    }

    public List<MethodDeclNode> methods() {
        return methods;
    }
}
