package rasta.intellij;

import com.intellij.openapi.fileTypes.LanguageFileType;
import javax.swing.Icon;

public final class RastaFileType extends LanguageFileType {
    public static final RastaFileType INSTANCE = new RastaFileType();

    private RastaFileType() {
        super(RastaLanguage.INSTANCE);
    }

    @Override
    public String getName() {
        return "Rasta";
    }

    @Override
    public String getDescription() {
        return "Rasta source file";
    }

    @Override
    public String getDefaultExtension() {
        return "rasta";
    }

    @Override
    public Icon getIcon() {
        return RastaIcons.FILE;
    }
}
