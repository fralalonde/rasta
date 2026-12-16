package rasta.jah.kdl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One KDL node: name, args, props, kids. Small on purpose. */
public final class KdlNode {

    public final String name;
    public final List<Object> args = new ArrayList<>();
    public final Map<String, Object> properties = new LinkedHashMap<>();
    public final List<KdlNode> children = new ArrayList<>();
    public final int line;
    public final int col;

    public KdlNode(String name, int line, int col) {
        this.name = name;
        this.line = line;
        this.col = col;
    }

    public String argString(int index, String fallback) {
        if (index >= args.size() || args.get(index) == null) {
            return fallback;
        }
        return String.valueOf(args.get(index));
    }

    public String childString(String childName, String fallback) {
        KdlNode child = child(childName);
        if (child == null) {
            return fallback;
        }
        return child.argString(0, fallback);
    }

    public String propertyString(String key, String fallback) {
        Object v = properties.get(key);
        return v == null ? fallback : String.valueOf(v);
    }

    public KdlNode child(String childName) {
        for (KdlNode child : children) {
            if (child.name.equals(childName)) {
                return child;
            }
        }
        return null;
    }

    public List<KdlNode> childrenNamed(String childName) {
        List<KdlNode> list = new ArrayList<>();
        for (KdlNode child : children) {
            if (child.name.equals(childName)) {
                list.add(child);
            }
        }
        return list;
    }
}
