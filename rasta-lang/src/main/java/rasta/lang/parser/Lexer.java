package rasta.lang.parser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.io.ByteArrayOutputStream;
import rasta.lang.RastaBytes;
import rasta.lang.parser.Token.Type;

/** Hand-rolled lexer. No dependency, no drama. */
public final class Lexer {

    private static final Map<String, Type> KEYWORDS = new HashMap<>();

    static {
        KEYWORDS.put("fn", Type.KW_FN);
        KEYWORDS.put("let", Type.KW_LET);
        KEYWORDS.put("mut", Type.KW_MUT);
        KEYWORDS.put("if", Type.KW_IF);
        KEYWORDS.put("else", Type.KW_ELSE);
        KEYWORDS.put("true", Type.KW_TRUE);
        KEYWORDS.put("false", Type.KW_FALSE);
        KEYWORDS.put("dread", Type.KW_DREAD);
        KEYWORDS.put("spawn", Type.KW_SPAWN);
        KEYWORDS.put("return", Type.KW_RETURN);
        KEYWORDS.put("enum", Type.KW_ENUM);
        KEYWORDS.put("struct", Type.KW_STRUCT);
        KEYWORDS.put("union", Type.KW_UNION);
        KEYWORDS.put("match", Type.KW_MATCH);
        KEYWORDS.put("while", Type.KW_WHILE);
        KEYWORDS.put("try", Type.KW_TRY);
        KEYWORDS.put("break", Type.KW_BREAK);
        KEYWORDS.put("continue", Type.KW_CONTINUE);
        KEYWORDS.put("use", Type.KW_USE);
        KEYWORDS.put("pub", Type.KW_PUB);
        // Reserved. Parser says "not yet" with a reason.
        KEYWORDS.put("ref", Type.KW_REF);
        KEYWORDS.put("trait", Type.KW_TRAIT);
        KEYWORDS.put("interface", Type.KW_INTERFACE);
        KEYWORDS.put("give", Type.KW_GIVE);
        KEYWORDS.put("is", Type.KW_IS);
    }

    private final CharSequence src;
    private final String sourceName;
    private final List<Token> tokens = new ArrayList<>();
    private int pos = 0;
    private int line = 1;
    private int col = 1;

    public Lexer(CharSequence src, String sourceName) {
        this.src = src;
        this.sourceName = sourceName;
    }

    public List<Token> tokenize() {
        if (pos == 0 && peek(0) == '#' && peek(1) == '!') {
            while (!atEnd() && peek(0) != '\n') {
                advance();
            }
        }
        while (!atEnd()) {
            char c = peek(0);
            if (Character.isWhitespace(c)) {
                advance();
            } else if (c == '/' && peek(1) == '/') {
                while (!atEnd() && peek(0) != '\n') {
                    advance();
                }
            } else if (c == '/' && peek(1) == '*') {
                skipBlockComment();
            } else if (c == 'b' && peek(1) == '"') {
                lexBytes();
            } else if (c == '"') {
                lexString();
            } else if (Character.isDigit(c)) {
                lexNumber();
            } else if (isIdentStart(c)) {
                lexIdent();
            } else {
                lexSymbol();
            }
        }
        tokens.add(new Token(Type.EOF, "", null, line, col));
        return tokens;
    }

    private void skipBlockComment() {
        int startLine = line;
        int startCol = col;
        advance();
        advance();
        while (!atEnd()) {
            if (peek(0) == '*' && peek(1) == '/') {
                advance();
                advance();
                return;
            }
            advance();
        }
        throw error(startLine, startCol, "unclosed /* comment");
    }

