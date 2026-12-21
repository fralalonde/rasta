package rasta.intellij;

import com.intellij.lang.Language;

public final class RastaLanguage extends Language {
    private static final long serialVersionUID = 1L;
    public static final RastaLanguage INSTANCE = new RastaLanguage();

    private RastaLanguage() {
        super("rasta");
    }

    @Override
    public String getDisplayName() {
        return "Rasta";
    }
}
