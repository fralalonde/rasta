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
                // functions, lets, ifs, clots, dreads
                wuk add(a, b) { a + b }

                fix x = add(1, 2);
                vary y = 0;
                y = x;
                if y > 0 && !false {
                    print("wuk " + y);
                    print("length=" + "love".length);
                } else if y == 0 {
                    print("zero");
                } else {
                    print("naw");
                }

                wuk risky(v) {
                    if v < 0 { bleed "negative"; }
                    return v * 2;
                }

                fix out = clot { risky(-1) } catch e { e.message };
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
                fix sq = wuk(x) { x * x };
                wuk f(x) { if x < 0 { return 0 - x; } x; }
                print(sq(f(-3)));
                """));
    }

    @Test
    void rejectsBadSyntaxWithLineAndCol() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> parse("fix x = ;"));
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
        for (String kw : new String[] {"valahala", "ref", "trait", "interface", "give", "is"}) {
            RastaSyntaxException e = assertThrows(RastaSyntaxException.class, () -> parse(kw + " X { }"));
            assertTrue(e.getMessage().contains("reserved"), e.getMessage());
            assertTrue(e.getMessage().contains("doc/"), e.getMessage());
        }
    }

    @Test
    void rejectsDuplicateParams() {
        RastaSyntaxException e = assertThrows(RastaSyntaxException.class,
                () -> parse("wuk f(a, a) { a }"));
        assertTrue(e.getMessage().contains("duplicate param"), e.getMessage());
    }

    @Test
    void fixAndIfDoNotCollide() {
        assertNotNull(parse("fix x = 1; if x == 1 { x } else { 0 }"));
    }
}