    private void lexString() {
        int startLine = line;
        int startCol = col;
        advance(); // opening quote
        StringBuilder sb = new StringBuilder();
        while (!atEnd()) {
            char c = advance();
            if (c == '"') {
                tokens.add(new Token(Type.STRING, sb.toString(), sb.toString(), startLine, startCol));
                return;
            }
            if (c == '\n') {
                throw error(startLine, startCol, "unclosed string");
            }
            if (c == '\\') {
                if (atEnd()) {
                    break;
                }
                char esc = advance();
                switch (esc) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    default -> throw error(line, col, "bad escape: \\" + esc);
                }
            } else {
                sb.append(c);
            }
        }
        throw error(startLine, startCol, "unclosed string");
    }

    private void lexBytes() {
        int startLine = line;
        int startCol = col;
        advance(); // b
        advance(); // opening quote
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        while (!atEnd()) {
            char c = advance();
            if (c == '"') {
                RastaBytes value = new RastaBytes(bytes.toByteArray());
                tokens.add(new Token(Type.BYTES, value.toString(), value, startLine, startCol));
                return;
            }
            if (c == '\n') {
                throw error(startLine, startCol, "unclosed byte string");
            }
            if (c == '\\') {
                if (atEnd()) {
                    break;
                }
                char esc = advance();
                switch (esc) {
                    case 'n' -> bytes.write('\n');
                    case 't' -> bytes.write('\t');
                    case 'r' -> bytes.write('\r');
                    case '0' -> bytes.write(0);
                    case '"' -> bytes.write('"');
                    case '\\' -> bytes.write('\\');
                    case 'x' -> {
                        if (pos + 1 >= src.length()) {
                            throw error(line, col, "bad byte escape: \\x needs two hex digits");
                        }
                        char h1 = advance();
                        char h2 = advance();
                        int hi = Character.digit(h1, 16);
                        int lo = Character.digit(h2, 16);
                        if (hi < 0 || lo < 0) {
                            throw error(line, col, "bad byte escape: \\x" + h1 + h2);
                        }
                        bytes.write((hi << 4) | lo);
                    }
                    default -> throw error(line, col, "bad byte escape: \\" + esc);
                }
            } else {
                if (c > 0xff) {
                    throw error(line, col, "byte string holds bytes 0..255; use Text for Unicode");
                }
                bytes.write(c);
            }
        }
        throw error(startLine, startCol, "unclosed byte string");
    }

    private void lexNumber() {
        int startLine = line;
        int startCol = col;
        int start = pos;
        while (!atEnd() && Character.isDigit(peek(0))) {
            advance();
        }
        boolean isFloat = false;
        if (peek(0) == '.' && Character.isDigit(peek(1))) {
            isFloat = true;
            advance();
            while (!atEnd() && Character.isDigit(peek(0))) {
                advance();
            }
        }
        String text = src.subSequence(start, pos).toString();
        try {
            if (isFloat) {
                tokens.add(new Token(Type.FLOAT, text, Double.parseDouble(text), startLine, startCol));
            } else {
                tokens.add(new Token(Type.INT, text, Long.parseLong(text), startLine, startCol));
            }
        } catch (NumberFormatException e) {
            throw error(startLine, startCol, "number too big: " + text);
        }
    }

    private void lexIdent() {
        int startLine = line;
        int startCol = col;
        int start = pos;
        while (!atEnd() && isIdentPart(peek(0))) {
            advance();
        }
        String text = src.subSequence(start, pos).toString();
        Type type = KEYWORDS.getOrDefault(text, Type.IDENT);
        tokens.add(new Token(type, text, null, startLine, startCol));
    }

    private void lexSymbol() {
        int startLine = line;
        int startCol = col;
        char c = advance();
        char n = peek(0);
        switch (c) {
            case '+' -> add(Type.PLUS, "+", startLine, startCol);
            case '-' -> {
                if (n == '>') {
                    advance();
                    add(Type.ARROW, "->", startLine, startCol);
                } else {
                    add(Type.MINUS, "-", startLine, startCol);
                }
            }
            case '*' -> add(Type.STAR, "*", startLine, startCol);
            case '/' -> add(Type.SLASH, "/", startLine, startCol);
            case '%' -> add(Type.PERCENT, "%", startLine, startCol);
            case '(' -> add(Type.LPAREN, "(", startLine, startCol);
            case ')' -> add(Type.RPAREN, ")", startLine, startCol);
            case '{' -> add(Type.LBRACE, "{", startLine, startCol);
            case '}' -> add(Type.RBRACE, "}", startLine, startCol);
            case '[' -> add(Type.LBRACKET, "[", startLine, startCol);
            case ']' -> add(Type.RBRACKET, "]", startLine, startCol);
            case ',' -> add(Type.COMMA, ",", startLine, startCol);
            case ';' -> add(Type.SEMI, ";", startLine, startCol);
            case ':' -> add(Type.COLON, ":", startLine, startCol);
            case '.' -> add(Type.DOT, ".", startLine, startCol);
            case '?' -> add(Type.QUESTION, "?", startLine, startCol);
            case '=' -> {
                if (n == '=') {
                    advance();
                    add(Type.EQ_EQ, "==", startLine, startCol);
                } else if (n == '>') {
                    advance();
                    add(Type.FAT_ARROW, "=>", startLine, startCol);
                } else {
                    add(Type.EQ, "=", startLine, startCol);
                }
            }
            case '!' -> {
                if (n == '=') {
                    advance();
                    add(Type.BANG_EQ, "!=", startLine, startCol);
                } else {
                    add(Type.BANG, "!", startLine, startCol);
                }
            }
            case '<' -> {
                if (n == '=') {
                    advance();
                    add(Type.LE, "<=", startLine, startCol);
                } else {
                    add(Type.LT, "<", startLine, startCol);
                }
            }
            case '>' -> {
                if (n == '=') {
                    advance();
                    add(Type.GE, ">=", startLine, startCol);
                } else {
                    add(Type.GT, ">", startLine, startCol);
                }
            }
            case '&' -> {
                if (n == '&') {
                    advance();
                    add(Type.AMP_AMP, "&&", startLine, startCol);
                } else {
                    add(Type.AMP, "&", startLine, startCol);
                }
            }
            case '|' -> {
                if (n == '|') {
                    advance();
                    add(Type.PIPE_PIPE, "||", startLine, startCol);
                } else {
                    add(Type.PIPE, "|", startLine, startCol);
                }
            }
            default -> throw error(startLine, startCol, "unexpected character: '" + c + "'");
        }
    }

    private void add(Type type, String lexeme, int startLine, int startCol) {
        tokens.add(new Token(type, lexeme, null, startLine, startCol));
    }

    private boolean atEnd() {
        return pos >= src.length();
    }

    private char peek(int ahead) {
        int i = pos + ahead;
        return i >= src.length() ? '\0' : src.charAt(i);
    }

    private char advance() {
        char c = src.charAt(pos++);
        if (c == '\n') {
            line++;
            col = 1;
        } else {
            col++;
        }
        return c;
    }

    private RastaSyntaxException error(int line, int col, String message) {
        return new RastaSyntaxException(sourceName, line, col, message);
    }

    private static boolean isIdentStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }
}
