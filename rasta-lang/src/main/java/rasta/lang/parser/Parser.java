package rasta.lang.parser;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import rasta.lang.RastaValues;
import rasta.lang.nodes.*;
import rasta.lang.parser.Token.Type;

/** Recursive descent. Small grammar, clear errors, no parser generator. */
public final class Parser {

    private final List<Token> tokens;
    private final String sourceName;
    private int pos = 0;

    public Parser(List<Token> tokens, String sourceName) {
        this.tokens = tokens;
        this.sourceName = sourceName;
    }

    public BlockNode parseProgram() {
        List<ExprNode> statements = new ArrayList<>();
        skipSemis();
        while (!check(Type.EOF)) {
            statements.add(parseStatement());
            skipSemis();
        }
        return new BlockNode(statements.toArray(new ExprNode[0]));
    }

    private ExprNode parseStatement() {
        if (check(Type.KW_WUK) && peek(1).is(Type.IDENT) && peek(2).is(Type.LPAREN)) {
            advance();
            String name = expect(Type.IDENT, "wuk needs a name").lexeme;
            String[] params = parseParams();
            BlockNode body = parseBlock();
            consumeOptionalSemi();
            return new FunctionDeclNode(name, params, body);
        }
        if (check(Type.KW_FIX) || check(Type.KW_VARY)) {
            boolean mutable = advance().is(Type.KW_VARY);
            String name = expect(Type.IDENT, "fix/vary needs a name").lexeme;
            expect(Type.EQ, "want '=' after " + name);
            ExprNode init = parseExpr();
            consumeOptionalSemi();
            return new VarDeclNode(name, mutable, init);
        }
        if (check(Type.KW_DREAD)) {
            return parseDread();
        }
        if (check(Type.KW_ENUM)) {
            return parseEnum();
        }
        if (check(Type.KW_STRUCT)) {
            return parseStruct();
        }
        if (check(Type.KW_SPAWN)) {
            throw error(current(), "spawn only lives inside dread { }");
        }
        if (check(Type.IDENT) && peek(1).is(Type.EQ)) {
            String name = advance().lexeme;
            advance(); // '='
            ExprNode value = parseExpr();
            consumeOptionalSemi();
            return new AssignNode(name, value);
        }
        if (isReserved(current().type)) {
            throw reserved(current());
        }
        ExprNode expr = parseExpr();
        consumeOptionalSemi();
        return expr;
    }

