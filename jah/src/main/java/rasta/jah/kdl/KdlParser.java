package rasta.jah.kdl;

import java.util.ArrayList;
import java.util.List;

/**
 * Tiny KDL reader for Jahfile. Subset: comments, strings, numbers, bools,
 * args, key=value props, child blocks. Enough for a build manifest. Blunt.
 */
public final class KdlParser {

    private final String src;
    private final String sourceName;
    private int pos = 0;
    private int line = 1;
    private int col = 1;

    private KdlParser(String src, String sourceName) {
        this.src = src;
        this.sourceName = sourceName;
    }

    public static KdlDocument parse(String src) {
        return parse(src, "<kdl>");
    }

    public static KdlDocument parse(String src, String sourceName) {
        return new KdlParser(src, sourceName).parseDocument();
    }

    private KdlDocument parseDocument() {
        List<KdlNode> nodes = new ArrayList<>();
        skipTrivia(true);
        while (!atEnd()) {
            if (peek(0) == '}') {
                throw error("stray '}'");
            }
            nodes.add(parseNode());
            skipTrivia(true);
        }
        return new KdlDocument(nodes);
    }

    private KdlNode parseNode() {
        int nLine = line;
        int nCol = col;
        String name = parseName();
        if (name.isEmpty()) {
            throw error("want node name");
        }
        KdlNode node = new KdlNode(name, nLine, nCol);
        while (true) {
            skipTrivia(false);
            if (atEnd() || peek(0) == '\n' || peek(0) == ';' || peek(0) == '}') {
                break;
            }
            if (peek(0) == '{') {
                advance();
                parseChildren(node);
                if (atEnd() || peek(0) != '}') {
                    throw error("unclosed '{' for node " + name);
                }
                advance();
                break;
            }
            parseEntry(node);
        }
        return node;
    }

    private void parseChildren(KdlNode parent) {
        skipTrivia(true);
        while (!atEnd() && peek(0) != '}') {
            if (peek(0) == ';') {
                advance();
                skipTrivia(true);
                continue;
            }
            parent.children.add(parseNode());
            skipTrivia(true);
        }
    }

    private void parseEntry(KdlNode node) {
        if (peek(0) == '"') {
            String value = parseString();
            if (!atEnd() && peek(0) == '=') {
                advance();
                node.properties.put(value, parseValue());
            } else {
                node.args.add(value);
            }
            return;
        }
        if (peek(0) == '#') {
            // KDL raw strings are not needed here. Say so instead of guessing.
            throw error("raw strings (#\"...\"#) not in Jahfile subset; use \"...\"");
        }
        String token = parseBareToken();
        if (token.isEmpty()) {
            throw error("want arg or key=value, got '" + peek(0) + "'");
        }
        if (!atEnd() && peek(0) == '=') {
            advance();
            node.properties.put(token, parseValue());
        } else {
            node.args.add(interpret(token));
        }
    }

    private Object parseValue() {
        if (atEnd()) {
            throw error("want value after '='");
        }
        if (peek(0) == '"') {
            return parseString();
        }
        String token = parseBareToken();
        if (token.isEmpty()) {
            throw error("want value after '='");
        }
        return interpret(token);
    }

    private String parseName() {
        if (peek(0) == '"') {
            return parseString();
        }
        int start = pos;
        while (!atEnd()) {
            char c = peek(0);
            if (Character.isWhitespace(c) || c == '{' || c == '}' || c == ';' || c == '='
                    || c == '(' || c == ')' || c == ',') {
                break;
            }
            advance();
        }
        return src.substring(start, pos);
    }

    private String parseBareToken() {
        int start = pos;
        while (!atEnd()) {
            char c = peek(0);
            if (Character.isWhitespace(c) || c == '{' || c == '}' || c == ';' || c == '='
                    || c == '(' || c == ')' || c == ',') {
                break;
            }
            advance();
        }
        return src.substring(start, pos);
    }

    private String parseString() {
        int startLine = line;
        int startCol = col;
        advance(); // opening quote
        StringBuilder sb = new StringBuilder();
        while (!atEnd()) {
            char c = advance();
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\n') {
                throw new KdlException(sourceName, startLine, startCol, "unclosed string");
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
                    default -> throw new KdlException(sourceName, line, col, "bad escape: \\" + esc);
                }
            } else {
                sb.append(c);
            }
        }
        throw new KdlException(sourceName, startLine, startCol, "unclosed string");
    }

    private static Object interpret(String token) {
        if ("true".equals(token)) {
            return Boolean.TRUE;
        }
        if ("false".equals(token)) {
            return Boolean.FALSE;
        }
        if (token.matches("-?\\d+")) {
            try {
                return Long.parseLong(token);
            } catch (NumberFormatException e) {
                return token;
            }
        }
        if (token.matches("-?\\d+\\.\\d+")) {
            try {
                return Double.parseDouble(token);
            } catch (NumberFormatException e) {
                return token;
            }
        }
        return token;
    }

    private void skipTrivia(boolean newlines) {
        while (!atEnd()) {
            char c = peek(0);
            if (c == ' ' || c == '\t' || c == '\r') {
                advance();
            } else if (newlines && c == '\n') {
                advance();
            } else if (newlines && c == ';') {
                advance();
            } else if (c == '/' && peek(1) == '/') {
                while (!atEnd() && peek(0) != '\n') {
                    advance();
                }
            } else if (c == '/' && peek(1) == '*') {
                bockComment();
            } else {
                return;
            }
        }
    }

    private void bockComment() {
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
        throw new KdlException(sourceName, startLine, startCol, "unclosed /* comment");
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

    private KdlException error(String message) {
        return new KdlException(sourceName, line, col, message);
    }
}
