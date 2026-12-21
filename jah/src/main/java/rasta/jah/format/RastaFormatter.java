package rasta.jah.format;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import rasta.lang.nodes.AssignNode;
import rasta.lang.nodes.BinaryNode;
import rasta.lang.nodes.BitsetLitNode;
import rasta.lang.nodes.BlockNode;
import rasta.lang.nodes.CallNode;
import rasta.lang.nodes.DreadNode;
import rasta.lang.nodes.EnumDeclNode;
import rasta.lang.nodes.ExprNode;
import rasta.lang.nodes.FieldNode;
import rasta.lang.nodes.ForNode;
import rasta.lang.nodes.FunctionDeclNode;
import rasta.lang.nodes.GiveDeclNode;
import rasta.lang.nodes.IfNode;
import rasta.lang.nodes.IsNode;
import rasta.lang.nodes.LambdaNode;
import rasta.lang.nodes.LiteralNode;
import rasta.lang.nodes.MatchArm;
import rasta.lang.nodes.MatchNode;
import rasta.lang.nodes.MethodDeclNode;
import rasta.lang.nodes.PublicNode;
import rasta.lang.nodes.QuestionNode;
import rasta.lang.nodes.RefNode;
import rasta.lang.nodes.ReturnNode;
import rasta.lang.nodes.SpawnNode;
import rasta.lang.nodes.StructDeclNode;
import rasta.lang.nodes.StructLitNode;
import rasta.lang.nodes.TraitDeclNode;
import rasta.lang.nodes.TryNode;
import rasta.lang.nodes.TupleNode;
import rasta.lang.nodes.UnaryNode;
import rasta.lang.nodes.UnionDeclNode;
import rasta.lang.nodes.UnwrapNode;
import rasta.lang.nodes.UseDeclNode;
import rasta.lang.nodes.VarDeclNode;
import rasta.lang.nodes.VarNode;
import rasta.lang.nodes.WhileNode;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.patterns.RastaPattern;

/** Token-preserving Rasta formatter used by {@code jah format}. */
public final class RastaFormatter {

    private static final Pattern DIRECTIVE = Pattern.compile(
            "(?i)^//\\s*(?:jah\\s*)?fmt\\b\\s*:?\\s*(.*)$");

    private static final Set<String> BINARY_OPERATORS = Set.of(
            "=", "+", "-", "*", "/", "%", "==", "!=", "<", "<=", ">", ">=",
            "&&", "||", "&", "|", "=>", "->", "in", "is");

    private static final Set<String> PREFIX_KEYWORDS = Set.of(
            "return", "if", "while", "match", "in", "is", "try", "ref", "else",
            "spawn", "dread", "for");

    private enum Kind {
        SHEBANG, LINE_COMMENT, BLOCK_COMMENT, WORD, NUMBER, STRING, BYTES, SYMBOL
    }

    private static final class Item {
        final Kind kind;
        final String text;
        final int line;
        final int col;
        final int start;
        final int end;
        final int newlinesBefore;
        boolean genericAngle;

        Item(Kind kind, String text, int line, int col, int start, int end,
                int newlinesBefore) {
            this.kind = kind;
            this.text = text;
            this.line = line;
            this.col = col;
            this.start = start;
            this.end = end;
            this.newlinesBefore = newlinesBefore;
        }

        boolean isToken() {
            return kind != Kind.SHEBANG && kind != Kind.LINE_COMMENT
                    && kind != Kind.BLOCK_COMMENT;
        }

        boolean isWordLike() {
            return kind == Kind.WORD || kind == Kind.NUMBER || kind == Kind.STRING
                    || kind == Kind.BYTES;
        }

        String posKey() {
            return line + ":" + col;
        }
    }

    private static final class Meta {
        final Set<String> statementStarts = new HashSet<>();
        final Set<String> blockBraces = new HashSet<>();
        final Set<String> matchArmStarts = new HashSet<>();
        final Set<String> structLits = new HashSet<>();
        final Set<String> structPatterns = new HashSet<>();
    }

    private enum BraceKind {
        BLOCK, MATCH, DECL, STRUCT_LITERAL, STRUCT_PATTERN
    }

    private enum ContextKind {
        BLOCK, MATCH, DECL, STRUCT_LITERAL, STRUCT_PATTERN, PAREN, BRACKET, ANGLE
    }

    private static final class Context {
        final ContextKind kind;
        final boolean multiline;

        Context(ContextKind kind, boolean multiline) {
            this.kind = kind;
            this.multiline = multiline;
        }
    }

    private RastaFormatter() {
    }

