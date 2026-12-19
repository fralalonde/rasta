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

class LoopControlTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void breakAndContinueTargetInnermostWhileLoop() {
        String code = """
                fn evensSkipped() -> Int {
                    mut i = 0;
                    mut total = 0;
                    while i < 20 {
                        i = i + 1;
                        if i > 7 { break; }
                        if i % 2 == 0 { continue; }
                        total = total + i;
                    }
                    total
                }
                fn nested() -> Int {
                    mut count = 0;
                    mut i = 0;
                    while i < 3 {
                        i = i + 1;
                        mut j = 0;
                        while j < 3 {
                            j = j + 1;
                            if j == 2 { break; }
                            count = count + 1;
                        }
                    }
                    count
                }
                print(evensSkipped());
                print(nested());
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("16\n3", RastaTestSupport.output(code));
    }

    @Test
    void forLoopsIterateTuplesWithBreakContinueAndNarrowing() {
        String code = """
                mut total = 0;
                for value in (1, 2, 3, 4) {
                    if value == 2 { continue; }
                    if value == 4 { break; }
                    total = total + value;
                }
                print(total);
                let mixed = (1, "two", true);
                for item in mixed {
                    if item is Int { print("int " + item) }
                    else if item is Text { print("text " + item) }
                    else { print("bool " + item) }
                }
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                4
                int 1
                text two
                bool true""", RastaTestSupport.output(code));
    }

    @Test
    void traitNextMethodImplementsIteratorProtocol() {
        String code = """
                trait Countdown {
                    fn next(self) -> Int | ();
                }
                struct Counter { state: ref Int, limit: Int }
                give Countdown for Counter {
                    fn next(self) -> Int | () {
                        let current = self.state.get();
                        if current >= self.limit {
                            ()
                        } else {
                            self.state.set(current + 1);
                            current
                        }
                    }
                }
                fn sum<T: Countdown>(iter: T) -> Int {
                    mut total = 0;
                    for value in iter {
                        total = total + value;
                    }
                    total
                }
                let counter = Counter { state: ref 0, limit: 4 };
                print(sum(counter));
                let limited = Counter { state: ref 0, limit: 10 };
                mut sum2 = 0;
                for value in limited {
                    if value == 1 { continue; }
                    if value == 4 { break; }
                    sum2 = sum2 + value;
                }
                print(sum2);
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("6\n5", RastaTestSupport.output(code));
    }

    @Test
    void loopControlAndProtocolErrorsAreLocated() {
        RastaSyntaxException breakOutside = error("""
                fn bad() { break }
                """);
        assertTrue(breakOutside.getMessage().contains("break outside loop"),
                breakOutside.getMessage());

        RastaSyntaxException continueOutside = error("""
                continue;
                """);
        assertTrue(continueOutside.getMessage().contains("continue outside loop"),
                continueOutside.getMessage());

        RastaSyntaxException lambdaBoundary = error("""
                while true {
                    let stop = fn() { break; };
                    break;
                }
                """);
        assertTrue(lambdaBoundary.getMessage().contains("break outside loop"),
                lambdaBoundary.getMessage());

        RastaSyntaxException spawnBoundary = error("""
                while true {
                    dread { spawn { break; } }
                    break;
                }
                """);
        assertTrue(spawnBoundary.getMessage().contains("break outside loop"),
                spawnBoundary.getMessage());

        RastaSyntaxException notIterable = error("""
                for x in 1 { print(x); }
                """);
        assertTrue(notIterable.getMessage().contains("for cannot iterate Int"),
                notIterable.getMessage());

        RastaSyntaxException structWithoutNext = error("""
                struct Plain { x: Int }
                for x in Plain { x: 1 } { print(x); }
                """);
        assertTrue(structWithoutNext.getMessage().contains("for cannot iterate Plain"),
                structWithoutNext.getMessage());

        RastaSyntaxException badReturn = error("""
                trait BadIterator { fn next(self) -> Int; }
                struct Box { x: Int }
                give BadIterator for Box { fn next(self) -> Int { 1 } }
                for x in Box { x: 0 } { print(x); }
                """);
        assertTrue(badReturn.getMessage().contains(
                "iterator next must return T | (), got Int"), badReturn.getMessage());

        RastaSyntaxException badArity = error("""
                trait BadIterator { fn next(self, n: Int) -> Int | (); }
                struct Box { x: Int }
                give BadIterator for Box {
                    fn next(self, n: Int) -> Int | () { () }
                }
                for x in Box { x: 0 } { print(x); }
                """);
        assertTrue(badArity.getMessage().contains(
                "iterator next wants 0 params besides self, got 1"), badArity.getMessage());

        RastaSyntaxException scoped = error("""
                for x in (1, 2) { print(x); }
                print(x);
                """);
        assertTrue(scoped.getMessage().contains("unbound: x"), scoped.getMessage());
    }
}
