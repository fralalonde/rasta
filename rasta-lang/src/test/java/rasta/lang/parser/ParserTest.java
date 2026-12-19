package rasta.lang.parser;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rasta.lang.nodes.BlockNode;

class ParserTest {

    private static BlockNode parse(String code) {
        return new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta").parseProgram();
    }

    @Test
    void parsesWholeSurface() {
        BlockNode program = parse("""
                // functions, lets, ifs, panics, dreads
                fn add(a, b) { a + b }

                let x = add(1, 2);
                mut y = 0;
                y = x;
                if y > 0 && !false {
                    print("fn " + y);
                    print("length=" + "love".length);
                } else if y == 0 {
                    print("zero");
                } else {
                    print("naw");
                }

                fn risky(v) {
                    if v < 0 { panic("negative"); }
                    return v * 2;
                }

                let out = risky(3);
                dread {
                    spawn { print("one"); }
                    spawn { print("two"); }
                }
                print(out);
                """);
        assertNotNull(program);
    }

    @Test
    void parsesLambdaAndReturn() {
        assertNotNull(parse("""
                let sq = fn(x) { x * x };
                fn f(x) { if x < 0 { return 0 - x; } x; }
                print(sq(f(-3)));
                """));
    }

    @Test
    void rejectsBadSyntaxWithLineAndCol() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> parse("let x = ;"));
        assertTrue(e.getMessage().startsWith("t.rasta:1:9:"), e.getMessage());
    }

    @Test
    void rejectsNonSpawnInDread() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> parse("dread { print(\"hi\"); }"));
        assertTrue(e.getMessage().contains("dread holds spawn"), e.getMessage());
    }

    @Test
    void rejectsSpawnOutsideDread() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> parse("spawn { print(\"hi\"); }"));
        assertTrue(e.getMessage().contains("spawn only lives inside dread"), e.getMessage());
    }

    @Test
    void reservedWordsSayWhy() {
        for (String kw : new String[] {"is"}) {
            RastaSyntaxException e = assertThrows(RastaSyntaxException.class, () -> parse(kw + " X { }"));
            assertTrue(e.getMessage().contains("reserved"), e.getMessage());
            assertTrue(e.getMessage().contains("doc/"), e.getMessage());
        }
    }

    @Test
    void parsesTraitGiveAndBoundedFunctions() {
        assertNotNull(parse("""
                trait Show {
                    fn show(self) -> Text;
                    fn label(self) -> Text { "value" }
                }
                interface Display {
                    fn display(self) -> Text;
                }
                struct Point { x: Int, y: Int }
                give Show for Point {
                    fn show(self) -> Text { "point" }
                }
                give Display for Point {
                    fn display(self) -> Text { "point" }
                }
                fn render<T: Show>(value: T) -> Text { value.show() }
                fn both<T: Show + Other, U>(value: T) -> Text { value.show() }
                fn show_display(x: Display) -> Text { x.display() }
                render(Point { x: 1, y: 2 })
                """));
    }

    @Test
    void rejectsDuplicateParams() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> parse("fn f(a, a) { a }"));
        assertTrue(e.getMessage().contains("duplicate param"), e.getMessage());
    }

    @Test
    void fixAndIfDoNotCollide() {
        assertNotNull(parse("let x = 1; if x == 1 { x } else { 0 }"));
    }

    @Test
    void parsesReferenceCells() {
        assertNotNull(parse("""
                let cell: ref Int = ref 1;
                cell.set(cell.get() + 2);
                print(cell.get());
                """));
    }

    @Test
    void parsesAnnotationsUnionsAndIs() {
        assertNotNull(parse("""
                fn show(x: Int | Text) -> Text {
                    if x is Int { "int " + x } else { "text " + x }
                }
                let err: Err<Text> = Err("no");
                mut value: (Int, Text) = (1, "one");
                let f: Int -> Int = fn(n: Int) -> Int { n + 1 };
                show(1)
                """));
    }
}
