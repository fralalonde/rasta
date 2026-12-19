package rasta.lang.nodes;

import java.util.List;

/** {@code use path.to.module.{item, ...};} — explicit module import. */
public final class UseDeclNode extends ExprNode {

    private final List<String> modulePath;
    private final List<String> items;

    public UseDeclNode(List<String> modulePath, List<String> items) {
        this.modulePath = List.copyOf(modulePath);
        this.items = List.copyOf(items);
    }

    public List<String> modulePath() {
        return modulePath;
    }

    public List<String> items() {
        return items;
    }

    public String moduleName() {
        return String.join(".", modulePath);
    }
}
