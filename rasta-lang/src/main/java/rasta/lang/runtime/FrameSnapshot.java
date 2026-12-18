package rasta.lang.runtime;

import com.oracle.truffle.api.Truffle;
import com.oracle.truffle.api.frame.Frame;
import com.oracle.truffle.api.frame.FrameDescriptor;
import com.oracle.truffle.api.frame.FrameSlotKind;
import com.oracle.truffle.api.frame.MaterializedFrame;
import com.oracle.truffle.api.frame.VirtualFrame;

/**
 * Dread lexical snapshots. Frames with mutable bindings or spawn-local
 * declarations are deep-copied; immutable frames are materialized and shared
 * read-only across spawns.
 */
public final class FrameSnapshot {

    private FrameSnapshot() {
    }

    public static VirtualFrame snapshot(VirtualFrame current, boolean[] copyByDepth) {
        return copyFrame(current, copyByDepth, 0);
    }

    private static MaterializedFrame copyFrame(Frame source, boolean[] copyByDepth, int depth) {
        if (depth >= copyByDepth.length || !copyByDepth[depth]) {
            return source.materialize();
        }
        Object[] sourceArgs = source.getArguments();
        Object[] args = sourceArgs.clone();
        if (args.length > 0 && args[0] instanceof Frame parent) {
            args[0] = copyFrame(parent, copyByDepth, depth + 1);
        }
        MaterializedFrame copy = Truffle.getRuntime().createMaterializedFrame(args, source.getFrameDescriptor());
        copySlots(source, copy);
        return copy;
    }

    private static void copySlots(Frame source, MaterializedFrame target) {
        FrameDescriptor descriptor = source.getFrameDescriptor();
        int slots = descriptor.getNumberOfSlots();
        for (int slot = 0; slot < slots; slot++) {
            FrameSlotKind kind = FrameSlotKind.fromTag(source.getTag(slot));
            switch (kind) {
                case Long -> target.setLong(slot, source.getLong(slot));
                case Double -> target.setDouble(slot, source.getDouble(slot));
                case Boolean -> target.setBoolean(slot, source.getBoolean(slot));
                case Int -> target.setInt(slot, source.getInt(slot));
                case Float -> target.setFloat(slot, source.getFloat(slot));
                case Byte -> target.setByte(slot, source.getByte(slot));
                case Object -> target.setObject(slot, source.getObject(slot));
                case Illegal, Static -> {
                    // Default value is already installed in the new frame.
                }
            }
        }
    }
}
