package rasta.lsp;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import rasta.lang.modules.ModuleGraph;
import rasta.lang.modules.ModuleGraph.Declaration;
import rasta.lang.modules.ModuleGraph.ImportLink;
import rasta.lang.modules.ModuleGraph.ModuleUnit;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Token;
import rasta.lang.parser.Token.Type;

/** Source symbol definitions for LSP textDocument/definition (Ctrl-click). */
final class RastaDefinitions {

    private record LocalDecl(String name, int line, int col, int length, int tokenIndex, int depth) {
    }

    private record Hit(String uri, int line, int col, int length) {
    }

    private RastaDefinitions() {
    }

    static JsonObject find(String text, String sourceName, int line, int character) {
        try {
            List<Token> tokens = new Lexer(text, sourceName).tokenize();
            int cursorIndex = tokenAt(tokens, line + 1, character + 1);
            if (cursorIndex < 0) {
                return null;
            }
            Token cursor = tokens.get(cursorIndex);
            if (cursor.type != Type.IDENT) {
                return null;
            }
            int cursorDepth = depthAt(tokens, cursorIndex);
            ModuleGraph graph = ModuleGraph.load(sourceName, text);
            ModuleUnit unit = graph.root;
            String name = cursor.lexeme;
            Hit hit = importedItem(unit, name);
            if (hit == null) {
                List<LocalDecl> decls = new ArrayList<>();
                scanDeclarations(tokens, decls);
                LocalDecl best = choose(decls, name, cursor.line, cursor.col, cursorDepth);
                if (best != null) {
                    hit = new Hit(sourceUri(sourceName), best.line, best.col, best.length);
                }
            }
            if (hit == null) {
                hit = importedMember(unit, name);
            }
            if (hit == null) {
                hit = sameFileFallback(text, sourceName, name, line + 1);
            }
            return hit == null ? null : location(hit);
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    private static Hit importedItem(ModuleUnit unit, String name) {
        for (ImportLink link : unit.imports) {
            if (!link.items.contains(name)) {
                continue;
            }
            Declaration decl = link.target.publicDeclarations.get(name);
            if (decl != null) {
                Hit hit = declarationHit(link.target, decl);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    private static Hit importedMember(ModuleUnit unit, String name) {
        for (ImportLink link : unit.imports) {
            Hit hit = memberInUnit(link.target, name);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static Hit declarationHit(ModuleUnit target, Declaration decl) {
        if (target.name.equals("std") || target.name.startsWith("std.")) {
            return null;
        }
        String text = readTarget(target);
        String uri = sourceUri(target.sourceName);
        if (text == null || uri == null) {
            return null;
        }
        List<Token> tokens = new Lexer(text, target.sourceName).tokenize();
        int start = -1;
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.line == decl.line && t.col == decl.column) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return null;
        }
        for (int i = start + 1; i < tokens.size() && i <= start + 8; i++) {
            Token t = tokens.get(i);
            if (t.type == Type.IDENT && t.lexeme.equals(decl.name)) {
                return new Hit(uri, t.line, t.col, t.lexeme.length());
            }
            if (t.type == Type.LBRACE || t.type == Type.SEMI) {
                break;
            }
        }
        return null;
    }

    private static Hit memberInUnit(ModuleUnit target, String name) {
        if (target.name.equals("std") || target.name.startsWith("std.")) {
            return null;
        }
        String text = readTarget(target);
        String uri = sourceUri(target.sourceName);
        if (text == null || uri == null) {
            return null;
        }
        List<LocalDecl> decls = new ArrayList<>();
        scanDeclarations(new Lexer(text, target.sourceName).tokenize(), decls);
        LocalDecl found = null;
        for (LocalDecl decl : decls) {
            if (!decl.name.equals(name)) {
                continue;
            }
            if (found == null || decl.depth < found.depth) {
                found = decl;
            }
            if (decl.depth == 0) {
                break;
            }
        }
        return found == null ? null
                : new Hit(uri, found.line, found.col, found.length);
    }

    private static Hit sameFileFallback(String text, String sourceName, String name, int line) {
        // The current token itself may be a declaration name for a symbol we could not
        // classify; returning it keeps Ctrl-click stable on declarations.
        return null;
    }

    private static String readTarget(ModuleUnit unit) {
        String source = unit.sourceName;
        if (source == null) {
            return null;
        }
        try {
            if (source.startsWith("file:")) {
                return Files.readString(Path.of(java.net.URI.create(source)), StandardCharsets.UTF_8);
            }
            Path path = Path.of(source);
            if (Files.isRegularFile(path)) {
                return Files.readString(path, StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static String sourceUri(String sourceName) {
        if (sourceName == null) {
            return null;
        }
        if (sourceName.startsWith("file:")) {
            return sourceName;
        }
        try {
            Path path = Path.of(sourceName);
            if (Files.exists(path)) {
                return path.toAbsolutePath().normalize().toUri().toString();
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static JsonObject location(Hit hit) {
        if (hit.uri == null) {
            return null;
        }
        JsonObject range = range(hit.line - 1, hit.col - 1, hit.col - 1 + hit.length);
        JsonObject location = new JsonObject();
        location.addProperty("uri", hit.uri);
        location.add("range", range);
        return location;
    }

    private static JsonObject range(int line, int start, int end) {
        JsonObject range = new JsonObject();
        JsonObject from = new JsonObject();
        from.addProperty("line", Math.max(0, line));
        from.addProperty("character", Math.max(0, start));
        JsonObject to = new JsonObject();
        to.addProperty("line", Math.max(0, line));
        to.addProperty("character", Math.max(0, end));
        range.add("start", from);
        range.add("end", to);
        return range;
    }

    private static int tokenAt(List<Token> tokens, int line, int col) {
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.type == Type.EOF || t.line != line) {
                continue;
            }
            int start = t.col;
            int end = t.col + Math.max(1, t.lexeme.length());
            if (col >= start && col < end) {
                return i;
            }
        }
        return -1;
    }

    private static int depthAt(List<Token> tokens, int tokenIndex) {
        int depth = 0;
        for (int i = 0; i < tokenIndex; i++) {
            Token t = tokens.get(i);
            if (t.type == Type.LBRACE) {
                depth++;
            } else if (t.type == Type.RBRACE) {
                depth = Math.max(0, depth - 1);
            }
        }
        return depth;
    }

    private static LocalDecl choose(List<LocalDecl> decls, String name, int line, int col,
            int cursorDepth) {
        LocalDecl before = null;
        LocalDecl after = null;
        for (LocalDecl decl : decls) {
            if (!decl.name.equals(name) || decl.depth > cursorDepth) {
                continue;
            }
            boolean prior = decl.line < line || (decl.line == line && decl.col <= col);
            if (prior) {
                if (before == null || decl.tokenIndex > before.tokenIndex
                        || (decl.tokenIndex == before.tokenIndex
                        && decl.depth > before.depth)) {
                    before = decl;
                }
            } else if (after == null || decl.tokenIndex < after.tokenIndex) {
                after = decl;
            }
        }
        return before != null ? before : after;
    }

    private static void scanDeclarations(List<Token> tokens, List<LocalDecl> out) {
        int depth = 0;
        for (int i = 0; i < tokens.size(); i++) {
            int tokenIndex = i;
            Token t = tokens.get(i);
            if (t.type == Type.RBRACE) {
                depth = Math.max(0, depth - 1);
                continue;
            }
            if (t.type == Type.LBRACE) {
                depth++;
                continue;
            }
            if (t.type == Type.KW_FN) {
                int index = i + 1;
                if (index < tokens.size() && tokens.get(index).type == Type.IDENT) {
                    add(out, tokens.get(index), index, depth);
                    index++;
                    if (index < tokens.size() && tokens.get(index).type == Type.LT) {
                        int angle = 1;
                        index++;
                        while (index < tokens.size() && angle > 0) {
                            Token inner = tokens.get(index);
                            if (inner.type == Type.LT) {
                                angle++;
                            } else if (inner.type == Type.GT) {
                                angle--;
                            }
                            index++;
                        }
                    }
                }
                if (index < tokens.size() && tokens.get(index).type == Type.LPAREN) {
                    collectParams(tokens, index, depth + 1, out);
                }
            } else if (t.type == Type.KW_LET || t.type == Type.KW_MUT) {
                if (i + 1 < tokens.size() && tokens.get(i + 1).type == Type.IDENT) {
                    add(out, tokens.get(i + 1), i + 1, depth);
                }
            } else if (t.type == Type.KW_STRUCT || t.type == Type.KW_UNION
                    || t.type == Type.KW_ENUM || t.type == Type.KW_TRAIT
                    || t.type == Type.KW_INTERFACE) {
                if (i + 1 < tokens.size() && tokens.get(i + 1).type == Type.IDENT) {
                    add(out, tokens.get(i + 1), i + 1, depth);
                    if (t.type != Type.KW_TRAIT && t.type != Type.KW_INTERFACE) {
                        scanTypeBody(tokens, i + 2, t.type, depth + 1, out);
                    }
                }
            } else if (t.type == Type.IDENT && "for".equals(t.lexeme)
                    && i + 2 < tokens.size()
                    && tokens.get(i + 1).type == Type.IDENT
                    && tokens.get(i + 2).type == Type.IDENT
                    && "in".equals(tokens.get(i + 2).lexeme)) {
                add(out, tokens.get(i + 1), i + 1, depth);
            }
        }
    }

    private static void scanTypeBody(List<Token> tokens, int from, Type kind, int depth,
            List<LocalDecl> out) {
        int i = from;
        while (i < tokens.size() && tokens.get(i).type != Type.LBRACE) {
            i++;
        }
        if (i >= tokens.size()) {
            return;
        }
        int brace = 1;
        i++;
        boolean expectName = true;
        while (i < tokens.size() && brace > 0) {
            Token t = tokens.get(i);
            if (t.type == Type.LBRACE) {
                brace++;
            } else if (t.type == Type.RBRACE) {
                brace--;
            } else if (brace == 1) {
                if (kind == Type.KW_STRUCT) {
                    if (t.type == Type.IDENT && i + 1 < tokens.size()
                            && tokens.get(i + 1).type == Type.COLON) {
                        add(out, t, i, depth);
                    }
                } else if (kind == Type.KW_ENUM || kind == Type.KW_UNION) {
                    if (expectName && t.type == Type.IDENT) {
                        add(out, t, i, depth);
                        expectName = false;
                    } else if (t.type == Type.COMMA) {
                        expectName = true;
                    } else if (kind == Type.KW_UNION && t.type == Type.LPAREN) {
                        int paren = 1;
                        i++;
                        while (i < tokens.size() && paren > 0) {
                            Token inner = tokens.get(i);
                            if (inner.type == Type.LPAREN) {
                                paren++;
                            } else if (inner.type == Type.RPAREN) {
                                paren--;
                            }
                            i++;
                        }
                        continue;
                    }
                }
            }
            i++;
        }
    }

    private static void collectParams(List<Token> tokens, int lparen, int depth,
            List<LocalDecl> out) {
        int i = lparen + 1;
        int nested = 0;
        int angles = 0;
        boolean expectName = true;
        while (i < tokens.size()) {
            Token t = tokens.get(i);
            if (t.type == Type.RPAREN && nested == 0 && angles == 0) {
                return;
            }
            if (t.type == Type.LPAREN || t.type == Type.LBRACKET) {
                nested++;
            } else if (t.type == Type.RPAREN || t.type == Type.RBRACKET) {
                nested = Math.max(0, nested - 1);
            } else if (t.type == Type.LT) {
                angles++;
            } else if (t.type == Type.GT) {
                angles = Math.max(0, angles - 1);
            }
            if (nested == 0 && angles == 0) {
                if (expectName) {
                    if (t.type == Type.IDENT) {
                        add(out, t, i, depth);
                        expectName = false;
                    } else if (t.type == Type.COMMA) {
                        // missing name: continue to next parameter
                    }
                } else if (t.type == Type.COMMA) {
                    expectName = true;
                }
            }
            i++;
        }
    }

    private static void add(List<LocalDecl> out, Token token, int tokenIndex, int depth) {
        out.add(new LocalDecl(token.lexeme, token.line, token.col, token.lexeme.length(),
                tokenIndex, depth));
    }
}
