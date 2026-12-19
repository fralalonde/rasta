package rasta.lang.nodes;

import java.util.List;

/** Function type parameter with optional trait bounds, e.g. {@code T: Show + Measure}. */
public record TypeParamDecl(String name, List<String> bounds) {

    public TypeParamDecl {
        bounds = List.copyOf(bounds);
    }
}
