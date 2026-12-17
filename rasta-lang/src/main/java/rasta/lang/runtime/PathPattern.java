package rasta.lang.runtime;

import com.oracle.truffle.api.CompilerDirectives;
import com.oracle.truffle.api.CompilerDirectives.CompilationFinal;
import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Children;
import java.util.List;
import java.util.Objects;
import rasta.lang.RastaEnumValue;
import rasta.lang.RastaErr;
import rasta.lang.RastaPanic;
import rasta.lang.RastaUnionType;
import rasta.lang.RastaUnionValue;
import rasta.lang.RastaUnionVariant;
import rasta.lang.RastaValues;

public final class PathPattern extends PatternNode {

    private final List<String> parts;
    private final SlotRef constantRef;
    private final String typeName;
    private final String variantName;
    private final int patternArity;
    @CompilationFinal
    private RastaUnionType resolvedType;
    @CompilationFinal
    private RastaUnionVariant resolvedVariant;
    @Children
    private final PatternNode[] args;

    public PathPattern(List<String> parts, SlotRef constantRef, PatternNode[] args) {
        this.parts = parts;
        this.constantRef = constantRef;
        this.typeName = parts.size() == 2 ? parts.get(0) : null;
        this.variantName = parts.size() == 2 ? parts.get(1) : null;
        this.patternArity = args == null ? 0 : args.length;
        this.args = args;
    }

    @Override
    public boolean match(VirtualFrame frame, Object value) {
        if (parts.size() == 1) {
            String name = parts.get(0);
            if ("Err".equals(name)) {
                if (args == null) {
                    return value instanceof RastaErr;
                }
                if (args.length != 1) {
                    throw new RastaPanic("Err pattern wants 1 pattern, got " + args.length);
                }
                if (!(value instanceof RastaErr err)) {
                    return false;
                }
                return args[0].match(frame, err.value());
            }
            if (args != null) {
                throw new RastaPanic("unknown pattern constructor: " + name);
            }
            if (constantRef == null || !constantRef.resolved()) {
                throw new RastaPanic("unbound pattern name: " + name);
            }
            Object constant = RastaNode.readSlot(frame, constantRef.depth(), constantRef.slot());
            if (constant == RastaValues.UNBOUND) {
                throw new RastaPanic("unbound pattern name: " + name);
            }
            return Objects.equals(constant, value);
        }
        if (parts.size() == 2) {
            if (value instanceof RastaUnionValue unionValue) {
                RastaUnionVariant variant = unionValue.variant();
                RastaUnionVariant expected = resolvedVariant;
                if (expected != variant) {
                    if (resolvedType != null && unionValue.type() == resolvedType) {
                        return false;
                    }
                    if (!unionValue.type().name().equals(typeName)
                            || !variant.name().equals(variantName)) {
                        return false;
                    }
                    int variantArity = variant.arity();
                    if (patternArity != variantArity) {
                        throw new RastaPanic("pattern " + typeName + "." + variantName
                                + " wants " + variantArity + " payloads, got " + patternArity);
                    }
                    CompilerDirectives.transferToInterpreterAndInvalidate();
                    resolvedType = unionValue.type();
                    resolvedVariant = variant;
                }
                if (patternArity == 0) {
                    return true;
                }
                if (patternArity == 1) {
                    return args[0].match(frame, unionValue.payloadAt(0));
                }
                if (patternArity == 2) {
                    return args[0].match(frame, unionValue.payloadAt(0))
                            && args[1].match(frame, unionValue.payloadAt(1));
                }
                for (int i = 0; i < patternArity; i++) {
                    if (!args[i].match(frame, unionValue.payloadAt(i))) {
                        return false;
                    }
                }
                return true;
            }
            if (value instanceof RastaEnumValue enumValue) {
                if (!enumValue.type().name().equals(typeName)
                        || !enumValue.variant().equals(variantName)) {
                    return false;
                }
                if (args != null && args.length > 0) {
                    throw new RastaPanic("enum variant pattern " + typeName + "." + variantName
                            + " takes no payload");
                }
                return true;
            }
            return false;
        }
        throw new RastaPanic("unsupported pattern path: " + String.join(".", parts));
    }
}
