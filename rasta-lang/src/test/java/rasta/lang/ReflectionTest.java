package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ReflectionTest {

    @Test
    void reflectsValuesAndTypesAtRuntime() {
        String out = RastaTestSupport.output("""
                struct Point { x: Int, y: Int }
                enum Tide { Low, Slack, High }
                union Shape { Point, Circle(Float), Rect(Float, Float) }
                fn add(a, b) { a + b }

                let p = Point { x: 1, y: 2 };
                let pr = p.reflect();
                print(pr.kind + ":" + pr.name + ":" + pr.field_count);
                print(pr.field_names);
                print(pr.field_types);
                print(Point.reflect().kind + ":" + Point.reflect().name);

                let er = Tide.reflect();
                print(er.kind + ":" + er.name + ":" + er.variant_count);
                print(er.variant_names);

                let ur = Shape.Circle(1.5).reflect();
                print(ur.kind + ":" + ur.name + ":" + ur.variant_count);
                print(ur.variant_names);
                print(ur.variant_arities);
                print(ur.variant_types);

                let fr = add.reflect();
                print(fr.kind + ":" + fr.name + ":" + fr.arity);

                print(1.reflect().kind + ":" + 1.reflect().name);
                print("x".reflect().kind + ":" + true.reflect().kind + ":" + ().reflect().kind);
                print((1, 2).reflect().kind + ":" + Err("x").reflect().kind);
                """);
        assertEquals("""
                struct:Point:2
                (x, y)
                (Int, Int)
                struct:Point
                enum:Tide:3
                (Low, Slack, High)
                union:Shape:3
                (Point, Circle, Rect)
                (0, 1, 2)
                ((), (Float,), (Float, Float))
                fn:add:2
                int:Int
                text:bool:unit
                tuple:err""", out);
    }

    @Test
    void reflectsForeignValues() {
        String out = RastaTestSupport.output("""
                let sb = javaClass("java.lang.StringBuilder").new();
                let r = sb.reflect();
                print(r.kind + ":" + r.name);
                """);
        assertTrue(out.startsWith("foreign:java.lang.StringBuilder"), out);
    }
}
