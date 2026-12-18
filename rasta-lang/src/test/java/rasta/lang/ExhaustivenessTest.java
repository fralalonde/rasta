package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

class ExhaustivenessTest {

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta").parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    @Test
    void closedTypesRequireExhaustiveMatches() {
        RastaSyntaxException boolMissing = error("""
                fn f(b: Bool) -> Int { match b { true => 1 } }
                """);
        assertTrue(boolMissing.getMessage().contains("non-exhaustive match: missing false"),
                boolMissing.getMessage());

        RastaSyntaxException enumMissing = error("""
                enum Tide { Low, Slack, High }
                fn f(t: Tide) -> Int { match t { Low => 0, Slack => 1 } }
                """);
        assertTrue(enumMissing.getMessage().contains("non-exhaustive match: missing Tide.High"),
                enumMissing.getMessage());

        RastaSyntaxException unionMissing = error("""
                union Shape { Point, Circle(Float) }
                fn f(s: Shape) -> Int { match s { Shape.Point => 0 } }
                """);
        assertTrue(unionMissing.getMessage().contains("non-exhaustive match: missing Shape.Circle"),
                unionMissing.getMessage());

        RastaSyntaxException tupleMissing = error("""
                fn f(p: (Bool, Bool)) -> Int {
                    match p { (true, true) => 1, (false, false) => 2 }
                }
                """);
        assertTrue(tupleMissing.getMessage().contains("non-exhaustive match: missing ("),
                tupleMissing.getMessage());

        RastaSyntaxException structMissing = error("""
                struct Point { x: Bool, y: Bool }
                fn f(p: Point) -> Int { match p { Point { x: true, y: true } => 1 } }
                """);
        assertTrue(structMissing.getMessage().contains("non-exhaustive match: missing Point"),
                structMissing.getMessage());

        RastaSyntaxException guardDoesNotCover = error("""
                fn f(b: Bool) -> Int { match b { true if b => 1, false => 0 } }
                """);
        assertTrue(guardDoesNotCover.getMessage().contains("non-exhaustive match"),
                guardDoesNotCover.getMessage());
    }

    @Test
    void exhaustiveClosedMatchesAreAccepted() {
        assertDoesNotThrow(() -> check("""
                enum Tide { Low, Slack }
                union Shape { Point, Circle(Float) }
                struct Point { x: Bool, y: Bool }
                fn f(t: Tide) -> Int { match t { Low => 0, Slack => 1 } }
                fn g(s: Shape) -> Float { match s { Shape.Point => 0.0, Shape.Circle(r) => r } }
                fn h(b: Bool) -> Int { match b { true => 1, false => 0 } }
                fn p(v: Point) -> Int { match v { Point { x, y } => 1 } }
                fn q(v: (Bool, Bool)) -> Int { match v { (a, b) => 1 } }
                """));
        assertDoesNotThrow(() -> check("""
                union Expr { Lit(Int), Neg(Expr) }
                fn eval(e: Expr) -> Int {
                    match e {
                        Expr.Lit(n) => n,
                        Expr.Neg(inner) => 0 - eval(inner),
                    }
                }
                """));
        assertDoesNotThrow(() -> check("""
                match Err("no") { Err(reason) => reason, _ => "ok" }
                """));
        assertDoesNotThrow(() -> check("""
                match () { () => "unit", _ => "other" }
                """));
    }

    @Test
    void unreachableArmsAreRejectedForClosedTypes() {
        RastaSyntaxException duplicate = error("""
                enum Tide { Low, Slack }
                fn f(t: Tide) -> Int { match t { Low => 0, Low => 1, Slack => 2 } }
                """);
        assertTrue(duplicate.getMessage().contains("unreachable match arm"),
                duplicate.getMessage());

        RastaSyntaxException extraWildcard = error("""
                enum Tide { Low, Slack }
                fn f(t: Tide) -> Int { match t { Low => 0, Slack => 1, _ => 2 } }
                """);
        assertTrue(extraWildcard.getMessage().contains("unreachable match arm"),
                extraWildcard.getMessage());

        RastaSyntaxException duplicateWildcard = error("""
                fn f(b: Bool) -> Int { match b { _ => 1, _ => 2 } }
                """);
        assertTrue(duplicateWildcard.getMessage().contains("unreachable match arm"),
                duplicateWildcard.getMessage());

        RastaSyntaxException duplicateUnit = error("""
                match () { () => 1, () => 2 }
                """);
        assertTrue(duplicateUnit.getMessage().contains("unreachable match arm"),
                duplicateUnit.getMessage());

        RastaSyntaxException duplicateErr = error("""
                match Err("x") { Err(e) => 1, Err(f) => 2 }
                """);
        assertTrue(duplicateErr.getMessage().contains("unreachable match arm"),
                duplicateErr.getMessage());
    }

    @Test
    void openSubjectsKeepRuntimeFallbackAndErrArityIsChecked() {
        assertDoesNotThrow(() -> check("""
                match 1 { 0 => "zero" }
                """));
        assertDoesNotThrow(() -> check("""
                fn classify(n) {
                    match n {
                        0 => "zero",
                        x if x < 0 => "negative",
                        _ => "other",
                    }
                }
                """));
        assertEquals("unit", RastaTestSupport.evalText("""
                match () { () => "unit", _ => "other" }
                """));
        PolyglotException runtime = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalText("""
                        match 1 { 0 => "zero" }
                        """));
        assertTrue(runtime.getMessage().contains("no arm matched"), runtime.getMessage());

        RastaSyntaxException errArity = error("""
                match Err("x") { Err() => "bad", _ => "ok" }
                """);
        assertTrue(errArity.getMessage().contains("Err pattern wants 1 pattern, got 0"),
                errArity.getMessage());
    }
}