    public static String format(String source, String sourceName, FormatConfig config) {
        if (source.isEmpty()) {
            return source;
        }
        BlockNode root = new Parser(new Lexer(source, sourceName).tokenize(), sourceName)
                .parseProgram();
        Meta meta = new Meta();
        collectNode(root, meta);
        List<Item> items = scan(source);
        java.util.Map<Integer, BraceKind> braceKinds = new java.util.HashMap<>();
        classifyBraces(items, meta, braceKinds);
        markGenericAngles(items, braceKinds);
        String result = new State(source, sourceName, items, meta, braceKinds, config).run();
        try {
            new Parser(new Lexer(result, sourceName).tokenize(), sourceName).parseProgram();
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "formatter produced invalid source for " + sourceName + ": " + e.getMessage(),
                    e);
        }
        return result;
    }

    private static void collectNode(ExprNode node, Meta meta) {
        if (node == null) {
            return;
        }
        if (node instanceof BlockNode block) {
            meta.blockBraces.add(key(block));
            ExprNode[] statements = block.statements();
            for (int i = 0; i < statements.length; i++) {
                meta.statementStarts.add(
                        block.statementLine(i) + ":" + block.statementColumn(i));
                collectNode(statements[i], meta);
            }
        } else if (node instanceof FunctionDeclNode fn) {
            collectNode(fn.body(), meta);
        } else if (node instanceof MethodDeclNode method) {
            collectNode(method.body(), meta);
        } else if (node instanceof TraitDeclNode trait) {
            for (MethodDeclNode method : trait.methods()) {
                collectNode(method, meta);
            }
        } else if (node instanceof GiveDeclNode give) {
            for (MethodDeclNode method : give.methods()) {
                collectNode(method, meta);
            }
        } else if (node instanceof VarDeclNode variable) {
            collectNode(variable.init(), meta);
        } else if (node instanceof AssignNode assign) {
            collectNode(assign.value(), meta);
        } else if (node instanceof BinaryNode binary) {
            collectNode(binary.left(), meta);
            collectNode(binary.right(), meta);
        } else if (node instanceof UnaryNode unary) {
            collectNode(unary.operand(), meta);
        } else if (node instanceof CallNode call) {
            collectNode(call.callee(), meta);
            for (ExprNode argument : call.args()) {
                collectNode(argument, meta);
            }
        } else if (node instanceof FieldNode field) {
            collectNode(field.base(), meta);
        } else if (node instanceof StructLitNode literal) {
            meta.structLits.add(key(literal));
            for (ExprNode value : literal.values()) {
                collectNode(value, meta);
            }
        } else if (node instanceof TupleNode tuple) {
            for (ExprNode item : tuple.items()) {
                collectNode(item, meta);
            }
        } else if (node instanceof BitsetLitNode bitset) {
            for (ExprNode element : bitset.elements()) {
                collectNode(element, meta);
            }
        } else if (node instanceof LambdaNode lambda) {
            collectNode(lambda.body(), meta);
        } else if (node instanceof IfNode conditional) {
            collectNode(conditional.cond(), meta);
            collectNode(conditional.thenBranch(), meta);
            collectNode(conditional.elseBranch(), meta);
        } else if (node instanceof WhileNode loop) {
            collectNode(loop.condition(), meta);
            collectNode(loop.body(), meta);
        } else if (node instanceof ForNode loop) {
            collectNode(loop.iterable(), meta);
            collectNode(loop.body(), meta);
        } else if (node instanceof MatchNode match) {
            collectNode(match.subject(), meta);
            for (MatchArm arm : match.arms()) {
                meta.matchArmStarts.add(patternKey(arm.pattern()));
                collectPattern(arm.pattern(), meta);
                collectNode(arm.guard(), meta);
                collectNode(arm.body(), meta);
            }
        } else if (node instanceof DreadNode dread) {
            for (SpawnNode spawn : dread.spawns()) {
                collectNode(spawn.body(), meta);
            }
        } else if (node instanceof TryNode attempt) {
            collectNode(attempt.inner(), meta);
        } else if (node instanceof RefNode ref) {
            collectNode(ref.inner(), meta);
        } else if (node instanceof QuestionNode question) {
            collectNode(question.inner(), meta);
        } else if (node instanceof UnwrapNode unwrap) {
            collectNode(unwrap.inner(), meta);
        } else if (node instanceof IsNode test) {
            collectNode(test.expr(), meta);
        } else if (node instanceof ReturnNode returned) {
            collectNode(returned.value(), meta);
        } else if (node instanceof PublicNode exported) {
            collectNode(exported.declaration(), meta);
        } else if (node instanceof UseDeclNode || node instanceof LiteralNode
                || node instanceof VarNode || node instanceof EnumDeclNode
                || node instanceof StructDeclNode || node instanceof UnionDeclNode) {
            // No nested expression blocks.
        } else if (node != null) {
            // Break/continue and future leaf nodes need no metadata.
        }
    }

    private static String key(ExprNode node) {
        return node.line() + ":" + node.column();
    }

    private static String patternKey(RastaPattern pattern) {
        return pattern.line() + ":" + pattern.column();
    }

    private static void collectPattern(RastaPattern pattern, Meta meta) {
        if (pattern instanceof RastaPattern.Struct struct) {
            meta.structPatterns.add(patternKey(struct));
            for (RastaPattern.Field field : struct.fields()) {
                collectPattern(field.pattern(), meta);
            }
        } else if (pattern instanceof RastaPattern.Tuple tuple) {
            for (RastaPattern item : tuple.items()) {
                collectPattern(item, meta);
            }
        } else if (pattern instanceof RastaPattern.Path path) {
            if (path.args() != null) {
                for (RastaPattern argument : path.args()) {
                    collectPattern(argument, meta);
                }
            }
        }
    }

    private static List<Item> scan(String source) {
        Scanner scanner = new Scanner(source);
        List<Item> items = new ArrayList<>();
        if (source.startsWith("#!")) {
            int start = scanner.pos;
            int line = scanner.line;
            int col = scanner.col;
            while (!scanner.atEnd() && scanner.peek(0) != '\n') {
                scanner.advance();
            }
            items.add(new Item(Kind.SHEBANG,
                    source.substring(start, scanner.pos).stripTrailing(),
                    line, col, start, scanner.pos, 0));
        }
        int newlines = 0;
        while (!scanner.atEnd()) {
            char c = scanner.peek(0);
            if (Character.isWhitespace(c)) {
                if (c == '\n') {
                    newlines++;
                }
                scanner.advance();
                continue;
            }
            int start = scanner.pos;
            int line = scanner.line;
            int col = scanner.col;
            Kind kind;
            if (c == '/' && scanner.peek(1) == '/') {
                while (!scanner.atEnd() && scanner.peek(0) != '\n') {
                    scanner.advance();
                }
                kind = Kind.LINE_COMMENT;
            } else if (c == '/' && scanner.peek(1) == '*') {
                scanner.advance();
                scanner.advance();
                while (!scanner.atEnd()
                        && !(scanner.peek(0) == '*' && scanner.peek(1) == '/')) {
                    scanner.advance();
                }
                if (!scanner.atEnd()) {
                    scanner.advance();
                    scanner.advance();
                }
                kind = Kind.BLOCK_COMMENT;
            } else if (c == 'b' && scanner.peek(1) == '"') {
                scanner.advance();
                scanQuoted(scanner);
                kind = Kind.BYTES;
            } else if (c == '"') {
                scanQuoted(scanner);
                kind = Kind.STRING;
            } else if (Character.isDigit(c)) {
                while (!scanner.atEnd() && Character.isDigit(scanner.peek(0))) {
                    scanner.advance();
                }
                if (scanner.peek(0) == '.' && Character.isDigit(scanner.peek(1))) {
                    scanner.advance();
                    while (!scanner.atEnd() && Character.isDigit(scanner.peek(0))) {
                        scanner.advance();
                    }
                }
                kind = Kind.NUMBER;
            } else if (Scanner.isIdentStart(c)) {
                while (!scanner.atEnd() && Scanner.isIdentPart(scanner.peek(0))) {
                    scanner.advance();
                }
                kind = Kind.WORD;
            } else {
                scanner.advance();
                char next = scanner.peek(0);
                if ((c == '-' && next == '>') || (c == '=' && next == '>')
                        || (c == '=' && next == '=') || (c == '!' && next == '=')
                        || (c == '<' && next == '=') || (c == '>' && next == '=')
                        || (c == '&' && next == '&') || (c == '|' && next == '|')) {
                    scanner.advance();
                }
                kind = Kind.SYMBOL;
            }
            String text = source.substring(start, scanner.pos);
            if (kind == Kind.LINE_COMMENT) {
                text = text.stripTrailing();
            }
            items.add(new Item(kind, text, line, col, start, scanner.pos, newlines));
            newlines = 0;
        }
        return items;
    }

    private static void scanQuoted(Scanner scanner) {
        scanner.advance(); // opening quote
        while (!scanner.atEnd()) {
            char c = scanner.advance();
            if (c == '"') {
                return;
            }
            if (c == '\\' && !scanner.atEnd()) {
                scanner.advance();
            }
        }
    }

    private static final class Scanner {
        final String source;
        int pos;
        int line = 1;
        int col = 1;

        Scanner(String source) {
            this.source = source;
        }

        boolean atEnd() {
            return pos >= source.length();
        }

        char peek(int ahead) {
            int index = pos + ahead;
            return index >= source.length() ? '\0' : source.charAt(index);
        }

        char advance() {
            char c = source.charAt(pos++);
            if (c == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
            return c;
        }

        static boolean isIdentStart(char c) {
            return Character.isLetter(c) || c == '_';
        }

        static boolean isIdentPart(char c) {
            return Character.isLetterOrDigit(c) || c == '_';
        }
    }

    private static int nextSig(List<Item> items, int index) {
        for (int i = index + 1; i < items.size(); i++) {
            if (items.get(i).isToken()) {
                return i;
            }
        }
        return -1;
    }

    private static int nextSigToken(List<Item> items, int index) {
        for (int i = index; i < items.size(); i++) {
            if (items.get(i).isToken()) {
                return i;
            }
        }
        return -1;
    }

    private static int prevSig(List<Item> items, int index) {
        for (int i = index - 1; i >= 0; i--) {
            if (items.get(i).isToken()) {
                return i;
            }
        }
        return -1;
    }

    private static void classifyBraces(List<Item> items, Meta meta,
            java.util.Map<Integer, BraceKind> braceKinds) {
        boolean pendingDecl = false;
        int previous = -1;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (!item.isToken()) {
                continue;
            }
            if (item.text.equals("struct") || item.text.equals("union")
                    || item.text.equals("enum") || item.text.equals("trait")
                    || item.text.equals("interface") || item.text.equals("give")) {
                pendingDecl = true;
            }
            if (item.text.equals("{")) {
                BraceKind kind;
                String position = item.posKey();
                int next = nextSig(items, i);
                if (meta.blockBraces.contains(position)) {
                    kind = BraceKind.BLOCK;
                } else if (next >= 0
                        && meta.matchArmStarts.contains(items.get(next).posKey())) {
                    kind = BraceKind.MATCH;
                } else if (previous >= 0
                        && (meta.structLits.contains(items.get(previous).posKey())
                                || items.get(previous).text.equals("."))) {
                    kind = BraceKind.STRUCT_LITERAL;
                } else if (previous >= 0
                        && meta.structPatterns.contains(items.get(previous).posKey())) {
                    kind = BraceKind.STRUCT_PATTERN;
                } else if (pendingDecl) {
                    kind = BraceKind.DECL;
                } else if (previous >= 0 && items.get(previous).text.equals("dread")) {
                    kind = BraceKind.BLOCK;
                } else {
                    kind = BraceKind.BLOCK;
                }
                braceKinds.put(i, kind);
                pendingDecl = false;
            } else if (item.text.equals("}") || item.text.equals(";")) {
                pendingDecl = false;
            }
            if (item.isToken()) {
                previous = i;
            }
        }
    }

    private static boolean isTypeStartWord(Item item) {
        return item.kind == Kind.WORD;
    }

    private static int parseType(List<Item> items, int index) {
        int position = parseTypeUnion(items, index);
        if (position >= 0 && items.get(position).text.equals("->")) {
            return parseType(items, nextSig(items, position));
        }
        return position;
    }

    private static int parseTypeUnion(List<Item> items, int index) {
        int position = parseTypeAtom(items, index);
        while (position >= 0 && items.get(position).text.equals("|")) {
            position = parseTypeAtom(items, nextSig(items, position));
        }
        return position;
    }

    private static int parseTypeAtom(List<Item> items, int index) {
        if (index < 0 || index >= items.size()) {
            return -1;
        }
        Item token = items.get(index);
        if (token.text.equals("ref")) {
            return parseTypeAtom(items, nextSig(items, index));
        }
        if (token.text.equals("bitset")) {
            int of = nextSig(items, index);
            if (of >= 0 && items.get(of).text.equals("of")) {
                int afterOf = nextSig(items, of);
                if (afterOf >= 0 && items.get(afterOf).kind == Kind.NUMBER) {
                    int dot1 = nextSig(items, afterOf);
                    int dot2 = dot1 >= 0 ? nextSig(items, dot1) : -1;
                    int high = dot2 >= 0 ? nextSig(items, dot2) : -1;
                    if (dot1 >= 0 && dot2 >= 0 && high >= 0
                            && items.get(dot1).text.equals(".")
                            && items.get(dot2).text.equals(".")
                            && items.get(high).kind == Kind.NUMBER) {
                        return nextSig(items, high);
                    }
                }
                return parseTypeAtom(items, afterOf);
            }
        }
        if (token.text.equals("(")) {
            int position = nextSig(items, index);
            if (position < 0) {
                return -1;
            }
            if (items.get(position).text.equals(")")) {
                return nextSig(items, position);
            }
            position = parseType(items, position);
            while (position >= 0 && items.get(position).text.equals(",")) {
                position = parseType(items, nextSig(items, position));
            }
            if (position >= 0 && items.get(position).text.equals(")")) {
                return nextSig(items, position);
            }
            return -1;
        }
        if (!isTypeStartWord(token)) {
            return -1;
        }
        int position = nextSig(items, index);
        while (position >= 0 && items.get(position).text.equals(".")) {
            int part = nextSig(items, position);
            if (part < 0 || items.get(part).kind != Kind.WORD) {
                break;
            }
            position = nextSig(items, part);
        }
        if (position >= 0 && items.get(position).text.equals("<")) {
            items.get(position).genericAngle = true;
            int argument = parseType(items, nextSig(items, position));
            while (argument >= 0 && items.get(argument).text.equals(",")) {
                argument = parseType(items, nextSig(items, argument));
            }
            if (argument >= 0 && items.get(argument).text.equals(">")) {
                items.get(argument).genericAngle = true;
                return nextSig(items, argument);
            }
            return -1;
        }
        return position;
    }

    private static void markAngleBlock(List<Item> items, int open) {
        int depth = 0;
        for (int i = open; i < items.size(); i++) {
            Item token = items.get(i);
            if (!token.isToken()) {
                continue;
            }
            if (token.text.equals("<")) {
                depth++;
                token.genericAngle = true;
            } else if (token.text.equals(">")) {
                depth--;
                token.genericAngle = true;
                if (depth == 0) {
                    return;
                }
            }
        }
    }

    private static void markGenericAngles(List<Item> items,
            java.util.Map<Integer, BraceKind> braceKinds) {
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (!item.isToken()) {
                continue;
            }
            if (item.text.equals("fn")) {
                int name = nextSig(items, i);
                if (name < 0 || items.get(name).text.equals("(")) {
                    continue;
                }
                int angle = nextSig(items, name);
                if (angle >= 0 && items.get(angle).text.equals("<")) {
                    markAngleBlock(items, angle);
                }
            } else if (item.text.equals("struct") || item.text.equals("union")) {
                int name = nextSig(items, i);
                int angle = name >= 0 ? nextSig(items, name) : -1;
                if (angle >= 0 && items.get(angle).text.equals("<")) {
                    markAngleBlock(items, angle);
                }
            }
        }
        Deque<BraceKind> braces = new ArrayDeque<>();
        int previous = -1;
        int beforePrevious = -1;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (!item.isToken()) {
                continue;
            }
            if (item.text.equals("{")) {
                BraceKind kind = braceKinds.getOrDefault(i, BraceKind.BLOCK);
                braces.push(kind);
            } else if (item.text.equals("}")) {
                if (!braces.isEmpty()) {
                    braces.pop();
                }
            } else if (item.text.equals(":")) {
                BraceKind top = braces.peek();
                boolean structField = (top == BraceKind.STRUCT_LITERAL
                        || top == BraceKind.STRUCT_PATTERN)
                        && previous >= 0 && items.get(previous).kind == Kind.WORD
                        && beforePrevious >= 0
                        && (items.get(beforePrevious).text.equals("{")
                                || items.get(beforePrevious).text.equals(","));
                if (!structField) {
                    int start = nextSig(items, i);
                    if (start >= 0) {
                        parseType(items, start);
                    }
                }
            } else if (item.text.equals("->") || item.text.equals("is")) {
                int start = nextSig(items, i);
                if (start >= 0) {
                    parseType(items, start);
                }
            }
            beforePrevious = previous;
            previous = i;
        }
    }

    private static final class Out {
        final StringBuilder buffer = new StringBuilder();
        final FormatConfig config;
        boolean atLineStart = true;
        boolean continuation;
        int blockIndent;
        int column;

        Out(FormatConfig config) {
            this.config = config;
        }

        boolean isEmpty() {
            return buffer.isEmpty();
        }

        boolean isAtLineStart() {
            return atLineStart;
        }

        void setBlockIndent(int level) {
            blockIndent = level;
        }

        void ensureIndent() {
            if (!atLineStart) {
                return;
            }
            int spaces = (blockIndent + (continuation ? 1 : 0)) * config.indentWidth();
            if (spaces > 0) {
                buffer.append(" ".repeat(spaces));
                column = spaces;
            } else {
                column = 0;
            }
            atLineStart = false;
        }

        void write(String text) {
            ensureIndent();
            buffer.append(text);
            column += text.length();
        }

        void raw(String text) {
            if (text.isEmpty()) {
                return;
            }
            buffer.append(text);
            int lastNewline = text.lastIndexOf('\n');
            if (lastNewline >= 0) {
                atLineStart = lastNewline == text.length() - 1;
                column = text.length() - lastNewline - 1;
                continuation = false;
            } else {
                column += text.length();
                atLineStart = false;
            }
        }

        void space() {
            if (!atLineStart && column > 0 && buffer.length() > 0) {
                char last = buffer.charAt(buffer.length() - 1);
                if (last != ' ' && last != '\t' && last != '\n') {
                    buffer.append(' ');
                    column++;
                }
            }
        }

        void trimTrailingHorizontal() {
            while (buffer.length() > 0) {
                char last = buffer.charAt(buffer.length() - 1);
                if (last == ' ' || last == '\t') {
                    buffer.deleteCharAt(buffer.length() - 1);
                } else {
                    break;
                }
            }
        }

        void hardNewline() {
            if (!atLineStart) {
                trimTrailingHorizontal();
                buffer.append(config.newline());
                atLineStart = true;
                column = 0;
            }
            continuation = false;
        }

        void blankNewline() {
            trimTrailingHorizontal();
            buffer.append(config.newline());
            atLineStart = true;
            column = 0;
            continuation = false;
        }

        void softNewline() {
            if (!atLineStart) {
                trimTrailingHorizontal();
                buffer.append(config.newline());
                atLineStart = true;
                column = 0;
            }
            continuation = true;
        }

        int projectedColumn(boolean spaceBefore, String text) {
            int current = atLineStart ? 0 : column + (spaceBefore ? 1 : 0);
            return current + text.length();
        }
    }

    private static final class State {
        final String source;
        final String sourceName;
        final List<Item> items;
        final Meta meta;
        final java.util.Map<Integer, BraceKind> braceKinds;
        final FormatConfig config;
        final Out out;
        final Deque<Context> contexts = new ArrayDeque<>();
        int previousSig = -1;
        int previousPreviousSig = -1;
        boolean previousPrefixUnary;
        boolean pendingHardNewline;
        boolean pendingAfterClose;
        boolean breakAllowed;
        int indentLevel;
        boolean disabled;
        int disabledRawStart;
        boolean lastWasLineComment;
        int currentIndex;

        State(String source, String sourceName, List<Item> items, Meta meta,
                java.util.Map<Integer, BraceKind> braceKinds, FormatConfig config) {
            this.source = source;
            this.sourceName = sourceName;
            this.items = items;
            this.meta = meta;
            this.braceKinds = braceKinds;
            this.config = config.copy();
            this.out = new Out(this.config);
        }

        String run() {
            int i = 0;
            while (i < items.size()) {
                if (disabled) {
                    Item item = items.get(i);
                    if (isOnDirective(item)) {
                        int end = endOfLineIncludingNewline(source, item.end);
                        out.raw(source.substring(disabledRawStart, end));
                        disabled = false;
                        pendingHardNewline = false;
                        pendingAfterClose = false;
                        lastWasLineComment = false;
                        i++;
                        continue;
                    }
                    if (item.isToken()) {
                        trackSkippedToken(item, i);
                    }
                    i++;
                    if (i == items.size()) {
                        out.raw(source.substring(disabledRawStart));
                    }
                    continue;
                }
                Item item = items.get(i);
                if (item.kind == Kind.SHEBANG) {
                    if (out.isEmpty()) {
                        out.raw(item.text);
                        out.hardNewline();
                    }
                    i++;
                    continue;
                }
                if (item.kind == Kind.LINE_COMMENT) {
                    Directive directive = parseDirective(item.text);
                    if (directive != null && directive.off()) {
                        writeLineComment(item);
                        disabled = true;
                        disabledRawStart = endOfLineIncludingNewline(source, item.end);
                        pendingHardNewline = false;
                        pendingAfterClose = false;
                        lastWasLineComment = true;
                        i++;
                        continue;
                    }
                    writeLineComment(item);
                    if (directive != null && !directive.values().isEmpty()) {
                        applyDirective(directive, item.line, item.col);
                    }
                    lastWasLineComment = true;
                    i++;
                    continue;
                }
                if (item.kind == Kind.BLOCK_COMMENT) {
                    writeBlockComment(item);
                    i++;
                    continue;
                }
                writeToken(item, i);
                lastWasLineComment = false;
                i++;
            }
            return finish();
        }

        private String finish() {
            String text = out.buffer.toString().replace("\r\n", "\n");
            String[] lines = text.split("\n", -1);
            StringBuilder normalized = new StringBuilder();
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i].stripTrailing();
                if (i > 0) {
                    normalized.append('\n');
                }
                normalized.append(line);
            }
            String result = normalized.toString().replaceAll("\\n+$", "");
            if (!result.isEmpty() && config.trailingNewline()) {
                result = result + "\n";
            }
            if (config.newline().equals("\r\n")) {
                result = result.replace("\n", "\r\n");
            }
            return result;
        }


        private void trackSkippedToken(Item token, int index) {
            if (token.text.equals("{")) {
                BraceKind kind = braceKinds.getOrDefault(index, BraceKind.BLOCK);
                ContextKind contextKind = contextKind(kind);
                boolean inline = kind == BraceKind.STRUCT_LITERAL
                        || kind == BraceKind.STRUCT_PATTERN;
                contexts.push(new Context(contextKind, !inline));
                if (!inline) {
                    indentLevel++;
                    out.setBlockIndent(indentLevel);
                }
            } else if (token.text.equals("}")) {
                if (!contexts.isEmpty()) {
                    Context context = contexts.pop();
                    if (context.multiline) {
                        indentLevel = Math.max(0, indentLevel - 1);
                        out.setBlockIndent(indentLevel);
                    }
                }
            } else if (token.text.equals("(")) {
                contexts.push(new Context(ContextKind.PAREN, false));
            } else if (token.text.equals(")") || token.text.equals("]")) {
                if (!contexts.isEmpty()) {
                    contexts.pop();
                }
            } else if (token.text.equals("[") ) {
                contexts.push(new Context(ContextKind.BRACKET, false));
            } else if (token.genericAngle && token.text.equals("<")) {
                contexts.push(new Context(ContextKind.ANGLE, false));
            } else if (token.genericAngle && token.text.equals(">")) {
                if (!contexts.isEmpty()) {
                    contexts.pop();
                }
            }
            previousPreviousSig = previousSig;
            previousSig = index;
        }

        private void applyPendingBefore(Item item, boolean allowTrailingComment) {
            if (pendingHardNewline) {
                if (allowTrailingComment && item.kind == Kind.LINE_COMMENT
                        && item.newlinesBefore == 0 && !out.isAtLineStart()) {
                    return;
                }
                out.hardNewline();
                pendingHardNewline = false;
            }
            if (pendingAfterClose) {
                if (allowTrailingComment && item.kind == Kind.LINE_COMMENT
                        && item.newlinesBefore == 0 && !out.isAtLineStart()) {
                    return;
                }
                if (item.isToken() && isContinuation(item)) {
                    pendingAfterClose = false;
                } else {
                    out.hardNewline();
                    pendingAfterClose = false;
                }
            }
        }

        private boolean isContinuation(Item item) {
            String text = item.text;
            if (text.equals("else") || text.equals(",") || text.equals(";")
                    || text.equals(")") || text.equals("]") || text.equals(".")
                    || text.equals("?") || text.equals("!")
                    || BINARY_OPERATORS.contains(text)) {
                return true;
            }
            return false;
        }

        private void applyBlankLines(Item item) {
            if (item.newlinesBefore < 2 || out.isEmpty()) {
                return;
            }
            if (item.isToken() && item.text.equals("}")) {
                return;
            }
            if (!out.isAtLineStart()) {
                out.hardNewline();
            }
            int blanks = Math.min(item.newlinesBefore - 1, config.maxBlankLines());
            for (int i = 0; i < blanks; i++) {
                out.blankNewline();
            }
        }

        private String writeLineComment(Item item) {
            Directive directive = parseDirective(item.text);
            boolean sameLine = item.newlinesBefore == 0 && !out.isAtLineStart();
            if (sameLine) {
                if (pendingHardNewline || pendingAfterClose) {
                    pendingHardNewline = false;
                    pendingAfterClose = false;
                }
                out.space();
                out.write(item.text);
            } else {
                applyPendingBefore(item, false);
                if (out.isAtLineStart()) {
                    applyBlankLines(item);
                } else {
                    out.hardNewline();
                    applyBlankLines(item);
                }
                out.write(item.text);
            }
            out.hardNewline();
            pendingHardNewline = false;
            pendingAfterClose = false;
            breakAllowed = false;
            return null;
        }

        private void writeBlockComment(Item item) {
            boolean sameLine = item.newlinesBefore == 0 && !out.isAtLineStart();
            if (sameLine) {
                if (pendingHardNewline || pendingAfterClose) {
                    pendingHardNewline = false;
                    pendingAfterClose = false;
                }
                out.space();
                out.raw(item.text);
            } else {
                applyPendingBefore(item, false);
                if (!out.isAtLineStart()) {
                    out.hardNewline();
                }
                applyBlankLines(item);
                out.ensureIndent();
                out.raw(item.text);
            }
            int next = item.end;
            while (next < source.length()
                    && (source.charAt(next) == ' ' || source.charAt(next) == '\t'
                            || source.charAt(next) == '\r')) {
                next++;
            }
            if (next >= source.length() || source.charAt(next) == '\n') {
                pendingHardNewline = true;
            }
            breakAllowed = false;
        }

        private void writeToken(Item item, int index) {
            currentIndex = index;
            String text = item.text;
            applyPendingBefore(item, false);
            boolean statementStart = meta.statementStarts.contains(item.posKey());
            boolean matchArmStart = meta.matchArmStarts.contains(item.posKey());
            if ((statementStart || matchArmStart) && !out.isAtLineStart()) {
                out.hardNewline();
                pendingHardNewline = false;
                pendingAfterClose = false;
            }
            if (!text.equals("}") && !text.equals(")")) {
                applyBlankLines(item);
            }

            if (text.equals("{")) {
                writeOpenBrace(item, index);
                return;
            }
            if (text.equals("}")) {
                writeCloseBrace(item);
                updatePrevious(item, index, false);
                return;
            }
            if (text.equals(";")) {
                writePlainNoSpace(item);
                pendingHardNewline = true;
                pendingAfterClose = false;
                breakAllowed = false;
                updatePrevious(item, index, false);
                return;
            }
            if (text.equals(",")) {
                writePlainNoSpace(item);
                Context top = contexts.peek();
                if (top != null && (top.kind == ContextKind.MATCH
                        || top.kind == ContextKind.DECL)) {
                    pendingHardNewline = true;
                    pendingAfterClose = false;
                    breakAllowed = false;
                } else {
                    breakAllowed = true;
                }
                updatePrevious(item, index, false);
                return;
            }
            if (text.equals("(") || text.equals("[")
                    || (item.genericAngle && text.equals("<"))) {
                boolean prefix = false;
                boolean space = needsSpace(item, prefix);
                writeSpaced(item, space);
                ContextKind kind = text.equals("(") ? ContextKind.PAREN
                        : text.equals("[") ? ContextKind.BRACKET : ContextKind.ANGLE;
                contexts.push(new Context(kind, false));
                breakAllowed = true;
                updatePrevious(item, index, false);
                return;
            }
            if (text.equals(")") || text.equals("]")
                    || (item.genericAngle && text.equals(">"))) {
                writePlainNoSpace(item);
                if (!contexts.isEmpty()) {
                    contexts.pop();
                }
                breakAllowed = false;
                updatePrevious(item, index, false);
                return;
            }
            if (text.equals(":")) {
                writePlainNoSpace(item);
                breakAllowed = false;
                updatePrevious(item, index, false);
                return;
            }
            boolean prefixUnary = isPrefixUnary(item);
            boolean space = needsSpace(item, prefixUnary);
            if (shouldSoftWrap(item)) {
                out.softNewline();
                space = false;
                pendingHardNewline = false;
                pendingAfterClose = false;
            }
            writeSpaced(item, space);
            breakAllowed = isBreakTrigger(item, prefixUnary);
            pendingHardNewline = false;
            if (!text.equals("}")) {
                pendingAfterClose = false;
            }
            updatePrevious(item, index, prefixUnary);
        }

        private void writeOpenBrace(Item item, int index) {
            boolean space = needsSpace(item, false);
            if (shouldSoftWrap(item)) {
                out.softNewline();
                space = false;
            }
            writeSpaced(item, space);
            BraceKind kind = braceKinds.getOrDefault(index, BraceKind.BLOCK);
            boolean inline = kind == BraceKind.STRUCT_LITERAL
                    || kind == BraceKind.STRUCT_PATTERN;
            boolean empty = isEmptyBrace(index);
            contexts.push(new Context(contextKind(kind), !inline && !empty));
            if (!inline && !empty) {
                indentLevel++;
                out.setBlockIndent(indentLevel);
                pendingHardNewline = true;
                pendingAfterClose = false;
                breakAllowed = false;
            } else if (inline && !empty) {
                breakAllowed = true;
                pendingHardNewline = false;
                pendingAfterClose = false;
            } else {
                pendingHardNewline = false;
                pendingAfterClose = false;
                breakAllowed = false;
            }
            updatePrevious(item, index, false);
        }

        private void writeCloseBrace(Item item) {
            Context context = contexts.peek();
            boolean multiline = context != null && context.multiline;
            if (multiline) {
                if (!contexts.isEmpty()) {
                    contexts.pop();
                }
                indentLevel = Math.max(0, indentLevel - 1);
                out.setBlockIndent(indentLevel);
                pendingHardNewline = false;
                if (!out.isAtLineStart()) {
                    out.hardNewline();
                }
                out.write("}");
                pendingAfterClose = true;
                pendingHardNewline = false;
            } else {
                boolean inline = context != null
                        && (context.kind == ContextKind.STRUCT_LITERAL
                                || context.kind == ContextKind.STRUCT_PATTERN);
                boolean space = inline && previousSig >= 0
                        && !items.get(previousSig).text.equals("{");
                if (space) {
                    out.space();
                }
                out.write("}");
                if (!contexts.isEmpty()) {
                    contexts.pop();
                }
                pendingHardNewline = false;
                pendingAfterClose = false;
            }
            breakAllowed = false;
        }

        private void writePlainNoSpace(Item item) {
            if (pendingHardNewline || pendingAfterClose) {
                applyPendingBefore(item, false);
            }
            out.write(item.text);
        }

        private void writeSpaced(Item item, boolean space) {
            if (space) {
                out.space();
            }
            out.write(item.text);
        }

        private boolean shouldSoftWrap(Item item) {
            if (!breakAllowed || out.isAtLineStart() || config.maxWidth() <= 0) {
                return false;
            }
            if (item.text.equals(")") || item.text.equals("]")
                    || item.text.equals("}") || item.text.equals(",")
                    || item.text.equals(";")) {
                return false;
            }
            boolean space = needsSpace(item, isPrefixUnary(item));
            int extra = 0;
            Context top = contexts.peek();
            boolean hardComma = top != null && (top.kind == ContextKind.MATCH
                    || top.kind == ContextKind.DECL);
            if (!hardComma) {
                for (int i = currentIndex + 1; i < items.size() && i <= currentIndex + 2; i++) {
                    Item next = items.get(i);
                    if (!next.isToken()) {
                        continue;
                    }
                    if (next.text.equals(",")) {
                        extra = 1;
                    }
                    break;
                }
            }
            return out.projectedColumn(space, item.text) + extra > config.maxWidth();
        }

        private boolean isEmptyBrace(int openIndex) {
            for (int i = openIndex + 1; i < items.size(); i++) {
                Item item = items.get(i);
                if (item.kind == Kind.LINE_COMMENT || item.kind == Kind.BLOCK_COMMENT) {
                    return false;
                }
                if (item.isToken()) {
                    return item.text.equals("}");
                }
            }
            return false;
        }

        private void updatePrevious(Item item, int index, boolean prefixUnary) {
            previousPreviousSig = previousSig;
            previousSig = index;
            previousPrefixUnary = prefixUnary;
        }

        private boolean isPrefixUnary(Item item) {
            String text = item.text;
            if (!text.equals("-") && !text.equals("!")) {
                return false;
            }
            if (previousSig < 0) {
                return true;
            }
            Item previous = items.get(previousSig);
            String prev = previous.text;
            if (prev.equals("!") || prev.equals("-")) {
                return true;
            }
            if (prev.equals("(") || prev.equals("[") || prev.equals("{")
                    || prev.equals(",") || prev.equals(":") || prev.equals(";")) {
                return true;
            }
            if (BINARY_OPERATORS.contains(prev) || PREFIX_KEYWORDS.contains(prev)) {
                return true;
            }
            return !previous.isWordLike() && !prev.equals(")")
                    && !prev.equals("]") && !prev.equals("}") && !prev.equals("?");
        }

        private boolean needsSpace(Item current, boolean currentPrefixUnary) {
            if (previousSig < 0 || out.isEmpty() && out.isAtLineStart()) {
                return false;
            }
            Item previous = items.get(previousSig);
            String prev = previous.text;
            String curr = current.text;

            if (prev.equals("(") || prev.equals("[") || prev.equals(".")) {
                return false;
            }
            if (previousPrefixUnary) {
                return false;
            }
            if (curr.equals(",") || curr.equals(";") || curr.equals(")")
                    || curr.equals("]") || curr.equals(".") || curr.equals("?")
                    || curr.equals(":") || (curr.equals("!") && !currentPrefixUnary)) {
                return false;
            }
            if (curr.equals("}")) {
                Context context = contexts.peek();
                if (context != null && (context.kind == ContextKind.STRUCT_LITERAL
                        || context.kind == ContextKind.STRUCT_PATTERN)
                        && !prev.equals("{")) {
                    return true;
                }
                return false;
            }
            if (curr.equals("{")) {
                return true;
            }
            if (prev.equals("{")) {
                Context context = contexts.peek();
                return context != null && (context.kind == ContextKind.STRUCT_LITERAL
                        || context.kind == ContextKind.STRUCT_PATTERN)
                        && !curr.equals("}");
            }
            if (curr.equals("(")) {
                if (prev.equals("fn") || (previous.genericAngle && prev.equals(">"))) {
                    return false;
                }
                if (prev.equals("if") || prev.equals("while") || prev.equals("match")
                        || prev.equals("return") || prev.equals("is")
                        || prev.equals("in") || prev.equals("else")
                        || prev.equals("for") || prev.equals("try")
                        || prev.equals("ref")) {
                    return true;
                }
                if (BINARY_OPERATORS.contains(prev) || prev.equals(",")
                        || prev.equals(":") || prev.equals(";")) {
                    return true;
                }
                if (previous.isWordLike() || prev.equals(")") || prev.equals("]")
                        || prev.equals("}") || prev.equals("?") || prev.equals("!")) {
                    return false;
                }
                return false;
            }
            if (curr.equals("[")) {
                if (BINARY_OPERATORS.contains(prev) || prev.equals(",")
                        || prev.equals(":") || prev.equals(";")) {
                    return true;
                }
                if (previous.isWordLike()) {
                    return previous.kind == Kind.WORD
                            && !prev.equals("return") && !prev.equals("in")
                            && !prev.equals("is") && !prev.equals("if")
                            && !prev.equals("while") && !prev.equals("match")
                            && !prev.equals("else") && !prev.equals("try")
                            && !prev.equals("ref");
                }
                return prev.equals(")") || prev.equals("]") || prev.equals("}")
                        ? false : false;
            }
            if (prev.equals(",") || prev.equals(":") || prev.equals(";")) {
                return true;
            }
            if (currentGenericAngle(current)) {
                return false;
            }
            if (previous.genericAngle) {
                if (curr.equals(")" ) || curr.equals("]") || curr.equals(",")) {
                    return false;
                }
                if (BINARY_OPERATORS.contains(prev) || prev.equals("<")
                        || prev.equals(">")) {
                    if (prev.equals(">")) {
                        return BINARY_OPERATORS.contains(curr) || curr.equals("{");
                    }
                    return false;
                }
            }
            if (currentPrefixUnary) {
                return true;
            }
            if (prev.equals("!") && !previousPrefixUnary) {
                return BINARY_OPERATORS.contains(curr) || curr.equals("{");
            }
            if (prev.equals("?")) {
                return BINARY_OPERATORS.contains(curr) || curr.equals("{");
            }
            if (isBinaryToken(previous, false) || isBinaryToken(current, currentPrefixUnary)) {
                if (previous.genericAngle || current.genericAngle) {
                    return false;
                }
                return true;
            }
            if (previous.isWordLike() && current.isWordLike()) {
                return true;
            }
            if ((prev.equals(")") || prev.equals("]") || prev.equals("}")
                    || prev.equals("?") || prev.equals("!"))
                    && current.isWordLike()) {
                return true;
            }
            if (current.isWordLike() && (previous.isWordLike()
                    || prev.equals(")") || prev.equals("]") || prev.equals("}")
                    || prev.equals("?"))) {
                return true;
            }
            return false;
        }

        private boolean currentGenericAngle(Item item) {
            return item.genericAngle && (item.text.equals("<") || item.text.equals(">"));
        }

        private boolean isBinaryToken(Item item, boolean prefixUnary) {
            if (!item.isToken()) {
                return false;
            }
            if (item.genericAngle && (item.text.equals("<") || item.text.equals(">"))) {
                return false;
            }
            if (item.text.equals("!")) {
                return false;
            }
            if (item.text.equals("-")) {
                return !prefixUnary;
            }
            return BINARY_OPERATORS.contains(item.text);
        }

        private boolean isBreakTrigger(Item item, boolean prefixUnary) {
            if (item.isWordLike()) {
                return BINARY_OPERATORS.contains(item.text);
            }
            return isBinaryToken(item, prefixUnary);
        }

        private ContextKind contextKind(BraceKind kind) {
            return switch (kind) {
                case BLOCK -> ContextKind.BLOCK;
                case MATCH -> ContextKind.MATCH;
                case DECL -> ContextKind.DECL;
                case STRUCT_LITERAL -> ContextKind.STRUCT_LITERAL;
                case STRUCT_PATTERN -> ContextKind.STRUCT_PATTERN;
            };
        }

        private Directive parseDirective(String comment) {
            Matcher matcher = DIRECTIVE.matcher(comment);
            if (!matcher.matches()) {
                return null;
            }
            String body = matcher.group(1).trim();
            if (body.isEmpty()) {
                throw new IllegalArgumentException(sourceName + ": empty jahfmt directive");
            }
            String lower = body.toLowerCase(Locale.ROOT);
            if (lower.equals("off")) {
                return new Directive(true, java.util.Map.of());
            }
            if (lower.equals("on")) {
                return new Directive(false, java.util.Map.of());
            }
            String normalized = body.replace('=', ' ').replace(':', ' ')
                    .replace(',', ' ').trim();
            String[] parts = normalized.split("\\s+");
            if (parts.length % 2 != 0) {
                throw new IllegalArgumentException(
                        "jahfmt directive wants key=value pairs: " + body);
            }
            java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
            for (int i = 0; i < parts.length; i += 2) {
                values.put(parts[i], parts[i + 1]);
            }
            return new Directive(false, values);
        }

        private void applyDirective(Directive directive, int line, int col) {
            for (var entry : directive.values.entrySet()) {
                try {
                    config.set(entry.getKey(), entry.getValue());
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException(
                            sourceName + ":" + line + ":" + col + ": " + e.getMessage(), e);
                }
            }
        }
    }

    private record Directive(boolean off, java.util.Map<String, String> values) {
    }

    private static boolean isOnDirective(Item item) {
        if (item.kind != Kind.LINE_COMMENT) {
            return false;
        }
        Matcher matcher = DIRECTIVE.matcher(item.text);
        return matcher.matches()
                && matcher.group(1).trim().equalsIgnoreCase("on");
    }

    private static int endOfLineIncludingNewline(String source, int offset) {
        int i = offset;
        while (i < source.length() && source.charAt(i) != '\n') {
            i++;
        }
        if (i < source.length()) {
            i++;
        }
        return i;
    }
}
