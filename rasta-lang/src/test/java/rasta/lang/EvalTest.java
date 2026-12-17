package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class EvalTest {

    @Test
    void arithmeticAndPrecedence() {
        assertEquals(14L, RastaTestSupport.evalLong("2 + 3 * 4"));
        assertEquals(21L, RastaTestSupport.evalLong("(2 + 5) * 3"));
        assertEquals(5L, RastaTestSupport.evalLong("10 / 2"));
        assertEquals(1L, RastaTestSupport.evalLong("10 % 3"));
        assertEquals(-7L, RastaTestSupport.evalLong("-(3 + 4)"));
        assertEquals(3.5, RastaTestSupport.eval("1.5 + 2", v -> v.asDouble()), 0.0001);
    }

    @Test
    void stringsBooleansAndComparisons() {
        assertEquals("one love", RastaTestSupport.evalText("\"one\" + \" \" + \"love\""));
        assertTrue(RastaTestSupport.evalBool("3 < 4 && 4 <= 4 && 5 != 4"));
        assertFalse(RastaTestSupport.evalBool("false || (2 > 3)"));
        assertEquals("x=10", RastaTestSupport.output("print(\"x=\" + 10);"));
        assertEquals(4L, RastaTestSupport.evalLong("len(\"love\")"));
    }

    @Test
    void fiFixedVaryMovesAndShadowing() {
        assertEquals(3L, RastaTestSupport.evalLong("""
                mut x = 1;
                x = x + 2;
                x
                """));
        assertEquals(2L, RastaTestSupport.evalLong("""
                let x = 1;
                let x = x + 1;
                x
                """));
    }

    @Test
    void assignToImmutablePanics() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("let x = 1; x = 2; x"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("x is immutable"), e.getMessage());
    }

    @Test
    void recursionAndClosuresAndLambdas() {
        assertEquals(120L, RastaTestSupport.evalLong("""
                fn fact(n) { if n == 0 { 1 } else { n * fact(n - 1) } }
                fact(5)
                """));
        assertEquals(7L, RastaTestSupport.evalLong("""
                fn makeAdder(a) { fn(b) { a + b } }
                let add3 = makeAdder(3);
                add3(4)
                """));
        assertEquals(81L, RastaTestSupport.evalLong("""
                let sq = fn(x) { x * x };
                sq(9)
                """));
        assertEquals(2L, RastaTestSupport.evalLong("""
                mut c = 0;
                fn bump() { c = c + 1; }
                bump();
                bump();
                c
                """));
        assertEquals(4L, RastaTestSupport.evalLong("""
                let make = fn(a) { fn(b) { fn(c) { a + b + c } } };
                make(1)(1)(2)
                """));
    }

    @Test
    void whileLoopsAndMutableState() {
        assertEquals(10L, RastaTestSupport.evalLong("""
                mut i = 0;
                mut sum = 0;
                while i < 5 {
                    sum = sum + i;
                    i = i + 1;
                }
                sum
                """));
        assertEquals(3L, RastaTestSupport.evalLong("""
                fn count() {
                    mut n = 0;
                    while true {
                        n = n + 1;
                        if n == 3 { return n; }
                    }
                    n
                }
                count()
                """));
    }

    @Test
    void nestedMutableCaptureIsShared() {
        assertEquals(2L, RastaTestSupport.evalLong("""
                fn make() {
                    mut c = 0;
                    let bump = fn() { c = c + 1; c };
                    bump();
                    bump();
                    c
                }
                make()
                """));
    }

    @Test
    void earlyReturnAndIfExpression() {
        assertEquals(7L, RastaTestSupport.evalLong("""
                fn abs(x) { if x < 0 { return 0 - x; } x; }
                abs(-7)
                """));
        assertEquals("big", RastaTestSupport.evalText("""
                let n = 9;
                if n > 5 { "big" } else { "small" }
                """));
    }

    @Test
    void wrongArityPanics() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("fn f(a) { a } f(1, 2)"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("wants 1 args, got 2"), e.getMessage());
    }

    @Test
    void clashWithTextPlusBoolPanics() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("1 + true"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("want numbers"), e.getMessage());
    }

    @Test
    void unboundNamePanics() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("nope"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("unbound: nope"), e.getMessage());
    }

    @Test
    void topLevelUnitIsFine() {
        assertEquals("", RastaTestSupport.output("();"));
    }
}
