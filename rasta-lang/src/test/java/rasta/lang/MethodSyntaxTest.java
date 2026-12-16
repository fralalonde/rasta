package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MethodSyntaxTest {

    @Test
    void methodsUsePostfixNotation() {
        assertEquals("circle", RastaTestSupport.evalText("""
                union Shape { Point, Circle(Float) }
                fn kind(shape) {
                    let tag = shape.discriminant();
                    if tag == Shape.Tag.Circle { "circle" } else { "point" }
                }
                kind(Shape.Circle(1.0))
                """));
        assertEquals("Shape.Tag.Circle", RastaTestSupport.output("""
                union Shape { Point, Circle(Float) }
                print(Shape.Circle(1.0).discriminant());
                """));
        assertEquals(4L, RastaTestSupport.evalLong("\"love\".len()"));
        assertEquals(3L, RastaTestSupport.evalLong("\"one\".length"));
        assertEquals(2L, RastaTestSupport.evalLong("(1, 2).len()"));
        assertEquals("Day.Sun", RastaTestSupport.evalText("""
                enum Day { Mon, Sun }
                Mon.succ()
                """));
        assertEquals(1L, RastaTestSupport.evalLong("""
                enum Day { Mon, Sun }
                Sun.ord()
                """));
        assertEquals("Int", RastaTestSupport.evalText("""
                enum Day { Mon, Sun }
                Sun.ord().reflect().name
                """));
        assertEquals(3L, RastaTestSupport.evalLong("""
                fn add(a, b) { a + b }
                1.add(2)
                """));
        assertEquals("Shape.Tag.Point", RastaTestSupport.evalText("""
                union Shape { Point }
                let tagFn = Shape.Point.discriminant;
                tagFn()
                """));
    }
}
