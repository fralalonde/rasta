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

class GenericTypesTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void genericUnionsInferConstructorsAndPayloads() {
        String code = """
                union Option<T> { Some(T), None }
                fn unwrap_or(o: Option<Int>, fallback: Int) -> Int {
                    match o {
                        Option.Some(v) => v,
                        Option.None => fallback,
                    }
                }
                fn describe(o: Option<Text>) -> Text {
                    match o {
                        Option.Some(v) => "some " + v,
                        Option.None => "none",
                    }
                }
                let a: Option<Int> = Option.Some(41);
                let b: Option<Int> = Option.None;
                let c = Option.Some("love");
                let f = Option.Some;
                let g = Option.None;
                print(unwrap_or(a, 0));
                print(unwrap_or(b, 7));
                print(describe(c));
                print(f(5) is Option<Int>);
                print(g is Option<Text>);
                print(c == Option.Some("love"));
                print(discriminant(a));
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                41
                7
                some love
                true
                true
                true
                Option.Tag.Some""", RastaTestSupport.output(code));
    }

    @Test
    void genericStructsInferAndNest() {
        String code = """
                struct Box<T> { value: T }
                struct Pair<A, B> { first: A, second: B }
                fn get(b: Box<Int>) -> Int { b.value }
                fn first_text(p: Pair<Text, Int>) -> Text { p.first }
                let inner = Box { value: 9 };
                let outer = Box { value: inner };
                let p: Pair<Int, Text> = Pair { first: 1, second: "love" };
                let tuple_box: Box<(Int, Text)> = Box { value: (1, "ok") };
                print(outer.value.value);
                print(get(inner));
                print(first_text(Pair { first: "hi", second: 2 }));
                print(p.second.length);
                print(tuple_box.value.1);
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                9
                9
                hi
                4
                ok""", RastaTestSupport.output(code));
    }

    @Test
    void recursiveAndNestedGenericUnionsWork() {
        String code = """
                union Option<T> { Some(T), None }
                union List<T> { Nil, Cons(T, List<T>) }
                fn sum(xs: List<Int>) -> Int {
                    match xs {
                        List.Nil => 0,
                        List.Cons(head, tail) => head + sum(tail),
                    }
                }
                fn flatten(o: Option<Option<Int>>) -> Int {
                    match o {
                        Option.Some(inner) => match inner {
                            Option.Some(v) => v,
                            Option.None => 0,
                        },
                        Option.None => 0 - 1,
                    }
                }
                let xs: List<Int> = List.Cons(1, List.Cons(2, List.Nil));
                print(sum(xs));
                print(flatten(Option.Some(Option.Some(5))));
                print(flatten(Option.Some(Option.None)));
                print(flatten(Option.None));
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                3
                5
                0
                -1""", RastaTestSupport.output(code));
    }

    @Test
    void genericEnumsCarryPhantomParameters() {
        String code = """
                enum Mark<T> { A, B }
                let x: Mark<Text> = Mark.A;
                let z: Mark<Bool> = A;
                fn kind(m: Mark<Int>) -> Text {
                    match m {
                        Mark.A => "a",
                        Mark.B => "b",
                    }
                }
                print(kind(Mark.A));
                print(x == Mark.A);
                print(z == Mark.A);
                match Mark.B {
                    Mark.A => print("bad"),
                    Mark.B => print("b"),
                }
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                a
                true
                true
                b""", RastaTestSupport.output(code));
    }

    @Test
    void genericArityAndParameterErrorsAreLocated() {
        RastaSyntaxException zero = error("""
                struct Box<T> { value: T }
                let b: Box = Box { value: 1 };
                """);
        assertTrue(zero.getMessage().contains("type Box wants 1 type arguments, got 0"),
                zero.getMessage());

        RastaSyntaxException tooMany = error("""
                struct Box<T> { value: T }
                let b: Box<Int, Text> = Box { value: 1 };
                """);
        assertTrue(tooMany.getMessage().contains("type Box wants 1 type arguments, got 2"),
                tooMany.getMessage());

        RastaSyntaxException nonGeneric = error("""
                struct Point { x: Int }
                let p: Point<Int> = Point { x: 1 };
                """);
        assertTrue(nonGeneric.getMessage().contains("does not take type arguments"),
                nonGeneric.getMessage());

        RastaSyntaxException duplicate = error("""
                struct Bad<T, T> { value: T }
                """);
        assertTrue(duplicate.getMessage().contains("duplicate type parameter: T"),
                duplicate.getMessage());

        RastaSyntaxException builtin = error("""
                struct Bad<Int> { value: Int }
                """);
        assertTrue(builtin.getMessage().contains(
                "type parameter cannot use builtin type name: Int"), builtin.getMessage());

        RastaSyntaxException sameName = error("""
                struct Node<Node> { value: Node }
                """);
        assertTrue(sameName.getMessage().contains(
                "type parameter cannot have the type name: Node"), sameName.getMessage());

        RastaSyntaxException outOfScope = error("""
                struct Box<T> { value: T }
                let x: T = 1;
                """);
        assertTrue(outOfScope.getMessage().contains("unknown type: T"),
                outOfScope.getMessage());

        RastaSyntaxException recursiveArity = error("""
                union Bad<T> { End, More(Bad) }
                """);
        assertTrue(recursiveArity.getMessage().contains("type Bad wants 1 type arguments, got 0"),
                recursiveArity.getMessage());
    }

    @Test
    void genericMismatchesShowExpectedAndGotTypes() {
        RastaSyntaxException unionArg = error("""
                union Option<T> { Some(T), None }
                let o: Option<Text> = Option.Some(1);
                """);
        assertTrue(unionArg.getMessage().startsWith("t.rasta:2:"), unionArg.getMessage());
        assertTrue(unionArg.getMessage().contains("expected Option<Text>, got Option<Int>"),
                unionArg.getMessage());

        RastaSyntaxException structArg = error("""
                struct Box<T> { value: T }
                let b: Box<Text> = Box { value: 1 };
                """);
        assertTrue(structArg.getMessage().contains(
                "type annotation on b: expected Box<Text>, got Box<Int>"), structArg.getMessage());

        RastaSyntaxException boundType = error("""
                struct Box<T> { value: T }
                let a: Box<Int> = Box { value: 1 };
                let b: Box<Text> = a;
                """);
        assertTrue(boundType.getMessage().contains("got Box<Int>"),
                boundType.getMessage());
        assertTrue(boundType.getMessage().contains("expected Box<Text>"),
                boundType.getMessage());

        RastaSyntaxException unionPattern = error("""
                union Option<T> { Some(T), None }
                fn f(o: Option<Text>) -> Int {
                    match o { Option.Some(v) => v - 1, Option.None => 0 }
                }
                """);
        assertTrue(unionPattern.getMessage().contains("want numbers, got Text and Int"),
                unionPattern.getMessage());

        RastaSyntaxException structPattern = error("""
                struct Box<T> { value: T }
                fn f(b: Box<Text>) -> Int {
                    match b { Box { value } => value - 1 }
                }
                """);
        assertTrue(structPattern.getMessage().contains("want numbers, got Text and Int"),
                structPattern.getMessage());
    }

    @Test
    void genericCoverageUsesInstantiatedPayloadTypes() {
        RastaSyntaxException missing = error("""
                union Option<T> { Some(T), None }
                fn f(o: Option<Int>) -> Int {
                    match o { Option.Some(v) => v }
                }
                """);
        assertTrue(missing.getMessage().contains("non-exhaustive match: missing Option.None"),
                missing.getMessage());

        RastaSyntaxException recursiveMissing = error("""
                union List<T> { Nil, Cons(T, List<T>) }
                fn f(xs: List<Int>) -> Int {
                    match xs { List.Nil => 0 }
                }
                """);
        assertTrue(recursiveMissing.getMessage().contains("non-exhaustive match: missing List.Cons"),
                recursiveMissing.getMessage());

        RastaSyntaxException unreachable = error("""
                union Option<T> { Some(T), None }
                fn f(o: Option<Int>) -> Int {
                    match o {
                        Option.Some(first) => first,
                        Option.Some(second) => second,
                        Option.None => 0,
                    }
                }
                """);
        assertTrue(unreachable.getMessage().contains("unreachable match arm"),
                unreachable.getMessage());

        assertDoesNotThrow(() -> check("""
                union Option<T> { Some(T), None }
                struct Box<T> { value: T }
                fn f(o: Option<Int>) -> Int {
                    match o { Option.Some(v) => v, Option.None => 0 }
                }
                fn g(b: Box<Text>) -> Text { b.value + "!" }
                fn h(b: Box<Text>) -> Text {
                    match b { Box { value } => value + "?" }
                }
                """));
    }
}
