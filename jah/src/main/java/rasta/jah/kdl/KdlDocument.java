package rasta.jah.kdl;

import java.util.List;

/** Parsed KDL file: a list of top-level nodes. */
public record KdlDocument(List<KdlNode> nodes) {

    public KdlNode first(String name) {
        for (KdlNode node : nodes) {
            if (node.name.equals(name)) {
                return node;
            }
        }
        return null;
    }
}
