package rasta.lsp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Token;
import rasta.lang.parser.Token.Type;

/** Completion and hover tables. Small, blunt, useful. */
final class RastaLspFeatures {

    static final List<String> KEYWORDS = List.of(
            "fn", "let", "mut", "if", "else", "while", "true", "false",
            "dread", "spawn", "return", "enum", "struct", "union", "match", "is",
            "try", "trait", "interface", "give", "ref");

    static final List<String> BUILTINS = List.of("print", "len", "ord", "succ", "pred", "panic", "Err", "discriminant", "reflect", "channel", "atomic", "javaClass", "rustLibrary");

    private static final Map<String, String> HOVER = new LinkedHashMap<>();

    static {
        HOVER.put("fn", "**fn** — function. Named `fn name(a, b) { ... }` or lambda `fn(x) { ... }`. Last expression is the value.");
        HOVER.put("let", "**let** — immutable binding. `let x = 1;` Shadowing allowed.");
        HOVER.put("mut", "**mut** — mutable binding. `mut x = 1;` Reassign with `x = 2;`.");
        HOVER.put("if", "**if** — expression. Condition must be `Bool`. Missing `else` gives `()`.");
        HOVER.put("else", "**else** — branch for `if`. Supports `else if` chains.");
        HOVER.put("true", "**true** — `Bool` literal.");
        HOVER.put("false", "**false** — `Bool` literal.");
        HOVER.put("while", "**while** — loop while condition is `Bool` true. `while cond { ... }` result is `()`.");
        HOVER.put("dread", "**dread** — structured concurrency scope. Holds `spawn { ... }` blocks only. Joins all before leaving.");
        HOVER.put("spawn", "**spawn** — one child task inside `dread { ... }`.");
        HOVER.put("return", "**return** — early return from a `fn`. `return expr;` or `return;` for `()`.");
        HOVER.put("enum", "**enum** — closed ordered first-class enum. `enum Tide { Low, Slack, High }`. Variants are values; use `ord`, `succ`, `pred`.");
        HOVER.put("struct", "**struct** — nominal closed struct. `struct Point { x: Int, y: Int }`. Construct with `Point { x: 1, y: 2 }`.");
        HOVER.put("union", "**union** — nominal tagged union with payload variants. `union Shape { Point, Circle(Float) }`. Construct with `Shape.Point` or `Shape.Circle(1.5)`; companion tag enum is `Shape.Tag`.");
        HOVER.put("discriminant", "**discriminant(u)** — bridge from union to enum: returns the active variant as the union's companion tag enum `Name.Tag`.");
        HOVER.put("print", "**print(x)** — write rendered `x` + newline, returns `()`.");
        HOVER.put("len", "**len(x)** — `Int` length of `Text` or `Tuple`.");
        HOVER.put("ord", "**ord(e)** — `Int` ordinal of an enum value.");
        HOVER.put("succ", "**succ(e)** — next enum variant; panics past the last.");
        HOVER.put("pred", "**pred(e)** — previous enum variant; panics before the first.");
        HOVER.put("match", "**match** — pattern matching expression. `match value { pattern => result, _ => fallback }`. Patterns: literals, `_`, lowercase bindings, `Enum.Variant`, `Union.Variant(payloads)`, `Err(p)`, tuples, `Struct { fields }`; optional `if` guard.");
        HOVER.put("is", "**is** — runtime type test and static narrowing guard. `if x is Int { ... } else { ... }`. Works with `()`, `Err`, tuples, enums, structs, declared unions, anonymous unions, and function types.");
        HOVER.put("try", "**try** — propagate an `Err` value by returning it from the enclosing fn, or unwrap the success value. `let v = try fallible();`.");
        HOVER.put("ref", "**ref** — explicit mutable reference cell. `ref expr` creates `ref T`; read/write with `.get()` and `.set(value)`. Cells are invariant, identity-compared, and shared across closures and dread snapshots.");
        HOVER.put("panic", "**panic(msg)** — unwind to the current thread/dread default panic handler. Not a value.");
        HOVER.put("Err", "**Err(value)** — error value wrapper. Unions carry success or `Err<E>`; payload is `.value`.");
        HOVER.put("reflect", "**reflect(value)** — runtime reflection record. Also callable postfix: `value.reflect()`. Fields: `kind`, `name`, `arity`, `field_count`, `field_names`, `field_types`, `variant_count`, `variant_names`, `variant_arities`, `variant_types`.");
        HOVER.put("channel", "**channel()** — native unbounded blocking mailbox. Methods: `put`/`send`, `take`/`recv`.");
        HOVER.put("atomic", "**atomic(initial)** — native shared integer counter. Methods: `get`, `incrementAndGet`, `addAndGet`.");
        HOVER.put("javaClass", "**javaClass(name)** — Java FFI class handle. `.new(args)` constructs; static methods and fields work on the handle; instances use postfix method calls. Checked exceptions become `Err`, RuntimeExceptions panic unless the call ends with `?`.");
        HOVER.put("rustLibrary", "**rustLibrary** — loads a Rust cdylib through the stable Rust FFI ABI v1. `rustLibrary(path)` resolves a library file or crate directory with `target/release`. Calls return values or `Err(payload)`; Rust panics become `Panic`; returned handles use `.release()`.");
    }

