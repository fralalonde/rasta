package rasta.lang.runtime;

import com.oracle.truffle.api.frame.VirtualFrame;
import com.oracle.truffle.api.nodes.Node.Child;
import rasta.lang.BreakSignal;
import rasta.lang.RastaBitset;
import rasta.lang.RastaEnumType;
import rasta.lang.ContinueSignal;
import rasta.lang.RastaCallable;
import rasta.lang.RastaFunction;
import rasta.lang.RastaTuple;
import rasta.lang.RastaValues;

/** Iterator-protocol {@code for} loop over tuples or values with a next(self) method. */
public final class ForNode extends RastaNode {

    private final String name;
    private final int slot;
    private final RastaTraitRegistry traitRegistry;

    @Child
    private RastaNode iterable;

    @Child
    private RastaNode body;

    public ForNode(String name, int slot, RastaNode iterable, RastaNode body,
            RastaTraitRegistry traitRegistry) {
        this.name = name;
        this.slot = slot;
        this.iterable = iterable;
        this.body = body;
        this.traitRegistry = traitRegistry;
    }

    @Override
    public Object execute(VirtualFrame frame) {
        Object source = iterable.execute(frame);
        if (source instanceof RastaBitset bitset) {
            RastaEnumType enumType = bitset.domain().enumDomain()
                    ? new RastaEnumType(bitset.domain().enumName(), bitset.domain().variants())
                    : null;
            for (int ordinal : bitset.ordinals()) {
                Object item = enumType != null
                        ? enumType.variant(ordinal)
                        : (Object) Long.valueOf(bitset.domain().min() + ordinal);
                writeSlot(frame, 0, slot, item);
                try {
                    body.execute(frame);
                } catch (ContinueSignal ignored) {
                    continue;
                } catch (BreakSignal ignored) {
                    break;
                }
            }
            return RastaValues.UNIT;
        }
        if (source instanceof RastaTuple tuple) {
            for (Object item : tuple.items()) {
                writeSlot(frame, 0, slot, item);
                try {
                    body.execute(frame);
                } catch (ContinueSignal ignored) {
                    continue;
                } catch (BreakSignal ignored) {
                    break;
                }
            }
            return RastaValues.UNIT;
        }
        while (true) {
            Object method = FieldNode.resolveValue(frame, source, "next", null,
                    traitRegistry, sourceLocation());
            Object next;
            if (method instanceof RastaCallable callable) {
                next = callable.call(new Object[] {null});
            } else if (method instanceof RastaFunction function) {
                next = function.callFast(new Object[] {null});
            } else {
                throw panic("for: " + name + " iterator has no callable .next method");
            }
            if (next == RastaValues.UNIT) {
                break;
            }
            writeSlot(frame, 0, slot, next);
            try {
                body.execute(frame);
            } catch (ContinueSignal ignored) {
                continue;
            } catch (BreakSignal ignored) {
                break;
            }
        }
        return RastaValues.UNIT;
    }
}
