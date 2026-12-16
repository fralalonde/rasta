package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class PanicTest {

    @Test
    void panicReachesTheCallerAsGuestException() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.output("panic(\"too hot\");"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("too hot"), e.getMessage());
    }

    @Test
    void runtimeMistakesPanicToo() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("1 / 0"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("divide by zero"), e.getMessage());
    }

    @Test
    void unitIsWrittenAsEmptyParens() {
        assertEquals("()", RastaTestSupport.output("print(());"));
        assertEquals("()", RastaTestSupport.output("let u = (); print(u);"));
    }

    @Test
    void errIsAnOrdinaryValue() {
        assertEquals("Err(too hot)", RastaTestSupport.output("print(Err(\"too hot\"));"));
        assertEquals("too hot", RastaTestSupport.evalText("Err(\"too hot\").value"));
    }

    @Test
    void bangUnwrapReturnsSuccess() {
        assertEquals(7L, RastaTestSupport.evalLong("(if true { 7 } else { Err(\"no\") })!"));
        assertEquals(42L, RastaTestSupport.evalLong("42!"));
        assertEquals("Shape.Circle(1.5)", RastaTestSupport.output("""
                union Shape { Point, Circle(Float) }
                print(Shape.Circle(1.5)!);
                """));
        assertTrue(RastaTestSupport.evalBool("!false"));
    }

    @Test
    void bangUnwrapOnErrPanics() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("Err(\"too hot\")!"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("too hot"), e.getMessage());
    }
}
