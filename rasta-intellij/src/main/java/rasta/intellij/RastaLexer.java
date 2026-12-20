package rasta.intellij;

import com.intellij.lexer.Lexer;
import com.intellij.lexer.LexerPosition;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.tree.IElementType;

/** Small editor lexer for Rasta syntax coloring. The LSP server stays the semantic source of truth. */
public final class RastaLexer extends Lexer {

    private CharSequence buffer = "";
    private int endOffset;
    private int tokenStart;
    private int tokenEnd;
    private IElementType tokenType;
    private int state;

    private static final class Position implements LexerPosition {
        private final int offset;
        private final int state;

        Position(int offset, int state) {
            this.offset = offset;
            this.state = state;
        }

        @Override
        public int getOffset() {
            return offset;
        }

        @Override
        public int getState() {
            return state;
        }
    }

    @Override
    public void start(CharSequence buffer, int startOffset, int endOffset, int initialState) {
        this.buffer = buffer;
        this.endOffset = endOffset;
        this.tokenStart = startOffset;
        this.tokenEnd = startOffset;
        this.state = initialState;
        this.tokenType = null;
        locateToken();
    }

    @Override
    public int getState() {
        return state;
    }

    @Override
    public IElementType getTokenType() {
        return tokenType;
    }

    @Override
    public int getTokenStart() {
        return tokenStart;
    }

    @Override
    public int getTokenEnd() {
        return tokenEnd;
    }

    @Override
    public void advance() {
        locateToken();
    }

    @Override
    public LexerPosition getCurrentPosition() {
        return new Position(tokenEnd, state);
    }

    @Override
    public void restore(LexerPosition position) {
        this.tokenStart = position.getOffset();
        this.tokenEnd = position.getOffset();
        this.state = position.getState();
        locateToken();
    }

    @Override
    public CharSequence getBufferSequence() {
        return buffer;
    }

    @Override
    public int getBufferEnd() {
        return endOffset;
    }

    private void locateToken() {
        if (tokenEnd >= endOffset) {
            tokenStart = tokenEnd = endOffset;
            tokenType = null;
            return;
        }
        tokenStart = tokenEnd;
        char c = buffer.charAt(tokenStart);
        if (Character.isWhitespace(c)) {
            int i = tokenStart + 1;
            while (i < endOffset && Character.isWhitespace(buffer.charAt(i))) {
                i++;
            }
            finish(i, RastaTokenTypes.WHITESPACE);
            return;
        }
        if (c == '/' && tokenStart + 1 < endOffset && buffer.charAt(tokenStart + 1) == '/') {
            int i = tokenStart + 2;
            while (i < endOffset && buffer.charAt(i) != '\n') {
                i++;
            }
            finish(i, RastaTokenTypes.COMMENT);
            return;
        }
        if (c == '/' && tokenStart + 1 < endOffset && buffer.charAt(tokenStart + 1) == '*') {
            int i = tokenStart + 2;
            while (i + 1 < endOffset
                    && !(buffer.charAt(i) == '*' && buffer.charAt(i + 1) == '/')) {
                i++;
            }
            i = Math.min(endOffset, i + 2);
            finish(i, RastaTokenTypes.COMMENT);
            return;
        }
        if (c == '"') {
            int i = tokenStart + 1;
            while (i < endOffset) {
                char d = buffer.charAt(i);
                i++;
                if (d == '\\' && i < endOffset) {
                    i++;
                } else if (d == '"' || d == '\n') {
                    break;
                }
            }
            finish(i, RastaTokenTypes.STRING);
            return;
        }
        if (Character.isDigit(c)) {
            int i = tokenStart + 1;
            while (i < endOffset && (Character.isDigit(buffer.charAt(i))
                    || buffer.charAt(i) == '.' || buffer.charAt(i) == '_')) {
                i++;
            }
            finish(i, RastaTokenTypes.NUMBER);
            return;
        }
        if (Character.isLetter(c) || c == '_') {
            int i = tokenStart + 1;
            while (i < endOffset && (Character.isLetterOrDigit(buffer.charAt(i))
                    || buffer.charAt(i) == '_')) {
                i++;
            }
            String word = buffer.subSequence(tokenStart, i).toString();
            IElementType type;
            if ("true".equals(word) || "false".equals(word)) {
                type = RastaTokenTypes.BOOLEAN;
            } else if (RastaTokenTypes.isKeyword(word)) {
                type = RastaTokenTypes.KEYWORD;
            } else if (Character.isUpperCase(c)) {
                type = RastaTokenTypes.TYPE;
            } else {
                int next = i;
                while (next < endOffset && Character.isWhitespace(buffer.charAt(next))) {
                    next++;
                }
                if ("fn".equals(previousWord(tokenStart)) && next < endOffset
                        && buffer.charAt(next) == '(') {
                    type = RastaTokenTypes.FUNCTION;
                } else {
                    type = RastaTokenTypes.IDENTIFIER;
                }
            }
            finish(i, type);
            return;
        }
        if (c == '{' || c == '}') {
            finish(tokenStart + 1, RastaTokenTypes.BRACE);
        } else if (c == '(' || c == ')') {
            finish(tokenStart + 1, RastaTokenTypes.PAREN);
        } else if (c == '[' || c == ']') {
            finish(tokenStart + 1, RastaTokenTypes.BRACKET);
        } else if (isOperatorChar(c)) {
            int i = tokenStart + 1;
            while (i < endOffset && isOperatorChar(buffer.charAt(i))) {
                i++;
            }
            finish(i, RastaTokenTypes.OPERATOR);
        } else {
            finish(tokenStart + 1, RastaTokenTypes.BAD);
        }
    }

    private String previousWord(int before) {
        int i = before - 1;
        while (i >= 0 && Character.isWhitespace(buffer.charAt(i))) {
            i--;
        }
        int end = i + 1;
        while (i >= 0 && (Character.isLetterOrDigit(buffer.charAt(i)) || buffer.charAt(i) == '_')) {
            i--;
        }
        return buffer.subSequence(i + 1, end).toString();
    }

    private static boolean isOperatorChar(char c) {
        return "+-*/%=!<>&|?.:@^~".indexOf(c) >= 0;
    }

    private void finish(int end, IElementType type) {
        tokenEnd = end;
        tokenType = type;
    }
}