    private RastaLspFeatures() {
    }

    static JsonObject completions(String text, int line, int character) {
        String prefix = prefixAt(text, line, character);
        Map<String, JsonObject> items = new LinkedHashMap<>();
        for (String keyword : KEYWORDS) {
            addItem(items, keyword, 14, "keyword", prefix);
        }
        for (String builtin : BUILTINS) {
            addItem(items, builtin, 3, "builtin", prefix);
        }
        for (String ident : identifiers(text)) {
            addItem(items, ident, 6, "identifier", prefix);
        }
        JsonArray array = new JsonArray();
        for (JsonObject item : items.values()) {
            array.add(item);
        }
        JsonObject result = new JsonObject();
        result.addProperty("isIncomplete", false);
        result.add("items", array);
        return result;
    }

    private static void addItem(Map<String, JsonObject> items, String label, int kind,
            String detail, String prefix) {
        if (items.containsKey(label)) {
            return;
        }
        if (!prefix.isEmpty() && !label.startsWith(prefix)) {
            return;
        }
        JsonObject item = new JsonObject();
        item.addProperty("label", label);
        item.addProperty("kind", kind);
        item.addProperty("detail", detail);
        item.addProperty("insertText", label);
        items.put(label, item);
    }

    private static List<String> identifiers(String text) {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        try {
            for (Token token : new Lexer(text, "<lsp>").tokenize()) {
                if (token.type == Type.IDENT) {
                    names.add(token.lexeme);
                }
            }
        } catch (RuntimeException ignored) {
            // Bad source while typing: still offer keywords and builtins.
        }
        return List.copyOf(names);
    }

    static JsonObject hover(String text, int line, int character) {
        String lineText = lineAt(text, line);
        if (lineText == null || lineText.isEmpty()) {
            return null;
        }
        int idx = Math.min(Math.max(character, 0), lineText.length());
        if (idx == lineText.length() || !isIdentPart(lineText.charAt(idx))) {
            if (idx > 0 && isIdentPart(lineText.charAt(idx - 1))) {
                idx--;
            } else {
                return null;
            }
        }
        int start = idx;
        while (start > 0 && isIdentPart(lineText.charAt(start - 1))) {
            start--;
        }
        int end = idx;
        while (end < lineText.length() && isIdentPart(lineText.charAt(end))) {
            end++;
        }
        String word = lineText.substring(start, end);
        String doc = HOVER.get(word);
        if (doc == null) {
            return null;
        }
        JsonObject range = range(line, start, end);
        JsonObject contents = new JsonObject();
        contents.addProperty("kind", "markdown");
        contents.addProperty("value", doc);
        JsonObject result = new JsonObject();
        result.add("contents", contents);
        result.add("range", range);
        return result;
    }

    private static String prefixAt(String text, int line, int character) {
        String lineText = lineAt(text, line);
        if (lineText == null) {
            return "";
        }
        int end = Math.min(Math.max(character, 0), lineText.length());
        int start = end;
        while (start > 0 && isIdentPart(lineText.charAt(start - 1))) {
            start--;
        }
        return lineText.substring(start, end);
    }

    private static String lineAt(String text, int line) {
        if (line < 0) {
            return null;
        }
        int current = 0;
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i == text.length() || text.charAt(i) == '\n') {
                if (current == line) {
                    int end = i;
                    if (end > start && text.charAt(end - 1) == '\r') {
                        end--;
                    }
                    return text.substring(start, end);
                }
                current++;
                start = i + 1;
            }
        }
        return null;
    }

    static JsonObject range(int line, int start, int end) {
        JsonObject range = new JsonObject();
        JsonObject from = new JsonObject();
        from.addProperty("line", line);
        from.addProperty("character", start);
        JsonObject to = new JsonObject();
        to.addProperty("line", line);
        to.addProperty("character", end);
        range.add("start", from);
        range.add("end", to);
        return range;
    }

    private static boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }
}
