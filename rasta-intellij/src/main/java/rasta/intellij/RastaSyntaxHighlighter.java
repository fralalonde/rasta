package rasta.intellij;

import com.intellij.lexer.Lexer;
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase;
import com.intellij.psi.tree.IElementType;

public final class RastaSyntaxHighlighter extends SyntaxHighlighterBase {
    private static final TextAttributesKey[] EMPTY_KEYS = new TextAttributesKey[0];
    private static final TextAttributesKey[] KEYWORD_KEYS = pack(DefaultLanguageHighlighterColors.KEYWORD);
    private static final TextAttributesKey[] COMMENT_KEYS = pack(DefaultLanguageHighlighterColors.LINE_COMMENT);
    private static final TextAttributesKey[] STRING_KEYS = pack(DefaultLanguageHighlighterColors.STRING);
    private static final TextAttributesKey[] NUMBER_KEYS = pack(DefaultLanguageHighlighterColors.NUMBER);
    private static final TextAttributesKey[] BOOLEAN_KEYS = pack(DefaultLanguageHighlighterColors.CONSTANT);
    private static final TextAttributesKey[] TYPE_KEYS = pack(DefaultLanguageHighlighterColors.CLASS_NAME);
    private static final TextAttributesKey[] FUNCTION_KEYS = pack(DefaultLanguageHighlighterColors.FUNCTION_DECLARATION);
    private static final TextAttributesKey[] OPERATOR_KEYS = pack(DefaultLanguageHighlighterColors.OPERATION_SIGN);
    private static final TextAttributesKey[] BRACE_KEYS = pack(DefaultLanguageHighlighterColors.BRACES);
    private static final TextAttributesKey[] PAREN_KEYS = pack(DefaultLanguageHighlighterColors.PARENTHESES);
    private static final TextAttributesKey[] BRACKET_KEYS = pack(DefaultLanguageHighlighterColors.BRACKETS);

    @Override
    public Lexer getHighlightingLexer() {
        return new RastaLexer();
    }

    @Override
    public TextAttributesKey[] getTokenHighlights(IElementType tokenType) {
        if (tokenType == RastaTokenTypes.KEYWORD) {
            return KEYWORD_KEYS;
        }
        if (tokenType == RastaTokenTypes.COMMENT) {
            return COMMENT_KEYS;
        }
        if (tokenType == RastaTokenTypes.STRING) {
            return STRING_KEYS;
        }
        if (tokenType == RastaTokenTypes.NUMBER) {
            return NUMBER_KEYS;
        }
        if (tokenType == RastaTokenTypes.BOOLEAN) {
            return BOOLEAN_KEYS;
        }
        if (tokenType == RastaTokenTypes.TYPE) {
            return TYPE_KEYS;
        }
        if (tokenType == RastaTokenTypes.FUNCTION) {
            return FUNCTION_KEYS;
        }
        if (tokenType == RastaTokenTypes.OPERATOR) {
            return OPERATOR_KEYS;
        }
        if (tokenType == RastaTokenTypes.BRACE) {
            return BRACE_KEYS;
        }
        if (tokenType == RastaTokenTypes.PAREN) {
            return PAREN_KEYS;
        }
        if (tokenType == RastaTokenTypes.BRACKET) {
            return BRACKET_KEYS;
        }
        return EMPTY_KEYS;
    }
}
