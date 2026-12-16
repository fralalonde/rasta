package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class TupleStructTest {

    @Test
    void tuplesIndexNestAndCompare() {
        assertEquals(2L, RastaTestSupport.evalLong("""
                let pair = (1, 2, 3);
                pair.1
                """));
        assertEquals(7L, RastaTestSupport.evalLong("""
                let nested = ((1, 2), (3, 7));
                nested.1.1
                """));
        assertEquals("(1, a, true)", RastaTestSupport.output("""
                print((1, "a", true));
                """));
        assertEquals("(1,)", RastaTestSupport.output("""
                print((1,));
                """));
        assertTrue(RastaTestSupport.evalBool("(1, \"a\") == (1, \"a\")"));
        assertEquals(2L, RastaTestSupport.evalLong("len((1, 2))"));
        assertEquals(9L, RastaTestSupport.evalLong("""
                let grouped = (1 + 2) * 3;
                grouped
                """));
    }

    @Test
    void tupleBadIndexPanics() {
        PolyglotException e = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("(1, 2).5"));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("tuple has no index .5"), e.getMessage());
    }

    @Test
    void structsDeclareConstructReadAndCompare() {
        assertEquals(3L, RastaTestSupport.evalLong("""
                struct Point { x: Int, y: Int }
                let p = Point { x: 1, y: 2 };
                p.x + p.y
                """));
        assertEquals("Point { x: 1, y: 2 }", RastaTestSupport.output("""
                struct Point { x: Int, y: Int }
                let p = Point { y: 2, x: 1 };
                print(p);
                """));
        assertTrue(RastaTestSupport.evalBool("""
                struct Point { x: Int, y: Int }
                Point { x: 1, y: 2 } == Point { x: 1, y: 2 }
                """));
        assertEquals("love", RastaTestSupport.evalText("""
                struct Vec { a: Int | Text, b: (Int, Text) }
                let v = Vec { a: "one", b: (1, "love") };
                let label = v.b.1;
                label
                """));
    }

    @Test
    void structMistakesPanic() {
        PolyglotException missing = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("""
                        struct Point { x: Int, y: Int }
                        let p = Point { x: 1 };
                        1
                        """));
        assertTrue(missing.isGuestException());
        assertTrue(missing.getMessage().contains("misses fields: y"), missing.getMessage());

        PolyglotException unknown = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("""
                        struct Point { x: Int, y: Int }
                        let p = Point { x: 1, y: 2, z: 3 };
                        1
                        """));
        assertTrue(unknown.getMessage().contains("has no field z"), unknown.getMessage());

        PolyglotException noField = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("""
                        struct Point { x: Int, y: Int }
                        let p = Point { x: 1, y: 2 };
                        p.z
                        """));
        assertTrue(noField.getMessage().contains("no field .z"), noField.getMessage());

        PolyglotException notStruct = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("""
                        let Point = 1;
                        Point { x: 1 }
                        """));
        assertTrue(notStruct.getMessage().contains("not a struct"), notStruct.getMessage());
    }

    @Test
    void structLiteralDoesNotEatIfConditionBlock() {
        assertEquals(1L, RastaTestSupport.evalLong("""
                let ready = true;
                if ready { 1 } else { 0 }
                """));
        assertEquals(2L, RastaTestSupport.evalLong("""
                let ready = false;
                if ready { 1 }
                else { 2 }
                """));
    }
}
