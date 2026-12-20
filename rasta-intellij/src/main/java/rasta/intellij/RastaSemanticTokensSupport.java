package rasta.intellij;

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.platform.lsp.api.customization.LspSemanticTokensSupport;
import com.intellij.psi.PsiFile;
import java.util.List;

/** Maps the Rasta LSP legend to IntelliJ color keys and enables semantic tokens. */
public final class RastaSemanticTokensSupport extends LspSemanticTokensSupport {
    public static final List<String> TOKEN_TYPES = List.of(
            "keyword", "function", "variable", "type", "string",
            "number", "comment", "operator", "boolean");

    @Override
    public boolean shouldAskServerForSemanticTokens(PsiFile psiFile) {
        return true;
    }

    @Override
    public List<String> getTokenTypes() {
        return TOKEN_TYPES;
    }

    @Override
    public List<String> getTokenModifiers() {
        return List.of();
    }

    @Override
    public TextAttributesKey getTextAttributesKey(String tokenType, List<String> modifiers) {
        switch (tokenType) {
            case "keyword":
                return DefaultLanguageHighlighterColors.KEYWORD;
            case "function":
                return DefaultLanguageHighlighterColors.FUNCTION_DECLARATION;
            case "variable":
                return DefaultLanguageHighlighterColors.LOCAL_VARIABLE;
            case "type":
                return DefaultLanguageHighlighterColors.CLASS_NAME;
            case "string":
                return DefaultLanguageHighlighterColors.STRING;
            case "number":
                return DefaultLanguageHighlighterColors.NUMBER;
            case "comment":
                return DefaultLanguageHighlighterColors.LINE_COMMENT;
            case "operator":
                return DefaultLanguageHighlighterColors.OPERATION_SIGN;
            case "boolean":
                return DefaultLanguageHighlighterColors.CONSTANT;
            default:
                return super.getTextAttributesKey(tokenType, modifiers);
        }
    }
}
