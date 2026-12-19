package rasta.lsp;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Semantic highlighter for LSP. Comments, strings, numbers, keywords, names, operators. */
final class RastaSemanticTokens {

    static final List<String> TOKEN_TYPES = List.of(
            "keyword", "function", "variable", "type", "string",
            "number", "comment", "operator", "boolean");

    private static final int KEYWORD = 0;
    private static final int FUNCTION = 1;
    private static final int VARIABLE = 2;
    private static final int TYPE = 3;
    private static final int STRING = 4;
    private static final int NUMBER = 5;
    private static final int COMMENT = 6;
    private static final int OPERATOR = 7;
    private static final int BOOLEAN = 8;

    private static final Set<String> KEYWORDS = Set.of(
            "fn", "let", "mut", "if", "else", "while", "true", "false",
            "dread", "spawn", "return", "enum", "struct", "union", "match",
            "ref", "trait", "interface", "give", "is", "try");

    private static final Set<String> BUILTINS = Set.of("print", "len", "ord", "succ", "pred", "panic", "Err", "discriminant", "reflect", "channel", "atomic", "javaClass");

    record Span(int line, int start, int length, int type) {
    }

    private RastaSemanticTokens() {
    }

    static List<Span> scan(String text) {
        List<Span> spans = new ArrayList<>();
        int i = 0;
        int line = 0;
        int col = 0;
        int n = text.length();
        String pendingDecl = null;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '\n') {
                line++;
                col = 0;
                i++;
                continue;
            }
            if (c == '\r') {
                i++;
                continue;
            }
            if (Character.isWhitespace(c)) {
                i++;
                col++;
                continue;
            }
            if (c == '/' && i + 1 < n && text.charAt(i + 1) == '/') {
                int start = i;
                int startCol = col;
                while (i < n && text.charAt(i) != '\n' && text.charAt(i) != '\r') {
                    i++;
                    col++;
                }
                spans.add(new Span(line, startCol, i - start, COMMENT));
                continue;
            }
            if (c == '/' && i + 1 < n && text.charAt(i + 1) == '*') {
                int start = i;
                int startCol = col;
                i += 2;
                col += 2;
                while (i < n && !(text.charAt(i) == '*' && i + 1 < n && text.charAt(i + 1) == '/')) {
                    if (text.charAt(i) == '\n') {
                        if (i > start) {
                            spans.add(new Span(line, startCol, i - start, COMMENT));
                        }
                        line++;
                        col = 0;
                        i++;
                        start = i;
                        startCol = 0;
                    } else if (text.charAt(i) == '\r') {
                        i++;
                    } else {
                        i++;
                        col++;
                    }
                }
                if (i < n) {
                    i += 2;
                    col += 2;
                }
                if (i > start) {
                    spans.add(new Span(line, startCol, i - start, COMMENT));
                }
                pendingDecl = null;
                continue;
            }
            if (c == '"') {
                int start = i;
                int startCol = col;
                i++;
                col++;
                while (i < n) {
                    char d = text.charAt(i);
                    if (d == '\\' && i + 1 < n) {
                        i += 2;
                        col += 2;
                        continue;
                    }
                    if (d == '"') {
                        i++;
                        col++;
                        break;
                    }
                    if (d == '\n' || d == '\r') {
                        break;
                    }
                    i++;
                    col++;
                }
                spans.add(new Span(line, startCol, i - start, STRING));
                pendingDecl = null;
                continue;
            }
            if (Character.isDigit(c)) {
                int start = i;
                int startCol = col;
                while (i < n && Character.isDigit(text.charAt(i))) {
                    i++;
                    col++;
                }
                if (i + 1 < n && text.charAt(i) == '.' && Character.isDigit(text.charAt(i + 1))) {
                    i++;
                    col++;
                    while (i < n && Character.isDigit(text.charAt(i))) {
                        i++;
                        col++;
                    }
                }
                spans.add(new Span(line, startCol, i - start, NUMBER));
                pendingDecl = null;
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                int startCol = col;
                while (i < n && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
                    i++;
                    col++;
                }
                String word = text.substring(start, i);
                int type;
                if (word.equals("true") || word.equals("false")) {
                    type = BOOLEAN;
                } else if (KEYWORDS.contains(word)) {
                    type = KEYWORD;
                } else if (BUILTINS.contains(word)) {
                    type = FUNCTION;
                } else if ("fn".equals(pendingDecl)) {
                    type = FUNCTION;
                } else if ("type".equals(pendingDecl)) {
                    type = TYPE;
                } else if (Character.isUpperCase(word.charAt(0))) {
                    type = TYPE;
                } else {
                    type = VARIABLE;
                }
                spans.add(new Span(line, startCol, i - start, type));
                if (word.equals("fn")) {
                    pendingDecl = "fn";
                } else if (word.equals("struct") || word.equals("enum") || word.equals("union")
                        || word.equals("trait")
                        || word.equals("interface")) {
                    pendingDecl = "type";
                } else {
                    pendingDecl = null;
                }
                continue;
            }
            int start = i;
            int startCol = col;
            i++;
            col++;
            while (i < n) {
                char d = text.charAt(i);
                if (Character.isWhitespace(d) || Character.isLetterOrDigit(d)
                        || d == '_' || d == '"' || d == '/') {
                    break;
                }
                i++;
                col++;
            }
            spans.add(new Span(line, startCol, i - start, OPERATOR));
            pendingDecl = null;
        }
        return spans;
    }
}
