package rasta.lang.nodes;

import java.util.List;

/** {@code [Low, Slack]} or {@code [1, 3, 5]} bitset literal. Domain is filled by the checker. */
public final class BitsetLitNode extends ExprNode {

    private final ExprNode[] elements;
    private String enumName;
    private List<String> enumVariants = List.of();
    private long min;
    private long max;
    private boolean resolved;
    private boolean enumDomain;

    public BitsetLitNode(ExprNode[] elements) {
        this.elements = elements;
    }

    public ExprNode[] elements() {
        return elements;
    }

    public void resolveEnumDomain(String internalName, List<String> variants) {
        this.enumName = internalName;
        this.enumVariants = List.copyOf(variants);
        this.min = 0;
        this.max = variants.isEmpty() ? 0 : variants.size() - 1;
        this.enumDomain = true;
        this.resolved = true;
    }

    public void resolveRangeDomain(long min, long max) {
        this.enumName = null;
        this.enumVariants = List.of();
        this.min = min;
        this.max = max;
        this.enumDomain = false;
        this.resolved = true;
    }

    public boolean resolved() {
        return resolved;
    }

    public boolean enumDomain() {
        return enumDomain;
    }

    public String enumName() {
        return enumName;
    }

    public List<String> enumVariants() {
        return enumVariants;
    }

    public long min() {
        return min;
    }

    public long max() {
        return max;
    }
}
