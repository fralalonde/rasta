package rasta.intellij;

import com.intellij.openapi.fileTypes.FileType;
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider;

public final class RastaDebuggerEditorsProvider extends XDebuggerEditorsProvider {
    @Override
    public FileType getFileType() {
        return RastaFileType.INSTANCE;
    }
}
