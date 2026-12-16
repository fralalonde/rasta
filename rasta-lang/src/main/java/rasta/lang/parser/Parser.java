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
        if (check(Type.KW_FI) || check(Type.KW_VARY)) {
            boolean mutable = advance().is(Type.KW_VARY);
            String name = expect(Type.IDENT, "fi/vary needs a name").lexeme;
            expect(Type.EQ, "want '=' after " + name);
            ExprNode init = parseExpr();
            consumeOptionalSemi();
            return new VarDeclNode(name, mutable, init);
        }
        if (check(Type.KW_DREAD)) {
            return parseDread();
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
                Token field = expect(Type.IDENT, "want field name after '.'");
                expr = new FieldNode(expr, field.lexeme);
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
                return new VarNode(t.lexeme);
            }
            case LPAREN -> {
                advance();
                ExprNode inner = parseExpr();
                expect(Type.RPAREN, "want ')'");
                return inner;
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
        return type == Type.KW_VALAHALA || type == Type.KW_SELECTA
                || type == Type.KW_MARLEY || type == Type.KW_REF;
    }

    private RastaSyntaxException reserved(Token t) {
        String hint = switch (t.type) {
            case KW_VALAHALA -> "see doc/valahala.md";
            case KW_SELECTA -> "see doc/selecta.md";
            case KW_MARLEY -> "see doc/marley.md";
            case KW_REF -> "references arrive with valahala; see doc/valahala.md";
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
