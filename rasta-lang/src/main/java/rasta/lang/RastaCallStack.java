package rasta.lang;

import com.oracle.truffle.api.Truffle;
import com.oracle.truffle.api.frame.Frame;
import com.oracle.truffle.api.frame.FrameDescriptor;
import com.oracle.truffle.api.frame.FrameInstance;
import com.oracle.truffle.api.nodes.Node;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rasta.lang.runtime.RastaNode;

/** Captures runtime call stacks, call sites, and frame locals on the slow panic path. */
public final class RastaCallStack {

    private static final List<String> NO_PARAMS = List.of();

    private RastaCallStack() {
    }

    public static List<RastaStackFrame> capture(RastaSourceLocation panicSite) {
        List<RastaStackFrame> frames = new ArrayList<>();
        try {
            Truffle.getRuntime().iterateFrames(instance -> {
                Frame frame = instance.getFrame(FrameInstance.FrameAccess.READ_ONLY);
                FrameDescriptor descriptor = frame.getFrameDescriptor();
                Object info = descriptor.getInfo();
                String name;
                List<String> params;
                if (info instanceof RastaFunctionMetadata metadata) {
                    name = metadata.name();
                    params = metadata.params();
                } else {
                    name = "<unknown>";
                    params = NO_PARAMS;
                }
                RastaSourceLocation location = frames.isEmpty()
                        ? panicSite
                        : callSiteLocation(instance.getCallNode());
                frames.add(new RastaStackFrame(name, location,
                        collectLocals(frame, descriptor, params)));
                return null;
            });
        } catch (Throwable ignored) {
            // Stack capture is diagnostic best effort.
        }
        if (frames.isEmpty() && panicSite != null) {
            frames.add(new RastaStackFrame("<unknown>", panicSite, Map.of()));
        }
        return frames;
    }

    private static RastaSourceLocation callSiteLocation(Node callNode) {
        Node current = callNode;
        while (current != null) {
            if (current instanceof RastaNode rastaNode) {
                RastaSourceLocation location = rastaNode.sourceLocation();
                if (location != null) {
                    return location;
                }
            }
            current = current.getParent();
        }
        return null;
    }

    private static Map<String, Object> collectLocals(Frame frame, FrameDescriptor descriptor,
            List<String> params) {
        LinkedHashMap<String, Object> locals = new LinkedHashMap<>();
        int slots = descriptor.getNumberOfSlots();
        for (int slot = 0; slot < slots; slot++) {
            Object rawName = descriptor.getSlotName(slot);
            if (!(rawName instanceof String slotName)) {
                continue;
            }
            if (slotName.startsWith("builtin:") || slotName.equals("pattern:literal")) {
                continue;
            }
            String name = slotName;
            if (slotName.startsWith("param:")) {
                name = slotName.substring("param:".length());
            } else if (slotName.startsWith("pattern:")) {
                name = slotName.substring("pattern:".length());
            } else if (slotName.startsWith("for:")) {
                name = slotName.substring("for:".length());
            }
            Object value;
            try {
                value = frame.getValue(slot);
            } catch (Throwable ignored) {
                continue;
            }
            if (value == RastaValues.UNBOUND) {
                continue;
            }
            locals.put(name, value);
        }
        Object[] args = frame.getArguments();
        if (args != null) {
            for (int i = 0; i < params.size(); i++) {
                int argIndex = i + 1;
                if (argIndex < args.length && args[argIndex] != RastaValues.UNBOUND) {
                    locals.put(params.get(i), args[argIndex]);
                }
            }
            if (args.length > 0 && args[0] instanceof Frame captured) {
                collectCapturedLocals(captured, locals);
            }
        }
        return Collections.unmodifiableMap(locals);
    }

    private static void collectCapturedLocals(Frame captured, Map<String, Object> locals) {
        FrameDescriptor descriptor = captured.getFrameDescriptor();
        Object info = descriptor.getInfo();
        List<String> params = info instanceof RastaFunctionMetadata metadata
                ? metadata.params() : NO_PARAMS;
        Map<String, Object> parent = collectLocals(captured, descriptor, params);
        for (Map.Entry<String, Object> entry : parent.entrySet()) {
            locals.putIfAbsent(entry.getKey(), entry.getValue());
        }
    }
}
