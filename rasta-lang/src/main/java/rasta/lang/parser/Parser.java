package rasta.lang.parser;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import rasta.lang.RastaUnionVariant;
import rasta.lang.RastaValues;
import rasta.lang.nodes.*;
import rasta.lang.patterns.RastaPattern;
import rasta.lang.parser.Token.Type;
import rasta.lang.types.TypeSyntax;

/** Recursive descent. Small grammar, clear errors, no parser generator. */
public final class Parser {

    private record ParamList(String[] names, TypeSyntax[] types) {
    }

    private final List<Token> tokens;
    private final String sourceName;
    private int pos = 0;
    private int blockDepth = 0;

    public Parser(List<Token> tokens, String sourceName) {
        this.tokens = tokens;
        this.sourceName = sourceName;
    }

    public BlockNode parseProgram() {
        List<ExprNode> statements = new ArrayList<>();
        List<Integer> statementLines = new ArrayList<>();
        List<Integer> statementColumns = new ArrayList<>();
        Token start = current();
        skipSemis();
        while (!check(Type.EOF)) {
            Token statementStart = current();
            statements.add(parseStatement());
            statementLines.add(statementStart.line);
            statementColumns.add(statementStart.col);
            skipSemis();
        }
        return at(new BlockNode(statements.toArray(new ExprNode[0]),
                statementLines.stream().mapToInt(Integer::intValue).toArray(),
                statementColumns.stream().mapToInt(Integer::intValue).toArray()), start);
    }

    private ExprNode parseStatement() {
        if (check(Type.KW_USE)) {
            Token start = advance();
            if (blockDepth > 0) {
                throw error(start, "use only at module top level");
            }
            return parseUse(start);
        }
        if (check(Type.KW_PUB)) {
            Token start = advance();
            if (blockDepth > 0) {
                throw error(start, "pub only at module top level");
            }
            if (!isDeclarationStart(current())) {
                throw error(current(), "pub applies to declarations");
            }
            ExprNode declaration = parseStatement();
            if (!(declaration instanceof FunctionDeclNode || declaration instanceof VarDeclNode
                    || declaration instanceof EnumDeclNode || declaration instanceof StructDeclNode
                    || declaration instanceof UnionDeclNode || declaration instanceof TraitDeclNode
                    || declaration instanceof GiveDeclNode)) {
                throw error(start, "pub applies to declarations");
            }
            return at(new PublicNode(declaration), start);
        }
        if (check(Type.KW_FN) && peek(1).is(Type.IDENT)
                && (peek(2).is(Type.LPAREN) || peek(2).is(Type.LT))) {
            Token start = advance();
            Token nameToken = expect(Type.IDENT, "fn needs a name");
            String name = nameToken.lexeme;
            TypeParamDecl[] typeParams = parseFunctionTypeParams();
            ParamList params = parseParams();
            TypeSyntax returnType = parseOptionalReturnType();
            BlockNode body = parseBlock();
            consumeOptionalSemi();
            return at(new FunctionDeclNode(name, typeParams, params.names(), params.types(),
                    returnType, body), start);
        }
        if (check(Type.KW_LET) || check(Type.KW_MUT)) {
            Token start = advance();
            boolean mutable = start.is(Type.KW_MUT);
            String name = expect(Type.IDENT, "let/mut needs a name").lexeme;
            TypeSyntax annotation = null;
            if (match(Type.COLON)) {
                annotation = parseType();
            }
            expect(Type.EQ, "want '=' after " + name);
            ExprNode init = parseExpr();
            consumeOptionalSemi();
            return at(new VarDeclNode(name, mutable, annotation, init), start);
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
        if (check(Type.KW_UNION)) {
            return parseUnion();
        }
        if (check(Type.KW_TRAIT)) {
            return parseTrait(false);
        }
        if (check(Type.KW_INTERFACE)) {
            return parseTrait(true);
        }
        if (check(Type.KW_GIVE)) {
            return parseGive();
        }
        if (check(Type.KW_SPAWN)) {
            throw error(current(), "spawn only lives inside dread { }");
        }
        if (check(Type.IDENT) && "for".equals(current().lexeme)
                && peek(1).is(Type.IDENT) && peek(2).is(Type.IDENT)
                && "in".equals(peek(2).lexeme)) {
            return parseFor();
        }
        if (check(Type.IDENT) && peek(1).is(Type.EQ)) {
            Token name = advance();
            advance(); // '='
            ExprNode value = parseExpr();
            consumeOptionalSemi();
            return at(new AssignNode(name.lexeme, value), name);
        }
        if (isReserved(current().type)) {
            throw reserved(current());
        }
        ExprNode expr = parseExpr();
        consumeOptionalSemi();
        return expr;
    }

    private DreadNode parseDread() {
        Token start = expect(Type.KW_DREAD, "want dread");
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
        return at(new DreadNode(spawns.toArray(new SpawnNode[0])), start);
    }

    /** {@code enum Tide { Low, Slack, High }} — closed, ordered, first-class values. */
    private EnumDeclNode parseEnum() {
        Token start = advance(); // 'enum'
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
        return at(new EnumDeclNode(name.lexeme, variants.toArray(new String[0])), start);
    }

    /** {@code struct Point { x: Int, y: Int }} — nominal closed struct. No inheritance. */
    private StructDeclNode parseStruct() {
        Token start = advance(); // 'struct'
        Token name = expect(Type.IDENT, "struct needs a name");
        String[] typeParams = parseTypeParams();
        expect(Type.LBRACE, "want '{' after struct " + name.lexeme);
        List<String> fields = new ArrayList<>();
        List<String> types = new ArrayList<>();
        List<TypeSyntax> typeSyntaxes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            Token field = expect(Type.IDENT, "want field name");
            if (!seen.add(field.lexeme)) {
                throw error(field, "duplicate field: " + field.lexeme);
            }
            expect(Type.COLON, "want ':' after field " + field.lexeme);
            TypeSyntax type = parseType();
            fields.add(field.lexeme);
            types.add(type.format());
            typeSyntaxes.add(type);
            if (!match(Type.COMMA)) {
                break;
            }
        }
        if (fields.isEmpty()) {
            throw error(name, "struct " + name.lexeme + " wants at least one field");
        }
        expect(Type.RBRACE, "want '}' to close struct " + name.lexeme);
        consumeOptionalSemi();
        return at(new StructDeclNode(name.lexeme,
                fields.toArray(new String[0]), types.toArray(new String[0]),
                typeSyntaxes.toArray(new TypeSyntax[0]), typeParams), start);
    }

