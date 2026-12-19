package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

class ErrorFlowTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void tryPropagatesErrAndInfersUnionReturn() {
        String code = """
                fn parse(n: Int) -> Int | Err<Text> {
                    if n < 0 { 0 - 1 } else if n == 0 { 0 - 2 } else { n }
                }
                fn checked(n: Int) -> Int | Err<Text> {
                    if n < 0 { Err("neg") } else if n == 0 { Err("zero") } else { n }
                }
                fn addOne(n: Int) {
                    let v = try checked(n);
                    v + 1
                }
                fn strictAddOne(n: Int) -> Int | Err<Text> {
                    let v = try checked(n);
                    v + 1
                }
                fn widen(s: Text) -> Int | Err<Text | Int> {
                    let n = try parse(if s == "bad" { -1 } else { 5 });
                    if n < 0 { Err(404) } else { n }
                }
                print(strictAddOne(4));
                print(strictAddOne(8));
                match addOne(3) {
                    Err(reason) => print("err " + reason),
                    value => print(value),
                }
                match addOne(0) {
                    Err(reason) => print("err " + reason),
                    value => print(value),
                }
                match widen("bad") {
                    Err(code) => print(code),
                    value => print(value),
                }
                print(widen("ok")!);
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                5
                9
                4
                err zero
                404
                5""", RastaTestSupport.output(code));
    }

    @Test
    void tryRejectsMissingErrorsAndBadReturnTypes() {
        RastaSyntaxException noErr = error("""
                fn plain(x: Int) { try x }
                """);
        assertTrue(noErr.getMessage().contains(
                "try needs an expression with an Err alternative, got Int"),
                noErr.getMessage());

        RastaSyntaxException outside = error("""
                try Err("x")
                """);
        assertTrue(outside.getMessage().contains("try outside fn"), outside.getMessage());

        RastaSyntaxException narrowReturn = error("""
                fn checked(n: Int) -> Int | Err<Text> {
                    if n < 0 { Err("neg") } else { n }
                }
                fn bad(n: Int) -> Int {
                    let v = try checked(n);
                    v + 1
                }
                """);
        assertTrue(narrowReturn.getMessage().contains(
                "try in fn bad: expected Int, got Err<Text>"),
                narrowReturn.getMessage());

        RastaSyntaxException missingPropagated = error("""
                fn checked() -> Int | Err<Text> { Err("x") }
                fn bad() -> Int | Err<RuntimeException> {
                    let v = try checked();
                    v
                }
                """);
        assertTrue(missingPropagated.getMessage().contains("expected Int | Err<RuntimeException>"),
                missingPropagated.getMessage());
    }

    @Test
    void staticForeignCallsCarryCheckedAndQuestionErrorUnions() {
        RastaSyntaxException questionType = error("""
                let x: Int = javaClass("java.lang.Integer").parseInt("nope")?;
                """);
        assertTrue(questionType.getMessage().contains(
                "expected Int, got Err<RuntimeException>"),
                questionType.getMessage());

        RastaSyntaxException checkedType = error("""
                let x: Int = javaClass("java.lang.Class").forName("x");
                """);
        assertTrue(checkedType.getMessage().startsWith("t.rasta:1:"),
                checkedType.getMessage());
        assertTrue(checkedType.getMessage().contains("java.lang.Class"),
                checkedType.getMessage());

        RastaSyntaxException noMatch = error("""
                javaClass("java.lang.Integer").parseInt();
                """);
        assertTrue(noMatch.getMessage().contains(
                "java: no matching method java.lang.Integer.parseInt with 0 args"),
                noMatch.getMessage());

        RastaSyntaxException badArg = error("""
                javaClass("java.lang.Integer").parseInt(true);
                """);
        assertTrue(badArg.getMessage().contains(
                "java: no matching method java.lang.Integer.parseInt with 1 args"),
                badArg.getMessage());

        RastaSyntaxException missingChecked = error("""
                fn bad() -> Int | Err<RuntimeException> {
                    let cls = try javaClass("java.lang.Class").forName("x");
                    1
                }
                """);
        assertTrue(missingChecked.getMessage().contains("ClassNotFoundException"),
                missingChecked.getMessage());

        String code = """
                let missing = javaClass("java.lang.Class").forName("no.such.Class");
                match missing {
                    Err(e) => print("checked " + e.getMessage()),
                    ok => print(ok),
                }
                let parsed = javaClass("java.lang.Integer").parseInt("nope")?;
                match parsed {
                    Err(e) => print("runtime " + e.getMessage()),
                    ok => print(ok),
                }
                let good = javaClass("java.lang.Integer").parseInt("42")!;
                print(good + 1);
                print(javaClass("java.lang.Math").max(7, 9));
                print(javaClass("java.lang.Integer").MAX_VALUE);
                """;
        assertDoesNotThrow(() -> check(code));
        assertTrue(RastaTestSupport.output(code).startsWith("""
                checked no.such.Class
                runtime For input string: "nope"
                43
                9
                """), RastaTestSupport.output(code));
    }

    @Test
    void questionAndBangComposeWithCheckedAndRuntimeErrors() {
        String code = """
                fn parseGood(s: Text) -> Int | Err<RuntimeException> {
                    let n = try (javaClass("java.lang.Integer").parseInt(s)?);
                    n + 1
                }
                fn load(s: Text) -> Text | Err<ClassNotFoundException> {
                    match javaClass("java.lang.Class").forName(s) {
                        Err(e) => Err(e),
                        ok => "loaded",
                    }
                }
                match parseGood("41") {
                    Err(e) => print("bad"),
                    value => print(value),
                }
                match parseGood("nope") {
                    Err(e) => print("caught"),
                    value => print(value),
                }
                match load("no.such.Class") {
                    Err(e) => print(e.getMessage()),
                    value => print(value),
                }
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("42\ncaught\nno.such.Class", RastaTestSupport.output(code));

        PolyglotException runtimePanic = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("javaClass(\"java.lang.Integer\").parseInt(\"nope\")!"));
        assertTrue(runtimePanic.getMessage().contains("NumberFormatException"),
                runtimePanic.getMessage());
    }

    @Test
    void errPatternsAreExhaustiveAndNarrowPayloads() {
        assertDoesNotThrow(() -> check("""
                fn a(r: Bool | Err<Text>) -> Int {
                    match r {
                        Err(e) => 0,
                        true => 1,
                        false => 2,
                    }
                }
                fn b(r: Err<Int | Text>) -> Text {
                    match r {
                        Err(e) => if e is Int { "int" } else { "text" },
                    }
                }
                """));
        String out = RastaTestSupport.output("""
                fn b(r: Err<Int | Text>) -> Text {
                    match r {
                        Err(e) => if e is Int { "int" } else { "text" },
                    }
                }
                print(b(Err(7)));
                print(b(Err("x")));
                """);
        assertEquals("int\ntext", out);

        RastaSyntaxException missingSuccess = error("""
                fn f(r: Bool | Err<Text>) -> Int {
                    match r {
                        Err(e) => 0,
                        true => 1,
                    }
                }
                """);
        assertTrue(missingSuccess.getMessage().contains("non-exhaustive match: missing false"),
                missingSuccess.getMessage());

        RastaSyntaxException missingErr = error("""
                fn f(r: Bool | Err<Text>) -> Int {
                    match r {
                        true => 1,
                        false => 0,
                    }
                }
                """);
        assertTrue(missingErr.getMessage().contains("non-exhaustive match: missing Err("),
                missingErr.getMessage());

        RastaSyntaxException unreachable = error("""
                fn f(r: Err<Text>) -> Int {
                    match r {
                        Err(e) => 0,
                        Err(other) => 1,
                    }
                }
                """);
        assertTrue(unreachable.getMessage().contains("unreachable match arm"),
                unreachable.getMessage());
    }
}
