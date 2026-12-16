package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class EnumTest {

    @Test
    void enumVariantsAreFirstClassOrderedValues() {
        assertEquals(2L, RastaTestSupport.evalLong("""
                enum Tide { Low, Slack, High }
                ord(High)
                """));
        assertEquals("Tide.High", RastaTestSupport.evalText("""
                enum Tide { Low, Slack, High }
                High
                """));
        assertEquals("Tide.Slack", RastaTestSupport.evalText("""
                enum Tide { Low, Slack, High }
                Tide.Slack
                """));
        assertTrue(RastaTestSupport.evalBool("""
                enum Tide { Low, Slack, High }
                Low < Slack && Slack < High && High >= High
                """));
        assertEquals("slack", RastaTestSupport.evalText("""
                enum Tide { Low, Slack, High }
                wuk name(t) {
                    if t == Low { "low" }
                    else if t == Slack { "slack" }
                    else { "high" }
                }
                name(succ(Low))
                """));
        assertEquals("Tide.Slack", RastaTestSupport.evalText("""
                enum Tide { Low, Slack, High }
                pred(High)
                """));
    }

    @Test
    void enumValuesPassThroughWuksAndPrints() {
        assertEquals("Tide.High", RastaTestSupport.output("""
                enum Tide { Low, Slack, High }
                wuk show(t) { print(t); t }
                show(High);
                """));
    }

    @Test
    void enumBoundsAndMixedTypesAreClots() {
        PolyglotException e1 = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("enum Tide { Low, High } ord(succ(High))"));
        assertTrue(e1.isGuestException());
        assertTrue(e1.getMessage().contains("last Tide"), e1.getMessage());

        PolyglotException e3 = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalBool("enum A { X } enum B { X } A.X == B.X"));
        assertTrue(e3.isGuestException());
        assertTrue(e3.getMessage().contains("enum types differ"), e3.getMessage());

        PolyglotException e4 = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("ord(1)"));
        assertTrue(e4.isGuestException());
        assertTrue(e4.getMessage().contains("ord: want enum"), e4.getMessage());
    }

    @Test
    void duplicateVariantsAndEnumNameVariantAreRejected() {
        PolyglotException e1 = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("enum Tide { Low, Low } ord(Low)"));
        assertTrue(e1.getMessage().contains("duplicate variant"), e1.getMessage());

        PolyglotException e2 = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("enum Tide { Tide } ord(Tide)"));
        assertTrue(e2.getMessage().contains("enum name"), e2.getMessage());
    }
}