    /** {@code union Shape { Point, Circle(Float), Rect(Float, Float) }} — nominal tagged union. */
    private UnionDeclNode parseUnion() {
        Token start = advance(); // 'union'
        Token name = expect(Type.IDENT, "union needs a name");
        String[] typeParams = parseTypeParams();
        expect(Type.LBRACE, "want '{' after union " + name.lexeme);
        List<RastaUnionVariant> variants = new ArrayList<>();
        List<List<TypeSyntax>> allPayloads = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            Token variant = expect(Type.IDENT, "want union variant name");
            if (!seen.add(variant.lexeme)) {
                throw error(variant, "duplicate variant: " + variant.lexeme);
            }
            if (variant.lexeme.equals(name.lexeme)) {
                throw error(variant, "variant cannot have the union name: " + name.lexeme);
            }
            List<String> payloadTypes = new ArrayList<>();
            List<TypeSyntax> payloadSyntax = new ArrayList<>();
            if (match(Type.LPAREN)) {
                if (check(Type.RPAREN)) {
                    throw error(current(), "variant " + variant.lexeme + " wants payload types or drop ()");
                }
                do {
                    TypeSyntax type = parseType();
                    payloadSyntax.add(type);
                    payloadTypes.add(type.format());
                } while (match(Type.COMMA));
                expect(Type.RPAREN, "want ')' after payload types for " + variant.lexeme);
            }
            variants.add(new RastaUnionVariant(variant.lexeme, variants.size(), payloadTypes));
            allPayloads.add(payloadSyntax);
            if (!match(Type.COMMA)) {
                break;
            }
        }
        if (variants.isEmpty()) {
            throw error(name, "union " + name.lexeme + " wants at least one variant");
        }
        expect(Type.RBRACE, "want '}' to close union " + name.lexeme);
        consumeOptionalSemi();
        return at(new UnionDeclNode(name.lexeme, variants, allPayloads, typeParams), start);
    }

    /** {@code trait Show { fn show(self) -> Text; }} or {@code interface Display { ... }}. */
    private TraitDeclNode parseTrait(boolean interfaceDecl) {
        Token start = advance(); // 'trait' or 'interface'
        String kind = interfaceDecl ? "interface" : "trait";
        Token name = expect(Type.IDENT, kind + " needs a name");
        expect(Type.LBRACE, "want '{' after " + kind + " " + name.lexeme);
        List<MethodDeclNode> methods = new ArrayList<>();
        skipSemis();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            methods.add(parseMethodDecl(false));
            skipSemis();
        }
        expect(Type.RBRACE, "want '}' to close " + kind + " " + name.lexeme);
        consumeOptionalSemi();
        return at(new TraitDeclNode(name.lexeme, methods, interfaceDecl), start);
    }

    /** {@code give Show for Point { fn show(self) -> Text { ... } }}. */
    private GiveDeclNode parseGive() {
        Token start = advance(); // 'give'
        Token traitName = expect(Type.IDENT, "give needs a trait name");
        Token forToken = expect(Type.IDENT, "want 'for' after give " + traitName.lexeme);
        if (!"for".equals(forToken.lexeme)) {
            throw error(forToken, "want 'for' after give " + traitName.lexeme);
        }
        TypeSyntax targetType = parseTypeAtom();
        expect(Type.LBRACE, "want '{' after give " + traitName.lexeme + " for "
                + targetType.format());
        List<MethodDeclNode> methods = new ArrayList<>();
        skipSemis();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            methods.add(parseMethodDecl(true));
            skipSemis();
        }
        expect(Type.RBRACE, "want '}' to close give " + traitName.lexeme + " for "
                + targetType.format());
        consumeOptionalSemi();
        return at(new GiveDeclNode(traitName.lexeme, targetType, methods), start);
    }

    private MethodDeclNode parseMethodDecl(boolean requireBody) {
        Token start = expect(Type.KW_FN, "want 'fn' for method declaration");
        Token name = expect(Type.IDENT, "method needs a name");
        ParamList params = parseParams();
        TypeSyntax returnType = parseOptionalReturnType();
        BlockNode body = null;
        if (check(Type.LBRACE)) {
            body = parseBlock();
            consumeOptionalSemi();
        } else if (match(Type.SEMI)) {
            if (requireBody) {
                throw error(start, "give method " + name.lexeme + " needs a body");
            }
        } else {
            throw error(current(), "want '{' or ';' after method " + name.lexeme);
        }
        return at(new MethodDeclNode(name.lexeme, params.names(), params.types(), returnType,
                body), start);
    }

    /** Function type parameters with optional trait bounds, e.g. {@code <T: Show + Measure>}. */
    private TypeParamDecl[] parseFunctionTypeParams() {
        if (!match(Type.LT)) {
            return new TypeParamDecl[0];
        }
        List<TypeParamDecl> params = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        do {
            Token param = expect(Type.IDENT, "want type parameter name");
            if (!seen.add(param.lexeme)) {
                throw error(param, "duplicate type parameter: " + param.lexeme);
            }
            List<String> bounds = new ArrayList<>();
            if (match(Type.COLON)) {
                do {
                    Token bound = expect(Type.IDENT, "want trait name for bound");
                    bounds.add(bound.lexeme);
                } while (match(Type.PLUS));
            }
            params.add(new TypeParamDecl(param.lexeme, bounds));
        } while (match(Type.COMMA));
        expect(Type.GT, "want '>' after type parameters");
        return params.toArray(new TypeParamDecl[0]);
    }

    /** Optional declaration type parameters, e.g. {@code <T, U>}. */
    private String[] parseTypeParams() {
        if (!match(Type.LT)) {
            return new String[0];
        }
        List<String> params = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        do {
            Token param = expect(Type.IDENT, "want type parameter name");
            if (!seen.add(param.lexeme)) {
                throw error(param, "duplicate type parameter: " + param.lexeme);
            }
            params.add(param.lexeme);
        } while (match(Type.COMMA));
        expect(Type.GT, "want '>' after type parameters");
        return params.toArray(new String[0]);
    }

    private BlockNode parseBlock() {
        Token start = expect(Type.LBRACE, "want '{'");
        List<ExprNode> statements = new ArrayList<>();
        List<Integer> statementLines = new ArrayList<>();
        List<Integer> statementColumns = new ArrayList<>();
        blockDepth++;
        try {
            skipSemis();
            while (!check(Type.RBRACE) && !check(Type.EOF)) {
                Token statementStart = current();
                statements.add(parseStatement());
                statementLines.add(statementStart.line);
                statementColumns.add(statementStart.col);
                skipSemis();
            }
        } finally {
            blockDepth--;
        }
        expect(Type.RBRACE, "want '}'");
        return at(new BlockNode(statements.toArray(new ExprNode[0]),
                statementLines.stream().mapToInt(Integer::intValue).toArray(),
                statementColumns.stream().mapToInt(Integer::intValue).toArray()), start);
    }

    private boolean isDeclarationStart(Token token) {
        return switch (token.type) {
            case KW_FN, KW_LET, KW_MUT, KW_ENUM, KW_STRUCT, KW_UNION, KW_TRAIT,
                    KW_INTERFACE, KW_GIVE -> true;
            default -> false;
        };
    }

    /** {@code use math.vector.add;} or {@code use math.vector.{add, scale};} */
    private ExprNode parseUse(Token start) {
        List<String> parts = new ArrayList<>();
        Token first = expect(Type.IDENT, "use needs a module path");
        parts.add(first.lexeme);
        List<String> items = null;
        while (match(Type.DOT)) {
            if (check(Type.LBRACE)) {
                advance();
                items = new ArrayList<>();
                skipSemis();
                while (!check(Type.RBRACE) && !check(Type.EOF)) {
                    items.add(expect(Type.IDENT, "want imported item name").lexeme);
                    skipSemis();
                    if (!match(Type.COMMA)) {
                        break;
                    }
                    skipSemis();
                }
                expect(Type.RBRACE, "want '}' after use items");
                break;
            }
            parts.add(expect(Type.IDENT, "want module path segment after '.'").lexeme);
        }
        if (items == null) {
            if (parts.size() < 2) {
                throw error(start, "use wants module.item");
            }
            String item = parts.remove(parts.size() - 1);
            items = List.of(item);
        }
        if (parts.isEmpty()) {
            throw error(start, "use needs a module path before items");
        }
        if (items.isEmpty()) {
            throw error(start, "use needs at least one item");
        }
        consumeOptionalSemi();
        return at(new UseDeclNode(parts, items), start);
    }

    private ParamList parseParams() {
        expect(Type.LPAREN, "want '('");
        List<String> params = new ArrayList<>();
        List<TypeSyntax> types = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (!check(Type.RPAREN)) {
            do {
                Token p = expect(Type.IDENT, "want param name");
                if (!seen.add(p.lexeme)) {
                    throw error(p, "duplicate param: " + p.lexeme);
                }
                params.add(p.lexeme);
                types.add(match(Type.COLON) ? parseType() : null);
            } while (match(Type.COMMA));
        }
        expect(Type.RPAREN, "want ')'");
        return new ParamList(params.toArray(new String[0]), types.toArray(new TypeSyntax[0]));
    }

    private TypeSyntax parseOptionalReturnType() {
        if (match(Type.ARROW) || match(Type.COLON)) {
            return parseType();
        }
        return null;
    }

    /** Type annotation grammar: union of atoms, optional right-associative arrow. */
    private TypeSyntax parseType() {
        Token start = current();
        TypeSyntax left = parseTypeUnion();
        if (match(Type.ARROW)) {
            TypeSyntax right = parseType();
            return new TypeSyntax.Function(left, right, start.line, start.col);
        }
        return left;
    }

    private TypeSyntax parseTypeUnion() {
        Token start = current();
        TypeSyntax first = parseTypeAtom();
        if (!check(Type.PIPE)) {
            return first;
        }
        List<TypeSyntax> members = new ArrayList<>();
        members.add(first);
        while (match(Type.PIPE)) {
            members.add(parseTypeAtom());
        }
        return TypeSyntax.union(members, start.line, start.col);
    }

    private TypeSyntax parseTypeAtom() {
        Token t = current();
        if (match(Type.LPAREN)) {
            if (match(Type.RPAREN)) {
                return new TypeSyntax.Unit(t.line, t.col);
            }
            TypeSyntax first = parseType();
            if (match(Type.COMMA)) {
                List<TypeSyntax> items = new ArrayList<>();
                items.add(first);
                while (!check(Type.RPAREN) && !check(Type.EOF)) {
                    items.add(parseType());
                    if (!match(Type.COMMA)) {
                        break;
                    }
                }
                expect(Type.RPAREN, "want ')' after tuple type");
                return new TypeSyntax.Tuple(items, t.line, t.col);
            }
            expect(Type.RPAREN, "want ')' after type");
            return first;
        }
        if (match(Type.KW_REF)) {
            TypeSyntax inner = parseTypeAtom();
            return new TypeSyntax.Ref(inner, t.line, t.col);
        }
        if (check(Type.IDENT) && "bitset".equals(t.lexeme)
                && peek(1).is(Type.IDENT) && "of".equals(peek(1).lexeme)) {
            advance(); // bitset
            advance(); // of
            if (check(Type.INT)) {
                Token lo = advance();
                expect(Type.DOT, "bitset range wants '0..N'");
                expect(Type.DOT, "bitset range wants '0..N'");
                Token hi = expect(Type.INT, "bitset range needs an upper bound");
                long min = (Long) lo.literal;
                long max = (Long) hi.literal;
                return new TypeSyntax.Bitset(null, min, max, true, t.line, t.col);
            }
            TypeSyntax domain = parseTypeAtom();
            return new TypeSyntax.Bitset(domain, 0, 0, false, t.line, t.col);
        }
        if (check(Type.IDENT)) {
            advance();
            StringBuilder name = new StringBuilder(t.lexeme);
            while (match(Type.DOT)) {
                Token part = expect(Type.IDENT, "want type name after '.'");
                name.append('.').append(part.lexeme);
            }
            List<TypeSyntax> args = new ArrayList<>();
            if (match(Type.LT)) {
                do {
                    args.add(parseType());
                } while (match(Type.COMMA));
                expect(Type.GT, "want '>' after type arguments");
            }
            return new TypeSyntax.Named(name.toString(), args, t.line, t.col);
        }
        throw error(t, "want a type, got " + describe(t));
    }

    private ExprNode parseExpr() {
        return parseOr();
    }

    private ExprNode parseOr() {
        ExprNode left = parseAnd();
        while (match(Type.PIPE_PIPE)) {
            Token op = previous();
            left = at(new BinaryNode("||", left, parseAnd()), op);
        }
        return left;
    }

    private ExprNode parseAnd() {
        ExprNode left = parseBitOr();
        while (match(Type.AMP_AMP)) {
            Token op = previous();
            left = at(new BinaryNode("&&", left, parseBitOr()), op);
        }
        return left;
    }

    private ExprNode parseBitOr() {
        ExprNode left = parseBitAnd();
        while (match(Type.PIPE)) {
            Token op = previous();
            left = at(new BinaryNode("|", left, parseBitAnd()), op);
        }
        return left;
    }

    private ExprNode parseBitAnd() {
        ExprNode left = parseEquality();
        while (match(Type.AMP)) {
            Token op = previous();
            left = at(new BinaryNode("&", left, parseEquality()), op);
        }
        return left;
    }

    private ExprNode parseEquality() {
        ExprNode left = parseComparison();
        while (check(Type.EQ_EQ) || check(Type.BANG_EQ)) {
            Token op = advance();
            left = at(new BinaryNode(op.lexeme, left, parseComparison()), op);
        }
        return left;
    }

    private ExprNode parseComparison() {
        ExprNode left = parseAdditive();
        while (true) {
            if (check(Type.LT) || check(Type.LE) || check(Type.GT) || check(Type.GE)) {
                Token op = advance();
                left = at(new BinaryNode(op.lexeme, left, parseAdditive()), op);
            } else if (check(Type.KW_IS)) {
                Token op = advance();
                TypeSyntax type = parseType();
                left = at(new IsNode(left, type), op);
            } else if (check(Type.IDENT) && "in".equals(current().lexeme)) {
                Token op = advance();
                left = at(new BinaryNode("in", left, parseAdditive()), op);
            } else {
                break;
            }
        }
        return left;
    }

    private ExprNode parseAdditive() {
        ExprNode left = parseMultiplicative();
        while (check(Type.PLUS) || check(Type.MINUS)) {
            Token op = advance();
            left = at(new BinaryNode(op.lexeme, left, parseMultiplicative()), op);
        }
        return left;
    }

    private ExprNode parseMultiplicative() {
        ExprNode left = parseUnary();
        while (check(Type.STAR) || check(Type.SLASH) || check(Type.PERCENT)) {
            Token op = advance();
            left = at(new BinaryNode(op.lexeme, left, parseUnary()), op);
        }
        return left;
    }

    private ExprNode parseUnary() {
        if (check(Type.KW_TRY)) {
            Token start = advance();
            return at(new TryNode(parseUnary()), start);
        }
        if (check(Type.KW_REF)) {
            Token start = advance();
            return at(new RefNode(parseUnary()), start);
        }
        if (check(Type.MINUS)) {
            Token op = advance();
            return at(new UnaryNode("-", parseUnary()), op);
        }
        if (check(Type.BANG)) {
            Token op = advance();
            return at(new UnaryNode("!", parseUnary()), op);
        }
        return parsePostfix();
    }

    private ExprNode parsePostfix() {
        ExprNode expr = parsePrimary();
        while (true) {
            if (check(Type.LPAREN)) {
                Token callTok = advance();
                List<ExprNode> args = new ArrayList<>();
                if (!check(Type.RPAREN)) {
                    do {
                        args.add(parseExpr());
                    } while (match(Type.COMMA));
                }
                expect(Type.RPAREN, "want ')' after args");
                expr = at(new CallNode(expr, args.toArray(new ExprNode[0])), callTok);
            } else if (check(Type.DOT)) {
                Token dot = advance();
                if (check(Type.FLOAT)) {
                    // `pair.0.1` lexes 0.1 as FLOAT after the dot. Split it into tuple indexes.
                    Token packed = advance();
                    for (String part : packed.lexeme.split("\\.")) {
                        expr = at(new FieldNode(expr, part), dot);
                    }
                } else if (check(Type.IDENT) || check(Type.INT) || check(Type.KW_SPAWN)) {
                    Token field = advance();
                    expr = at(new FieldNode(expr, field.lexeme), field);
                } else {
                    throw error(current(), "want field name or tuple index after '.'");
                }
            } else if (check(Type.BANG)) {
                Token bang = advance();
                expr = at(new UnwrapNode(expr), bang);
            } else if (check(Type.QUESTION)) {
                Token q = advance();
                expr = at(new QuestionNode(expr), q);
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
                return at(new LiteralNode(t.literal), t);
            }
            case FLOAT -> {
                advance();
                return at(new LiteralNode(t.literal), t);
            }
            case STRING, BYTES -> {
                advance();
                return at(new LiteralNode(t.literal), t);
            }
            case LBRACKET -> {
                advance();
                List<ExprNode> items = new ArrayList<>();
                if (!check(Type.RBRACKET)) {
                    do {
                        items.add(parseExpr());
                        if (!match(Type.COMMA)) {
                            break;
                        }
                    } while (!check(Type.RBRACKET) && !check(Type.EOF));
                }
                expect(Type.RBRACKET, "want ']' after bitset literal");
                return at(new BitsetLitNode(items.toArray(new ExprNode[0])), t);
            }
            case KW_TRUE -> {
                advance();
                return at(new LiteralNode(Boolean.TRUE), t);
            }
            case KW_FALSE -> {
                advance();
                return at(new LiteralNode(Boolean.FALSE), t);
            }
            case IDENT -> {
                advance();
                if (check(Type.LBRACE) && peek(1).is(Type.IDENT) && peek(2).is(Type.COLON)) {
                    return parseStructLiteral(t);
                }
                return at(new VarNode(t.lexeme), t);
            }
            case LPAREN -> {
                advance();
                if (check(Type.RPAREN)) {
                    advance();
                    return at(new LiteralNode(RastaValues.UNIT), t);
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
                    return at(new TupleNode(items.toArray(new ExprNode[0])), t);
                }
                expect(Type.RPAREN, "want ')'");
                return first;
            }
            case KW_IF -> {
                return parseIf();
            }
            case KW_WHILE -> {
                return parseWhile();
            }
            case KW_BREAK -> {
                advance();
                return at(new BreakNode(), t);
            }
            case KW_CONTINUE -> {
                advance();
                return at(new ContinueNode(), t);
            }
            case KW_MATCH -> {
                return parseMatch();
            }
            case KW_FN -> {
                advance();
                ParamList params = parseParams();
                TypeSyntax returnType = parseOptionalReturnType();
                BlockNode body = parseBlock();
                return at(new LambdaNode(params.names(), params.types(), returnType, body), t);
            }
            case KW_RETURN -> {
                advance();
                if (check(Type.SEMI) || check(Type.RBRACE) || check(Type.EOF)) {
                    return at(new ReturnNode(at(new LiteralNode(RastaValues.UNIT), t)), t);
                }
                return at(new ReturnNode(parseExpr()), t);
            }
            default -> {
                if (isReserved(t.type)) {
                    throw reserved(t);
                }
                throw error(t, "unexpected " + describe(t));
            }
        }
    }

    /** {@code match subject { pattern [if guard] => body, ... }}. */
    private ExprNode parseMatch() {
        Token start = advance(); // 'match'
        ExprNode subject = parseExpr();
        expect(Type.LBRACE, "want '{' after match subject");
        List<MatchArm> arms = new ArrayList<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            RastaPattern pattern = parsePattern();
            ExprNode guard = null;
            if (match(Type.KW_IF)) {
                guard = parseExpr();
            }
            expect(Type.FAT_ARROW, "want '=>' after match pattern");
            ExprNode body = parseExpr();
            arms.add(new MatchArm(pattern, guard, body));
            if (!match(Type.COMMA)) {
                break;
            }
        }
        if (arms.isEmpty()) {
            throw error(current(), "match wants at least one arm");
        }
        expect(Type.RBRACE, "want '}' to close match");
        consumeOptionalSemi();
        return at(new MatchNode(subject, arms.toArray(new MatchArm[0])), start);
    }

    private RastaPattern parsePattern() {
        Token t = current();
        switch (t.type) {
            case INT -> {
                advance();
                return patAt(new RastaPattern.Literal(t.literal), t);
            }
            case FLOAT -> {
                advance();
                return patAt(new RastaPattern.Literal(t.literal), t);
            }
            case STRING -> {
                advance();
                return patAt(new RastaPattern.Literal(t.literal), t);
            }
            case KW_TRUE -> {
                advance();
                return patAt(new RastaPattern.Literal(Boolean.TRUE), t);
            }
            case KW_FALSE -> {
                advance();
                return patAt(new RastaPattern.Literal(Boolean.FALSE), t);
            }
            case MINUS -> {
                advance();
                Token number = current();
                if (check(Type.INT)) {
                    advance();
                    return patAt(new RastaPattern.Literal(-(Long) number.literal), t);
                }
                if (check(Type.FLOAT)) {
                    advance();
                    return patAt(new RastaPattern.Literal(-(Double) number.literal), t);
                }
                throw error(number, "want number after '-' in pattern");
            }
            case LPAREN -> {
                advance();
                if (match(Type.RPAREN)) {
                    return patAt(new RastaPattern.Literal(RastaValues.UNIT), t);
                }
                RastaPattern first = parsePattern();
                if (match(Type.COMMA)) {
                    List<RastaPattern> items = new ArrayList<>();
                    items.add(first);
                    while (!check(Type.RPAREN) && !check(Type.EOF)) {
                        items.add(parsePattern());
                        if (!match(Type.COMMA)) {
                            break;
                        }
                    }
                    expect(Type.RPAREN, "want ')' after tuple pattern");
                    return patAt(new RastaPattern.Tuple(items), t);
                }
                expect(Type.RPAREN, "want ')' after pattern");
                return first;
            }
            case IDENT -> {
                return parseIdentPattern();
            }
            default -> throw error(t, "unexpected token in pattern: " + describe(t));
        }
    }

    private RastaPattern parseIdentPattern() {
        Token id = advance();
        String name = id.lexeme;
        if ("_".equals(name)) {
            return patAt(new RastaPattern.Wildcard(), id);
        }
        if (match(Type.DOT)) {
            List<String> parts = new ArrayList<>();
            parts.add(name);
            parts.add(expect(Type.IDENT, "want variant name after '.' in pattern").lexeme);
            while (match(Type.DOT)) {
                parts.add(expect(Type.IDENT, "want variant name after '.' in pattern").lexeme);
            }
            List<RastaPattern> args = null;
            if (match(Type.LPAREN)) {
                args = parsePatternArgs();
            }
            return patAt(new RastaPattern.Path(parts, args), id);
        }
        if (match(Type.LPAREN)) {
            List<RastaPattern> args = parsePatternArgs();
            return patAt(new RastaPattern.Path(List.of(name), args), id);
        }
        if (check(Type.LBRACE)) {
            return parseStructPattern(name, id);
        }
        if (Character.isUpperCase(name.charAt(0)) || "Err".equals(name)) {
            return patAt(new RastaPattern.Path(List.of(name), null), id);
        }
        return patAt(new RastaPattern.Bind(name), id);
    }

    /** LPAREN already consumed. Parse zero or more comma-separated patterns and ')'. */
    private List<RastaPattern> parsePatternArgs() {
        List<RastaPattern> args = new ArrayList<>();
        if (match(Type.RPAREN)) {
            return args;
        }
        while (!check(Type.EOF)) {
            args.add(parsePattern());
            if (!match(Type.COMMA)) {
                break;
            }
            if (check(Type.RPAREN)) {
                break;
            }
        }
        expect(Type.RPAREN, "want ')' after pattern args");
        return args;
    }

    private RastaPattern parseStructPattern(String typeName, Token start) {
        expect(Type.LBRACE, "want '{' after struct pattern " + typeName);
        List<RastaPattern.Field> fields = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (!check(Type.RBRACE) && !check(Type.EOF)) {
            Token field = expect(Type.IDENT, "want field name in struct pattern");
            if (!seen.add(field.lexeme)) {
                throw error(field, "duplicate field in pattern: " + field.lexeme);
            }
            RastaPattern pattern;
            if (match(Type.COLON)) {
                pattern = parsePattern();
            } else {
                pattern = patAt(new RastaPattern.Bind(field.lexeme), field);
            }
            fields.add(new RastaPattern.Field(field.lexeme, pattern));
            if (!match(Type.COMMA)) {
                break;
            }
        }
        expect(Type.RBRACE, "want '}' to close struct pattern " + typeName);
        return patAt(new RastaPattern.Struct(typeName, fields), start);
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
        return at(new StructLitNode(typeName.lexeme,
                fields.toArray(new String[0]), values.toArray(new ExprNode[0])), typeName);
    }

    private ExprNode parseWhile() {
        Token start = advance(); // 'while'
        ExprNode condition = parseExpr();
        BlockNode body = parseBlock();
        consumeOptionalSemi();
        return at(new WhileNode(condition, body), start);
    }

    /** {@code for name in iterable { body }} — contextual for/in keywords. */
    private ExprNode parseFor() {
        Token start = advance(); // contextual 'for'
        Token name = expect(Type.IDENT, "for loop needs a variable name");
        Token inToken = expect(Type.IDENT, "want 'in' after for variable");
        if (!"in".equals(inToken.lexeme)) {
            throw error(inToken, "want 'in' after for variable");
        }
        ExprNode iterable = parseExpr();
        BlockNode body = parseBlock();
        consumeOptionalSemi();
        return at(new ForNode(name.lexeme, iterable, body), start);
    }

    private ExprNode parseIf() {
        Token start = expect(Type.KW_IF, "want if");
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
        return at(new IfNode(cond, thenBranch, elseBranch), start);
    }

    private boolean isReserved(Type type) {
        return type == Type.KW_IS;
    }

    private RastaSyntaxException reserved(Token t) {
        String hint = switch (t.type) {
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

    private Token previous() {
        return tokens.get(Math.max(0, pos - 1));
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

    private static <T extends ExprNode> T at(T node, Token token) {
        node.setPosition(token.line, token.col);
        return node;
    }

    private static <T extends RastaPattern> T patAt(T pattern, Token token) {
        pattern.setPosition(token.line, token.col);
        return pattern;
    }
}
