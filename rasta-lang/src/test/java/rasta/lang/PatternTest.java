package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class PatternTest {

    @Test
    void literalsWildcardBindingsAndGuards() {
        assertEquals("zero", RastaTestSupport.evalText("""
                fn classify(n) {
                    match n {
                        0 => "zero",
                        1 => "one",
                        x if x < 0 => "negative",
                        _ => "many",
                    }
                }
                classify(0)
                """));
        assertEquals("one", RastaTestSupport.evalText("""
                fn classify(n) {
                    match n {
                        0 => "zero",
                        1 => "one",
                        x if x < 0 => "negative",
                        _ => "many",
                    }
                }
                classify(1)
                """));
        assertEquals("negative", RastaTestSupport.evalText("""
                fn classify(n) {
                    match n {
                        0 => "zero",
                        1 => "one",
                        x if x < 0 => "negative",
                        _ => "many",
                    }
                }
                classify(-5)
                """));
        assertEquals("many", RastaTestSupport.evalText("""
                fn classify(n) {
                    match n {
                        0 => "zero",
                        1 => "one",
                        x if x < 0 => "negative",
                        _ => "many",
                    }
                }
                classify(2)
                """));
        assertEquals("unit", RastaTestSupport.evalText("""
                match () { () => "unit", _ => "other" }
                """));
        assertEquals("yes", RastaTestSupport.evalText("""
                match true { false => "no", true => "yes" }
                """));
    }

    @Test
    void declaredUnionPatternsDestructurePayloads() {
        String code = """
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                fn describe(shape) {
                    match shape {
                        Shape.Point => "point",
                        Shape.Circle(r) => "circle " + r,
                        Shape.Rect(w, h) => "rect " + w + "x" + h,
                    }
                }
                describe(TARGET)
                """;
        assertEquals("point", RastaTestSupport.evalText(code.replace("TARGET", "Shape.Point")));
        assertEquals("circle 1.5", RastaTestSupport.evalText(code.replace("TARGET", "Shape.Circle(1.5)")));
        assertEquals("rect 2.0x3.0", RastaTestSupport.evalText(code.replace("TARGET", "Shape.Rect(2.0, 3.0)")));
    }

    @Test
    void enumPatternsBareAndQualified() {
        String head = """
                enum Tide { Low, Slack, High }
                fn name(t) {
                    match t {
                        Low => "low",
                        Tide.Slack => "slack",
                        _ => "high",
                    }
                }
                """;
        assertEquals("low", RastaTestSupport.evalText(head + "name(Low)"));
        assertEquals("slack", RastaTestSupport.evalText(head + "name(Slack)"));
        assertEquals("high", RastaTestSupport.evalText(head + "name(High)"));
    }

    @Test
    void tupleStructAndErrPatternsNest() {
        assertEquals(10L, RastaTestSupport.evalLong("""
                struct Point { x: Int, y: Int }
                fn score(v) {
                    match v {
                        (Point { x, y }, (a, b)) => x + y + a + b,
                        _ => 0,
                    }
                }
                score((Point { x: 1, y: 2 }, (3, 4)))
                """));
        assertEquals(7L, RastaTestSupport.evalLong("""
                fn orElse(r, fallback) {
                    match r {
                        Err(e) => fallback,
                        x => x,
                    }
                }
                orElse(Err("no"), 7)
                """));
        assertEquals(42L, RastaTestSupport.evalLong("""
                fn orElse(r, fallback) {
                    match r {
                        Err(e) => fallback,
                        x => x,
                    }
                }
                orElse(42, 7)
                """));
        assertEquals("no", RastaTestSupport.evalText("""
                match Err("no") {
                    Err(reason) => reason,
                    _ => "ok",
                }
                """));
        assertEquals("both", RastaTestSupport.evalText("""
                struct Point { x: Int, y: Int }
                match Point { x: 1, y: 9 } {
                    Point { x: 1, y } => if y > 5 { "both" } else { "one" },
                    _ => "no",
                }
                """));
    }

    @Test
    void unmatchedAndDuplicateBindingsPanic() {
        PolyglotException none = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalText("match 1 { 0 => \"zero\" }"));
        assertTrue(none.isGuestException());
        assertTrue(none.getMessage().contains("no arm matched"), none.getMessage());

        PolyglotException dup = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalText("match (1, 2) { (x, x) => 0, _ => 1 }"));
        assertTrue(dup.getMessage().contains("duplicate binding"), dup.getMessage());

        PolyglotException arity = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalText("""
                        union Shape { Point, Circle(Float) }
                        match Shape.Circle(1.0) { Shape.Circle(a, b) => 1, _ => 2 }
                        """));
        assertTrue(arity.getMessage().contains("wants 1 payloads"), arity.getMessage());
    }
}
