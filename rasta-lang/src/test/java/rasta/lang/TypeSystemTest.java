package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

class TypeSystemTest {

    @Test
    void annotationsInferenceAndPolymorphism() {
        assertEquals(42L, RastaTestSupport.evalLong("""
                fn apply(f: Int -> Int, x: Int) -> Int { f(x) }
                let bump = fn(n) { n + 1 };
                apply(bump, 41)
                """));
        assertEquals(3L, RastaTestSupport.evalLong("""
                fn id(x) { x }
                let a = id(1);
                let b = id("love");
                a + 2
                """));
        assertEquals(3.5, RastaTestSupport.eval("""
                fn add(a, b) { a + b }
                add(1, 2.5)
                """, v -> v.asDouble()), 0.0001);
        assertEquals(5L, RastaTestSupport.evalLong("""
                fn fibPair(n) {
                    if n == 0 { (0, 1) }
                    else {
                        let p = fibPair(n - 1);
                        (p.1, p.0 + p.1)
                    }
                }
                let p = fibPair(4);
                p.1
                """));
        assertEquals(14L, RastaTestSupport.evalLong("""
                fn pick(c: Bool) {
                    if c { return 1; }
                    "text"
                }
                let label: Int | Text = pick(false);
                if label is Text { 14 } else { label }
                """));
    }

    @Test
    void unionsIsNarrowingAndRuntimeTagTests() {
        String out = RastaTestSupport.output("""
                fn label(x: Int | Text) -> Text {
                    if x is Int { "int " + x } else { "text " + x }
                }
                fn optional(x: Int | ()) -> Text {
                    if x is () { "none" } else { "some " + x }
                }
                fn reason(r: Int | Err<Text>) -> Text {
                    if r is Err { "err:" + r.value } else { "int:" + r }
                }
                print(label(7));
                print(label("irie"));
                print(optional(()));
                print(optional(4));
                print(reason(Err("no")));
                print(reason(7));
                print(3 is Int | Text);
                print(() is ());
                print(Err("x") is Err<Text>);
                """);
        assertEquals("""
                int 7
                text irie
                none
                some 4
                err:no
                int:7
                true
                true
                true""", out);
    }

    @Test
    void matchNarrowsAndChecksPatternTypes() {
        assertEquals(42L, RastaTestSupport.evalLong("""
                fn unwrap(r: Int | Err<Text>) -> Int {
                    match r {
                        Err(e) => 0,
                        n => n + 1,
                    }
                }
                unwrap(41)
                """));
        assertEquals("positive", RastaTestSupport.output("""
                fn f(x: Int | Text) -> Text {
                    if x is Int && x > 0 { "positive " }
                    else if x is Int { "other int" }
                    else { "text " + x }
                }
                print(f(5));
                """).trim());
    }

    @Test
    void mutableNarrowingWidensAfterAssignment() {
        assertEquals(3L, RastaTestSupport.evalLong("""
                fn go() -> Int {
                    mut x: Int | Text = 1;
                    if x is Int {
                        let before = x + 1;
                        return before + 1;
                    } else { 0 }
                }
                go()
                """));
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("""
                        fn go() -> Int {
                            mut x: Int | Text = 1;
                            if x is Int {
                                x = 2;
                                x + 1
                            } else { 0 }
                        }
                        go()
                        """));
        assertTrue(e.getMessage().contains("want numbers, got Int | Text"), e.getMessage());
    }

    @Test
    void staticErrorsShowLocationExpectedAndGotAndHints() {
        RastaSyntaxException annotation = error("""
                fn add(x: Int) -> Int { x + 1 }
                add("no")
                """);
        assertTrue(annotation.getMessage().startsWith("t.rasta:2:5:"), annotation.getMessage());
        assertTrue(annotation.getMessage().contains("argument 1 of add: expected Int, got Text"),
                annotation.getMessage());

        RastaSyntaxException returnMismatch = error("""
                fn bad(x: Int) -> Text { x + 1 }
                """);
        assertTrue(returnMismatch.getMessage().contains("expected Text, got Int"),
                returnMismatch.getMessage());

        RastaSyntaxException unknownType = error("""
                let x: Nope = 1;
                """);
        assertTrue(unknownType.getMessage().contains("unknown type: Nope"),
                unknownType.getMessage());

        RastaSyntaxException unbound = error("nope");
        assertTrue(unbound.getMessage().contains("unbound: nope"),
                unbound.getMessage());
        assertTrue(unbound.getMessage().contains("declare it before use"),
                unbound.getMessage());

        RastaSyntaxException immutable = error("let x = 1; x = 2;");
        assertTrue(immutable.getMessage().contains("x is immutable"),
                immutable.getMessage());

        RastaSyntaxException arity = error("fn f(a) { a } f(1, 2)");
        assertTrue(arity.getMessage().contains("f wants 1 args, got 2"),
                arity.getMessage());

        RastaSyntaxException operator = error("1 + true");
        assertTrue(operator.getMessage().contains("want numbers"),
                operator.getMessage());

        RastaSyntaxException occurs = error("fn bad(x) { x(x) }");
        assertTrue(occurs.getMessage().contains("infinite type"),
                occurs.getMessage());

        RastaSyntaxException patternArity = error("""
                union Shape { Point, Circle(Float) }
                match Shape.Circle(1.0) { Shape.Circle(a, b) => 1, _ => 2 }
                """);
        assertTrue(patternArity.getMessage().contains("wants 1 payloads"),
                patternArity.getMessage());

        RastaSyntaxException duplicate = error("""
                match (1, 2) { (x, x) => 0, _ => 1 }
                """);
        assertTrue(duplicate.getMessage().contains("duplicate binding"),
                duplicate.getMessage());

        RastaSyntaxException unionBad = error("""
                fn f(x: Int | Text) -> Int { x + 1 }
                """);
        assertTrue(unionBad.getMessage().contains("Int | Text"),
                unionBad.getMessage());

        RastaSyntaxException badField = error("""
                struct Point { x: Int, y: Int }
                let p = Point { x: 1, y: 2 };
                p.z
                """);
        assertTrue(badField.getMessage().contains("no field .z"), badField.getMessage());
    }

    @Test
    void typedBindingsAndStructsAndRecursiveUnions() {
        assertEquals(4L, RastaTestSupport.evalLong("""
                struct Point { x: Int, y: Int }
                fn shift(p: Point, dx: Int) -> Point {
                    Point { x: p.x + dx, y: p.y }
                }
                let p: Point = shift(Point { x: 1, y: 2 }, 3);
                p.x
                """));
        assertEquals(-5L, RastaTestSupport.evalLong("""
                union Expr { Lit(Int), Neg(Expr) }
                fn eval(e: Expr) -> Int {
                    match e {
                        Expr.Lit(n) => n,
                        Expr.Neg(inner) => 0 - eval(inner),
                    }
                }
                eval(Expr.Neg(Expr.Lit(5)))
                """));
        assertEquals("love", RastaTestSupport.evalText("""
                let xs: (Int, Text) = (1, "love");
                xs.1
                """));
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("""
                        union Shape { Circle(Float) }
                        Shape.Circle("no");
                        """));
        assertTrue(e.getMessage().contains("expected Float, got Text"), e.getMessage());
    }

    private RastaSyntaxException error(String code) {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class, () -> {
            var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                    .parseProgram();
            TypeChecker.check(program, "t.rasta");
        });
        return e;
    }
}
