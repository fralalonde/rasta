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
                vary x = 1;
                x = x + 2;
                x
                """));
        assertEquals(2L, RastaTestSupport.evalLong("""
                fix x = 1;
                fix x = x + 1;
                x
                """));
    }

    @Test
    void assignToFiBleedsClot() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("fix x = 1; x = 2; x"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("x is fix"), e.getMessage());
    }

    @Test
    void recursionAndClosuresAndLambdas() {
        assertEquals(120L, RastaTestSupport.evalLong("""
                wuk fact(n) { if n == 0 { 1 } else { n * fact(n - 1) } }
                fact(5)
                """));
        assertEquals(7L, RastaTestSupport.evalLong("""
                wuk makeAdder(a) { wuk(b) { a + b } }
                fix add3 = makeAdder(3);
                add3(4)
                """));
        assertEquals(81L, RastaTestSupport.evalLong("""
                fix sq = wuk(x) { x * x };
                sq(9)
                """));
        assertEquals(2L, RastaTestSupport.evalLong("""
                vary c = 0;
                wuk bump() { c = c + 1; }
                bump();
                bump();
                c
                """));
    }

    @Test
    void earlyReturnAndIfExpression() {
        assertEquals(7L, RastaTestSupport.evalLong("""
                wuk abs(x) { if x < 0 { return 0 - x; } x; }
                abs(-7)
                """));
        assertEquals("big", RastaTestSupport.evalText("""
                fix n = 9;
                if n > 5 { "big" } else { "small" }
                """));
    }

    @Test
    void wrongArityIsAClot() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("wuk f(a) { a } f(1, 2)"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("wants 1 args, got 2"), e.getMessage());
    }

    @Test
    void clashWithTextPlusBoolIsAClot() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("1 + true"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("want numbers"), e.getMessage());
    }

    @Test
    void unboundNameIsAClot() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("nope"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("unbound: nope"), e.getMessage());
    }

    @Test
    void topLevelBareNadaIsFine() {
        assertEquals("", RastaTestSupport.output("nada;"));
    }
}
