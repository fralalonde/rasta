package rasta.intellij;

import com.intellij.psi.tree.IElementType;

final class RastaTokenTypes {
    static final IElementType WHITESPACE = new IElementType("RASTA_WHITESPACE", RastaLanguage.INSTANCE);
    static final IElementType COMMENT = new IElementType("RASTA_COMMENT", RastaLanguage.INSTANCE);
    static final IElementType STRING = new IElementType("RASTA_STRING", RastaLanguage.INSTANCE);
    static final IElementType NUMBER = new IElementType("RASTA_NUMBER", RastaLanguage.INSTANCE);
    static final IElementType KEYWORD = new IElementType("RASTA_KEYWORD", RastaLanguage.INSTANCE);
    static final IElementType BOOLEAN = new IElementType("RASTA_BOOLEAN", RastaLanguage.INSTANCE);
    static final IElementType TYPE = new IElementType("RASTA_TYPE", RastaLanguage.INSTANCE);
    static final IElementType FUNCTION = new IElementType("RASTA_FUNCTION", RastaLanguage.INSTANCE);
    static final IElementType IDENTIFIER = new IElementType("RASTA_IDENTIFIER", RastaLanguage.INSTANCE);
    static final IElementType OPERATOR = new IElementType("RASTA_OPERATOR", RastaLanguage.INSTANCE);
    static final IElementType BRACE = new IElementType("RASTA_BRACE", RastaLanguage.INSTANCE);
    static final IElementType PAREN = new IElementType("RASTA_PAREN", RastaLanguage.INSTANCE);
    static final IElementType BRACKET = new IElementType("RASTA_BRACKET", RastaLanguage.INSTANCE);
    static final IElementType BAD = new IElementType("RASTA_BAD", RastaLanguage.INSTANCE);

    private static final java.util.Set<String> KEYWORDS = java.util.Set.of(
            "fn", "let", "mut", "if", "else", "while", "for", "in", "break", "continue",
            "return", "match", "is", "try", "enum", "struct", "union", "trait", "interface",
            "give", "ref", "dread", "spawn", "use", "pub", "as", "type");

    private RastaTokenTypes() {
    }

    static boolean isKeyword(String word) {
        return KEYWORDS.contains(word);
    }
}
