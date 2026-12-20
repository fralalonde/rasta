package rasta.intellij;

import com.intellij.platform.dap.DebugAdapterId;

public final class RastaDebugAdapterId extends DebugAdapterId {
    public static final RastaDebugAdapterId INSTANCE = new RastaDebugAdapterId();

    private RastaDebugAdapterId() {
        super("rasta", "Rasta");
    }
}
