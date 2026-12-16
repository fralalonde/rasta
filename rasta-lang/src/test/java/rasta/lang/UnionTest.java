package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class UnionTest {

    @Test
    void declaredUnionsConstructAndPrint() {
        String out = RastaTestSupport.output("""
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                print(Shape.Point);
                print(Shape.Circle(1.5));
                print(Shape.Rect(2.0, 3.0));
                """);
        assertEquals("Shape.Point\nShape.Circle(1.5)\nShape.Rect(2.0, 3.0)", out);
    }

    @Test
    void discriminantBridgesUnionToTagEnum() {
        assertEquals("Shape.Tag.Rect", RastaTestSupport.output("""
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                print(discriminant(Shape.Rect(2.0, 3.0)));
                """));
        assertEquals(1L, RastaTestSupport.evalLong("""
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                ord(discriminant(Shape.Circle(1.5)))
                """));
        assertTrue(RastaTestSupport.evalBool("""
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                discriminant(Shape.Point) == Shape.Tag.Point
                """));
        assertTrue(RastaTestSupport.evalBool("""
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                Shape.Circle(1.5) == Shape.Circle(1.5)
                """));
        assertTrue(RastaTestSupport.evalBool("""
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                Shape.Circle(1.5) != Shape.Point
                """));
    }

    @Test
    void nestedPayloadsWork() {
        assertEquals("Expr.Neg(Expr.Lit(5))", RastaTestSupport.output("""
                union Expr { Lit(Int), Neg(Expr) }
                print(Expr.Neg(Expr.Lit(5)));
                """));
    }

    @Test
    void unionMistakesPanic() {
        PolyglotException arity = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("""
                        union Shape { Point, Circle(Float) }
                        print(Shape.Circle(1.0, 2.0));
                        """));
        assertTrue(arity.isGuestException());
        assertTrue(arity.getMessage().contains("wants 1 args, got 2"), arity.getMessage());

        PolyglotException callUnit = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("""
                        union Shape { Point }
                        print(Shape.Point(1));
                        """));
        assertTrue(callUnit.getMessage().contains("not a fn"), callUnit.getMessage());

        PolyglotException unknownVariant = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("""
                        union Shape { Point }
                        print(Shape.Square);
                        """));
        assertTrue(unknownVariant.getMessage().contains("no variant Square"), unknownVariant.getMessage());

        PolyglotException wrongArg = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("discriminant(1)"));
        assertTrue(wrongArg.getMessage().contains("discriminant: want union"), wrongArg.getMessage());
    }

    @Test
    void duplicateAndNamedVariantRejected() {
        PolyglotException dup = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("union Shape { Point, Point }"));
        assertTrue(dup.getMessage().contains("duplicate variant"), dup.getMessage());

        PolyglotException named = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("union Shape { Shape }"));
        assertTrue(named.getMessage().contains("union name"), named.getMessage());
    }
}
