package rasta.lang.runtime;

import com.oracle.truffle.api.frame.MaterializedFrame;
import com.oracle.truffle.api.frame.VirtualFrame;
import rasta.lang.RastaFunction;
import rasta.lang.RastaValues;

/** Registers concrete trait implementations when a top-level give block runs. */
public final class GiveDeclNode extends RastaNode {

    private final String traitName;
    private final String typeName;
    private final String[] methodNames;
    private final FunctionTemplate[] methods;
    private final RastaTraitRegistry registry;

    public GiveDeclNode(String traitName, String typeName, String[] methodNames,
            FunctionTemplate[] methods, RastaTraitRegistry registry) {
        this.traitName = traitName;
        this.typeName = typeName;
        this.methodNames = methodNames;
        this.methods = methods;
        this.registry = registry;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        MaterializedFrame captured = null;
        boolean needsCapture = false;
        for (FunctionTemplate template : methods) {
            if (template.capturesParent()) {
                needsCapture = true;
                break;
            }
        }
        if (needsCapture) {
            captured = frame.materialize();
        }
        registry.registerTrait(typeName, traitName);
        for (int i = 0; i < methods.length; i++) {
            FunctionTemplate template = methods[i];
            RastaFunction function = new RastaFunction(template.name(), template.arity(),
                    template.target(), template.capturesParent() ? captured : null);
            registry.register(typeName, methodNames[i], function);
        }
        return RastaValues.UNIT;
    }
}
