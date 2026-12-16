package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class ClotTest {

    @Test
    void bleedIsCaughtWithMessage() {
        assertEquals("caught: too hot", RastaTestSupport.evalText("""
                clot {
                    bleed "too hot";
                    1
                } catch e {
                    "caught: " + e.message
                }
                """));
    }

    @Test
    void runtimeClotIsCaughtToo() {
        assertEquals("divide by zero", RastaTestSupport.evalText("""
                clot { 1 / 0 } catch e { e.message }
                """));
        assertEquals("healed", RastaTestSupport.evalText("""
                clot { 1 + true } catch e { "healed" }
                """));
    }

    @Test
    void uncaughtBleedIsGuestException() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.output("bleed \"too hot\";"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("too hot"), e.getMessage());
    }

    @Test
    void onlyRastaClotsAreCaught() {
        // A syntax error never reaches clot { }: parse fails first.
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.output("clot { fix = } catch e { 1 }"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("fix/vary needs a name"), e.getMessage());
    }
}