    private DreadNode parseDread() {
        expect(Type.KW_DREAD, "want dread");
        expect(Type.LBRACE, "want '{' after dread");
        List<SpawnNode> spawns = new ArrayList<>();
        skipSemis();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            if (check(Type.KW_SPAWN)) {
                advance();
                BlockNode body = parseBlock();
                spawns.add(new SpawnNode(body));
            } else {
                throw error(current(), "dread holds spawn { } blocks only, got " + describe(current()));
            }
            skipSemis();
        }
        expect(Type.RBRACE, "want '}' to close dread");
        consumeOptionalSemi();
        return new DreadNode(spawns.toArray(new SpawnNode[0]));
    }

    /** {@code enum Tide { Low, Slack, High }} — closed, ordered, first-class values. */
    private EnumDeclNode parseEnum() {
        advance(); // 'enum'
        Token name = expect(Type.IDENT, "enum needs a name");
        expect(Type.LBRACE, "want '{' after enum " + name.lexeme);
        List<String> variants = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            Token variant = expect(Type.IDENT, "want enum variant name");
            if (!seen.add(variant.lexeme)) {
                throw error(variant, "duplicate variant: " + variant.lexeme);
            }
            if (variant.lexeme.equals(name.lexeme)) {
                throw error(variant, "variant cannot have the enum name: " + name.lexeme);
            }
            variants.add(variant.lexeme);
            if (!match(Type.COMMA)) {
                break;
            }
        }
        if (variants.isEmpty()) {
            throw error(name, "enum " + name.lexeme + " wants at least one variant");
        }
        expect(Type.RBRACE, "want '}' to close enum " + name.lexeme);
        consumeOptionalSemi();
        return new EnumDeclNode(name.lexeme, variants.toArray(new String[0]));
    }

    /** {@code struct Point { x: Int, y: Int }} — nominal closed struct. No inheritance. */
    private StructDeclNode parseStruct() {
        advance(); // 'struct'
        Token name = expect(Type.IDENT, "struct needs a name");
        expect(Type.LBRACE, "want '{' after struct " + name.lexeme);
        List<String> fields = new ArrayList<>();
        List<String> types = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            Token field = expect(Type.IDENT, "want field name");
            if (!seen.add(field.lexeme)) {
                throw error(field, "duplicate field: " + field.lexeme);
            }
            expect(Type.COLON, "want ':' after field " + field.lexeme);
            String type = parseFieldType();
            if (type.isEmpty()) {
                throw error(current(), "want type for field " + field.lexeme);
            }
            fields.add(field.lexeme);
            types.add(type);
            if (!match(Type.COMMA)) {
                break;
            }
        }
        if (fields.isEmpty()) {
            throw error(name, "struct " + name.lexeme + " wants at least one field");
        }
        expect(Type.RBRACE, "want '}' to close struct " + name.lexeme);
        consumeOptionalSemi();
        return new StructDeclNode(name.lexeme,
                fields.toArray(new String[0]), types.toArray(new String[0]));
    }

    /** Collect a field type token run: stops at top-level ',' or '}'. Types are checked later. */
    private String parseFieldType() {
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        while (!check(Type.EOF)) {
            if (depth == 0 && (check(Type.COMMA) || check(Type.RBRACE))) {
                break;
            }
            Token t = advance();
            if (t.is(Type.LPAREN)) {
                depth++;
            } else if (t.is(Type.RPAREN)) {
                if (depth == 0) {
                    throw error(t, "unmatched ')' in field type");
                }
                depth--;
            }
            if (sb.length() > 0 && needsSpace(sb.charAt(sb.length() - 1), t.lexeme.charAt(0))) {
                sb.append(' ');
            }
            sb.append(t.lexeme);
        }
        if (depth != 0) {
            throw error(current(), "unclosed '(' in field type");
        }
        return sb.toString();
    }

    private static boolean needsSpace(char prev, char next) {
        return !")".equals(String.valueOf(prev)) && !",".equals(String.valueOf(next));
    }

    private BlockNode parseBlock() {
        expect(Type.LBRACE, "want '{'");
        List<ExprNode> statements = new ArrayList<>();
        skipSemis();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            statements.add(parseStatement());
            skipSemis();
        }
        expect(Type.RBRACE, "want '}'");
        return new BlockNode(statements.toArray(new ExprNode[0]));
    }

    private String[] parseParams() {
        expect(Type.LPAREN, "want '('");
        List<String> params = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (!check(Type.RPAREN)) {
            do {
                Token p = expect(Type.IDENT, "want param name");
                if (!seen.add(p.lexeme)) {
                    throw error(p, "duplicate param: " + p.lexeme);
                }
                params.add(p.lexeme);
            } while (match(Type.COMMA));
        }
        expect(Type.RPAREN, "want ')'");
        return params.toArray(new String[0]);
    }

    private ExprNode parseExpr() {
        return parseOr();
    }

    private ExprNode parseOr() {
        ExprNode left = parseAnd();
        while (match(Type.PIPE_PIPE)) {
            left = new BinaryNode("||", left, parseAnd());
        }
        return left;
    }

    private ExprNode parseAnd() {
        ExprNode left = parseEquality();
        while (match(Type.AMP_AMP)) {
            left = new BinaryNode("&&", left, parseEquality());
        }
        return left;
    }

    private ExprNode parseEquality() {
        ExprNode left = parseComparison();
        while (check(Type.EQ_EQ) || check(Type.BANG_EQ)) {
            String op = advance().lexeme;
            left = new BinaryNode(op, left, parseComparison());
        }
        return left;
    }

    private ExprNode parseComparison() {
        ExprNode left = parseAdditive();
        while (check(Type.LT) || check(Type.LE) || check(Type.GT) || check(Type.GE)) {
            String op = advance().lexeme;
            left = new BinaryNode(op, left, parseAdditive());
        }
        return left;
    }

    private ExprNode parseAdditive() {
        ExprNode left = parseMultiplicative();
        while (check(Type.PLUS) || check(Type.MINUS)) {
            String op = advance().lexeme;
            left = new BinaryNode(op, left, parseMultiplicative());
        }
        return left;
    }

    private ExprNode parseMultiplicative() {
        ExprNode left = parseUnary();
        while (check(Type.STAR) || check(Type.SLASH) || check(Type.PERCENT)) {
            String op = advance().lexeme;
            left = new BinaryNode(op, left, parseUnary());
        }
        return left;
    }

    private ExprNode parseUnary() {
        if (match(Type.MINUS)) {
            return new UnaryNode("-", parseUnary());
        }
        if (match(Type.BANG)) {
            return new UnaryNode("!", parseUnary());
        }
        return parsePostfix();
    }

    private ExprNode parsePostfix() {
        ExprNode expr = parsePrimary();
        while (true) {
            if (match(Type.LPAREN)) {
                List<ExprNode> args = new ArrayList<>();
                if (!check(Type.RPAREN)) {
                    do {
                        args.add(parseExpr());
                    } while (match(Type.COMMA));
                }
                expect(Type.RPAREN, "want ')' after args");
                expr = new CallNode(expr, args.toArray(new ExprNode[0]));
            } else if (match(Type.DOT)) {
                if (check(Type.FLOAT)) {
                    // `pair.0.1` lexes 0.1 as FLOAT after the dot. Split it into tuple indexes.
                    Token packed = advance();
                    for (String part : packed.lexeme.split("\\.")) {
                        expr = new FieldNode(expr, part);
                    }
                } else if (check(Type.IDENT) || check(Type.INT)) {
                    Token field = advance();
                    expr = new FieldNode(expr, field.lexeme);
                } else {
                    throw error(current(), "want field name or tuple index after '.'");
                }
            } else {
                return expr;
            }
        }
    }

    private ExprNode parsePrimary() {
        Token t = current();
        switch (t.type) {
            case INT -> {
                advance();
                return new LiteralNode(t.literal);
            }
            case FLOAT -> {
                advance();
                return new LiteralNode(t.literal);
            }
            case STRING -> {
                advance();
                return new LiteralNode(t.literal);
            }
            case KW_TRUE -> {
                advance();
                return new LiteralNode(Boolean.TRUE);
            }
            case KW_FALSE -> {
                advance();
                return new LiteralNode(Boolean.FALSE);
            }
            case KW_NADA -> {
                advance();
                return new LiteralNode(RastaValues.NADA);
            }
            case IDENT -> {
                advance();
                if (check(Type.LBRACE) && peek(1).is(Type.IDENT) && peek(2).is(Type.COLON)) {
                    return parseStructLiteral(t);
                }
                return new VarNode(t.lexeme);
            }
            case LPAREN -> {
                advance();
                if (check(Type.RPAREN)) {
                    throw error(current(), "empty () is not Rasta. Use nada.");
                }
                ExprNode first = parseExpr();
                if (match(Type.COMMA)) {
                    List<ExprNode> items = new ArrayList<>();
                    items.add(first);
                    while (!check(Type.RPAREN) && !check(Type.EOF)) {
                        items.add(parseExpr());
                        if (!match(Type.COMMA)) {
                            break;
                        }
                    }
                    expect(Type.RPAREN, "want ')' after tuple");
                    return new TupleNode(items.toArray(new ExprNode[0]));
                }
                expect(Type.RPAREN, "want ')'");
                return first;
            }
            case KW_IF -> {
                return parseIf();
            }
            case KW_WUK -> {
                advance();
                String[] params = parseParams();
                BlockNode body = parseBlock();
                return new LambdaNode(params, body);
            }
            case KW_CLOT -> {
                advance();
                BlockNode tryBlock = parseBlock();
                expect(Type.KW_CATCH, "clot block needs catch e { }");
                Token name = expect(Type.IDENT, "catch needs a name");
                BlockNode catchBlock = parseBlock();
                return new ClotTryNode(tryBlock, name.lexeme, catchBlock);
            }
            case KW_BLEED -> {
                advance();
                return new BleedNode(parseExpr());
            }
            case KW_RETURN -> {
                advance();
                if (check(Type.SEMI) || check(Type.RBRACE) || check(Type.EOF)) {
                    return new ReturnNode(new LiteralNode(RastaValues.NADA));
                }
                return new ReturnNode(parseExpr());
            }
            default -> {
                if (isReserved(t.type)) {
                    throw reserved(t);
                }
                throw error(t, "unexpected " + describe(t));
            }
        }
    }

    /** {@code Point { x: 1, y: 2 }}. Parser only enters here on IDENT '{' IDENT ':' lookahead. */
    private ExprNode parseStructLiteral(Token typeName) {
        expect(Type.LBRACE, "want '{'");
        List<String> fields = new ArrayList<>();
        List<ExprNode> values = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            Token field = expect(Type.IDENT, "want field name");
            if (!seen.add(field.lexeme)) {
                throw error(field, "duplicate field: " + field.lexeme);
            }
            expect(Type.COLON, "want ':' after field " + field.lexeme);
            fields.add(field.lexeme);
            values.add(parseExpr());
            if (!match(Type.COMMA)) {
                break;
            }
        }
        expect(Type.RBRACE, "want '}' to close " + typeName.lexeme + " literal");
        return new StructLitNode(typeName.lexeme,
                fields.toArray(new String[0]), values.toArray(new ExprNode[0]));
    }

    private ExprNode parseIf() {
        expect(Type.KW_IF, "want if");
        ExprNode cond = parseExpr();
        BlockNode thenBranch = parseBlock();
        ExprNode elseBranch = null;
        if (match(Type.KW_ELSE)) {
            if (check(Type.KW_IF)) {
                elseBranch = parseIf();
            } else {
                elseBranch = parseBlock();
            }
        }
        return new IfNode(cond, thenBranch, elseBranch);
    }

    private boolean isReserved(Type type) {
        return type == Type.KW_VALAHALA || type == Type.KW_REF
                || type == Type.KW_TRAIT || type == Type.KW_INTERFACE
                || type == Type.KW_GIVE || type == Type.KW_IS;
    }

    private RastaSyntaxException reserved(Token t) {
        String hint = switch (t.type) {
            case KW_VALAHALA -> "see doc/valahala.md";
            case KW_REF -> "references arrive with valahala; see doc/valahala.md";
            case KW_TRAIT, KW_INTERFACE, KW_GIVE -> "see doc/traits.md";
            case KW_IS -> "union narrowing; see doc/unions.md";
            default -> "";
        };
        return error(t, t.lexeme + " is reserved, not live in bootstrap v0 (" + hint + ")");
    }

    private void skipSemis() {
        while (match(Type.SEMI)) {
            // empty statement: fine
        }
    }

    private void consumeOptionalSemi() {
        match(Type.SEMI);
    }

    private boolean match(Type type) {
        if (check(type)) {
            advance();
            return true;
        }
        return false;
    }

    private boolean check(Type type) {
        return current().is(type);
    }

    private Token peek(int ahead) {
        int i = Math.min(pos + ahead, tokens.size() - 1);
        return tokens.get(i);
    }

    private Token current() {
        return tokens.get(pos);
    }

    private Token advance() {
        Token t = tokens.get(pos);
        if (t.type != Type.EOF) {
            pos++;
        }
        return t;
    }

    private Token expect(Type type, String message) {
        if (check(type)) {
            return advance();
        }
        throw error(current(), message + ", got " + describe(current()));
    }

    private String describe(Token t) {
        return t.type == Type.EOF ? "end of file" : "'" + t.lexeme + "'";
    }

    private RastaSyntaxException error(Token t, String message) {
        return new RastaSyntaxException(sourceName, t.line, t.col, message);
    }
}
