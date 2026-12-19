package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

class InterfacesTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void interfacesCoerceAtBoundariesAndDispatchMethods() {
        String code = """
                interface Display {
                    fn display(self) -> Text;
                }
                interface Calc {
                    fn plus(self, n: Int) -> Int;
                }
                trait Shown {
                    fn show(self) -> Text;
                }
                struct Point { x: Int, y: Int }
                struct Holder { item: Display }
                give Display for Point {
                    fn display(self) -> Text {
                        "Point(" + self.x + ", " + self.y + ")"
                    }
                }
                give Calc for Point {
                    fn plus(self, n: Int) -> Int { self.x + self.y + n }
                }
                give Shown for Point {
                    fn show(self) -> Text { "shown point" }
                }
                give Display for Int {
                    fn display(self) -> Text { "int " + self }
                }
                fn shout(x: Display) -> Text {
                    x.display() + "!"
                }
                fn maybe(x: Display | ()) -> Text {
                    if x is () { "none" } else { x.display() }
                }
                fn make() -> Display {
                    Point { x: 3, y: 4 }
                }
                fn render<T: Shown>(value: T) -> Text {
                    value.show()
                }
                let p = Point { x: 1, y: 2 };
                let d: Display = p;
                let h = Holder { item: p };
                print(shout(p));
                print(shout(7));
                print(d.display());
                print(make().display());
                print(maybe(Point { x: 5, y: 6 }));
                print(maybe(()));
                print(d is Display);
                print(p.plus(10));
                print(h.item.display());
                print(render(p));
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                Point(1, 2)!
                int 7!
                Point(1, 2)
                Point(3, 4)
                Point(5, 6)
                none
                true
                13
                Point(1, 2)
                shown point""", RastaTestSupport.output(code));
    }

    @Test
    void interfaceDiagnosticsAreHelpful() {
        RastaSyntaxException body = error("""
                interface Display {
                    fn display(self) -> Text { "x" }
                }
                """);
        assertTrue(body.getMessage().contains(
                "interface method Display.display is bodyless"), body.getMessage());

        RastaSyntaxException bound = error("""
                interface Display { fn display(self) -> Text; }
                fn f<T: Display>(x: T) -> Text { x.display() }
                """);
        assertTrue(bound.getMessage().contains(
                "interface Display is a value type; use it directly or give a trait bound"),
                bound.getMessage());

        RastaSyntaxException unknownMethod = error("""
                interface Display { fn display(self) -> Text; }
                fn shout(x: Display) -> Text { x.missing() }
                """);
        assertTrue(unknownMethod.getMessage().contains(
                "interface Display has no method .missing"), unknownMethod.getMessage());

        RastaSyntaxException notImplemented = error("""
                interface Display { fn display(self) -> Text; }
                struct Point { x: Int }
                fn shout(x: Display) -> Text { x.display() }
                let p : Display = Point { x: 1 };
                """);
        assertTrue(notImplemented.getMessage().contains("expected Display, got Point"),
                notImplemented.getMessage());

        RastaSyntaxException missingMethod = error("""
                interface Display {
                    fn display(self) -> Text;
                    fn label(self) -> Text;
                }
                struct Point { x: Int }
                give Display for Point { fn display(self) -> Text { "p" } }
                """);
        assertTrue(missingMethod.getMessage().contains("misses methods: label"),
                missingMethod.getMessage());

        RastaSyntaxException duplicate = error("""
                interface Display { fn display(self) -> Text; }
                struct Point { x: Int }
                give Display for Point { fn display(self) -> Text { "a" } }
                give Display for Point { fn display(self) -> Text { "b" } }
                """);
        assertTrue(duplicate.getMessage().contains("duplicate give: Display for Point"),
                duplicate.getMessage());
    }
}
